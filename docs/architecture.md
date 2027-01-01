# Smart Mobs architecture

## Layers

- **`dev.zbvirus.smartmobs.core`** - pure gameplay contracts and policies. No package in
  `core` imports Minecraft or Fabric classes. Contains immutable contracts (`api`, including
  target/group/directive/pack authority and `MobWhy`/`GroupWhy`/`PackWhy` explanation
  snapshots), human-readable explanation vocabulary and bounded `ChangeLog` (`explain`),
  decision engine and hysteresis/absence-grace/commitment/destination state (`decision`),
  individual and coordinated behavior scoring, group policies (`group`: leader assignment,
  roster, flank slots, directive plans/diffs, clustering), pack selection/stability/target
  policies and the bounded `PackStateStore` (`pack`), memory (`DefaultKnowledgeBoard`,
  `MobMemory`), profile registry and protection policy, target selection/incumbents,
  and pure alert routing.
- **`dev.zbvirus.smartmobs.runtime`** - server lifecycle, per-level scheduling, budgets,
  path cache coordination, memory/leader state, and the `InspectionApi` implementation.
  `SmartMobsRuntime` holds per-level runtimes only while the server/level is live and
  clears all state on unload and stop. `LevelRuntime` owns sensor passes, target and
  destination authority reconciliation, decisions, explanation recording, paths, alerts,
  and per-mob `MobBrain` state; `MobBrain` carries the bounded change log, semantic
  group/pack diff keys, committed destination, and mechanic episode state.
- **`dev.zbvirus.smartmobs.mc`** - Minecraft and Fabric adapters. `EntityAdapter` translates
  live entities into immutable profiles/observations; `SenseBuilder` and `DestinationSensor`
  perform bounded sensing without pathfinding; `SmartMobGoal` executes non-IDLE intents
  through vanilla navigation and controls; `McPathingService` caches paths; mixins provide
  narrow hooks (zombie leader roll adjustment, projectile tracking, ranged friendly-fire
  gating, creeper pre-explosion swell defuse, spawn-reason observation, Mob internals
  access); leader, command, debug, combat, projectile sensing, and special S6 driver/policy
  adapters live here. `/smartmobs why` delegates to the pure `WhyPolicy` (8-block range,
  20-tick per-player throttle, 5 recent entries, human labels without raw UUIDs/enum names).
  `ServerDebugManager` applies live `debugDefault` config changes to
  all online players on the server thread, clearing their debug throttle state and sending
  a chat confirmation only to players whose debug state changed. Per-player debug focus
  (`Map<UUID, Set<UUID>>`, bounded/immutable copies via pure `DebugFocusPolicy`) filters
  emitted events and leader particles to selected mob UUIDs; empty focus shows all nearby
  mobs. Focus is checked before throttling so filtered events do not consume cooldowns,
  and is cleared on debug-off, disconnect, and server stop. `/smartmobs debug target
  <selector>` sets focus (auto-enabling debug) and lists each selected mob with its `#tag`,
  name, and coordinates, while `target clear` and `debug all` reset it. The debug selection
  stick registers Fabric's server-side `UseEntityCallback` (`DebugStickSelection`): holding
  a vanilla `minecraft:stick` and right-clicking a live mob toggles it via pure
  `DebugSelectionPolicy.toggle(currentFocus, mobId, max)` (deduped, capped at 32, removals
  always allowed; empty focus restores "show all nearby mobs"), sends concise feedback with
  the canonical `#tag`, cancels vanilla interaction, and sends a throttled enable-debug hint
  when debug is disabled.
  Per-player session channels (`DebugChannels`, default chat/bar/particles/labels all on,
  stored by player UUID) are cleared on join/disconnect/server stop but preserved across
  plain debug on/off toggles. `DebugChannels.shouldSendMessage` combines focus matching with
  message channel enablement; when both chat and bar are off, events are skipped before
  throttling. Per-player session tag mode (`Map<UUID, DebugTagMode>`, default `NAMES`,
  cleared on join/disconnect/stop) selects the `DebugTagProvider`: `DebugNameAssigner`
  deterministically maps UUIDs to unique names from the bundled 16,384-line
  `/smartmobs/debug_names.txt` (loaded by `DebugNameCatalog`, bounded at 8192 assignments,
  linear probing on collisions, UUID tag fallback on exhaustion, reset on server
  start/stop), while UUID mode keeps `DebugFormat.entityTag` (`#` + first 8 hex chars).
  Labels, events, inspect, status, and selection feedback all format through the invoking
  player's provider (`Mira Hollow — Zombie` vs `#a1b2c3d4 Zombie`); changing mode
  immediately re-syncs labels, and name assignments are shared across debug players.
  Tick particle markers
  respect the particles channel and focus: leader markers use `ENCHANT`, and focused
  non-leader mobs get bounded `END_ROD` focus markers on the same marker interval (at most
  32 targets per player, resolved via the level runtime and skipped when
  removed/dead/other-level). Per-player focused-mob labels (`DebugLabelManager`) send
  `ClientboundSetEntityDataPacket` overrides for only the receiving client's custom-name
  component/visible flag (accessors exposed by the narrow `EntityDebugAccessor` mixin),
  refreshed on the same bounded marker interval and only when debug is on, focus is
  non-empty, labels are on, and the entity is alive/same-level/in the player's tracked
  chunks. Clearing focus, turning labels/debug off, disconnect, or server stop resets the
  client to the entity's real server custom-name values; server entity names, glow,
  persistence, other players, and farms are untouched. `/smartmobs debug status` reports
  enabled state, focus (with focused tag/name/coordinates), channels, tag mode, cooldowns,
  and permission level; `/smartmobs debug inspect [target]` uses `InspectionApi` and
  formats concise multiline output via the pure `DebugFormat` helper with the invoking
  player's tag provider, extended with why details and group/pack details when present.
  `/smartmobs why [target]` delegates to the pure `WhyPolicy` (8-block range, 20-tick
  per-player throttle, 5 recent entries, human labels without raw UUIDs or enum names).
  Pure combat/special stability policies (`RangedStandoffPolicy`, `DodgePolicy`,
  `CreeperDemolitionPolicy`/`CreeperDemolitionState`) live here as testable helpers.
