# SmartMobs handoff

Durable state snapshot for the next orchestrator chat. Read this, `README.md`, and
`docs/architecture.md` before acting. Do not use chat history as the source of truth.

## Current state (verified 2026-12-28)

- Repository: `/workspace/SmartMobs` (GitHub `ZBVirus/SmartMobs`), working branch
  `feat/smartmobs-implementation`, upstream at `origin/feat/smartmobs-implementation`.
- Latest feature commit: `89aef46` (`feat: add name-based debug tags with UUID toggle`).
  This docs commit sits on top of it.
- Other branch state: `main` is protected by a PR-only GitHub ruleset; direct push was
  rejected (GH013). Local `main` (`aede413`) is ahead of `origin/main` (`4e22343`, which is
  only the skeleton) by one commit — merge via PR from the feature branch, never push to
  `main`. Never inspect or use `deprecated/v1-pre-reset` or its history.
- Working tree: clean before the docs commit.
- Project: Fabric mod for Minecraft 26.3 / Fabric Loader 0.20.1 / Java 25 / Fabric API
  0.169.0+26.3 / Loom 1.19.7; optional Mod Menu 21.0.3 `compileOnly`. Implements the
  24-feature spec: vanilla-friendly, pure-Java `core` + thin Minecraft adapters.
- Last full verification (before this docs-only commit):
  `JAVA_HOME=/home/openchamber/smartmobs-tools/jdk GRADLE_USER_HOME=/home/openchamber/smartmobs-tools/gradle-home ./gradlew clean test runGameTest jar --offline --console=plain`
  - Unit tests: 240 passed across 43 JUnit XML suites, 0 failures / 0 errors / 0 skipped
    (`build/test-results/test/TEST-*.xml`).
  - GameTests: 9/9 passed (`build/run/gameTest/logs/latest.log`: "All 9 required tests passed").
  - Artifact: `build/libs/smartmobs-0.1.0.jar` exists (~536 KB).
- CI (`.github/workflows/ci.yml`) and release (`.github/workflows/release.yml`) workflows
  are committed but have not yet run on GitHub. No Modrinth project, credentials, or
  published version exists yet.

## Recent commits (newest first)

- `89aef46` feat: add name-based debug tags with UUID toggle (16,384-name resource, default
  names, `/smartmobs debug tags [names|uuid]`; tests 240/9)
- `35c0085` feat: add debug selection stick and in-world mob labels
  (`EntityDebugAccessor`/metadata packet per-player override)
- `4679b7d` feat: add configurable debug channels and inspection tools
- `2aead5f` feat: allow targeting specific mobs in debug mode
- `2c4c3af` fix: apply debugDefault toggle live to online players
- `6c288a7` fix: keep hostile monsters engaging instead of hiding
- `aede413` feat: implement SmartMobs Fabric mod with tests and Modrinth release setup

## Architecture / file map

- `src/main/java/dev/zbvirus/smartmobs/core/` — pure gameplay contracts/policies, no
  Minecraft/Fabric imports: `api`, `decision`, `profile`, `behavior` (individual +
  coordinated), `memory`, `target`, `alert`, `group`, `leader`, `pack`.
- `src/main/java/dev/zbvirus/smartmobs/runtime/` — `SmartMobsRuntime`,
  `LevelRuntime`, `MobBrain`, schedulers, budgets, path policies, `InspectionApi` impl.
- `src/main/java/dev/zbvirus/smartmobs/mc/` — adapters, sensors, goals, leader, combat,
  projectile, special features, debug (`ServerDebugManager`, `DebugChannels`,
  `DebugStickSelection`, `DebugLabelManager`, `DebugNameCatalog`/`DebugNameAssigner`,
  `EntityDebugAccessor` mixin), commands, other mixins.
- `src/main/java/dev/zbvirus/smartmobs/config/` — config codec, keys, manager
  (`config/smartmobs.json`).
- `src/main/java/dev/zbvirus/smartmobs/client/` — optional client entrypoint, keybind,
  config screen, Mod Menu wrapper.
