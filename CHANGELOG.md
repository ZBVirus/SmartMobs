# Changelog

## 0.2.0 - 2027-01-01

- Decisive decisions: hysteresis, transition cooldown, tactical commitment, absence grace,
  live-incumbent scoring, immediate hard-emergency lane, sustained survival lane with dwell
  and switch margin, and bounded stale/idle release.
- Target and destination authority: incumbent retention with switch grace/margin, direct
  attacker precedence, unloaded-target grace, committed destinations (including
  target-relative anchors) with bounded revalidation, plus ranged standoff hysteresis,
  deterministic projectile dodge sides/grace, and creeper demolition dwell/verify stability.
- Player and operator explainability: bounded per-mob change log with human-readable
  causes and scores across intent, target, destination, ranged, creeper, dodge, group,
  directive, and pack changes; new `/smartmobs why [target]` command and explanation details
  in debug inspect and debug events.
- Group stability: leader-assignment tenure/margin/grace, command roster hysteresis and cap,
  flank-slot retention/cap rules, and directive plans with leases, renewal, dwell,
  health/cover hysteresis, destination margin, and loaded-target grace; directive authority
  now leads follower decisions and suppresses conflicting individual proposals.
- Pack stability and runtime wiring: stable pack identities, alpha tenure/health margin and
  grace, join/retain hysteresis, bounded membership, pending dissolve, shared pack target
  proposals with attacker overrides and lease/grace, plus correct follower directive reasons.
- Group/pack explanation state in `why` and `inspect` (leader, roster/grace, directive,
  flank, pack alpha/status/shared target), and semantic group/pack change events.
- Unit, GameTest, and runtime regression suites expanded for group, pack, explanation,
  targeting, destination, ranged, dodge, and creeper stability; version bumped to 0.2.0.
- Live-verification fixes: ranged standoff releases to vanilla firing without vanilla chase
  churn so the release band/dwell completes, creeper demolition reaches prime range from a
  normal approach, and pack prey/targeting excludes babies (in addition to tamed pets and
  bosses).
- Clarified docs: in-love protection lasts while `InLove > 0` (vanilla damage clears love, so
  smart behavior may resume on the next event/decision), and panic FLEEING relays are emitted
  on wild-animal FLEE transitions while moderate-threat sustained HIDE does not emit panic.

## 0.1.0 - 2026-12-23

Initial release for Minecraft 26.3 (Fabric Loader 0.20.1, Java 25, Fabric API 0.169.0+26.3).

- Event-driven per-level runtime with staggered decisions, bounded emergency/normal/pathing budgets, and no per-tick world scans.
- Vanilla-compatible zombie leader detection and need-based natural spawn chance adjustment without adding flags or changing vanilla attributes, health, reinforcement, or door-breaking behavior.
- Organization tiers (1-4) with leader directives, shared knowledge radius, flank slots, focus target, wait for backup, retreat, and cover coordination.
- Wild pack alpha selection and pack hunting for eligible wild predator species; tamed pets, babies, and bosses are excluded.
- Individual animal and monster behaviors: flee, hide, retreat, shade seeking, projectile dodge, cover approach, protect young, villager golem refuge, investigate, and engage.
- Ranged friendly-fire gating on vanilla bow/crossbow, Witch, Pillager, and Illusioner ranged attack paths, plus bounded projectile threat sensing and ranged positioning.
- Leader-commanded creeper demolition with bounded sampled obstacle ray, vanilla swell-only execution, and `mobGriefing` gating.
- Farm and vanilla-state protections: smart goals yield for tamed, sitting, leashed, in-love, passenger, sleeping, trading, and no-AI mobs.
- Shared memory: attacker grudges, last-known positions, death-site memory, and two-hop alert propagation with hop/time caps and per-source cooldowns.
- Configuration file `config/smartmobs.json`, `/smartmobs` commands, per-player opt-in debug output with throttling and subtle leader markers.
- Debug tooling: per-player chat/bar/particles/labels channels, debug target focus (selector or right-click multi-select with a vanilla stick), in-world labels for focused mobs, inspect/status/help commands, and session-only name-based debug tags (bundled 16,384-name list, default names) with a per-player names/UUID toggle.
- Optional client config screen (keybind default `O` and optional Mod Menu integration) with read-only multiplayer display and single-player saving.
- Automated unit tests, deterministic server GameTests, CI workflow, and tag-triggered Modrinth publishing workflow.
