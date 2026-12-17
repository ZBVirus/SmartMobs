# Smart Mobs: What Each Mob Does

This is the short reference for a player or server owner who wants to know what Smart Mobs does to each kind of mob, without reading the long design document. The mod changes behaviour only and never mob stats or abilities (apart from making the game's own leader zombie more often in older worlds, the rule 1 exception), so it adds no new attacks, drops or tools; [`MECHANICS.md`](MECHANICS.md) holds the full design and [`CONFIG.md`](CONFIG.md) holds every option.

## When a behaviour runs

Difficulty is one pressure level from 1 to 4: the place the mob is in (its place tier) plus the age of the world (its world stage), capped at 4. Level = world stage + (place tier - 1), capped at 4. A new world on the daylight surface is level 1, where only behaviour close to vanilla runs, such as flee and giving up after a chase limit.

The world stage belongs to the whole world and rises whatever the place. The level is read from the mob's place and the world's day when a behaviour starts, and that behaviour keeps the level until it ends.

| World stage | Daylight surface (tier 1) | Caves and night (tier 2) | The Nether (tier 3) | The End and late game (tier 4) |
|---|---|---|---|---|
| 1 (days 0-7) | 1 | 2 | 3 | 4 |
| 2 (day 8) | 2 | 3 | 4 | 4 |
| 3 (day 24) | 3 | 4 | 4 | 4 |
| 4 (day 48) | 4 | 4 | 4 | 4 |

Tier 2 is the Overworld at night or anywhere sky light does not reach the mob; tier 3 is the Nether; tier 4 is the End and its late-game structures (bastion remnants, ancient cities, trial chambers, woodland mansions and ocean monuments). A place in a higher tier always counts as that tier: a bastion is tier 4 even though it is in the Nether. Daytime is the game's own test, so a thunderstorm counts as night on the surface. The world stages start on game days 8, 24 and 48 by default (`general.worldStageDays`). The world's day is the Overworld day number, and `/time set` changes it.

Past stage 4 the pressure level stays at 4, but the world keeps aging through the age step: `ageStep = max(0, worldStage - 1) + floor(max(0, gameDay - 48) / worldAgeStepDays)`, with `general.worldAgeStepDays` 24 by default, so stages 2, 3 and 4 are age steps 1, 2 and 3 and every further 24 days adds one. The age step never changes the pressure level and only raises numbers that are already options, up to a maximum: the extra leader chance rises from 0 to 0.30 by age step 6, and from age step 3 to age step 11 (day 240 with the defaults) `grudgeMemorySeconds`, `revengeRadius`, `reinforcementChance` and `maxReinforcements` grow from their high values to 180, 64, 1.0 and 12. At age step 3 nothing has grown yet; at age step 11 and after the numbers stop growing.

## Implemented mechanics

These mechanics are built in this version. Each row says what a player sees, the pressure levels it runs at, the mobs it affects and the defaults a server owner is most likely to change.

| Mechanic | What the mob does | When it runs | Mobs it applies to | Key defaults |
|---|---|---|---|---|
| Flee | Passive animals run from a visible remembered attacker, monster, or sprinting or armed player, preferring an escape point their threat cannot see. | Level 1 and up; at level 3 and up the wary-player radius widens. | Passive animals (`Animal`); fish and squid are not included. | `fleeLevels` [1, 3], `tryToHide` true, `passiveFleeRadius` 10, `waryPlayerRadius` 7, `waryPlayerRadiusHigh` 10, `fleeDistance` 10 |
| Herd alarm | When an animal starts to flee, same-type animals nearby flee too, even through walls; each alarmed animal then passes the alarm on to same-type animals it can see within the hop distance, one pass later. An alarmed animal uses the same hiding rule as flee. | Level 2 and up (`herdAlarmLevels`); only the animal that saw the threat starts the distance-only ring. | Same-type passive animals within the radius or the hop distance, nearest first. | `herdAlarmLevels` [2], `herdAlarmRadius` 12, `herdAlarmHopDistance` 12, `herdAlarmMax` 8, `herdAlarmCooldownTicks` 100 |
| Revenge | A monster remembers the living attacker that hurt it and re-acquires it when it has no target and can see it. | Level 2 and up; at level 3 and up the high values apply; they keep growing with the age step toward their maxima. | Monsters (`Monster`); skipped types never take a grudge. | `grudgeMemorySeconds` 45, `revengeRadius` 32, `grudgeMemorySecondsHigh` 90, `revengeRadiusHigh` 48, `grudgeMemorySecondsMax` 180, `revengeRadiusMax` 64 |
| Reinforcements | When a mob is hit, nearby monsters are alerted; same type without a leader, every type with a leader from stage 3; monsters turn on an attacker they can see, animals only remember it. | Monsters at level 2 and up; level 3 and up raises chance and cap; the age step raises them further to their maxima. Animals at the level at which flee starts (level 1 by default). | Living mobs; a living zombie leader of any type strengthens the alert, and enables mixed groups from `mixedGroupsFromStage`; animals alert same-type without a leader; skipped types are never alerted. | `reinforcementsLevels` [2, 3], `reinforcementRadius` 16, `reinforcementChance` 0.75, `maxReinforcements` 6, `maxReinforcementsHigh` 8, `reinforcementChanceNoLeader` 0.5, `maxReinforcementsNoLeader` 2, `mixedGroupsFromStage` 3, `reinforcementChanceMax` 1.0, `maxReinforcementsMax` 12 |
| Leaders | A vanilla leader zombie (a zombie with the `leader_zombie_bonus` attribute modifier) strengthens alerts, enables mixed groups from stage 3 and plays its ambient sound when the group is alerted, under the alarm sound rules. | The game makes leaders itself; the mod creates the same vanilla leader more often on fresh zombie spawns at level 2 and up on Normal or Hard, never on Easy. A living leader within the reinforcement radius strengthens a monster alert. | Zombies (zombie, husk, drowned, zombie villager); never zombified piglins or animals. | `leaderChance` 0.05, `leaderChanceMax` 0.30, `mixedGroupsFromStage` 3 |
| Retreat | A monster hit while below 35% health turns away from the attacker for up to 50 ticks, clearing its target, preferring a point the attacker cannot see, and cannot retreat again until a cooldown ends. | Level 3 and up; at level 4 and up the cooldown is shorter. | Monsters (`Monster`); skipped types never retreat. | `tryToHide` true, `retreatHealthFraction` 0.35, `retreatDurationTicks` 50, `retreatDistance` 14, `retreatCooldownTicks` 220 |
| Giving up | A monster chasing a target gives up after the chase has lasted its time limit or the target got farther than its distance limit from where the chase started; it clears its target, stops moving, and revenge waits out a cooldown before re-acquiring that attacker. | Level 1 and up; level 3 and up uses the high limits; level 4 and up uses the maximum limits. | Monsters (`Monster`), including vanilla chases; types in `revenge.skippedTypes` are never tracked. | `giveUpSeconds` 30, `giveUpDistance` 48, `giveUpSecondsHigh` 60, `giveUpDistanceHigh` 96, `giveUpSecondsMax` 120, `giveUpDistanceMax` 192, `giveUpCooldownTicks` 100, `giveUpCheckTicks` 20, `giveUpTrackingRadius` 64, `maxTrackedMobs` 32 |
| Alarm calls you can hear | When an animal starts a herd alarm it plays its own vanilla ambient sound; each chain pass plays at most one, from the newly alarmed animal nearest the threat; a leader plays its own ambient sound when it alerts monsters. | Follows the herd alarm and reinforcements; it has no pressure level of its own. | Animals that start or pass on a herd alarm and the leader zombie that alerts a group. | `alarmSounds.enabled` true, `alarmSoundVolume` 1.0, `alarmSoundCooldownTicks` 40 |
| Searching the last-seen position | A monster that loses its target walks to the last position where it saw the target, or a nearby standing point with line of sight to it, then looks around until its search time runs out. It never sets a target itself. | Level 2 and up; level 4 and up uses the longer duration and wider attack-position radius. | Monsters (`Monster`); types in `revenge.skippedTypes` never search, and retreating monsters never search. | `searchLevels` [2, 4], `searchMemorySeconds` 30, `searchDurationTicks` 100, `searchDurationTicksHigh` 200, `searchRadius` 8, `searchRadiusHigh` 12, `searchSpeed` 1.0, `searchRequiresLineOfSight` true, `searchAttackPosition` true |
| Strength in numbers | A monster compares the nearby players it can see with the nearby allies it can see; when outnumbered it clears its target and falls back from the nearest counted player for a short time, without changing attributes. | Level 2 and up (`numbersLevels` [2, 3]); at level 3 and up the advantage falls from 2 to 1, and at level 4 and up any non-skipped monster counts as an ally. Level 1 does nothing. | Monsters (`Monster`); types in `revenge.skippedTypes` never back off and never count as allies; creative and spectator players do not count. | `numbersRadius` 12, `numbersAdvantage` 2, `numbersAdvantageHigh` 1, `numbersBackoffTicks` 60, `numbersBackoffDistance` 10, `numbersBackoffSpeed` 1.1, `numbersCooldownTicks` 100, `numbersCheckTicks` 20, `maxAffectedMobs` 16 |

Exceptions a player will notice:

- Animals flee only from a threat they can see; a wall blocks it.
- A fleeing or retreating mob prefers an escape point its threat cannot see (straight away, then 30, 60 or 90 degrees to either side at the same distance, chosen once at the start); barrier blocks do not count as cover.
- The herd alarm's first ring reaches herd-mates through walls because it checks distance only, but after that it spreads along a chain of same-type animals that can see each other within `herdAlarmHopDistance`, so it stops where a wall or gap breaks line of sight and can otherwise travel any distance.
- An alerted or vengeful monster sets or keeps a target only when it can see the target; creative and spectator players are never targeted.
- An alerted monster that cannot see the attacker only remembers it, and revenge can re-acquire it later.
- A second attacker replaces the first in a mob's memory, and a retreating monster is not re-targeted by revenge.
- A monster that already has a target is not re-targeted by revenge; vanilla's own hurt-by-target reaction keeps working.
- A retreat starts only from a new hit; a monster does not start one later without another hit.
- Giving up ends a chase by clearing the target and stopping navigation after the time or distance limit for the level the chase started at. Revenge does not re-acquire that attacker until `giveUpCooldownTicks` have passed; a new hit restarts the chase and clears the cooldown. A chasing monster is tracked from the players, so a monster far from every player is not seen by the tracker.
- Types in `revenge.skippedTypes` (the Wither, the Warden and the Zombified Piglin by default) are not tracked for giving up either.
- The Wither and the Warden are skipped by default in revenge, reinforcements and retreat (`revenge.skippedTypes` and `retreat.skippedTypes`). The Zombified Piglin is also in `revenge.skippedTypes` by default, because it is neutral and its anger works differently; it is never alerted.
- Leashed animals, animals riding or being ridden, animals in love, and animals already running a vanilla panic or avoid goal are left alone by flee.
- Tamed pets, including tamed horses, ignore their owner.
- A leader is the game's own leader zombie: a zombie (not a zombified piglin) whose `SPAWN_REINFORCEMENTS_CHANCE` attribute has the `leader_zombie_bonus` modifier. The game gives it the vanilla reinforcement chance and health bonus; the mod never names a mob, and a custom name such as `Zombie` never makes a leader. A mob named by an earlier build is an ordinary named mob. On Easy the mod never creates extra leaders, and the game itself never makes a leader below effective difficulty 2.
- A leader counts for any monster within the reinforcement radius, not only its own type. Mixed groups (a hit reaching monsters of every type) need a living leader and world stage `mixedGroupsFromStage` (3 by default).
- Killing a leader stops new alerts it enabled, while mobs already alerted keep their target.
- Alarm sounds share one per-server cooldown of `alarmSoundCooldownTicks` (40 ticks by default) across the leader alert and the herd alarm, so a sound within the cooldown is skipped; `alarmSounds.enabled` false turns off every alarm sound, including the leader's, without changing any behaviour, and a volume of 0 effectively does the same.
- A searching monster walks to the last-seen place and then looks around, but it never sets a target and never walks through a wall; the search ends early when the monster sees the lost target again, gets a new target from any source, dies, leaves the level, starts a retreat, or `search.enabled` is false. A retreating monster never starts a search, and a monster at level 1 never searches.
- The last-seen position is updated while the monster can see its current target on the same bounded tracking pass that keeps the chase times, and on a hit it sees the attacker. With `searchRequiresLineOfSight` false the mob records the target position and treats it as visible through walls; with `searchAttackPosition` false it walks to the exact last-seen block instead of a nearby standing point with line of sight to it.
- A monster is outnumbered only when it can see strictly more players than visible allies plus its advantage; equal is not outnumbered. Creative and spectator players never count, and a wall hides both players and allies. At level 4 and up every non-skipped monster within `numbersRadius` counts as an ally, so mixed groups stand together; types in `revenge.skippedTypes` never back off and never count as allies.
- A backing-off monster has no target and never sets one: it clears its target, stops its navigation and walks away from the nearest counted player at `numbersBackoffSpeed` (no attribute change), re-checking the point each `numbersCheckTicks`. The backoff ends early when it is no longer outnumbered, gets a target (a new hit still targets at once as usual), dies, leaves the level, another behaviour takes over (retreat, search, giving-up cooldown, vanilla panic or avoid goal) or `numbers.enabled` is false. After a backoff ends by its time, `numbersCooldownTicks` must pass before the next one. Revenge's re-acquire pass skips a backing-off monster, while a new hit still targets at once.

## Not implemented

These mechanics are designed in `docs/MECHANICS.md` section 4 but not built yet. The order is the comparison table of section 5, and the default is what section 6 recommends when each is built.

| Mechanic | What it would do | Recommended default when built |
|---|---|---|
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
