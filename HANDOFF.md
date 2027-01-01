# SmartMobs handoff

Durable state snapshot for the next orchestrator chat. Read this, [`README.md`](README.md),
and [`docs/architecture.md`](docs/architecture.md) before acting. Do not use chat history as
the source of truth.

## Current state (verified 2027-01-01)

- Repository: `/workspace/SmartMobs` (GitHub `ZBVirus/SmartMobs`), working branch
  `feat/smartmobs-implementation`, upstream at `origin/feat/smartmobs-implementation`.
- Latest commits: `9ff89c3` (base), `cfc9adac5e67` (feat), `f3223cb63185` (first fix),
  `93213252fe5e` (final reviewed code head). This docs-only handoff update sits on top of
  the reviewed code head `93213252fe5e`; no code changed after approval.
- 0.2.0 change set (committed):
  - Decisive/explainable behavior + group/pack completion changes across `core/**`,
    `runtime/**`, `mc/**`, and new/updated test suites.
  - First deep-review fix batch: decision/target/pack policy corrections,
    LeaderSystem/runtime wiring fixes, ranged/dodge/creeper stability fixes, and
    debug/`why` explanation fixes, with added regression tests.
  - Second deep-review fix batch (final commit): directive hold transitions and stale
    cooldown, TargetSelector unloaded-target tests, out-of-range alpha replacement,
    attacker proposal crowding/refresh, and matching explanation/test updates.
  - Release/docs: `gradle.properties` (`mod_version=0.2.0`), `CHANGELOG.md` (`0.2.0 -
    2027-01-01` entry), `README.md`, `docs/architecture.md`, and
    `src/gametest/resources/fabric.mod.json` (`"version": "0.2.0"`).
- Other branch state: `main` is protected by a PR-only GitHub ruleset; direct push was
  rejected (GH013). Local `main` (`aede413`) is ahead of `origin/main` (`4e22343`, only the
  skeleton) by one commit — merge via PR from the feature branch, never push to `main`.
  Never inspect or use `deprecated/v1-pre-reset` or its history.
- Project: Fabric mod for Minecraft 26.3 / Fabric Loader 0.20.1 / Java 25 / Fabric API
  0.169.0+26.3 / Loom 1.19.7; optional Mod Menu 21.0.3 `compileOnly`. Implements the
  24-feature spec: vanilla-friendly, pure-Java `core` + thin Minecraft adapters.

## Fresh verification (2027-01-01)

Command (Linux `/workspace/SmartMobs`, offline):

```bash
export JAVA_HOME=/home/openchamber/smartmobs-tools/jdk
export GRADLE_USER_HOME=/home/openchamber/smartmobs-tools/gradle-home
./gradlew clean test runGameTest jar --offline --console=plain
```

- Exit code: `0` (`BUILD SUCCESSFUL`).
- Unit tests (`build/test-results/test/TEST-*.xml`): 84 suites, 518 tests, 0 failures,
  0 errors, 0 skipped.
- GameTests (`build/run/gameTest/logs/latest.log`): `All 9 required tests passed :)`.
- Artifact: `build/libs/smartmobs-0.2.0.jar`, 833112 bytes, sha256
  `4454134b4c11ffaf813f247857cd7af0402618e740e0061472dd5b5c4a6b2942`.
- Loader log confirms both `smartmobs 0.2.0` and `smartmobs-test 0.2.0` loaded.
- Worktree clean after verification.

## 0.2.0 review gate (complete)

- Target ref / base: `feat/smartmobs-implementation @ 9ff89c3`.
- Reviewed code head: `93213252fe5ee96d7e0c3e557f5746af904a060a`.
- Review packet: `/tmp/opencode/pr-review/smartmobs/93213252fe5e/` (18 pass packets).
- Result: 18-of-18 `APPROVE` at this head; no blocking findings, notes only. Passes 01-12
  and 14 ran at deep tier; passes 13, 15, 16, 17, 18 ran at standard tier per user
  instruction. No code changed after approval.

## 0.2.0 scope (committed)

**Iteration 1 — decisive decisions + explainability**
- Decision engine hysteresis, transition cooldown, tactical commitment, absence grace,
  live-incumbent scoring, immediate hard-emergency lane, sustained SURVIVAL lane with dwell
  and switch margin, bounded stale/idle release.
- Target authority: incumbent retention with switch grace/margin, direct attacker
  precedence, unloaded-target grace. Destination authority: committed destinations
  (including target-relative anchors), bounded revalidation, release on target loss/intent
  exit.
- Mechanic stability: ranged standoff hysteresis; deterministic projectile dodge
  sides/grace; creeper demolition dwell/verify state.
