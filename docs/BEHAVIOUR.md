# Smart Mobs: What Each Mob Does

This is the short reference for a player or server owner who wants to know what Smart Mobs does to each kind of mob, without reading the long design document. The mod changes behaviour only and never mob stats or abilities, so it adds no new attacks, drops or tools; [`MECHANICS.md`](MECHANICS.md) holds the full design and [`CONFIG.md`](CONFIG.md) holds every option.

## When a behaviour runs

Difficulty is one pressure level from 1 to 4: the place the mob is in (its place tier) plus the age of the world (its world stage), capped at 4. Level = world stage + (place tier - 1), capped at 4. A new world on the daylight surface is level 1, and only flee runs there.

The world stage belongs to the whole world and rises whatever the place. The level is read from the mob's place and the world's day when a behaviour starts, and that behaviour keeps the level until it ends.

| World stage | Daylight surface (tier 1) | Caves and night (tier 2) | The Nether (tier 3) | The End and late game (tier 4) |
|---|---|---|---|---|
| 1 (days 0-7) | 1 | 2 | 3 | 4 |
| 2 (day 8) | 2 | 3 | 4 | 4 |
| 3 (day 24) | 3 | 4 | 4 | 4 |
| 4 (day 48) | 4 | 4 | 4 | 4 |

Tier 2 is the Overworld at night or anywhere sky light does not reach the mob; tier 3 is the Nether; tier 4 is the End and its late-game structures (bastion remnants, ancient cities, trial chambers, woodland mansions and ocean monuments). A place in a higher tier always counts as that tier: a bastion is tier 4 even though it is in the Nether. Daytime is the game's own test, so a thunderstorm counts as night on the surface. The world stages start on game days 8, 24 and 48 by default (`general.worldStageDays`). The world's day is the Overworld day number, and `/time set` changes it.

## Implemented mechanics

These mechanics are built in this version. Each row says what a player sees, the pressure levels it runs at, the mobs it affects and the defaults a server owner is most likely to change.

| Mechanic | What the mob does | When it runs | Mobs it applies to | Key defaults |
|---|---|---|---|---|
| Flee | Passive animals run from a visible remembered attacker, monster, or sprinting or armed player. | Level 1 and up; at level 3 and up the wary-player radius widens. | Passive animals (`Animal`); fish and squid are not included. | `fleeLevels` [1, 3], `passiveFleeRadius` 10, `waryPlayerRadius` 7, `waryPlayerRadiusHigh` 10, `fleeDistance` 10 |
| Herd alarm | When an animal starts to flee, same-type animals nearby flee too, even through walls; each alarmed animal then passes the alarm on to same-type animals it can see within the hop distance, one pass later. | Level 2 and up (`herdAlarmLevels`); only the animal that saw the threat starts the distance-only ring. | Same-type passive animals within the radius or the hop distance, nearest first. | `herdAlarmLevels` [2], `herdAlarmRadius` 12, `herdAlarmHopDistance` 12, `herdAlarmMax` 8, `herdAlarmCooldownTicks` 100 |
| Revenge | A monster remembers the living attacker that hurt it and re-acquires it when it has no target and can see it. | Level 2 and up; at level 3 and up the high values apply. | Monsters (`Monster`); skipped types never take a grudge. | `grudgeMemorySeconds` 45, `revengeRadius` 32, `grudgeMemorySecondsHigh` 90, `revengeRadiusHigh` 48 |
| Reinforcements | When a mob is hit, nearby mobs of the same type are alerted; monsters turn on an attacker they can see, animals only remember it. | Monsters at level 2 and up with a same-type leader within the radius; animals at the level at which flee starts (level 1 by default); level 3 and up raises chance and cap. | Living mobs of the same type; animals alert without a leader, monsters need one. | `reinforcementsLevels` [2, 3], `reinforcementRadius` 16, `reinforcementChance` 0.75, `maxReinforcements` 6, `maxReinforcementsHigh` 8 |
| Leaders | A share of newly spawned monsters are named with their own vanilla name, enable same-type alerts and play their ambient sound when the group is alerted. | Level 2 and up, on fresh spawns; a living leader within the reinforcement radius enables monster alerts. | Monsters; animals never have leaders. | `leaderChance` 0.1, `reinforcementAlertSoundCooldownTicks` 40 |
| Retreat | A monster hit while below 35% health turns away from the attacker for up to 50 ticks, clearing its target, and cannot retreat again until a cooldown ends. | Level 3 and up; at level 4 and up the cooldown is shorter. | Monsters (`Monster`); skipped types never retreat. | `retreatHealthFraction` 0.35, `retreatDurationTicks` 50, `retreatDistance` 14, `retreatCooldownTicks` 220 |

