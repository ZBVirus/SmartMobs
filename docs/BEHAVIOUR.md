# Smart Mobs: What Mobs Do

Player and server-owner reference for what Smart Mobs changes. The mod changes behaviour only and adds no stats or abilities,
apart from making the vanilla leader zombie more common in older worlds and the creeper breaching mechanic that destroys blocks
(both deliberate design-principles exceptions). [`CONFIG.md`](CONFIG.md) is the option reference; [`ARCHITECTURE.md`](ARCHITECTURE.md) is for developers.

## Difficulty, age step and config

Pressure level is 1 to 4: `min(4, worldStage + placeTier - 1)`. A behaviour reads it from the mob's place and the world's day when it starts and keeps it until it ends.

| World stage | Daylight surface (tier 1) | Caves and night (tier 2) | Nether (tier 3) | End and late game (tier 4) |
|---|---|---|---|---|
| 1 (days 0-7) | 1 | 2 | 3 | 4 |
| 2 (day 8) | 2 | 3 | 4 | 4 |
| 3 (day 24) | 3 | 4 | 4 | 4 |
| 4 (day 48) | 4 | 4 | 4 | 4 |

Tier 1 is the Overworld in daylight with sky light; tier 2 is the Overworld at night or where sky light does not reach
(a thunderstorm counts as night); tier 3 is the Nether; tier 4 is the End plus bastions, ancient cities, trial chambers,
woodland mansions and ocean monuments. A higher tier always wins. World stages start on game days `general.worldStageDays`
(default 8, 24, 48); the day is the Overworld day, so `/time set` changes it.

Past stage 4 the pressure stays 4 while the age step keeps rising:
`ageStep = max(0, worldStage - 1) + floor(max(0, gameDay - 48) / worldAgeStepDays)`, with `general.worldAgeStepDays` 24 by default.
It raises only existing options, up to maxima: the extra leader chance becomes `min(leaderChanceMax, leaderChance * ageStep)`,
and between age steps 3 and 11 (day 240 by default) `grudgeMemorySeconds`, `revengeRadius`, `reinforcementChance` and
`maxReinforcements` grow from high to max 180, 64, 1.0 and 12. The pressure level itself never changes.

Config is `config/smartmobs.json` in the server directory, created with defaults on first start. Every feature has a group
with `enabled` and every number it depends on as an option. Edit and run `smartmobs reload` in the server console or chat (single-player host, or
permission level 2+) to apply without a restart. Invalid values log a warning and fall back to safe values; the server never refuses to start.
Everything is in [`CONFIG.md`](CONFIG.md).

## Decision chances

Every mechanic start decision rolls its chance option once per opportunity; a failed roll means the mechanic does not start and it retries after `general.decisionRetryTicks` (default 60, range 10-400).
The chance options are listed in each entry below. Defaults: `flee.hideChance` 0.85, `retreat.retreatChance` 0.85, `recover.startChance` 0.8,
`search.startChance` 0.85, `patrol.startChance` 0.8, `numbers.backOffChance` 0.75, `numbers.gatherChance` 0.7,
`threat.hesitateChance` 0.6, `threat.backOffChance` 0.75, `kiting.startChance` 0.85, `coverApproach.startChance` 0.8,
`flank.startChance` 0.85, `battleLines.startChance` 0.85, `packHunt.cutOffChance` 0.8, `sunShelter.startChance` 0.9,
`villageShelter.startChance` 0.9, `placeMemory.detourChance` 0.9, `breach.orderChance` 0.9 and `giveUp.giveUpChance` 0.9.
The existing `ambush.ambushChance` 0.25 and `dodge.dodgeChance` 0.35 are unchanged. Meaning and range of each are in [`CONFIG.md`](CONFIG.md).

## Mechanics and features

