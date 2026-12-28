# Smart Mobs

Smart Mobs is a Fabric mod for Minecraft 26.3 that adds event-driven decision making,
memory, and group coordination to selected vanilla mobs. The gameplay runtime runs on the
server (including the single-player integrated server); an optional client screen lets you
edit the configuration.

## Requirements and installation

- Minecraft 26.3
- Fabric Loader 0.20.1 or newer
- Java 25
- Fabric API 0.169.0+26.3 (or a compatible 26.3 build)
- Optional: [Mod Menu](https://modrinth.com/mod/modmenu) for a config button in the mod list

Install the mod jar in the `mods` folder of the dedicated server and/or the client used for
single-player. A client without the mod can still connect to a server running Smart Mobs;
the client entrypoint only adds the optional config screen and keybind.

## Configuration

The server owns `config/smartmobs.json` in the instance config directory. The file is
read on startup, validated and clamped, written atomically on save, and malformed files are
backed up before defaults are restored.

The config screen is available from Mod Menu when installed, or with the `Open Smart Mobs
Config` keybind (default `O`, category `Smart Mobs`). It is editable in single-player and
from the main menu before entering a world, saving to the local instance config; on remote
multiplayer connections it is read-only and points to `/smartmobs config set` or the server
file.

Supported keys and defaults:

| Key | Default | Meaning |
| --- | --- | --- |
| `masterEnabled` | `true` | Master switch for all smart behavior |
| `animalsEnabled` | `true` | Enable smart behavior for animals |
| `monstersEnabled` | `true` | Enable smart behavior for monsters |
| `leadersEnabled` | `true` | Enable leader detection, coordination, and spawn chance adjustment |
| `debugDefault` | `false` | Enable/disable debug output live for online players and apply to future joins |
| `performanceProfile` | `balanced` | `low`, `balanced`, or `high` budget/interval profile |
| `leaderSpawnMaxNaturalChance` | `0.25` | Maximum natural leader chance (0-1) |
| `leaderSpawnMinNearbyMonsters` | `4` | Nearby monsters required for spawn need |
| `leaderSpawnNeedRadius` | `24.0` | Radius for leader spawn need scan |
| `memoryAttackerGrudgeTicks` | `2400` | Attacker grudge memory (ticks) |
| `memoryLastKnownTicks` | `900` | Last-known target memory (ticks) |
| `memoryDeathSiteMemoryTicks` | `72000` | Wild-animal death-site memory (ticks) |
| `memoryDeathSiteTriggerCount` | `3` | Deaths required to create a death site |
| `memoryDeathSiteWindowTicks` | `6000` | Sliding window for death-site triggers (ticks) |
| `memoryDeathSiteRadius` | `16.0` | Radius for death-site clustering |
| `debugPermissionLevel` | `2` | Permission level required for `/smartmobs debug` |
| `debugMobStateCooldownTicks` | `20` | Per-player/per-mob action-bar throttle (ticks) |
| `debugChatCooldownTicks` | `40` | Per-player chat debug throttle (ticks) |

## Commands

- `/smartmobs debug [on|off]` - toggle or set the invoking player's personal debug output.
  Console cannot toggle personal debug. Permission follows `debugPermissionLevel`.
  Toggling `debugDefault` (via the config screen or `/smartmobs config set`) also applies
  live to all online players and sends them a chat confirmation. Turning debug off clears
  any per-player target focus, but keeps the player's per-session channel choices.
- `/smartmobs debug chat|bar|particles|labels [on|off]` - toggle or explicitly
  enable/disable that player's chat output, action-bar output, debug particle markers
  (leader and focus markers), or in-world focused-mob labels. Channels are per-player
  session settings, default all on, reset on join/disconnect, and are preserved across
  plain debug on/off toggles.
- `/smartmobs debug tags [names|uuid]` - toggle or explicitly set that player's debug tag
  mode (per-player session setting, default `names`). Names mode assigns a stable
  human-readable name from the bundled 16,384-name list (e.g. `Mira Hollow`); UUID mode uses
  the short `#a1b2c3d4` tag. Exhausted name assignment/list falls back to the UUID tag.
  Changing the mode immediately refreshes in-world labels.
- Right-click a mob with a vanilla `minecraft:stick` while debug is enabled to toggle
  that mob in or out of your focus (multi-select, deduped, capped at 32). Each toggle
  gives chat feedback with the mob's current tag/name and the updated focus count; clearing
  the last mob returns to showing all nearby mobs. Using the stick while debug is off
  shows a throttled hint to enable debug first and does not change focus.
- `/smartmobs debug target <selector>` - focus debug output, leader/focus particles,
  in-world labels, and emitted events on the selected mobs, e.g.
  `/smartmobs debug target @e[type=zombie,limit=1,sort=nearest]`. Selectors may match one
  or many mobs (deduped, capped at 32); selecting targets enables debug for that player
  automatically and lists each focused mob with its tag/name and coordinates.
  `/smartmobs debug target clear` (or `/smartmobs debug all`) clears focus and shows all
  nearby mobs again while keeping debug on.
- Focused mobs display an in-world label like `Mira Hollow — Zombie` in names mode (the
  default) or `#a1b2c3d4 Zombie` in UUID mode, visible only to the selecting debug player.
  The same tag string is used across labels, debug chat/action-bar events, inspect,
  selection feedback, and status. Labels are client-side per-player metadata overrides;
  the server entity's custom name, visibility, glow, persistence, and other players' views
  are not changed. They require debug enabled, non-empty focus, and the `labels` channel on.
- `/smartmobs debug inspect [target]` - show a concise inspection of a mob's profile,
  current intent, leader/organization tier, last decision age, and summary. Without a
  target, inspects the single focused mob, or the nearest mob within 16 blocks when no
  focus is set (asks for a target when multiple mobs are focused).
- `/smartmobs debug status` - show whether debug is enabled, current focus (all nearby or
  N focused, listing tag/name/coordinates for focused mobs), channel states, `Tags:
  names|uuid`, configured debug cooldowns, and the debug permission level.
- `/smartmobs debug help` - show concise usage for debug commands.
- `/smartmobs config get [key]` - show all keys or one key (requires gamemaster permission).
- `/smartmobs config set <key> <value>` - validate, save, and apply one key live.
- `/smartmobs config reload` - reload `config/smartmobs.json` from disk.

## Feature overview

**Survival and movement**
- Wild animals flee, hide, retreat, seek shade, protect young, and panic-alert nearby prey
  animals (not only the same species); panic alerts deliver last-known threat facts (without
  creating attacker grudges) that cross-species prey use to flee or hide even when the threat
  is a player not in their immediate senses. Sightings are shared with same-species allies
  and leaders.
- Villagers flee and, when threatened and not trading/sleeping/leashed/riding/no-AI/in love,
  may seek refuge near an iron golem.
- Gap-capable mobs can safely leap small horizontal path gaps over open air to solid, safe
  landing blocks; projectile-aware mobs dodge incoming projectiles with bounded sensing.
- Daytime shade seeking, cover approach, and safe destination selection use real world
  checks for floors, headroom, hazards, sky exposure, and occlusion.

**Leaders, packs, and groups**
- Leader identity comes only from the vanilla `minecraft:leader_zombie_bonus` attribute
  modifier. The mod never sets or clears attributes, health, or vanilla leader flags.
- Natural zombie leader rolls are adjusted by need (nearby monster count and absence of
  leaders) up to the configured maximum chance, while preserving vanilla attributes,
  reinforcement behavior, and door breaking.
- Organizations scale across tiers 1-4 with larger command/shared-knowledge radii, shorter
  alert cooldowns, higher retreat thresholds, and more flank slots. Clusters are computed
  locally per leader with the cluster's own tier radius and cached briefly. Command membership
  and pack candidates are queried within their own bounded radii independently of the sensory
  nearby radius.
- Leaders issue focus-target, retreat, and seek-cover directives; members flank, rally,
  share sighting/threat knowledge, and receive two-hop alerts with hop/time caps and
  per-source cooldowns. Wait-for-backup is an individual intent for followers, not a leader
  directive.

**Packs**
- Eligible wild predator species select a deterministic highest-health adult alpha and
  coordinate pack hunting. Followers set their vanilla target, share last-known target facts
  with the alpha through the knowledge board, and both attack eligible vanilla prey or
  retaliatory direct attackers without proactively hunting players. Tamed pets, babies, and
  bosses are excluded.

**Tactical and special**
- Ranged mobs use ranged positioning and friendly-fire gating on vanilla bow/crossbow,
  Witch, Pillager, and Illusioner `performRangedAttack` paths.
- Leader-commanded creepers can path to a bounded obstacle ray, approach a safe point, and
  prime a vanilla swell to clear the obstacle. No blocks are written directly; priming and
  demolition are disabled when `mobGriefing` is false. Between priming and explosion the
  driver revalidates live `mobGriefing`, protected state, leader/target presence, and the
  stored obstacle/approach line and range; if invalid, the swell direction defuses it before
  explosion. Vanilla creeper explosions are never cancelled and player-ignited creepers are
  excluded.

**Memory, debugging, and configuration**
- Per-mob attacker grudges (only direct attacks/ATTACKED alerts) and last-known positions,
  plus per-level shared death-site memory and leader knowledge board. Sightings update
  last-known/shared knowledge without creating attacker grudges. Dead-target tombstones
  outlive the configured grudge/last-known memory TTLs so dead targets cannot re-enter
  senses, memories, board facts, or directives after expiry. A live same-level entity
  resolving to the same UUID (for example a respawned player) clears a stale tombstone
  immediately. The tombstone map is bounded (1024 entries); if the cap evicts an
  unexpired tombstone, that target's facts are purged from loaded brains, pending alerts,
  board state, and directives so stale knowledge cannot re-admit it.
- Per-player opt-in debug output with throttled action-bar/chat messages (expired entries
  pruned and bounded), optional per-player mob targeting (`/smartmobs debug target
  <selector>`, `clear`/`all` to reset, or right-click mobs with a vanilla stick to
  multi-select toggle), per-player output channels (chat, action bar, particles, labels;
  default all on per session), status/inspect commands, subtle client particles for
  leaders and focused mobs, and per-player in-world labels for focused mobs. Debug tags
  default to stable generated names from the bundled 16,384-entry list (`Mira Hollow —
  Zombie`) with a per-player `/smartmobs debug tags [names|uuid]` toggle; UUID mode uses
  the short `#entityId` tag, and exhausted name assignments fall back to it. All debug
  text, command/selection feedback, inspection, and labels use the same per-player tag
  string for a mob. Labels use client-only per-player entity metadata overrides and never
  rename, glow, tag, or persist server entities; unfiltered players and farms see vanilla
  behavior. Focus filters events, particles, and labels; unfiltered players see all nearby
  mobs as before. When both chat and action bar are off, message events are skipped
  without consuming cooldowns.
- Adaptive decision intervals keep large mob populations within the per-tick budget while
  typical populations keep the base 10-tick cadence; destinations, paths, projectile
  sensing, ranged scans, and demolition ray checks are cached/throttled per mob.

## Compatibility and limitations

- Tamed pets are never smart-controlled and are excluded from wild fear, pack, and alert
  rules; wild packs exclude tamed pets. Bosses and neutral/conditional mobs are handled
  according to rules (neutral mobs participate only while hostile).
- Smart goals yield for farm/protected vanilla states: in love, tamed, sitting or ordered
  to sit, leashed, passenger, sleeping, trading, and no-AI, plus active/running protected
  vanilla goals (breeding, tempting, following parent/owner, sitting, villager work/trade,
  raid goals), active raids, and spawner-spawned mobs. The runtime decision pass also skips
  protected vanilla mobs (spawner-spawned, raiding, leashed, passenger, in-love, tamed,
  sleeping, trading, sitting, and running protected goals) so they are not targeted,
  directed, alerted, or written to shared knowledge; the spawner marker is saved with entity
  NBT and survives chunk reload. Incoming alert recipients are likewise gated before brain
  creation or any memory/board/relay/urgency write: neutral recipients, protected recipients
  (same cheap/runtime protected checks), and disabled-category/rule recipients are skipped
  with no side effects. Smart goals resume normal execution when the protected state ends.
- Peaceful difficulty suppresses hostile monster smart behavior. `mobGriefing=false`
  disables creeper demolition priming/execution; invalid mid-fuse demolition defuses via
  swell direction, and vanilla explosion semantics are preserved.
- Friendly-fire gating covers the listed vanilla ranged attack methods, not arbitrary
  custom spell or projectile implementations. Creeper obstacle detection is a bounded
  sampled ray, not a full 3D search.
- The mod adds no blocks, items, entities, networking packets, or registry entries. Mod
  Menu is compile-only and never bundled or required.

## Build and test

Requires Java 25. The Gradle wrapper downloads Gradle and dependencies on first run.

```bash
./gradlew clean test runGameTest jar --no-daemon --console=plain
```

`test` runs the JUnit 5 unit suite; `runGameTest` boots a headless Fabric GameTest server
and runs deterministic integration tests; `jar` builds `build/libs/smartmobs-<version>.jar`.
After dependencies are cached, add `--offline` if desired. CI runs this full command on
Ubuntu with Temurin Java 25.

## Modrinth publishing

The release workflow (`.github/workflows/release.yml`) runs on tags matching `v*`. It checks
that the tag equals `v` plus `mod_version` from `gradle.properties`, runs the full test and
GameTest build, verifies `build/libs/smartmobs-<version>.jar`, and publishes that jar to
Modrinth with `Kira-NT/mc-publish@v3.3.2`.

Setup before the first release:

1. Create the Modrinth project and note its project ID.
2. Add repository secret `MODRINTH_TOKEN` with a Modrinth API token that can create versions.
3. Add repository variable `MODRINTH_PROJECT_ID` (or secret `MODRINTH_PROJECT_ID`) with the
   project ID.
4. Push a tag matching `gradle.properties` `mod_version`, for example `v0.1.0`.

If credentials are absent, the workflow still validates and builds the jar, then skips the
publish step with a clear warning. Tokens are never printed.

## Handoff

Continuation state, invariants, limitations, and next steps for the next orchestrator are
recorded in [HANDOFF.md](HANDOFF.md).

## License

MIT - see [LICENSE](LICENSE).
