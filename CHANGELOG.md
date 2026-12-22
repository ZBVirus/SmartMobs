# Changelog

All notable changes to Smart Mobs are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Releases are versioned as described in [CONTRIBUTING.md](CONTRIBUTING.md#version-numbering).

## [Unreleased]

The first pre-release feature set; nothing has been playtested yet.

### Added

- Core mechanics: revenge, reinforcements with vanilla leader zombies, retreat and flee. Revenge remembers a living attacker and re-acquires it with line of sight at pressure level 2 and up. Reinforcements alert same-type monsters without a leader, or every type with a living leader from world stage 3, with per-level chances and caps, and the mod makes vanilla leader zombies more often on fresh zombie spawns in older worlds as the documented exception to the behaviour-only rule. Retreat breaks off at level 3 and up below 35% health, with an out-of-sight recovery extension at level 4 that applies no healing. Flee makes passive animals run from visible remembered attackers, monsters and armed or sprinting players, preferring hidden escape points.
- Supporting behaviour: herd alarm with a line-of-sight chain, audible alarm calls using vanilla ambient sounds, giving up on time or distance limits, last-seen search and patrol, strength in numbers with gathering before the attack, place memory, villagers running to the nearest iron golem, shelter from sunlight, and danger-aware destination choice.
- Strength-in-numbers gathering: melee monsters and creepers that arrive near a player wait at a hold distance for nearby allies before attacking together, with a group size target that grows with pressure level and a leader zombie's bonus, while ranged monsters never wait and a lone monster attacks at once.
- Group, formation and optional mechanics: front and back line, flanking and encircling, pack hunting, threat assessment (off by default), keeping distance (off by default), advancing under cover (off by default), hide and ambush for creepers (off by default), dodging projectiles (off by default), and the rising age step that scales leader chance and the high revenge and reinforcement values in older worlds without changing the pressure level.
- The config file `config/smartmobs.json` with validated per-mechanic options and the console command `smartmobs reload`; all options are documented in `docs/CONFIG.md` and the player-facing summary in `docs/BEHAVIOUR.md`.
- Unit tests for the pure rules and options, and headless game tests for the mechanics on a real server, both run by `./gradlew build` and by GitHub Actions on every push and pull request.
- Design and planning documents: the graded mechanics in `docs/MECHANICS.md`, `docs/TOP-10.md`, `docs/BACKLOG.md` and `docs/DESIGN-PRINCIPLES.md`, plus the contribution guide, changelog, pull request template and README.
- Mobbing: breaching obstacles, on by default (`breach.enabled` true) with the warning that it destroys blocks and can be switched off: a group creeper under a living leader's orders walks to the first low-resistance block between it and the player target and starts its own vanilla fuse, using the current player position when seen or a fresh last-seen position otherwise. Breaching does nothing when the server's `mobGriefing` game rule is false.
- Leader commands: a leader zombie never fights like an ordinary zombie. It never takes or keeps a player target, keeps between `leaderKeepDistance` (10) and `leaderKeepDistance + leaderFollowBand` (14) from the nearest visible player through its own navigation with the shared danger-aware fallback, and commands from there. The new `leader` config group holds its options, and a living leader's reinforcement alert has its own per-leader cooldown `reinforcements.leaderAlertCooldownTicks` (100), separate from the shared alarm sound cooldown.
- The `smartmobs-jar` build artifact uploaded on a successful build and kept for 14 days.
- Decision chances for every mechanic that starts an episode, with one shared per-server roll and retry rule (`general.decisionRetryTicks`, `general.maxDecisionMemory`) so overlapping decisions alternate instead of all starting on the same pass; every chance option is documented in `docs/CONFIG.md` with its range and default.
- Optional debug output (`debug` config group, off by default): when `debug.enabled` is true, one readable line per notable decision and chance roll is sent to nearby players' chat and written to the server log at INFO, with a shared per-server chat cooldown, chat radius and optional mechanic filter; behaviour is unchanged when off.

### Changed

- `/smartmobs reload` now also runs from chat for the single-player world host (no cheats needed) and for players with permission level 2 or higher; it stays hidden from ordinary multiplayer players.
- The difficulty model combines the place where a mob is (place tier 1 to 4) and the age of the world (world stage 1 to 4) into one pressure level from 1 to 4, with `<name>Levels` lists giving the pressure levels of each mechanic's steps and one shared `general.worldStageDays` option.
- Leaders are the game's own leader zombies recognised by the vanilla `leader_zombie_bonus` attribute modifier; the mod no longer names mobs and a custom name never makes a leader.
- Flee runs from pressure level 1 and prefers hidden escape points; flee and retreat share the hiding and danger-aware candidate choice, the herd alarm chains along line of sight, and alarm sounds share one cooldown and master switch.
- The game tests remove config files left by earlier runs before the server starts.
- The advancing-under-cover mechanic now calls place memory and threat assessment directly instead of through reflection.
- Search does not start while a monster is backing off under strength in numbers or threat assessment (or hesitating); a backoff blocks the start for its whole duration and afterwards a search starts only if a fresh last-seen position is still remembered.
- A shared `BehaviourStates` helper answers whether another behaviour currently steers a mob, delegating to the managers' public queries; the search start guard uses it first, while the other managers keep their own lists for now.

### Fixed

- Loads in single-player and LAN worlds: the mod now declares `"environment": "*"`, uses the `main` entrypoint (alongside `server`) with `ModInitializer.onInitialize()` so it loads in the client JVM and runs on the integrated server, and bumps the version to 0.0.1.
- Search keeps watching a monster through busy, giving-up and leader states so it can search once they end while last-seen memory is fresh; revenge re-acquire skips searching, sun-sheltering, breaching, kiting, formation, flanking and pack cut-off states; the chase tracker skips breaching creepers.
- Reinforcements monster alerts only alert monsters, never nearby animals; active archers no longer consume the kiting per-player cap; removing the newest memory record falls back to the newest remaining last-seen entry for that target instead of erasing the index.
- Leader targets are cleared every level tick from a tracked leader set (with damage cancelled), so vanilla target goals cannot re-acquire a player and attack between command passes.

### Removed

- The `reinforcements.reinforcementAlertSoundCooldownTicks` option, replaced by the shared `alarmSounds.alarmSoundCooldownTicks`; an old config file that still contains the removed key gets a warning and the key is ignored.