- **`dev.zbvirus.smartmobs.config`** - immutable config codec, strict/clamped key editing,
  and the atomic per-instance `config/smartmobs.json` manager.
- **`dev.zbvirus.smartmobs.client`** - optional client entrypoint, keybind, config screen,
  and Mod Menu API wrapper. Client classes are only loaded on the client (and the Mod Menu
  wrapper only when Mod Menu is installed).
- **`src/gametest`** - Fabric GameTest source set with a separate `smartmobs-test` mod
  metadata and server-side integration tests.

## Runtime flow

1. Fabric lifecycle/entity/damage events notify `SmartMobsRuntime`; callbacks only record
   state, enqueue alerts, or mark urgency. They do not scan worlds or plan paths.
2. `ServerTickEvents.START_LEVEL_TICK` runs `LevelRuntime.onLevelTick`: refresh config and
   gamerule snapshot, update player positions, reset per-tick budgets, prune/scan tracked
   projectiles, drain the capped emergency queue, then drain due normal decisions within
   the normal decision budget.
3. Each due `MobBrain` first checks a cached cheap protected-state gate (spawner, raid,
   leashed, passenger, in-love, tamed, sleeping, trading, sitting, running protected goals)
   and skips decisions, targets, paths, alerts, directives, sightings, and board writes for
   protected vanilla mobs. In-love protection lasts while `InLove > 0`; vanilla clears love
   on damage, so a damaged animal is no longer in-love and may resume smart behavior on its
   next event/decision (no entity mutation). Otherwise it builds raw bounded senses and a
   group/pack coordination view (pack proposals are submitted from the already-collected
   sensory lists), reconciles target authority under protection/gamerule rules (directive
   target first when accepted, else `TargetSelector` with the incumbent view; unloaded
   incumbents use bounded grace), records target changes, completes senses/destinations from
   the authoritative target position, and passes target/group/directive/pack authority
   snapshots into the pure `DecisionEngine`. It then updates the vanilla target only when
   allowed (tracking mod-owned targets for cleanup; leaders never receive a vanilla target
   until final intent permits engagement), applies destination commitment, updates leader
   directives, records engine/target/destination/group/directive/flank/pack explanations
   into the bounded per-mob change log, reports sightings/panic alerts, emits optional debug
   events, and schedules its next staggered decision. Group command membership and pack
   candidates use bounded same-level radius queries independent of the sensory nearby radius.
   `PackTargetPolicy` excludes babies from vanilla prey and from targeting (including
   observed direct attackers), alongside tamed pets and bosses.