**Flee.** Passive animals run from a visible remembered attacker, nearby monster, or sprinting or armed player, preferring an escape point the threat cannot see.
Runs: level 1+ (`fleeLevels` [1,3]); default on; chance `flee.hideChance` 0.85. Mobs: `Animal`; fish and squid are excluded.
Defaults: `tryToHide` true, `passiveFleeRadius` 10, `waryPlayerRadius` 7 (high 10), `fleeDistance` 10, `fleeSpeed` 1.25, `minFleeTicks` 30, `fleeStopDistance` 15, `fleeMemoryTicks` 200, `waryOfArmedPlayers` true, `fleeCheckTicks` 20, `maxAffectedAnimals` 16.

**Herd alarm.** When an animal starts to flee, same-type animals nearby flee too even through walls; each alarmed animal later passes the alarm to same-type animals it can see within `herdAlarmHopDistance`.
Runs: level 2+ (`herdAlarmLevels` [2]); default on. Mobs: same-type passive animals, nearest first.
Defaults: `herdAlarmRadius` 12, `herdAlarmHopDistance` 12, `herdAlarmMax` 8, `herdAlarmCooldownTicks` 100.

**Revenge.** A monster remembers the living attacker that hurt it and re-acquires it when it has no target and can see it.
Runs: level 2+ (`revengeLevels` [2,3]); high values at 3 and scaling with age step; default on. Mobs: `Monster`; `revenge.skippedTypes` (Wither, Warden, Zombified Piglin).
Defaults: `grudgeMemorySeconds` 45 (high 90, max 180), `revengeRadius` 32 (high 48, max 64).

**Reinforcements.** A hit alerts nearby monsters: same type without a leader, every type with a leader from world stage 3; monsters turn on a visible attacker, animals only remember it.
Runs: monster level 2+ (`reinforcementsLevels` [2,3]); animals from flee start level (1); default on; chance `reinforcementChance` 0.75 (high 0.9, max 1.0). A living leader strengthens the alert and gates it per leader with `reinforcements.leaderAlertCooldownTicks` 100 (the alarm sound cooldown is separate).
Mobs: living mobs; `revenge.skippedTypes` are never alerted. Defaults: `reinforcementRadius` 16, `maxReinforcements` 6 (high 8, max 12), without leader chance 0.5 and cap 2, `mixedGroupsFromStage` 3.

**Leaders.** A leader zombie is the game's own `Zombie` (not zombified piglin) whose `SPAWN_REINFORCEMENTS_CHANCE` attribute has the `leader_zombie_bonus` modifier; the mod recognises only that modifier and never names a mob.
Runs: recognition always; extra leader roll on fresh zombie spawns at level 2+ on Normal/Hard (never Easy), chance `min(leaderChanceMax, leaderChance * ageStep)`; default on. Mobs: zombies, husks, drowned, zombie villagers; loaded mobs are never rolled again.
Defaults: `leaderChance` 0.05, `leaderChanceMax` 0.30; leaders strengthen alerts, enable mixed groups from `mixedGroupsFromStage` 3, and leaders count for any nearby monster.

**Leader commands.** A leader zombie never takes or keeps a player target and never attacks; it keeps a 10-14 block band from the nearest visible non-creative player and commands from there (moves away closer than 10, follows farther than 14, holds otherwise).
Runs: always while `leader.enabled` true; no pressure gate. Mobs: leader zombies; `revenge.skippedTypes` are never commanded.
Defaults: `leaderKeepDistance` 10, `leaderFollowBand` 4, `leaderSpeed` 1.0, `leaderCheckTicks` 20, `leaderQueryRadius` 32, `maxAffectedLeaders` 8.

**Retreat.** A monster hit while strictly below 35% health turns away from the attacker for up to 50 ticks, clears its target, prefers a hidden point, and waits out a cooldown.
Runs: level 3+ (`retreatLevels` [3,4]); shorter cooldown at level 4; default on; chance `retreat.retreatChance` 0.85. Mobs: `Monster`; `retreat.skippedTypes` (Wither, Warden).
Defaults: `tryToHide` true, `retreatHealthFraction` 0.35, `retreatDurationTicks` 50, `retreatDistance` 14, `retreatSpeed` 1.3, `retreatGiveUpDistance` 28, `retreatCooldownTicks` 220 (high 140).

