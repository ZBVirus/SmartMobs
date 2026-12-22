# Handoff

Smart Mobs is a server-side Fabric mod for Minecraft 26.3 that makes vanilla mob behaviour more deliberate, growing stronger with the place and the world's age; it runs on dedicated servers and in single-player's integrated server. It is pre-release, behaviour-only with two documented exceptions, and these short docs are the source of truth.

## What is done

- All graded mechanics in [`MECHANICS.md`](MECHANICS.md) are implemented except Parents defend young: flee, herd alarm, revenge, reinforcements, retreat, recovery, giving up, alarm sounds, danger-aware pathing, keeping distance, search, patrol, strength in numbers (backoff and gathering), place memory, front/back line, flanking, pack hunting, villagers to golems, threat assessment, sun shelter, hide and ambush, advancing under cover, dodging and breaching.
- Leaders (`leader_zombie_bonus` recognition and extra old-world spawn chance), leader commands from a 10-14 block distance band, and per-leader alert cooldown.
- Decision chances: every mechanic start rolls a chance option once per opportunity and retries after `general.decisionRetryTicks` (60); retry entries are capped by `general.maxDecisionMemory` (4096); option list in [`BEHAVIOUR.md`](BEHAVIOUR.md) and [`CONFIG.md`](CONFIG.md).
- Optional debug output (`debug` group, off by default): one line per notable decision to nearby chat and the server log, with a shared chat cooldown and mechanic filter; see [`CONFIG.md`](CONFIG.md#debug-output).
- Config schema/validation/reload (`/smartmobs reload`, console or single-player host / permission level 2+); per-server `MemoryStore`/`MobMemory`; difficulty and age step; shared `BehaviourStates.busy`; danger-aware pathing; hidden-point and alarm helpers.
- Validation: about 1320 unit tests, 131 headless-server game tests, GitHub CI with `smartmobs-jar` artifact (14 days).
- Off by default: threat assessment, keeping distance, advancing under cover, hide and ambush, dodging projectiles. Breaching is on by default (destroys blocks, respects `mobGriefing`). Everything else is on by default.

## Playtest findings (not yet fixed)

First single-player playtest, build 0.0.1. Nothing here is fixed yet. Design direction: mob and animal behaviour should be logical and resemble real life where possible.

- Herd alarm is too weak: animals in clear sight and very close do not panic. Wanted: one animal's panic spreads to animals that can see it with a very high chance.
- Animals panic for an unrealistically short time; they should keep fleeing longer.
- Debug mode needs a way to identify leaders (a debug line or visible marker).
- Some zombies (possibly leaders) flip between approaching a target and running away from it. A leader should hold its distance while other mobs are around to attack for it, and preferably back away from the player while still facing them, if the game allows.
- Animals do not appear to run for cover even though hiding exists.
- Animals do not really run away from the player; they seem to dart around for a short time.
- Search works well (no action).
- Revenge question: how does it differ from vanilla, and does it apply to animals? In vanilla a hurt mob targets its attacker and forgets them after about 15 seconds (300 ticks) without sight. Revenge extends the memory to 45 s (90 s at the higher level) and re-acquires the attacker when it is visible again within 32 blocks (48 at the higher level), for monsters only. Every living victim, animals included, records its attacker in memory, which lets animals flee from a remembered attacker (see [`BEHAVIOUR.md`](BEHAVIOUR.md)).

Next steps: the first single-player playtest ran on build 0.0.1; these findings are the next work.

## Deliberately not done

- **Parents defend young**: not planned; it would give passive mobs a new attack and break rule 1 of [`DESIGN-PRINCIPLES.md`](DESIGN-PRINCIPLES.md).
- No release, git tag or Modrinth project yet; version is `0.0.1` in `src/main/resources/fabric.mod.json`. Single-player loading is reasoned from Fabric Loader/API, not tested in a live GUI client.
- No broader playtesting yet: one single-player playtest on build 0.0.1 (see above). Validation is otherwise unit tests, headless game tests and CI.

## Open decisions for the owner

- Whether leaders may be created more often on Easy (currently the extra roll is never on Easy; only Normal/Hard, level 2+).
- How a leader is recognised long term (currently only the vanilla `leader_zombie_bonus` attribute modifier; names never count).
- Which default numbers to revisit after playtesting: world stage days, age step days, radii, caps and decision chances.
- Whether breaching stays on by default despite destroying blocks (owner requested on; switch is `breach.enabled`).

## Known risks and rough edges

- `BehaviourStates.busy` adoption is partial: search and leader commands use it first; other managers still keep their own state lists/queries.
- Arbitration between flanking and front/back line when both steer the same group is still open.
- Game tests are isolated: each environment runs alone, condition-based waits replace fixed sleeps, and tests sharing state use dedicated environments or `ConfigTestLock`.
- Some brain-driven mobs (villagers, hoglins) move through brain walk targets instead of navigation goals.
- `packHunt` foxes and hoglins are covered by unit tests only.
- Breaching terrain damage and leader band tuning have not been playtested.

## Where things are

- Latest `main` commit: `180eee0`.
- Docs map: [`BEHAVIOUR.md`](BEHAVIOUR.md) player/server reference; [`CONFIG.md`](CONFIG.md) option reference; [`ARCHITECTURE.md`](ARCHITECTURE.md) code map and patterns; [`DESIGN-PRINCIPLES.md`](DESIGN-PRINCIPLES.md) rules; [`MECHANICS.md`](MECHANICS.md) original grading record; `TOP-10.md` and `BACKLOG.md` historical design lists; [`CONTRIBUTING.md`](../CONTRIBUTING.md) workflow and releases.
- Root [`README.md`](../README.md): overview, build/test commands and project layout.

## First commands for a new session (Linux)

```sh
source .tools/env.sh
./gradlew build                          # all tests; ./gradlew build -x runGameTest for docs-only
git -c credential.helper='!gh auth git-credential' push -u origin <branch>
```

Tokens and auth are injected by the host environment: `MODRINTH_TOKEN` and GitHub CLI auth; never print or store them. Check CI with `gh pr checks <number> --watch` and `gh run list`; workflow `.github/workflows/build.yml`, job `Build, unit tests and game tests`, artifact `smartmobs-jar` (14 days).

## Releasing when asked

1. Bump `version` in `src/main/resources/fabric.mod.json` and move the changelog entry.
2. Merge through a pull request, then tag the merge commit on `main` (`git tag -a vX.Y.Z -m "Smart Mobs X.Y.Z"`) and push the tag with the credential helper.
3. Build with `./gradlew build`; jar is `build/libs/smartmobs-X.Y.Z.jar`.
4. Modrinth upload is NOT implemented. Only on the owner's explicit request, upload by hand using `MODRINTH_TOKEN` from the environment; never write it to the repository or print it.

## Keeping docs current

Keep the docs short and avoid repeating per-mechanic prose in the README. Any code change must update [`BEHAVIOUR.md`](BEHAVIOUR.md), [`CONFIG.md`](CONFIG.md), [`ARCHITECTURE.md`](ARCHITECTURE.md) and this handoff as applicable, plus `CHANGELOG.md`.