Exceptions a player will notice:

- Animals flee only from a threat they can see; a wall blocks it.
- The herd alarm's first ring reaches herd-mates through walls because it checks distance only, but after that it spreads along a chain of same-type animals that can see each other within `herdAlarmHopDistance`, so it stops where a wall or gap breaks line of sight and can otherwise travel any distance.
- An alerted or vengeful monster sets or keeps a target only when it can see the target; creative and spectator players are never targeted.
- An alerted monster that cannot see the attacker only remembers it, and revenge can re-acquire it later.
- A second attacker replaces the first in a mob's memory, and a retreating monster is not re-targeted by revenge.
- A monster that already has a target is not re-targeted by revenge; vanilla's own hurt-by-target reaction keeps working.
- A retreat starts only from a new hit; a monster does not start one later without another hit.
- The Wither and the Warden are skipped by default in revenge, reinforcements and retreat (`revenge.skippedTypes` and `retreat.skippedTypes`).
- Leashed animals, animals riding or being ridden, animals in love, and animals already running a vanilla panic or avoid goal are left alone by flee.
- Tamed pets, including tamed horses, ignore their owner.
- A leader is an ordinary monster: it is not stronger and has no ability the others lack.
- A player who names a monster with its own display name, such as `Zombie`, makes it a leader; it gains only the name tag and no stats, and despawns like others of its kind.
- Killing a leader stops new alerts it enabled, while mobs already alerted keep their target.

## Not implemented

These mechanics are designed in `docs/MECHANICS.md` section 4 but not built yet. The order is the comparison table of section 5, and the default is what section 6 recommends when each is built.

| Mechanic | What it would do | Recommended default when built |
|---|---|---|
| Alarm calls you can hear | A mob plays its own vanilla sound when reinforcements are called or a herd alarms. | On |
| Giving up | A chase ends after a time or distance limit and the mob returns to normal behaviour. | On |
| Searching the last-seen position | A mob goes to the last place it saw its target and looks around for a few seconds before giving up. | On |
| Strength in numbers | A mob backs away or holds its ground based on how many nearby allies and players there are. | On |
| Villagers run to the nearest iron golem | A threatened villager runs toward the nearest iron golem instead of panicking in place. | On |
| Patrolling the last-seen area | After searching, a mob patrols a small area around the last-seen position for a while before leaving. | On |
| Shelter from sunlight | Undead mobs that would burn move toward shade or water before they catch fire. | On |
| Place memory | Mobs avoid a spot where several of their kind died recently. | On |
| Parents defend young | Hitting a baby animal makes nearby adults of the same species attack the attacker. | Off |
| Flanking and encircling | Mobs that share a target approach from different angles to surround it. | On |
| Front and back line | Ranged mobs hold position behind melee allies and shoot past them. | On |
| Threat assessment | A mob looks at the opponent's gear, health and nearby allies before deciding to attack, wait or back off. | Off |
| Advancing under cover | A mob with a target approaches behind cover, then breaks cover to attack. | Off, until the cover search is shown not to stall mobs |
| Danger-aware pathing | Fleeing and retreating mobs avoid cliffs, lava, cactus and deep water when choosing a direction. | On |
| Pack hunting | Predators such as wolves and foxes coordinate to cut off prey. | On, after flanking exists |
| Mobbing: breaching obstacles | A creeper in a group with the same target blows open a wall or block in the group's way. | Off, unless a server asks for it |
| Keeping distance | Ranged mobs back away when a player gets too close, then shoot again from a distance. | Off |
| Retreating to recover | A retreating mob hides out of sight and returns only after a rest or enough recovery. | On, once retreat has been tested in play |
| Hide and ambush | A creeper stays out of sight until the player looks away, then approaches from behind or from cover. | Off |
| Dodging projectiles | A mob tries to sidestep an arrow or trident that is about to hit it. | Off |

None of these mechanics or their option names exists in the config file yet; the numbers in `docs/MECHANICS.md` are suggestions.

## Turning a mechanic off or tuning it

Mechanics are configured in `config/smartmobs.json`, a `config` folder inside the server folder; the file is created with defaults when the server first starts. Each mechanic has its own group with an `enabled` option and the numbers listed above, and every option is documented in [`docs/CONFIG.md`](CONFIG.md). After editing the file, run `smartmobs reload` in the server console to apply the changes without a restart; the command is console only, and invalid values fall back to safe values with a warning.
