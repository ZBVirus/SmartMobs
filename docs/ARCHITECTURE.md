# Architecture

What a developer or AI agent needs to work on the code. Smart Mobs is a server-side Fabric mod (`environment: "*"`, one shared `main`/`server` entrypoint, no client code or mixins) that runs on dedicated servers and on single-player's integrated server. Behaviour is server-driven and changes no mob stats, except the two documented rule-1 exceptions; see [`DESIGN-PRINCIPLES.md`](DESIGN-PRINCIPLES.md).

## Tech stack

| Component | Version |
| --- | --- |
| Minecraft | 26.3 |
| Fabric Loader | 0.20.1 |
| Fabric API | 0.169.0+26.3 (lifecycle-events-v1, command-api-v2, entity-events-v1) |
| Fabric Loom | 1.19.7 |
| Gradle | 9.8.0 (wrapper) |
| Java | 25 |
| JUnit | 5.14.2 (Jupiter) |

`src/main/resources/fabric.mod.json` declares `Startup` as both the `main` and `server` entrypoint, so it runs in the client JVM for the integrated server and on a dedicated server; the access widener only widens `Mob.getAmbientSound` for alarm sounds. Fabric API modules are listed in both `build.gradle` and `fabric.mod.json` `depends`.

## Packages under `src/main/java/io/github/zbvirus/smartmobs/`

- root (`SmartMobs`, `Startup`, `VersionInfo`): mod id, logger, version parse, shared entrypoint that initialises every manager.
- `alarm`: vanilla ambient alarm sounds, shared cooldown and volume gate.
- `ambush`: hide-and-ambush watcher cone, cover slip, behind-player approach, vanilla MOVE goal suspension.
- `breach`: mobbing breaching rules, leader/group checks, obstacle raycast and vanilla fuse start.
- `chase`: giving-up tracking from players, time/distance limits and revenge cooldown.
- `config`: `ConfigOptions` (all options and schema groups), `ConfigOption` types/ranges, loader, manager, reload command.
- `cover`: advancing-under-cover candidate ring, hidden waypoint choice, stall and cooldown.
- `debug`: optional off-by-default decision output, pure formatting/filter/cooldown rules in `DebugRules` and chat/log emission in `ModDebug`.
- `difficulty`: pure pressure-level/world-stage/age-step formulas and server-side `MobDifficulty` caching.
- `dodge`: projectile prediction geometry, dodge rules, side choice and cooldown.
- `flank`: flank slot angles, approach points, safe fallback and group selection.
- `flee`: flee threat/destination rules, herd alarm, hiding and shared danger-aware pathing helpers.
- `formation`: front-and-back-line ranged standoff and melee cohesion.
- `kiting`: keeping-distance movement for ranged monsters.
- `leader`: leader command keep-distance band, candidate destination and steering.
- `memory`: `MobMemory` per-mob record and `MemoryStore` per-server UUID map.
- `numbers`: strength-in-numbers backoff and gathering wait.
- `pack`: pack hunting membership, cut-off role and point.
- `patrol`: last-seen-area patrol waypoints, pause and cooldown.
- `place`: place memory spots, deaths recording and detour geometry.
- `reinforcements`: alert rules, candidate selection, vanilla leader recognition and extra leader spawn roll.
- `retreat`: retreat and retreating-to-recover state machines.
- `revenge`: grudge recording, line-of-sight re-acquire rules and tuning.
- `search`: last-seen search rules, standing-point checks and end listener used by patrol.
- `state`: `BehaviourStates.busy(mob, now)` and per-behaviour delegates; shared "is another behaviour steering this mob" vocabulary.
- `sun`: shelter-from-sunlight sampled shade/water points.
- `threat`: threat score, margin decision, hesitation/backoff and cooldown.
- `villagers`: panicking villagers run to the nearest iron golem through the brain walk target.

## Pattern every mechanic follows

