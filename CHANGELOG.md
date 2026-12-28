# Changelog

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