**Retreating to recover.** After a retreat ends by its duration while health is still below 60%, a wounded monster stays out of sight for up to 200 ticks, no healing is applied, then returns; the retreat cooldown starts when recovery ends.
Runs: level 4 (`recoverLevels` [4]); default on; chance `recover.startChance` 0.8. Mobs: retreated `Monster` (never skipped types).
Defaults: `recoverHealthFraction` 0.6, `recoverMaxTicks` 200, `recoverSafeDistance` 16, `recoverSpeed` 1.0.

**Giving up.** A chasing monster gives up after its time or distance limit, clears its target, stops moving, and revenge waits out a cooldown before re-acquiring that attacker.
Runs: level 1+ base; high limits from level 3 and max limits from level 4 (`giveUpLevels` [3,4]); default on; chance `giveUp.giveUpChance` 0.9. Mobs: `Monster` including vanilla chases; `revenge.skippedTypes` are not tracked.
Defaults: `giveUpSeconds` 30 (high 60, max 120), `giveUpDistance` 48 (high 96, max 192), `giveUpCooldownTicks` 100, `giveUpCheckTicks` 20, `giveUpTrackingRadius` 64, `maxTrackedMobs` 32.

**Alarm sounds.** A mob plays its own vanilla ambient sound when it starts or passes a herd alarm (at most one per chain pass, nearest the threat) or when a leader alerts monsters.
Runs: follows herd alarm and reinforcements; no level gate; default on. Mobs: alarmed animals and alerting leaders.
Defaults: `alarmSounds.enabled` true, `alarmSoundVolume` 1.0, `alarmSoundCooldownTicks` 40 shared across all alarm sounds.

**Danger-aware pathing.** When a mob chooses a run or step destination it skips candidate points at lava, fire, cactus, sweet berry bush or powder snow, or over a drop deeper than `safePathMaxDrop`, falling back to straight away only when every point is dangerous.
Runs: wherever served behaviours choose destinations; no level gate; default on. Mobs: flee, herd alarm, retreat, numbers and threat backoff, kiting, flanking, pack cut-off and leader commands.
Defaults: `safePathing.enabled` true, `safePathMaxDrop` 3.

**Keeping distance.** A ranged monster with a target steps back when the target comes closer than 4 blocks, aiming 12 blocks from the target on the ray away or the next safe angle; it never sets or clears a target.
Runs: level 2+ (`kitingLevels` [2,3]); high max distance 16 at 3; **off by default** (`kiting.enabled` false); chance `kiting.startChance` 0.85. Mobs: `RangedAttackMob`.
Defaults: `rangedMinDistance` 4, `rangedMaxDistance` 12 (high 16), `rangedKiteSpeed` 1.1, `kitingCheckTicks` 20, `maxAffectedArchers` 16.

**Searching the last-seen position.** A monster that loses its target walks to the last-seen position or a nearby standing point with line of sight, then looks around; it never sets a target.
Runs: level 2+ (`searchLevels` [2,4]); high duration and radius at 4; default on; chance `search.startChance` 0.85; does not start while retreating/recovering, waiting, in numbers or threat backoff, or in a giving-up cooldown.
Mobs: `Monster` (not skipped types). Defaults: `searchMemorySeconds` 30, `searchDurationTicks` 100 (high 200), `searchRadius` 8 (high 12), `searchSpeed` 1.0, `searchRequiresLineOfSight` true, `searchAttackPosition` true.

**Patrolling the last-seen area.** After a search ends not found, a monster walks between waypoints around the same last-seen position, pausing and looking around, and never sets a target.
Runs: level 3+ (`patrolLevels` [3,4]); high duration and radius at 4; default on; chance `patrol.startChance` 0.8. Mobs: `Monster` (not skipped, not retreating, backing off or in a giving-up cooldown).
Defaults: `patrolRadius` 8 (high 12), `patrolPoints` 3, `patrolDurationTicks` 200 (high 400), `patrolSpeed` 1.0, `patrolWaypointPauseTicks` 20, `patrolCooldownTicks` 200.