- Player/operator explanation: bounded per-mob change log with human-readable causes/scores
  across intent, target, destination, ranged, creeper, dodge, group, directive, pack;
  `/smartmobs why [target]`, plus explanation details in `debug inspect`/debug events.

**Iteration 2 — group/pack stability and runtime wiring**
- Group: leader-assignment tenure/margin/grace, command roster hysteresis/cap, flank-slot
  retention/cap, directive plans with leases/renewal/dwell/health-cover hysteresis/
  destination margin/loaded-target grace; directive authority now leads follower decisions
  and suppresses conflicting individual proposals.
- Pack: stable pack identities, alpha tenure/health margin/grace, join/retain hysteresis,
  bounded membership, pending dissolve, shared pack target proposals with attacker
  overrides and lease/grace, correct follower directive reasons, runtime pack wiring.
- Group/pack explanation state in `why` and `inspect` (leader, roster/grace, directive,
  flank, pack alpha/status/shared target) and semantic group/pack change events.

## Architecture / file map

- `src/main/java/dev/zbvirus/smartmobs/core/` — pure gameplay contracts/policies, no
  Minecraft/Fabric imports: `api` (incl. target/group/directive/pack authority and
  `MobWhy`/`GroupWhy`/`PackWhy`), `explain` (explanation vocabulary + bounded `ChangeLog`),
  `decision`, `profile`, `behavior` (individual + coordinated), `memory`, `target`, `alert`,
  `group` (leader assignment, roster, flank slots, directive plans/diffs), `leader`, `pack`
  (selection/stability/target policies, bounded `PackStateStore`).
- `src/main/java/dev/zbvirus/smartmobs/runtime/` — `SmartMobsRuntime`, `LevelRuntime`,
  `MobBrain`, schedulers, budgets, path policies, authority reconciliation, explanation
  recording, `InspectionApi` impl.
- `src/main/java/dev/zbvirus/smartmobs/mc/` — adapters, sensors, goals, leader, combat
  (incl. `DodgePolicy`, `RangedStandoffPolicy`), projectile, special features
  (`CreeperDemolitionPolicy`/`State`), debug (`ServerDebugManager`, `DebugChannels`,
  `DebugStickSelection`, `DebugLabelManager`, `DebugNameCatalog`/`DebugNameAssigner`,
  `EntityDebugAccessor` mixin), commands (`WhyPolicy`), other mixins.
- `src/main/java/dev/zbvirus/smartmobs/config/` — config codec, keys, manager
  (`config/smartmobs.json`).
- `src/main/java/dev/zbvirus/smartmobs/client/` — optional client entrypoint, keybind,
  config screen, Mod Menu wrapper.
- `src/main/resources/smartmobs.mixins.json`, `smartmobs/debug_names.txt`.
- `src/test/java/` — JUnit 5 unit tests; `src/gametest/java/` — Fabric GameTests;
  `src/gametest/resources/fabric.mod.json` — GameTest mod metadata (`0.2.0`).
- [`docs/architecture.md`](docs/architecture.md), [`README.md`](README.md),
  [`CHANGELOG.md`](CHANGELOG.md), `LICENSE`.
- `.github/workflows/ci.yml`, `.github/workflows/release.yml`.

## Debug quick reference

- `/smartmobs debug [on|off]` — toggle/set personal debug (requires `debugPermissionLevel`,
  default 2 = cheats/op; console cannot toggle personal debug).
- `/smartmobs debug chat|bar|particles|labels [on|off]` — per-session output channels
  (default all on; preserved across plain debug on/off).
- `/smartmobs debug tags [names|uuid]` — per-session tag mode (default names; UUID mode
  `#a1b2c3d4`; 16,384 bundled names, capped at 8192 assignments, UUID fallback).
- `/smartmobs debug target <selector>|clear|all` — focus mobs (deduped, capped at 32).
- Right-click a mob with a vanilla `minecraft:stick` (debug on) to multi-select toggle.
- `/smartmobs debug inspect [target]` — profile/memory/intent/explanation/group/pack view.
- `/smartmobs debug status` / `/smartmobs debug help` — state report / command usage.
- `/smartmobs why [target]` — explain current intent/target/destination, recent changes,
  and group/pack state (8-block range, 20-tick per-player throttle, 5 recent entries).
- In-world labels match debug tags for focused/alive/tracked mobs (max 32, labels channel).
- `debugDefault` config applies live to online players and future joins.

## "Do not break" checklist