- **Pure rules and tuning.** `*Rules` and `*Tuning` classes hold decisions, thresholds, timers and option snapshots without Minecraft server classes where practical; unit-test them directly. `*Tuning.from(config)` reads `ConfigManager.config()` into a plain record.
- **Manager with per-server state.** One `*Manager` per feature exposes `init()`, registers Fabric events once per process, owns a `Binding` keyed by server/UUID maps, clears state on `SERVER_STOPPED`, and removes entries on entity unload/death. No static per-world state survives a server restart.
- **Event or interval pass, never per-tick scans.** Start from damage/spawn/unload events or an interval pass driven from the players (`*CheckTicks` / `general.tickIntervalTicks`). Every entity query is radius-bounded and capped by options. Store expiry times in `MobMemory` or a small active map instead of scanning loaded mobs.
- **Public active-state query.** Expose cheap `isX(mob)` lookups (usually one map lookup, no config read) for other mechanics. New steering guards should call `BehaviourStates.busy(mob, now)` first; existing managers still keep some own lists until migrated.
- **Registration.** Add `Manager.init()` to `Startup.onInitialize()`; `Startup` already registers every manager. Managers read config live through `ConfigManager.config()` so reload takes effect without restart.
- **Tests.** Pure logic gets JUnit tests in `src/test`; behaviour needing a live server gets Fabric game tests in `src/gametest`.

## Shared subsystems

- **Config.** `ConfigOptions` defines every option with group, key, type, default, range and the schema group list at the bottom; `ConfigLoader` validates strict JSON, fills missing options, corrects bad values in memory with warnings, backs up unreadable files and never lets a bad file stop the server; `ConfigManager` loads on `SERVER_STARTED`, drops the config on stop; `/smartmobs reload` (console, single-player host, or permission level 2+) re-runs the same validation. The full option reference is `docs/CONFIG.md`.
- **Memory.** `MobMemory` holds remembered attacker/time, last-seen position/target/time, cached pressure level/tier/time, next retreat/alarm times, grudge level/age step; each entry stores its game time and expires on read. `MemoryStore` owns records by mob UUID for the running server, creates on first access, removes on entity unload and drops on server stop. State is session-only.
- **Difficulty.** `Difficulty` holds pure formulas for place tier + world stage capped at 4, age step, extra leader chance and high-to-max scaling; `MobDifficulty.level(mob)` reads dimension, day, sky light, late-game structure and game day and caches the result for `general.levelRefreshTicks`. A behaviour captures the level when it starts and keeps it until it ends.
- **Skipped types.** `revenge.skippedTypes` (default Wither, Warden, Zombified Piglin) is reused by most mechanics that must ignore a type (alerts, give-up, search, patrol, numbers, place memory, threat, flank, pack, kiting, cover, ambush, dodge, breach, sun shelter, leader commands); `retreat.skippedTypes` (default Wither, Warden) covers retreat/recover.
- **Alarm sounds.** `AlarmSounds` calls the mob's own vanilla ambient sound through the access widener at the configured volume; `AlarmSoundRules` gates one shared per-server cooldown and master switch. `reinforcements.leaderAlertCooldownTicks` separately gates the alert itself per leader.
- **Leaders.** `LeaderManager` (in `reinforcements`) recognises a vanilla leader by the `leader_zombie_bonus` attribute modifier on a non-zombified-piglin zombie and rolls the extra spawn chance on fresh zombies at level 2+ on Normal/Hard (never Easy, never loaded mobs). The `leader` package's `LeaderCommandManager` keeps a tracked leader UUID set (registered on leader recognition/creation, cleaned on unload and stop), clears any target a tracked leader gets after each level tick and cancels its damage, keeps leaders 10-14 blocks from the nearest visible player via navigation (never attacking), and yields to `BehaviourStates.busy`.
- **Decision chances.** Every mechanic start decision rolls its chance option once per opportunity; on failure it does not start and retries after `general.decisionRetryTicks` (default 60, range 10-400); retry entries are capped by `general.maxDecisionMemory` (default 4096, range 1-65536). The chance options and per-mechanic values are documented in `docs/BEHAVIOUR.md` and `docs/CONFIG.md`; `ambush.ambushChance` and `dodge.dodgeChance` keep their existing per-attempt rolls.
- **Debug output.** `DecisionRolls` and the managers call `debug.ModDebug` (and its pure `DebugRules`) for each notable decision; `debug.enabled` is checked first so the off path is one boolean test, and no startup hook is needed.

## Rules for every change