**Strength in numbers.** A monster that sees more players than visible allies backs off; melee monsters and creepers also hold at `numbersHoldDistance` 6 and wait for allies to gather before attacking together, while ranged monsters never wait.
Runs: backoff level 2+ (`numbersLevels` [2,3]); gathering level 2+ (`numbersGatherLevels` [2,4], `numbersGatherEnabled` true); default on; chances `numbers.backOffChance` 0.75 and `numbers.gatherChance` 0.7. Mobs: `Monster`; skipped types never count or wait; only non-ranged monsters wait.
Defaults: `numbersRadius` 12, `numbersAdvantage` 2 (high 1), `numbersBackoffTicks` 60, `numbersBackoffDistance` 10, `numbersBackoffSpeed` 1.1, `numbersCooldownTicks` 100, `numbersCheckTicks` 20, `maxAffectedMobs` 16, `numbersGatherRadius` 12, group size 3 (high 4), `numbersGatherLeaderBonus` 2, wait 80 (high 120) ticks, `numbersHoldDistance` 6.

**Place memory.** Deaths of the same mob type in one spot build a session-only danger spot; monsters of that type detour around it through a tangent waypoint instead of walking through it.
Runs: level 2+ (`placeMemoryLevels` [2,4]); high radius and decay at 4; default on; chance `placeMemory.detourChance` 0.9. Mobs: any `Mob` death records; `Monster` detours; skipped types are ignored.
Defaults: `placeMemoryRadius` 8 (high 12), `placeMemoryDecaySeconds` 300 (high 600), `placeMemoryThreshold` 3, `placeMemoryCheckTicks` 20, `placeMemoryCheckRadius` 16, `placeMemorySpeed` 1.0, `placeMemoryDetourTicks` 100, `maxRememberedSpots` 256, `maxAffectedMonsters` 16.

**Front and back line.** Ranged monsters hold a point behind the nearest melee ally sharing their target while melee monsters bunch around the group's centre; the formation belongs to a nearby living leader zombie and yields to vanilla attack.
Runs: level 2+ (`battleLinesLevels` [2,3]); high standoff and leader radius at 3; default on; chance `battleLines.startChance` 0.85. Mobs: `Monster` with a target (ranged `RangedAttackMob`; not skipped).
Defaults: `leaderRadius` 16 (high 24), `rangedStandoffDistance` 8 (high 12), `maxLineAllies` 4, `meleeCohesionEnabled` true, `cohesionRadius` 6, `battleLinesRadius` 24, `battleLinesSpeed` 1.1, `battleLinesCheckTicks` 20, `maxAffectedMonsters` 16.

**Flanking and encircling.** Monsters sharing a target with a nearby living leader zombie take distinct approach angles around it (straight, then 90, 45, 135 degrees on alternating sides), aiming 2.5 blocks from the target.
Runs: level 2+ (`flankLevels` [2,3]); high leader radius and cap at 3; default on; chance `flank.startChance` 0.85. Mobs: any `Monster` sharing the target within `flankRadius` (not skipped).
Defaults: `flankLeaderRadius` 16 (high 24), `flankRadius` 12, `flankAngleSpread` 180, `maxFlankers` 6 (high 8), `flankSpeed` 1.1, `flankCheckTicks` 20, `flankQueryRadius` 24, `maxAffectedMonsters` 16.

**Pack hunting.** Wild wolves, foxes and hoglins sharing a small prey target form a pack; the hunter nearest the prey runs to a cut-off point on the far side from the nearest pack-mate while the others chase normally.
Runs: level 2+ (`packHuntLevels` [2,3]); high radius and cap at 3; default on; chance `packHunt.cutOffChance` 0.8. Mobs: wild wolves, foxes, hoglins; prey in `packHuntPreyTypes` (sheep, rabbit, chicken); tamed wolves never join.
Defaults: `packHuntRadius` 16 (high 20), `packHuntMax` 4 (high 6), `packHuntSpeed` 1.1, `packHuntInterceptDistance` 4, `packHuntCheckTicks` 20, `packHuntQueryRadius` 24, `maxAffectedHunters` 16.