- Never inspect or use `deprecated/v1-pre-reset` or its history.
- Pure `core/**` must not import Minecraft/Fabric classes; keep decisions/authority
  policies testable in isolation.
- Do not break vanilla farms: smart goals and runtime/alert protection must keep yielding
  for tamed, sitting, leashed, in-love, passenger, sleeping, trading, no-AI, spawner,
  raiding, and running protected vanilla goals; preserve vanilla reinforcements, health,
  door-breaking, and `mobGriefing` semantics.
- No non-vanilla abilities or stats for mobs; leader identity remains vanilla
  `minecraft:leader_zombie_bonus` only; mod never sets/clears attributes or health.
- No server entity mutation or persistence: debug labels are client-side per-player
  metadata overrides only; no renames/glow/tags/persistence on server entities.
- All state must stay bounded: per-mob change log, focus (cap 32), name assignments (cap
  8192), roster/pack membership, change logs, leases/cooldowns; clear session/runtime state
  on disconnect/unload/stop.
- Pack alpha is not a leader: pack alpha/directives must not grant leader status or vanilla
  target authority beyond existing rules; pack target proposals honor attacker overrides and
  leases.
- Main is protected: work on `feat/smartmobs-implementation` and merge via PR; no direct
  pushes to `main`, no force-push, no secrets in repo.
- Keep docs concise; use reasoner/implementer routing and one solo implementer for shared
  wiring/build/final validation.

## Known limitations / unverified

- Verification is headless only: no graphical client, Mod Menu screen, or in-world label
  packet rendering has been visually validated; manual live-client checks pending.
- `.github/workflows/ci.yml` and `release.yml` have not run on GitHub yet.
- No Modrinth project, credentials, or published version exists yet.
- Friendly-fire gating covers only the mixed-in vanilla ranged paths (bow/crossbow, Witch,
  Pillager, Illusioner).
- Creeper obstacle detection is a bounded/approximate sampled ray.
- Tag modes/name assignments are session-only; labels only cover focused/alive/tracked
  mobs (max 32) and rely on client-side metadata overrides that client mods/resource packs
  may affect.
- `noAI` is intentionally excluded from the runtime protected gate (the smart goal yields)
  per existing tests.

## Next orchestrator actions

1. **Review gate is complete** for code head `93213252fe5e`: packet
   `/tmp/opencode/pr-review/smartmobs/93213252fe5e/`, 18-of-18 `APPROVE`, no blocking
   findings. Per user instruction, standard (non-deep) passes count as PR review passes;
   no further review passes are needed before merge for this head (a docs-only commit
   follows the reviewed code head).
2. Open a **PR** `feat/smartmobs-implementation` → `main`, run GitHub CI, verify green,
   and merge via PR (main ruleset rejects direct pushes).
3. **Manual live-client verification**: debug labels, selection stick, names/UUID tags,
   channels, `why`/inspect/status; decisive target/destination stability; ranged/dodge and
   creeper behavior; group/pack behavior; animal panic/flee; farms/pets/gamerules.
4. **Modrinth release**: create the project, configure `MODRINTH_TOKEN` secret and
   `MODRINTH_PROJECT_ID` (variable/secret), push matching `v0.2.0` tag to trigger the
   release workflow, verify artifact upload.
5. For new features: preserve pure `core`, update tests/docs, commit and push only to the
   feature branch (respecting the merge gate and the 0.2.0 invariants).

## Quick commands

```bash
# environment
cd /workspace/SmartMobs
export JAVA_HOME=/home/openchamber/smartmobs-tools/jdk
export GRADLE_USER_HOME=/home/openchamber/smartmobs-tools/gradle-home

# full offline verify (unit tests + GameTests + jar)
./gradlew clean test runGameTest jar --offline --console=plain
# online is available if Mod Menu/deps need refresh (omit --offline)

# test totals
python3 - <<'EOF'
import glob, xml.etree.ElementTree as ET
files=glob.glob('build/test-results/test/TEST-*.xml')
s=t=f=e=sk=0
for fn in files:
    r=ET.parse(fn).getroot(); s+=1; t+=int(r.attrib['tests']); f+=int(r.attrib['failures']); e+=int(r.attrib['errors']); sk+=int(r.attrib.get('skipped',0))
print(f"suites={s} tests={t} failures={f} errors={e} skipped={sk}")
EOF
grep -E "required tests (passed|failed)" build/run/gameTest/logs/latest.log
sha256sum build/libs/smartmobs-*.jar

# git (feature branch only; never force or main)
git status --short
git push origin feat/smartmobs-implementation
gh pr create --base main --head feat/smartmobs-implementation
```

No Windows Sandbox is needed for this project.
