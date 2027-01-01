# SmartMobs handoff

Durable state snapshot for the next orchestrator chat. Read this, [`README.md`](README.md),
and [`docs/architecture.md`](docs/architecture.md) before acting. Do not use chat history as
the source of truth.

## Current state (verified 2027-01-01)

- Repository: `/workspace/SmartMobs` (GitHub `ZBVirus/SmartMobs`); release version
  `mod_version=0.2.0` (not yet tagged/published).
- Project: Fabric mod for Minecraft 26.3 / Fabric Loader 0.20.1 / Java 25 / Fabric API
  0.169.0+26.3 / Loom 1.19.7; optional Mod Menu 21.0.3 `compileOnly`. Implements the
  24-feature spec: vanilla-friendly, pure-Java `core` + thin Minecraft adapters.
- `main` now contains:
  - `bb2c396 Smart Mobs 0.2.0 (#52)` — squash of `feat/smartmobs-implementation` after
    reviewed code head `93213252fe5ee96d7e0c3e557f5746af904a060a` (18/18 APPROVE packet,
    historical path `/tmp/opencode/pr-review/smartmobs/93213252fe5e/`, may be ephemeral) and
    docs-only commit `838e28c28397c3dfc87577dd89af76713f98ea84`.
  - `e606bc728b5a4d72b156bf5fc58ba35584292eaa fix: resolve 0.2.0 live-verification defects (#54)`
    — squash of `fix/0.2.0-live-verification` head `20b62d3f8e2eb5dd3d98aecbb984bd9f2a17ff4a`;
    deep `pr-reviewer` `APPROVE` (16 files, 388 changed lines, zero blocking findings, one
    non-blocking stale-HANDOFF note addressed by this docs PR); packet
    `/tmp/opencode/pr-review/smartmobs/20b62d3f8e2e/` (ephemeral).
  - Docs-only `HANDOFF.md` sync commit on branch `docs/handoff-0.2.0-finalization` from
    `origin/main`; PR to `main` awaits review/merge.
- Other branch state: `main` is protected by a PR-only, squash-only GitHub ruleset; direct
  push was rejected (GH013). Never push directly to `main`, never force-push, and never push
  a tag before release credentials exist. Never inspect or use `deprecated/v1-pre-reset` or
  its history.

## 0.2.0 change set (merged)