- Keep decisions in pure, unit-testable rules; do not add goals to mobs at load (no mixins); keep behaviour logic on the logical server (clients only load the mod for single-player); add no stats or abilities beyond the documented exceptions.
- Every number a mechanic depends on is an option with a sane default; every mechanic has `<group>.enabled`; add difficulty steps and an in-world reason; state the worst-case cost in the pull request.
- Update `docs/BEHAVIOUR.md` (player effect, levels, mobs, defaults), `docs/CONFIG.md` (every option), `docs/ARCHITECTURE.md` (new package/helper), `docs/HANDOFF.md` (status/open items) and `CHANGELOG.md` (under `Unreleased`) in the same change.
- Open playtest findings and the next work are listed in [`HANDOFF.md`](HANDOFF.md#playtest-findings-not-yet-fixed); add new findings there before acting on them.

## Adding a new mechanic

1. Create a package `src/main/java/io/github/zbvirus/smartmobs/<mechanic>/` with `*Rules`, `*Tuning` and a `*Manager` (plus state/end types if needed).
2. Add the options and the new group to `ConfigOptions`, including the group in the schema list at the bottom of that file; add config unit tests.
3. Implement the manager with per-server state and bounded queries/caps; expose a cheap `isX(mob)` query.
4. Register `Manager.init()` in `Startup.onInitialize()`; guard starts with `BehaviourStates.busy` and the giving-up cooldown where relevant; capture the level at start.
5. Add unit tests under `src/test/java/io/github/zbvirus/smartmobs/<mechanic>/` and game tests in `src/gametest` with test environments if the clock or config changes.
6. Document the mechanic in `docs/BEHAVIOUR.md`, every option in `docs/CONFIG.md`, add the package if new to `docs/ARCHITECTURE.md`, and update `CHANGELOG.md` and `docs/HANDOFF.md`.

## Tests and the game test server

- `src/test/java`: JUnit 5 unit tests running under `fabric-loader-junit` so Minecraft classes load without a server; about 1320 tests cover rules, config options and geometry.
- `src/gametest`: a separate test mod (`smartmobs-gametest`) with about 131 Fabric game tests. Test environments live in `src/gametest/resources/data/smartmobs-gametest/test_environment/`; tests sharing an environment run in parallel, environments run one after another. Tests that change the clock or config get their own environment, call `setClock` in the reading step and `waitFor` light to settle; tests changing the config file serialize through `ConfigTestLock`.
- `gameTest` starts a real headless 26.3 dedicated server with the mod and test mod, runs the tests, writes `build/reports/gametest.xml` and stops; `prepareGameTestRun` writes `build/run/gameTest/eula.txt` and removes the old config file first. A test failure or a mod load failure fails the build.
- Exact commands: `./gradlew build` (compile, unit tests, game tests, jar), `./gradlew build -x runGameTest` (no game tests), `./gradlew test`, `./gradlew gameTest`; on Windows use `gradlew.bat` with the same tasks.

## Build environment and workflow

- On Linux run `source .tools/env.sh` once per shell: it sets `JAVA_HOME` to `.tools/jdk` (Java 25) and `GRADLE_USER_HOME` to `.tools/gradle-home`. Use the Gradle wrapper; the workspace is a 9p drive, so avoid build targets inside mapped Windows folders (Windows-native builds belong on the sandbox local disk). The machine has about 6 GB RAM: Gradle uses `-Xmx2G`, tests and the game-test server `-Xmx1G` each.
- GitHub CI (`.github/workflows/build.yml`) runs `./gradlew build` on every push and pull request on the `Build, unit tests and game tests` job; on success it uploads the jar as artifact `smartmobs-jar` (kept 14 days) and on failure uploads `reports`.
- Git workflow is defined in [`CONTRIBUTING.md`](../CONTRIBUTING.md): short-lived branches `feature/<mechanic>`, `fix/<topic>`, `docs/<topic>`, `chore/<topic>` cut from `main`; `main` is never pushed to directly; pull requests are squash merged only after the check passes. Push over HTTPS with the GitHub CLI credential helper: `git -c credential.helper='!gh auth git-credential' push -u origin <branch>`. Tokens are injected by the host environment; never print them.
