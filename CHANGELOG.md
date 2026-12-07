# Changelog

All notable changes to Smart Mobs are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Releases are versioned as described in [CONTRIBUTING.md](CONTRIBUTING.md#version-numbering).

## [Unreleased]

### Added

- Fabric mod skeleton for Minecraft 26.3: the mod id, a logger, a version helper and a server entrypoint that logs "Smart Mobs <version> loaded" when the server starts. No mechanic is implemented yet.
- Unit tests and headless game tests, both run by `./gradlew build` and by GitHub Actions on every push and pull request.
- Design documents: the mechanics with their grades, the top 10, the backlog, and the design principles a mechanic must follow.
- A contribution guide with the branch model, a changelog, a pull request template and a rewritten README.
- Repository rules on `main` enforced by a ruleset, squash merges only, and a manual trigger for the build workflow.
- A design rule that the other rules depend on: the mod changes behaviour only. It never changes a mob's stats or attributes and never gives a mob a new ability.
- A difficulty paragraph for each of the four core mechanics (revenge, reinforcements, retreat and flee) with the pressure levels of its steps, the numbers it uses at each level and its in-world reason. No mechanic is implemented yet, so none of the new options exists in a config file.
- The requirement that every mechanic states its in-world reason: what in the world lets the mob behave that way there and then. A leader is the first kind of reason, used by reinforcements: coordinated groups need a leader, which exists only where the pressure level is 2 or higher.
- A config file, `config/smartmobs.json`, created with the defaults when the server first starts. It holds `schemaVersion`, `tickIntervalTicks`, `worldStageDays` and an `enabled` option for each of the four core mechanics. No mechanic is implemented yet, so the `enabled` options switch nothing.
- Validation of the config file: an out-of-range number is clamped, a value of the wrong type or an unknown key falls back to the default, and each correction is logged once as a warning. A file that is not valid JSON is moved to `smartmobs.json.bak` and replaced with the defaults. The file is read when the server has started and again on `smartmobs reload` in the server console.
- `docs/CONFIG.md`, the reference for every config option.
- A memory record for each mob the mechanics ask about: the attacker it remembers and the game time it was remembered at, the last position at which it saw its target and when, the pressure level and place tier it last had and when they were computed, the earliest time of its next retreat, and whether it is a leader. Each entry that expires is read back with the current game time and its lifetime, so no pass over the loaded mobs is needed to expire it.
- A memory store that holds the records of the running server by the mob's UUID. A record is created the first time a mechanic asks for the mob, removed when the entity leaves its level, and dropped when the server stops. Nothing is kept from one server to the next.
- The pressure level of rule 5 of the design principles: world stage + (place tier - 1), capped at 4. The place tier comes from the dimension, the time of day, the sky light at the mob's eyes and whether the mob is in a late-game structure (bastion remnants, ancient cities, trial chambers, woodland mansions and ocean monuments; the End is tier 4 as a whole). The world stage comes from the game day and `worldStageDays`. The level is computed only when a mechanic asks for it and the stored level is older than `levelRefreshTicks`. No mechanic uses it yet.
- The config option `general.levelRefreshTicks` (default 200, range 20 to 1200): how old a mob's stored pressure level may be before it is computed again.
- Test environments for the game tests, so that a game test can run at a fixed time of day or on a fixed game day.

### Changed

- The on/off option of a mechanic is written `<group>.enabled` in the design principles and in the suggested config lines of the four core mechanics, matching the config file (`"revenge": { "enabled": true }`). The options themselves are unchanged.
- The game tests remove the config file that an earlier run left in their run directory before the server starts, so that the test of the file created with the defaults also passes after an update adds an option.
- The difficulty model in the design principles now has two axes instead of one tier per mechanic: the place where the mob is (tier 1 to 4) and the age of the world in game days (stage 1 to 4). They combine into one pressure level from 1 to 4. One shared option, `worldStageDays`, sets the days at which the world stage rises; its default is 8, 24 and 48, which are starting points and not playtested values.
- The `<name>MinimumTier` option is replaced by `<name>Levels`, a list of the lowest pressure level at which each step of a mechanic runs.