**Feature work (PR #52, core feature commits)**
- Decisive decisions: hysteresis, transition cooldown, tactical commitment, absence grace,
  live-incumbent scoring, immediate hard-emergency lane, sustained SURVIVAL lane with dwell
  and switch margin, bounded stale/idle release.
- Target/destination authority: incumbent retention with switch grace/margin, direct
  attacker precedence, unloaded-target grace; committed destinations (including
  target-relative anchors) with bounded revalidation and release on target loss/intent exit.
- Mechanic stability: ranged standoff hysteresis; deterministic projectile dodge
  sides/grace; creeper demolition dwell/verify state.
- Explainability: bounded per-mob change log with human-readable causes/scores across
  intent, target, destination, ranged, creeper, dodge, group, directive, pack; `/smartmobs
  why [target]` plus explanation details in `debug inspect`/debug events.
- Group stability: leader-assignment tenure/margin/grace, command roster hysteresis/cap,
  flank-slot retention/cap, directive plans with leases/renewal/dwell/health-cover
  hysteresis/destination margin/loaded-target grace; directive authority leads follower
  decisions and suppresses conflicting individual proposals.
- Pack stability: stable pack identities, alpha tenure/health margin/grace, join/retain
  hysteresis, bounded membership, pending dissolve, shared pack target proposals with
  attacker overrides and lease/grace, correct follower directive reasons, runtime wiring.
- Release/docs: `gradle.properties` (`mod_version=0.2.0`), `CHANGELOG.md` (`0.2.0 -
  2027-01-01`), `README.md`, `docs/architecture.md`,
  `src/gametest/resources/fabric.mod.json` (`"version": "0.2.0"`).

**Live-verification fixes (PR #54, head `20b62d3`)**
- Pack prey/targeting excludes baby animals (including observed direct attackers), alongside
  tamed pets and bosses; pure `core` policy + regression tests.
- Creeper demolition normal approach reaches prime range: policy
  `APPROACH_ARRIVAL_TOLERANCE=0.5`, driver `APPROACH_DISTANCE=1.0`, `SmartMobGoal`
  DEMOLISH arrival tolerance `0.5`; gates/defuse/no block writes/vanilla explosion preserved.
- Ranged standoff release completes the 30-tick dwell without vanilla chase churn: pure
  `RangedStandoffPolicy.shouldSuppressVanillaChase`, `RangedPositionDriver` gated check, new
  `PathNavigationMixin` restricting `moveTo(Entity,double)` toward the current smart target
  with `stop()`; registered in `smartmobs.mixins.json`.
- Docs/CHANGELOG clarifications: in-love protection lasts while `InLove > 0` (vanilla damage
  clears love and may resume smart behavior on next event/decision); FLEEING panic relays on
  wild-animal FLEE transitions (not moderate-threat sustained HIDE); pack baby exclusion;
  ranged chase suppression and creeper approach reach. Version stays 0.2.0.

## Review / merge gates (complete)

- Original 18/18 `APPROVE` at reviewed code head `93213252fe5e` (passes 01-12/14 deep, 13/
  15-18 standard per user instruction; no code changed after approval). PR #52 merged as
  `bb2c396`; PR #54 deep `APPROVE` at `20b62d3` merged as `e606bc7`; this docs-only HANDOFF
  PR reviewed/merged via the same gate.
- `main` requires PR-only squash merges; merge authorization is a `pr-reviewer` `APPROVE`
  bound to `(repo, target_ref, head SHA)`; never merge with `--admin`, never enable
  auto-merge before approval, and never push tags before credentials (see below).

## Fresh verification (2027-01-01)

- Local Linux at reviewed fix head `20b62d3` (and re-run head-bound at the docs PR head;
  that rerun is captured in its review packet):
  - Environment (project-local, git-ignored): `JAVA_HOME=/workspace/SmartMobs/.tools/jdk`,
    `GRADLE_USER_HOME=/workspace/SmartMobs/.tools/gradle-home`.
  - Command: `./gradlew clean test runGameTest jar --offline --no-daemon --console=plain`.
  - Exit code `0` (`BUILD SUCCESSFUL`); **84 suites / 523 tests**, 0 failures/errors/skips
    (up from 518: new pack/creeper/ranged regression tests).
  - GameTests: `All 9 required tests passed :)`; loader log confirms both `smartmobs 0.2.0`
    and `smartmobs-test 0.2.0` loaded.
  - Artifact: `build/libs/smartmobs-0.2.0.jar`, **835727 bytes**, sha256
    `bc1fff681ffd0c4710cba0bd75cccd58c08dc5aac10e21b8608272d4c8b8cef8`.
- GitHub Actions `CI`: PR #52 run `53172697779` success (head `838e28c`); main after #52 run
  `53172935614` success (`bb2c396`); PR #54 run `53190491935` success (`20b62d3`); main after
  #54 run `53192237432` success (`e606bc7`). Docs PR CI is reported in its PR checks/packet.

## Live-client verification (completed 2027-01-01)

Completed via scripted client (Xvfb + Vulkan llvmpipe via lavapipe) against a dedicated
Fabric dev server with RCON; this replaced human manual live-client testing.
- Debug (Phase A): status/on/target/tags uuid/names/inspect/why/throttle/range/console/
  stale/permission, labels only focused (names/UUID), labels off/on, END_ROD markers,
  chat/bar channels off/both off, debug off/on channel preservation, live `debugDefault`,
  stick hint/add/remove/clear, no server CustomName/glow mutation, reconnect resets — PASS
  (both-channels-off internal throttle skip is externally unobservable). Group details were
  verified later.
- Behavior (Phases B/C/D/E): target margin/grace/direct-attacker retention, destination
  static invalidation + target-relative KITE, group tier1/tier2 leader/roster/directive
  renewal/flank/hysteresis/grace, pack formation/alpha switch/dissolve/species+baby
  membership/no proactive player/direct attacker/movement, cross-species panic/flee near
  geometry + >16 block limit, ranged friendly-fire blocker 0 arrows + standoff release/no
  churn + arrows resume, dodge episodes observed (arrows still hit; release grace
  superseded by next-decision absence release), creeper demolition normal approach/prime/
  swell/breach + `mobGriefing false` suppression + mid-fuse defuse, in-love breeding/
  protection while `InLove>0`, temptation, leashed, tamed pet no-inspect/no-why/pack
  exclusion, actual spawner spawn protection marker, peaceful (vanilla despawn limitation),
  config toggles live and defaults restored, non-mutation/leader attribute invariant — PASS.
- Head-bound fix retest at `20b62d3`: `ASSERT_SUMMARY total=22 passed=22 failed=0`; log
  `/tmp/opencode/pr-review/smartmobs/20b62d3f8e2e/logs/live-retest.log`. Evidence index:
  `/tmp/opencode/sm-live/evidence/` (`INDEX.md`, `INDEX_B.md`, `INDEX_C.md`, `INDEX_FIXES.md`,
  `INDEX_E.md`, phase logs/screenshots); `/tmp/opencode` scratch is ephemeral.

## Environment / tools note

- `/home/openchamber/smartmobs-tools` disappeared with the container reset; JDK 25.0.5.1
  and Gradle home are now in git-ignored `.tools/` (~1.5G; never commit). Xvfb/Mesa
  llvmpipe sysroot + Vulkan lavapipe ICD/wrappers live under `.tools/`
  (`.tools/bin/x11-env.sh`, `xvfb-start.sh`, `xvfb-stop.sh`). Client launch needs
  `VK_DRIVER_FILES`/`VK_ICD_FILENAMES=/tmp/opencode/vk/lvp_icd.json` and
  `XDG_RUNTIME_DIR=/tmp/opencode/xdg`; no audio/narrator libs (headless warnings only).

## Architecture / file map

- `src/main/java/dev/zbvirus/smartmobs/core/` — pure gameplay contracts/policies, no
  Minecraft/Fabric imports: `api` (target/group/directive/pack authority and
  `MobWhy`/`GroupWhy`/`PackWhy`), `explain` (vocabulary + bounded `ChangeLog`), `decision`,
  `profile`, `behavior` (individual + coordinated), `memory`, `target`, `alert`, `group`,
  `leader`, `pack` (selection/stability/target policies incl. baby exclusion, bounded
  `PackStateStore`).
- `src/main/java/dev/zbvirus/smartmobs/runtime/` — `SmartMobsRuntime`, `LevelRuntime`,
  `MobBrain`, schedulers, budgets, path policies, authority reconciliation, explanation
  recording, `InspectionApi` impl.
- `src/main/java/dev/zbvirus/smartmobs/mc/` — adapters, sensors, goals, leader, combat
  (`DodgePolicy`, `RangedStandoffPolicy`, `RangedPositionDriver`), projectile, special
  features (`CreeperDemolitionPolicy`/`State`/`Driver`), debug (`ServerDebugManager`,
  `DebugChannels`, `DebugStickSelection`, `DebugLabelManager`, `DebugNameCatalog`/
  `DebugNameAssigner`, `EntityDebugAccessor` mixin), commands (`WhyPolicy`), mixins
  (including `PathNavigationMixin`).
- `src/main/java/dev/zbvirus/smartmobs/config/` — config codec, keys, manager
  (`config/smartmobs.json`); `.../client/` — optional client entrypoint, keybind, config
  screen, Mod Menu wrapper.
- `src/main/resources/smartmobs.mixins.json` (registers `PathNavigationMixin`),
  `smartmobs/debug_names.txt`; `src/test/java/` — JUnit 5 unit tests (523 tests);
  `src/gametest/java/` — Fabric GameTests (9); `src/gametest/resources/fabric.mod.json` —
  GameTest mod metadata (`0.2.0`).
- [`docs/architecture.md`](docs/architecture.md), [`README.md`](README.md),
  [`CHANGELOG.md`](CHANGELOG.md), `LICENSE`, `.github/workflows/ci.yml`/`release.yml`.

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
  8192), roster/pack membership, leases/cooldowns; clear session/runtime state on
  disconnect/unload/stop.
- Pack alpha is not a leader: pack alpha/directives must not grant leader status or vanilla
  target authority beyond existing rules; pack target proposals honor attacker overrides and
  leases.
- Main is protected (PR-only, squash-only): work on a branch and merge via PR; no direct
  push to `main`, no force-push, no tag push before release credentials, no secrets in repo.
- Keep version/changelog/docs/tests in sync; preserve pure core, vanilla yields, no entity
  mutation, bounded state, and pack-alpha-not-leader in every follow-up.

## Known limitations / unverified

- Modrinth release not done: project/credentials/tag/release pending (user deferred the
  token: "as for the modrinth token, we'll do that in the future"). Public Modrinth slugs
  `smart-mobs` (izJ72YYa, different author), `smart-mobs-ai` (5BMWFTxD), and `smartmobs`
  (hvbQANV1) are taken; Modrinth user `ZBVirus` API lookup is 404; GitHub repo has no
  secrets/variables configured (`MODRINTH_TOKEN`/`MODRINTH_PROJECT_ID` absent).
- Do not push tag `v0.2.0` before credentials: the release workflow triggers on tag push and
  would skip publish.
- Live verification was scripted global-client/headless-renderer, not human GUI sign-off.
  Unverified live subcases: trading/sleeping/active-raid protection states (headless
  predicates cover), Mod Menu screen/keybind config UI/second-player label view,
  name-assignment exhaustion/UUID fallback at scale, optional Witch/Pillager/Illusioner
  friendly-fire gate repeat, spawner trial-spawner variants.
- Dodge evidence did not prove physical arrow misses; friendly-fire gating covers only the
  mixed-in vanilla ranged paths; creeper obstacle detection is a bounded/sampled ray.
- Tag modes/name assignments are session-only; labels cover focused/alive/tracked mobs (max
  32) on the labels channel and rely on client-side metadata overrides that client mods/
  resource packs may affect.
- In-love protection uses vanilla `InLove` semantics (vanilla damage clears love); FLEEING
  panic relays only on FLEE transitions; DODGE release grace is superseded by next-decision
  absence release; target-switch incumbent confidence is intentionally asymmetric; `noAI`
  is intentionally excluded from the runtime protected gate (smart goal yields).

## Next orchestrator actions

1. **Modrinth release (blocked on user):** user creates/confirms a Modrinth project (new
   unique slug/title; license MIT; game version 26.3; loader `fabric`; environment
   `client_and_server`) and supplies `MODRINTH_PROJECT_ID` and `MODRINTH_TOKEN`; configure
   GitHub repo variable/secret `MODRINTH_PROJECT_ID` and secret `MODRINTH_TOKEN`; push tag
   `v0.2.0` matching `gradle.properties` on latest `main` (currently includes `e606bc7`
   fixes + handoff sync) and verify `.github/workflows/release.yml` publishes
   `smartmobs-0.2.0.jar` and artifact. Never push the tag before credentials; no direct push
   to `main`.
2. **Optional human visual/UI sign-off** and remaining live subcases listed above if
   desired; scripted evidence already covers the core checklist.
3. **Follow-up changes** start from updated `main`/`origin/main`, preserve pure core,
   vanilla yields, no entity mutation, bounded state, and pack-alpha-not-leader; update
   tests/docs/changelog/version in sync; open a PR through the review gate.

## Quick commands

```bash
# environment (project-local, git-ignored .tools)
cd /workspace/SmartMobs
export JAVA_HOME=/workspace/SmartMobs/.tools/jdk
export GRADLE_USER_HOME=/workspace/SmartMobs/.tools/gradle-home

# full offline verify (unit tests + GameTests + jar)
./gradlew clean test runGameTest jar --offline --no-daemon --console=plain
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

# git (branch -> PR only; never force, never push directly to main)
git status --short
git push -u origin <branch>
gh pr create --base main --head <branch>

# live-client harness scratch (ephemeral): /tmp/opencode/sm-live/ and
# /tmp/opencode/vk/lvp_icd.json with .tools/bin/x11-env.sh + xvfb-start.sh
```

No Windows Sandbox is needed for this project.