4. `SmartMobGoal` (priority 0) executes non-IDLE/non-ENGAGE intents with cached paths and
   cached destinations, and yields all flags for IDLE, ENGAGE, protected vanilla states
   (including active/running breed/tempt/follow/sit/trade/raid goals, raids, and spawner
   spawns), disabled categories, and disallowed gamerule conditions so vanilla goals and
   farms resume normally. PACK_HUNT records target/last-known/board facts and sets a vanilla
   target when eligible (clearing mod-owned targets when the intent no longer retains one,
   or when the pack/config/protection state dissolves); ranged standoff, dodge, and creeper
   demolition episodes keep their dwell/grace state in the brain and record mechanic changes.
   Ranged standoff releases to vanilla firing and suppresses vanilla navigation chase movement
   toward the current smart target while release dwell is active and while engaged within the
   far limit, so the release band/dwell can complete; creeper demolition approach/arrival
   tolerance ensures a normal approach reaches prime range, and mid-fuse it revalidates live
   rules, protection, leader/target, and stored obstacle/approach state and defuses via swell
   direction rather than cancelling vanilla explosions.
5. Alerts route from the source and apply only to eligible recipients: neutral recipients,
   recipients failing the cheap/runtime protected gate, and recipients whose category/rules
   are disabled are skipped before brain creation or any attacker grudge, last-known, board,
   relay, or urgency/emergency side effect. Only ATTACKED records an attacker grudge;
   sightings/FLEEING update last-known/board knowledge, and panic FLEEING relays are emitted
   on wild-animal FLEE transitions (immediate-proximity/low-health FLEE) while moderate-threat
   sustained HIDE does not emit panic; direct damage, projectile threats,
   fire, and low-health crossings request emergency decision bypass. Alerts can relay one
   more hop through the recipient; `AlertRouter` enforces per-source cooldowns, a two-hop
   default cap, a 40-tick propagation cap, and bounded tracked sources, and excludes neutral
   animal recipients.

## Performance invariants

- Tracked brains are capped per level (`MAX_TRACKED_BRAINS = 4096`); stale brains are
  purged at the cap and removed on death/unload/removal. Per-mob explanation history is a
  bounded 8-entry ring (`ChangeLog`) and is never persisted.
- Group/pack state is bounded: rosters cap at 12 members, the pack store at 256 packs and
  32 members per pack with at most 8 target proposals per pack, and leader/roster/pack
  refresh work is event-driven with short caches (cluster cache ~20 ticks, lazy pack
  refresh 20 ticks) rather than per-tick scans.
- Per-tick normal, emergency, and path budgets are hard-capped by performance profile
  (`balanced`: 64 decisions, 16 emergency, 8 paths; `low`/`high` scale down/up).
- Decision staggering is deterministic per entity UUID; LOD scales intervals by distance
  to the nearest player (`1x` near, `2x` mid, `4x` dormant, max 160 ticks). An adaptive
  interval widens all intervals when active brain count would exceed the per-tick decision
  budget, preventing unbounded backlog.
- Sensor input is bounded: nearby entities, threats, visible checks, line-of-sight checks,
  destination candidates, board facts/observations, and projectiles all have explicit caps.
  Dead/removed/recently-dead targets are filtered from memory views and board observations;
  death tombstones outlive configured memory TTLs (bounded entry cap) so dead targets cannot
  re-enter senses, grudges, last-known memory, or directives after expiry. A live same-level
  entity resolving to a tombstoned UUID (such as a respawned player) clears the stale
  tombstone immediately. When the bounded tombstone cap evicts an unexpired entry, that
  target's facts are purged from loaded brains, pending alerts, board state, and directives
  so stale knowledge cannot re-admit it. Animal panic resolution consults eligible
  last-known threat facts without creating attacker grudges or injecting them into
  `SenseSnapshot.threats`.