**Villagers run to the nearest iron golem.** A panicking villager runs to a point about two blocks from the nearest living iron golem in range and stays near it for up to 200 ticks; the golem is never changed.
Runs: level 2+ (`villageShelterLevels` [2,3]); high search radius at 3; default on; chance `villageShelter.startChance` 0.9. Mobs: panicking `Villager` (recently hurt or hostile mob nearby).
Defaults: `golemSearchRadius` 24 (high 32), `villagerShelterDuration` 200, `villagerShelterCooldownTicks` 100, `villagerRunSpeed` 1.2, `villageShelterCheckTicks` 20, `maxAffectedVillagers` 16.

**Threat assessment.** A monster with a visible target weighs the opponent's armour, weapon and health against its own health and nearby allies, then hesitates or backs off if the opponent is clearly stronger.
Runs: level 3+ (`threatLevels` [3,4]); **off by default** (`threat.enabled` false); chances `threat.hesitateChance` 0.6 and `threat.backOffChance` 0.75. Mobs: `Monster` (not skipped).
Defaults: `threatArmourWeight` 0.5, `threatAllyWeight` 0.5, `threatBackOffMargin` 1.0, `threatHesitationTicks` 40, `threatBackOffTicks` 60, `threatBackOffDistance` 10, `threatCooldownTicks` 100, `threatAllyRadius` 12, `threatAssessRadius` 12 (high 16), `threatCheckTicks` 20, `maxAssessedMonsters` 16.

**Shelter from sunlight.** Undead that would burn in daylight walk to the nearest sampled shaded or water standing point and stop there; the run ends when the sun no longer burns them.
Runs: level 2+ (`sunShelterLevels` [2,3]); high radius at 3; default on; chance `sunShelter.startChance` 0.9. Mobs: day-burning undead (`BURN_IN_DAYLIGHT`; not skipped).
Defaults: `sunShelterRadius` 8 (high 12), `sunShelterSearchTicks` 40, `sunShelterSpeed` 1.1, `sunShelterCooldownTicks` 60, `maxAffectedSunMobs` 16.

**Hide and ambush.** A creeper targeting a player at 6-16 blocks may stalk: it holds and slips to cover while watched, creeps toward a point behind the player or from cover when unwatched, and returns to vanilla within 3 blocks.
Runs: level 3+ (`ambushLevels` [3,4]); **off by default** (`ambush.enabled` false); roll `ambush.ambushChance` 0.25 (high 0.5 at level 4). Mobs: `Creeper` with a player target (not skipped).
Defaults: `ambushMinDistance` 6, `ambushMaxDistance` 16, `ambushWaitTicks` 100, `ambushCooldownTicks` 200, `ambushRepositionRadius` 6 (high 8), `ambushSpeed` 1.0, `ambushCheckTicks` 20, `maxAffectedCreepers` 8.

**Advancing under cover.** A monster with a target walks to the nearest safe hidden waypoint around itself, prefers cover at both feet and eye height, re-evaluates each pass and breaks cover to attack when close.
Runs: level 2+ (`coverLevels` [2,4]); high radius at 4; **off by default** (`coverApproach.enabled` false); chance `coverApproach.startChance` 0.8. Mobs: `Monster` (not skipped).
Defaults: `coverSearchRadius` 8 (high 12), `coverMinDistance` 4, `coverMaxDetour` 12, `coverSpeed` 1.1, `coverCheckTicks` 20, `coverQueryRadius` 24, `coverStallTicks` 40, `coverCooldownTicks` 100, `maxAffectedMonsters` 16.

**Dodging projectiles.** A monster targeted by an arrow, spectral arrow or trident sidesteps 2.5 blocks perpendicular to the predicted projectile when its roll succeeds and a safe side exists; it never changes the projectile or target.
Runs: level 2+ (`dodgeLevels` [2,3]); high chance and radius at 3; **off by default** (`dodge.enabled` false); roll `dodge.dodgeChance` 0.35 (high 0.5). Mobs: `Monster` (not skipped).
Defaults: `dodgeRadius` 3 (high 4), `dodgeDistance` 2.5, `dodgeSpeed` 1.3, `dodgeLookaheadTicks` 5, `dodgeCooldownTicks` 40, `dodgeCheckTicks` 5, `dodgeQueryRadius` 16, `maxProjectiles` 32, `maxDodgingMobs` 8.