- `src/main/resources/smartmobs.mixins.json`, `smartmobs/debug_names.txt`.
- `src/test/java/` — JUnit 5 unit tests; `src/gametest/java/` — Fabric GameTests.
- `docs/architecture.md`, `README.md`, `CHANGELOG.md`, `LICENSE`.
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
- `/smartmobs debug inspect [target]` — profile/memory/board inspection.
- `/smartmobs debug status` / `/smartmobs debug help` — state report / command usage.
- In-world labels match debug tags for focused/alive/tracked mobs (max 32, labels channel).
- `debugDefault` config applies live to online players and future joins.

## "Do not break" checklist

- Never inspect or use `deprecated/v1-pre-reset` or its history.
- Do not break vanilla farms: smart goals and runtime/alert protection must keep yielding
  for tamed, sitting, leashed, in-love, passenger, sleeping, trading, no-AI, spawner,
  raiding, and running protected vanilla goals; preserve vanilla reinforcements, health,
  door-breaking, and `mobGriefing` semantics.
- No non-vanilla abilities or stats for mobs; leader identity remains vanilla
  `minecraft:leader_zombie_bonus` only.
- Pure `core/**` must not import Minecraft/Fabric classes.
- Debug labels must never rename, glow, tag, or persist server entities — client-side
  per-player metadata override only; server entity names/persistence/other players untouched.
- Debug output, channels, tag modes, and focus are session-only, bounded, and cleared on
  disconnect/server stop/debug-off as designed (name assignments reset on server start/stop).
- Main is protected: work on `feat/smartmobs-implementation` and merge via PR; no direct
  pushes to `main`, no force-push, no secrets in repo.
- Keep docs concise; use reasoner/implementer routing and one solo implementer for shared
  wiring/build/Windows/final validation.

## Known limitations / unverified

- Verification is headless only: no graphical client, Mod Menu screen, or in-world label
  packet rendering has been visually validated.
- GitHub Actions CI/release workflows have not run yet.
- Modrinth project page, `MODRINTH_TOKEN` secret, `MODRINTH_PROJECT_ID` variable/secret,
  and tag-triggered release publish are all still pending.
- Friendly-fire gating covers only the mixed-in vanilla ranged paths (bow/crossbow, Witch,
  Pillager, Illusioner).
- Creeper obstacle detection is a bounded/approximate sampled ray.
- Tag modes/name assignments are session-only; labels only cover focused/alive/tracked
  mobs (max 32) and rely on client-side metadata overrides that client mods/resource packs
  may affect.
- `noAI` is intentionally excluded from the runtime protected gate (the smart goal yields)
  per existing tests.

## Next orchestrator actions

1. Read `HANDOFF.md`, `README.md`, `docs/architecture.md`; check `git status`, branch, and
   recent commits. Stay on `feat/smartmobs-implementation`; never touch the deprecated branch.
2. Open a PR from `feat/smartmobs-implementation` to `main` to run GitHub CI, verify it is
   green, and merge via PR (main ruleset rejects direct pushes).
3. Manual live-client verification checklist: debug labels, selection stick, names/UUID
   tags, channels, inspect/status; monster engage fix; animal panic/flee; farms/pets/gamerules.
4. Create the Modrinth project; configure `MODRINTH_TOKEN` secret and `MODRINTH_PROJECT_ID`
   variable (or secret); bump `gradle.properties`/`CHANGELOG.md`; push matching `v*` tag to
   trigger the release workflow; verify the artifact upload.
5. For new features: preserve pure `core` (no MC imports), update tests and docs, commit and
   push only to the feature branch.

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
t=f=e=0
for fn in glob.glob('build/test-results/test/TEST-*.xml'):
    r=ET.parse(fn).getroot(); t+=int(r.attrib['tests']); f+=int(r.attrib['failures']); e+=int(r.attrib['errors'])
print(t, f, e)
EOF
grep -E "required tests (passed|failed)" build/run/gameTest/logs/latest.log

# git (feature branch only; never force or main)
git status --short
git push origin feat/smartmobs-implementation
gh pr create --base main --head feat/smartmobs-implementation
```

No Windows Sandbox is needed for this project.