- Projectile tracking is bounded (128 tracked, 32 projectile checks per tick, capped nearby
  AABB candidates, no per-projectile memory-view allocation) and expires stationary/stale
  projectiles cleanly, not a per-mob per-tick world scan.
- Path planning goes only through `McPathingService`, with per-mob cooldown, exponential
  failure backoff, destination tolerance, and a global per-tick path budget. Destination
  changes request a replan when allowed while keeping the existing path/navigation until
  then; PENDING/cooldown results wait rather than aborting the goal.
- Leader clustering queries a bounded spatial index locally, uses the local cluster's own
  tier radius, and caches clusters briefly; distance/full-tier bugs cannot widen unrelated
  clusters. Spawn-need caching only reuses results near the same center/radius and
  invalidates on leader structural changes.
- Per-mob goal caches (destination, protection guard, range evaluation, demolition obstacle
  rays) are cleared on stop/cleanup; debug throttle maps prune expired entries and are
  hard-capped, and per-player debug focus sets are capped at 32 entities and cleared on
  debug-off/disconnect/stop.
- No static collection retains levels, entities, or brains across server stop/restart.

## Extension seams

- `RuntimeExtension` (`id`, `onInitialize`, `onShutdown`, `decisionModifiers`, `behaviors`)
  can be registered on `SmartMobsRuntime`; extensions are initialized for live level
  runtimes and contribute behaviors/modifiers without changing the decision engine.
- `MobProfileRegistry` resolves explicit vanilla profiles and returns a zero-capability
  fallback for unknown ids, so unlisted/custom mobs receive no smart behavior by default.
- Pure policies (leader spawn need, leader posture, leader assignment, roster, flank slots,
  directive plans/diffs/resolution, pack alpha/selection/stability/target incumbents and
  pack store, target selection/incumbents, destination commitment, ranged standoff/dodge
  geometry, creeper demolition state, protection, farm protection, destination scoring,
  villager golem refuge, dead-target TTL, target ownership, headroom sizing, gap-leap
  geometry) are independent of Minecraft types and unit-testable.
- Explanation/authority contracts (`TargetView`, `GroupAuthority`, `DirectiveAuthority`,
  `PackAuthority`, `MobWhy`, `GroupWhy`, `PackWhy`, `ExplanationText` labels, `ChangeLog`) let
  behaviors, runtime recording, and command/debug formatting share one human-wording layer.
- `InspectionApi` exposes read-only `inspect` and `stats` views for commands/diagnostics;
  `explain` and `explainGroup` expose per-mob and group/pack snapshots for `why`/`inspect`.

## Testing

- JUnit 5 unit tests under `src/test/java` cover pure contracts and policies, config
  codec/manager behavior, persistence and malformed-file recovery, combat geometry and
  ranged/dodge/creeper stability, decision hysteresis/commitment/absence grace and
  directive authority, target/destination authority, leader/roster/flank/directive and
  pack stability policies and store, explanation/why formatting, budgets, scheduling, and
  path cache policy.
- Fabric GameTests under `src/gametest/java` boot a headless server and verify runtime
  wiring deterministically: vanilla leader detection/attribute preservation, runtime
  tracking/budget bounds and kill/discard cleanup, tamed-pet profile/exclusion behavior,
  spawner marker NBT save/load persistence, and live `mobGriefing` rule observation.
- CI runs `./gradlew clean test runGameTest jar --no-daemon --console=plain` with Java 25.

## Known limitations

- Ranged friendly-fire gating covers the vanilla ranged attack paths that were mixed in
  (bow/crossbow, Witch, Pillager, Illusioner); custom spells/projectiles are not covered.
- Creeper obstacle search samples a bounded ray and is intentionally approximate.
- Alert propagation relays at most the configured hop cap (default two hops) with time and
  cooldown caps; it is not unbounded gossip.
- Wild pack rules exclude tamed pets, babies, bosses, and non-matching species from
  membership, prey selection, and targeting (including observed direct attackers).
- `/smartmobs why` only covers live tracked mobs within 8 blocks, is throttled per player,
  and shows a target's display name only while it is loaded (otherwise "remembered
  target"); change history is in-memory and bounded, not persisted.
- The config screen edits the local instance config in single-player and from the main
  menu before entering a world; remote multiplayer connections remain read-only and use
  server commands or the server config file.