**Mobbing: breaching obstacles.** A creeper in a group with a leader walks to a breakable obstacle on the line to the player or last-seen position and starts its own vanilla fuse, opening a hole; **it destroys blocks**, is on by default at the owner's request, and stops when `mobGriefing` is false.
Runs: level 2+ (`breachLevels` [2,3]); high leader radius, raycast and blast resistance at 3; default on (`breach.enabled` true); chance `breach.orderChance` 0.9.
Mobs: `Creeper` with a player target, a living leader within `breachLeaderRadius`, and at least `breachMinGroup` 3 non-skipped monsters sharing the target within `breachGroupRadius` 8; skipped types never breach, count or lead.
Defaults: `breachLeaderRadius` 16 (high 24), `breachMinGroup` 3, `breachGroupRadius` 8, `breachRadius` 6 (high 8), `breachMaxBlastResistance` 3.0 (high 6.0), `breachSpeed` 1.1, `breachCheckTicks` 20, `breachQueryRadius` 24, `maxAffectedCreepers` 8, `breachLastSeenSeconds` 30.

## Notable rules

- Animals flee only from a threat they can see; walls block it. Tamed pets ignore their owner; leashed, ridden, in-love and already-panicking animals are left alone.
- Hiding prefers straight away then 30, 60 or 90 degrees to either side at the same distance, chosen once; barrier blocks never count as cover.
- Danger-aware pathing checks only each candidate's destination column (never the whole path), reads at most `safePathMaxDrop + 1` blocks down, and treats an unloaded chunk as safe without loading it.
- The herd alarm's first ring crosses walls by distance; later passes chain only same-type animals that can see each other within `herdAlarmHopDistance`, one hop per pass, capped and cooled down.
- Alerted or vengeful monsters target only visible attackers; creative and spectator players are never targeted; an unseen attacker is only remembered for later re-acquisition.
- A monster with a target is not re-targeted by revenge; a second attacker replaces the first; retreating, recovering, backing off, hesitating, waiting, searching, patrolling, breaching and other steered states are skipped by re-acquire, but a new hit reacts at once.
- `revenge.skippedTypes` are skipped by the mechanics that reuse it; `retreat.skippedTypes` governs retreat. The default revenge list is the Wither, Warden and Zombified Piglin; retreat skips the Wither and Warden.
- A retreat starts only from a new hit. Recovery starts only when a retreat ended by its full duration with health still below 60% at kept level 4; no healing is applied and the retreat cooldown starts after recovery.
- Giving up tracks chases near players; a new hit restarts the chase and clears the cooldown; skipped types are never tracked. Revenge does not re-acquire during the cooldown.
- A leader is recognised only by the `leader_zombie_bonus` modifier; names never make a leader, Easy never gets mod-made leaders, and loaded mobs are never rolled again. The extra roll needs level 2+ on Normal or Hard.
- `reinforcements.leaderAlertCooldownTicks` gates the alert itself per leader; the alarm sound cooldown is separate, so a leader on alert cooldown alerts nobody and plays no sound.
- A leader never takes or keeps a player target in revenge or reinforcements and never attacks. Killing a leader stops new alerts, flanking, formation, breaching and gather bonuses it enabled; already-alerted mobs keep their target.
- All alarm sounds share one cooldown and master switch; `alarmSoundVolume` 0 mutes them; a leader on alert cooldown plays nothing.
- Search and patrol never set a target. A retreating or recovering monster never starts a search, and a search does not start during numbers or threat assessment backoff/hesitation or a gathering wait. A patrol starts only after a search ends not found.
- Strength in numbers counts only visible players and visible allies; equal is not outnumbered; creative and spectator players never count; at level 4 any non-skipped monster counts as an ally. A waiting monster clears its target, holds at 6 blocks, is not counted as an ally, and never searches, is chased, backs off or assesses during the wait.
- Place memory is session-only (nothing written to disk). A spot needs 3 deaths of that type in radius and decays; at most 256 spots are kept, oldest evicted first. Detours never set a target, and other destination choices skip active spots.
- Formation needs a living leader and a shared target, takes up to 4 nearest allies of each kind, and yields while the vanilla ranged attack is drawing or charging. Melee cohesion steers only outside 2.5 blocks.
- Flanking needs a living leader; if an approach point is dangerous the next angle is tried, and if none is safe the monster is not steered that pass. Killing or moving the leader away stops all flanking of that group.
- Pack hunting needs no leader: at least two same-type wild hunters sharing the prey within the pack radius. Tamed wolves never join; the mod never gives a hunter a new target; a dangerous cut-off point tries the next of four candidates.
- Villagers run only while panicking in the vanilla sense and a living iron golem is in range. The move uses the brain walk target; the golem is unchanged; a timed-out run has a cooldown.
- Threat assessment needs a visible target inside `threatAssessRadius` (12, high 16).
  Opponent score = `armourPoints / 20 * threatArmourWeight + weaponScore + (1 - healthFraction) * 0.5`
  (weapon 1.0 sword/axe, 0.6 bow/crossbow/trident, 0.2 other);
  own score = `0.5 + min(allies, 6) * threatAllyWeight + healthFraction * 0.5`; margin = opponent - own + 0.5 at level 4+.
  Margin 0 to `threatBackOffMargin` waits, above backs off, otherwise attacks. Skipped types never assess or count.
- Sheltering undead check 16 angles on 3 rings at their own height (at most 48 samples); a roof or pond off the sample is missed. No blocks are placed or broken; a hit from a living attacker ends shelter; vanilla sun flee still works.
- Advancing under cover uses up to 16 candidates that must pass danger-aware checks, avoid place memory, add at most 12 blocks of detour and be hidden at eye height (feet height preferred). A stalled waypoint is dropped and cooldown applies; cover breaks when close or in melee range.
- Ambush rolls once per creeper and target. Watching means the game look cone (dot > 0.75) plus a block raycast; while watched the creeper holds and slips to cover once per episode, up to 100 ticks; unwatched it approaches behind the player or from hidden cover and returns to vanilla inside 3 blocks. Vanilla MOVE goals are suspended only during the episode; the fuse is never triggered or extended.
- Dodging rolls once per projectile, tries the left then right side, and only moves if a side is safe. It never changes a projectile, target, stat or sound; cooldown 40 ticks applies.
- A breaching creeper targets the player's current position when any monster targeting that player can see them,
  otherwise the freshest last-seen position younger than 30 seconds. The obstacle is the first collidable block on the ray
  up to `breachRadius`; it must have blast resistance at most `breachMaxBlastResistance` (3.0, high 6.0) and not be air,
  liquid, bedrock, barrier, a block entity, the block the creeper is in or the block under the target. The mod starts only
  the creeper's own vanilla fuse and never changes fuse or explosion power; a creeper already swelling is not stopped.
  While breaching, other behaviours do not steer it. If the leader, group, target or obstacle condition is lost before the
  fuse starts, steering stops. `mobGriefing` false disables breaching.
- A leader command pass clears the target, picks the nearest visible non-creative, non-spectator player within `leaderQueryRadius`, holds and looks inside the keep band, and uses the shared safe-destination candidate order when moving. It yields while another behaviour steers the leader and has no pressure-level gate.
- Debug output: set `debug.enabled` true to see one `[Smart Mobs]` line per notable decision in nearby chat (`debug.chatRadius`, default 32) and in the server log at INFO, with a shared `debug.chatCooldownTicks` (20) anti-spam cooldown and an optional `debug.mechanics` filter; off by default and changes no behaviour.

## Not implemented

Only **Parents defend young** is not planned. It would give passive mobs a new attack when a baby is hit, breaking the behaviour-only rule (rule 1 of [`DESIGN-PRINCIPLES.md`](DESIGN-PRINCIPLES.md)). Every other graded mechanic in [`MECHANICS.md`](MECHANICS.md) is implemented; breaching is implemented and on by default.
