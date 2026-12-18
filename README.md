# Smart Mobs

Smart Mobs is a server-side Fabric mod for Minecraft 26.3 that makes mob behaviour more deliberate. Mobs remember who hurt them, call for help, break off when badly hurt, and animals avoid danger. The target is vanilla plus: behaviour a player can read and predict.

## What it is, and what it is not

It is:

- a mod for dedicated servers. Players join with an unmodified client.
- a set of small changes to how vanilla mobs choose a target, move and react.
- configured per mechanic in `config/smartmobs.json`. Every mechanic can be switched off, and every number it depends on can be changed.

It is not:

- a combat overhaul. Damage, armour, weapons and mob stats stay as they are in vanilla.
- a client mod. There is nothing to install on the player's side.
- a content mod. It adds no blocks, items, mobs or dimensions.
- a stat or ability change. It does not change mob stats or grant new abilities, with one documented exception: the mod creates the game's own leader zombie more often in older worlds by applying the same vanilla modifiers the game applies (rule 1 of the design principles).

## Balance intent

The mod should not make the game too easy or too hard. Difficulty has two axes that combine into one pressure level from 1 to 4: the place where the mob is (daylight surface, caves and night, the Nether, the End and late game) and the age of the world in game days, which raises the level everywhere. A new world on the daylight surface is level 1, where only behaviour close to vanilla runs, such as flee, and every mechanic states what it does at each level and why it makes sense there and then. The rules a mechanic must follow, including the difficulty model, are in [`docs/DESIGN-PRINCIPLES.md`](docs/DESIGN-PRINCIPLES.md).

## Current state

Smart Mobs is pre-release. It builds, its unit tests pass and a real dedicated server starts with it loaded; that server creates `config/smartmobs.json`, keeps one memory record for each mob a mechanic asks about, and computes each mob's pressure level from its place and the world's game day and age step. Nothing has been playtested yet.

Implemented mechanics:

- Core: flee, herd alarm, revenge, reinforcements and leaders, retreat and recovery, giving up, alarm calls.
- Decision and information: searching, patrolling, strength in numbers (backing off and gathering groups before the attack), threat assessment, place memory, shelter from sunlight, villagers running to golems.
- Movement and formation: danger-aware pathing, hiding, keeping distance, advancing under cover, hide and ambush, dodging projectiles, front and back line, flanking, pack hunting, mobbing: breaching obstacles, and leader commands from a distance (a leader never targets or attacks a player, keeps a 10 to 14 block band from the nearest visible player, and has its own alert cooldown).

Threat assessment, keeping distance, advancing under cover, hide and ambush and dodging projectiles are off by default; every mechanic can be switched off in the config. Mobbing: breaching obstacles is on by default by the owner's request; it destroys blocks and can be switched off. [`docs/BEHAVIOUR.md`](docs/BEHAVIOUR.md) gives what each mob does, the levels it runs at and its defaults, and [`docs/MECHANICS.md`](docs/MECHANICS.md) holds the design and grades.

### Revenge

The `revenge` package implements the mechanic described in [MECHANICS.md 3.1](docs/MECHANICS.md#31-revenge). When a living mob takes damage from a living attacker (the direct attacker or the shooter of a projectile), its memory stores the attacker, the game time and the last position where it saw the attacker if it can see it. This recording happens for every living mob, animals included, because flee uses the remembered attacker and reinforcements alert animals. Only monsters take a grudge, and only at pressure level 2 or higher; `skippedTypes` leaves the Wither, the Warden and the Zombified Piglin alone by default, and a listed mob never takes a grudge. The level is taken when the mob is hit and kept until the grudge ends, together with the world's age step: levels below the second entry of `revengeLevels` use `grudgeMemorySeconds` and `revengeRadius`, and the second entry and up use `grudgeMemorySecondsHigh` and `revengeRadiusHigh`, growing with the age step toward `grudgeMemorySecondsMax` (180) and `revengeRadiusMax` (64) between age steps 3 and 11. A second attacker replaces the first.

On the hit the mob sets the attacker as its target at once if it has no target, is not retreating (a recovering mob counts as retreating for the re-acquire pass but a new hit still reacts at once), the attacker is a valid target (alive, present in the same level, allowed by vanilla's `canAttack` check, and not a creative or spectator player; in Minecraft 26.3 `canAttack` rejects spectators and a normal creative player through the player's invulnerable ability, and the mod also checks the player's game mode explicitly so the rule does not depend on that ability) and the mob can see the attacker. Re-acquiring uses the same validity, requires line of sight, skips a mob that is retreating or recovering or backing off, and runs only when the mob has no target and the attacker is within the radius; vanilla's hurt-by-target goal keeps working and a mob that already has a target is not re-targeted. Revenge checks line of sight before every re-target, so it does not track a player through walls, and it changes behaviour only: no attributes, sounds or abilities.

To avoid a scan of loaded mobs, the damage event records the mob in a per-server set of grudge holders and the interval pass checks only that set every `general.tickIntervalTicks`. A mob leaves the set when the grudge expires at exactly its memory time, when a later hit does not qualify, when it leaves the level or when the server stops. Cost, worst case: the set is bounded by the number of monsters damaged in the last grudge memory time (90 seconds by default), and each interval checks those entries with at most one entity lookup and one line-of-sight check each. A damaging hit costs one memory lookup and one line-of-sight check. The revenge options are documented in [docs/CONFIG.md](docs/CONFIG.md#revenge).

### Reinforcements and leaders

The `reinforcements` package implements the mechanic described in [MECHANICS.md 3.2](docs/MECHANICS.md#32-reinforcements). On the same whole-damage hit that revenge handles, a living mob hit by a living attacker (the direct attacker or a projectile shooter) alerts living mobs within `reinforcementRadius` of it. The pressure level and the world's age step and stage are taken at the hit from the victim. Monsters do nothing at level 1. At level 2 and above, same-type monsters are alerted even without a leader, with `reinforcementChanceNoLeader` (0.5) and up to `maxReinforcementsNoLeader` (2) responders. A living leader within the radius strengthens the alert to `reinforcementChance` (0.75) and `maxReinforcements` (6), and at the second entry of `reinforcementsLevels` and above the high values apply, growing with the age step toward `reinforcementChanceMax` (1.0) and `maxReinforcementsMax` (12). From world stage `mixedGroupsFromStage` (3) and with a leader within the radius, the alert reaches monsters of every type within the radius, not only the same type. Animals alert at the first entry of `fleeLevels` (1 by default) and above, stay same-type and need no leader. Each candidate is shuffled and gets its own roll against the chance, up to the cap. A type listed in `revenge.skippedTypes` is never alerted and never alerts others; the default adds `minecraft:zombified_piglin`.

An alerted monster with no target, a valid attacker (the same rule as revenge, including no creative or spectator players) and line of sight targets the attacker at once; otherwise it only records the attacker and the attacker's position in its memory. An alerted monster is also registered with revenge's grudge set, keeping the age step taken at the hit, so revenge can re-acquire the attacker when it sees it later. Animals only record the attacker and flee does the rest. An alert never starts another alert, so there is no chain reaction. When at least one monster is alerted, the nearest living leader within the radius plays its own vanilla ambient sound at `alarmSounds.alarmSoundVolume` when `alarmSounds.enabled` is on and the shared `alarmSounds.alarmSoundCooldownTicks` allows it; no new sound is added. The same shared cooldown and master switch also cover the herd alarm sounds described under alarm sounds below. Killing a leader stops it enabling new alerts, while mobs already alerted keep their target.

A leader is the game's own leader zombie: a `Zombie` that is not a `ZombifiedPiglin` and whose `SPAWN_REINFORCEMENTS_CHANCE` attribute has the `minecraft:leader_zombie_bonus` modifier. The game adds that modifier, and a max health modifier of the same id, when its own roll makes a leader; the modifiers are saved with the mob. The mod recognises a leader only by that modifier and never names a mob; a custom name, such as a player naming a zombie "Zombie", does not make a leader, and a mob named by an earlier build is an ordinary named mob. As the exception to rule 1 in the design principles, the mod makes the same vanilla leader more often in older worlds: when a zombie (including a husk, drowned or zombie villager) spawns fresh at the first entry of `reinforcementsLevels` or above, on Normal or Hard difficulty (never on Easy), and the game did not already make it a leader, the mod rolls `min(leaderChanceMax, leaderChance * ageStep)` with `leaderChance` 0.05 and `leaderChanceMax` 0.30. On success it applies the same two attribute modifiers with the same id and random ranges, sets door breaking and sets health to the maximum. A new world has age step 0 and gets only the leaders the game makes; a mob loaded from disk is never rolled again. Only zombies can be leaders, so a zombie leader counts for any monster within the radius. Animals never have leaders.

Cost, worst case: one bounded entity query per damaging hit from a living attacker, a box of `reinforcementRadius` around the victim over living mobs of every type; the leader check and the candidates are folded into the same query. At most the applicable cap are alerted (at most `maxReinforcementsMax` at the strongest and oldest step), each with one memory update and, for monsters, one line-of-sight and validity check. There is no per-tick work. The extra leader roll runs only when a fresh zombie is added, with no entity query. The reinforcement options are documented in [docs/CONFIG.md](docs/CONFIG.md#reinforcements).

### Retreat

The `retreat` package runs the mechanic described in [MECHANICS.md 3.3](docs/MECHANICS.md#33-retreat). A monster (`Monster`) that takes damage from a living attacker (directly or by a projectile they shot) while strictly below `retreatHealthFraction` of its health, at pressure level 3 or higher (the first entry of `retreatLevels`) and past its retreat cooldown, retreats from that attacker. The attacker that landed the hit is used as the threat, not the monster's current target; the current target is cleared when the retreat starts and cleared again on each check. The monster moves through its own navigation to a point `retreatDistance` blocks from the threat at the `retreatSpeed` multiplier; when `retreat.tryToHide` is on (the default), it picks the first of seven points at that distance around the threat (straight away, then 30, 60 and 90 degrees to either side) that the threat cannot see, falling back to straight away when none is hidden, and keeps that point for the retreat. Barrier blocks never count as cover. No attribute is changed and no sound is played. The retreat ends after `retreatDurationTicks`, when the threat is farther than `retreatGiveUpDistance`, when the monster or the threat dies, when the monster leaves the level, or when the mechanic is switched off. After it ends, the cooldown is `retreatCooldownTicks` at the base level and `retreatCooldownTicksHigh` at the second `retreatLevels` entry; the level is taken when the retreat starts and kept until it ends. Nothing happens at pressure levels 1 and 2. Types in `retreat.skippedTypes` (the Wither and the Warden by default) never retreat. Its reason is the surroundings and the world's age: caves, the Nether and the End give a wounded monster somewhere to go, and on the daylight surface only hardened monsters of an old world break off. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#retreat).

Retreat is event-driven and adds no goals to mobs. It starts from the damage event and keeps a per-server set of the monsters that are retreating, checked every `general.tickIntervalTicks`: each check clears the target again, resolves the stored threat by UUID and updates the navigation path. The package also exposes `RetreatManager.isRetreating(LivingEntity)`, a single map lookup that revenge uses before hit targeting and before re-acquiring an attacker, so revenge does not re-target a retreating monster. Cost, worst case: no entity query at all; one map lookup and one record write per damage event to a monster, at most one pressure-level read per damaging monster per `levelRefreshTicks`, and one check per retreating monster per `tickIntervalTicks` that only updates its path and looks up its threat by UUID. The cost grows with hits and retreating monsters, not with loaded monsters. A retreat start adds at most seven block-collider raycasts when `retreat.tryToHide` is on, and none when it is off or on later ticks. A retreat start also runs the shared danger-aware pathing check described below when `safePathing.enabled` is on: it skips a candidate at lava, fire, cactus, sweet berry bush, powder snow or over a drop deeper than `safePathMaxDrop`, keeping the hiding preference among safe candidates and falling back to straight away only when every candidate is dangerous. The check covers the destination only, so the path can still cross a hazard.

The same `retreat` package implements the retreating-to-recover extension described in [MECHANICS.md 4.5](docs/MECHANICS.md#45-retreating-to-recover). When a retreat ends by its duration (not because the threat got too far, the monster died or left, or the mechanic was off), the monster's health is still strictly below `recoverHealthFraction` (0.6) and the pressure level kept from the retreat start is at `recoverLevels` ([4]) or above, the monster enters recovery instead of returning at once. Its target stays cleared. If the threat can see it at the moment recovery starts, it moves once through its own navigation at the `recoverSpeed` multiplier (1.0, no attribute change) to the best safe point from the existing hiding candidates around the threat at `retreatDistance`, using the shared hiding and danger-aware helpers; if the threat cannot see it, it holds position and does not move. Recovery lasts at most `recoverMaxTicks` (200) on the same interval pass and ends early when the threat is farther than `recoverSafeDistance` (16) or gone, when a new hit from a living attacker lands (which restarts the normal reaction, and a new retreat may start if its cooldown allows), when the monster dies or leaves the level, or when `recover.enabled` or retreat is off. No healing is applied and no stat or effect is changed. The retreat cooldown starts when recovery ends, so the total wait is the retreat duration plus recovery and recoveries cannot chain without a new hit. While recovering the monster is not re-acquired by revenge and search, patrol and backoff do not move it; `RetreatManager.isRetreating` covers recovery for those checks, while a new hit still reacts at once. Cost: the recovering set is a small per-server map checked on `tickIntervalTicks`, with one map lookup and one entity lookup per recovering mob, at most one line-of-sight check and a few destination block reads once at the start, no scan of loaded mobs and no per-tick work. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#retreating-to-recover).

### Flee

The `flee` package runs the first mechanic, described in [MECHANICS.md 3.4](docs/MECHANICS.md#34-flee). Passive animals (`Animal`) flee from a threat they can see: a remembered attacker within `passiveFleeRadius`, the nearest monster within `passiveFleeRadius`, or a player within `waryPlayerRadius` who is sprinting or holding a sword or axe in the main hand. Leashed animals, animals riding or being ridden, and animals in love are skipped, a tamed animal does not treat its owner as a threat (tamed horses as well as `TamableAnimal`), and an animal whose vanilla panic or avoid goal is already running is left alone. The escape point is `fleeDistance` blocks from the threat (or one block further from the threat when the animal is already at least that far away); when `flee.tryToHide` is on (the default), the animal picks the first of seven points at that distance around the threat (straight away, then 30, 60 and 90 degrees to either side) that the threat cannot see, falling back to straight away when none is hidden, and keeps that point for the flee. Barrier blocks never count as cover, and alarmed animals use the same rule for the threat position they were given. The animal is moved through its own navigation at the `fleeSpeed` multiplier; no attribute is changed. The escape point also goes through the shared danger-aware pathing check described below when `safePathing.enabled` is on: a dangerous candidate is skipped and the next safe one in the existing order is tried, keeping the hiding preference among safe candidates, with straight away kept only when every candidate is dangerous. The only sound a flee can cause is the herd alarm sound of section 4.18 when the herd alarm starts. A flee lasts at least `minFleeTicks`, keeps going while a visible threat stays within `fleeStopDistance`, and stops when the threat is farther away. Level 1 and up is the base behaviour and level 3 and up uses `waryPlayerRadiusHigh`.

To keep the cost bounded and survive chunk unloads, the mechanic adds no goals to mobs. On every `fleeCheckTicks` it works from the players: for each player it queries the animals in a bounded box around the player and evaluates the nearest up to `maxAffectedAnimals`, and animals that are already fleeing are re-evaluated from a small active set on the same interval. Each evaluated animal queries monsters and players in its trigger radius (or the stop distance while fleeing) and checks line of sight with vanilla's `hasLineOfSight`. The level is taken when a flee starts and kept until it ends. A flee start adds at most seven block-collider raycasts when `flee.tryToHide` is on, and none when it is off or on later checks. When `safePathing.enabled` is on, a flee start also checks at most seven candidate destinations with at most `2 + safePathMaxDrop + 1` block reads each (6 reads per candidate and 42 per start at the default drop limit 3); with it off no block is read. The worst case is one bounded animal query per player per interval, with at most `maxAffectedAnimals` evaluations and one bounded monster and player query per evaluation; the cost grows with the number of players and the animals near them, not with the number of loaded animals. The flee options are documented in [docs/CONFIG.md](docs/CONFIG.md#flee).

### Herd alarm

The `herdAlarm` group adds the mechanic described in [MECHANICS.md 4.8](docs/MECHANICS.md#48-animals-spread-the-alarm). When an animal starts to flee (a START, not a continuation), the animals of the same entity type within `herdAlarmRadius` of it are alarmed, even through walls, because the first ring is a signal from a herd-mate and checks distance only. At most `herdAlarmMax` are alarmed per ring, nearest first. Animals already fleeing, leashed, riding or ridden, in love, running a vanilla panic or avoid goal, or still inside their `herdAlarmCooldownTicks` cooldown are left alone. On the next flee check pass after an animal was alarmed, it passes the alarm on to same-type animals it can see (eye-to-eye vanilla raycast) within `herdAlarmHopDistance`, at most `herdAlarmMax` nearest first. Each newly alarmed animal does the same on the following pass, so the alarm can travel any distance along a chain of animals that can see each other and stops at a gap; animals alarmed in the same pass never chain in that pass. An animal can be alarmed at most once per cooldown, which with the active set prevents loops and re-triggering, and an alarmed animal never starts a new distance-only ring. An alarmed animal flees from the threat position of the animal that alarmed it, with the same escape point and stop rules as a normal flee (including the `flee.tryToHide` choice, using at most seven block-collider raycasts per alarmed animal start, and the danger-aware pathing check at most seven candidates with at most `2 + safePathMaxDrop + 1` block reads each when `safePathing.enabled` is on), and keeps the pressure level of the animal that saw the threat. The alarm runs at the pressure levels of `herdAlarmLevels` (2 and up by default), with the herd as its in-world reason. As feedback, the animal that saw the threat plays its own vanilla ambient sound when the alarm starts, and each chain pass plays at most one sound from the newly alarmed animal nearest the threat, gated by the shared alarm sound cooldown and master switch. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#herd-alarm).

Cost, worst case: one bounded entity query of `herdAlarmRadius` per flee start, affecting at most `herdAlarmMax` animals; plus one bounded entity query of `herdAlarmHopDistance` and at most `herdAlarmMax` line-of-sight raycasts per animal that was alarmed in the previous pass, alarming at most `herdAlarmMax` visible animals. A pass can start at most `maxAffectedAnimals` new flees per player, so the worst case in a large herd is at most `maxAffectedAnimals` ring queries per player plus one query and `herdAlarmMax` raycasts for each animal alarmed in the previous pass (at most `maxAffectedAnimals` new alarms per player per pass, plus the previous pass's chain), each affecting at most `herdAlarmMax` animals. At most one sound event per alarm start or chain pass is added, gated by the shared sound cooldown. Danger-aware pathing adds at most seven candidate block-column reads per alarmed animal start and none per pass. There is no per-tick work.

### Alarm sounds

The `alarm` package implements the feedback mechanic described in [MECHANICS.md 4.18](docs/MECHANICS.md#418-alarm-calls-you-can-hear). No new sound file is added: the mod plays the mob's own vanilla ambient sound from the mob's position through the vanilla sound call, so vanilla clients hear it with no client install. When an animal starts a herd alarm, the animal that saw the threat plays its sound; on each chain pass at most one sound plays, from the newly alarmed animal nearest the threat; when reinforcements alert monsters and a living leader is present, the leader plays its sound. The volume is `alarmSoundVolume` (default 1.0, range 0.0 to 4.0); a volume of 0 effectively turns the sound off. One shared per-server cooldown of `alarmSoundCooldownTicks` (default 40, range 1 to 400) gates every alarm sound together, leader alert and herd alarm alike, so a sound fewer ticks after any other alarm sound is skipped. `alarmSounds.enabled` (default true) is the master switch: when false no alarm sound plays, including the leader's, and no behaviour changes. The mechanic has no pressure level of its own because it is feedback for the behaviours that trigger it. It changes no stat or ability, adds no queries and no per-tick work, and adds at most one sound event per alert or alarm pass when the cooldown allows it. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#alarm-sounds).

### Giving up

The `chase` package implements the mechanic described in [MECHANICS.md 4.15](docs/MECHANICS.md#415-giving-up). A monster of any kind that keeps a target near a player is tracked from the players, so vanilla chases and chases the mod did not start are included. Every `giveUpCheckTicks` (20 by default), each player has the monsters with a target within `giveUpTrackingRadius` (64) blocks queried in one bounded box, and at most `maxTrackedMobs` (32) nearest per player are evaluated. A per-server map stores, by mob UUID, the time the current chase started, the mob's position at that time, the target's UUID, the pressure level taken at the start and `giveUpUntil`. A chase starts the first time the mob is seen with a target, restarts when the target changes, and restarts with the timer, start position and level taken again on a new hit from a living attacker; the new hit also clears `giveUpUntil`. A record is dropped when the mob has no target and no cooldown is running, when it leaves the level or when the server stops. Types in `revenge.skippedTypes` are never tracked for giving up.

The level taken at the start is kept for the chase. Below the first entry of `giveUpLevels` ([3, 4]) the base limits `giveUpSeconds` (30) and `giveUpDistance` (48) apply; at the first entry and up the high limits `giveUpSecondsHigh` (60) and `giveUpDistanceHigh` (96); at the second entry and up the maximum limits `giveUpSecondsMax` (120) and `giveUpDistanceMax` (192). A chase ends when it has lasted at least its time limit or when the current target is farther than its distance limit from where the mob was when the chase started. Giving up clears the target, stops the mob's navigation and sets the cooldown `giveUpCooldownTicks` (100) from then. While the cooldown runs, revenge does not re-acquire the attacker on its interval pass and does not target it on a hit; a new hit clears the cooldown and restarts the chase, and a retreating monster is still not re-targeted. Giving up changes behaviour only: no attribute, sound or ability is changed. Cost, worst case: one bounded entity query per player every `giveUpCheckTicks`, capped at `maxTrackedMobs` mobs per player per pass, plus re-evaluation of the tracked map (bounded by players times the cap plus monsters cooling down), a map lookup per hit and per revenge check, and nothing per tick. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#giving-up).

### Searching the last-seen position

The `search` package implements the mechanic described in [MECHANICS.md 4.3](docs/MECHANICS.md#43-searching-the-last-seen-position). `MobMemory` keeps the last-seen position, the time it was seen and the target's UUID. A hit records a visible attacker (as revenge already did), and the giving-up chase tracker updates the last-seen position whenever a monster with a target near a player can see its target, on the same bounded per-player query capped by `maxTrackedMobs`; no extra entity query is made. A per-server watch set holds those monsters. On every `general.tickIntervalTicks`, a monster at pressure level 2 or higher that has lost its target while its last-seen position is younger than `searchMemorySeconds` (30, 600 ticks) starts searching at the level taken at that moment, unless its type is in `revenge.skippedTypes`, it is retreating, or it is in a giving-up cooldown. Level 1 does nothing. Types in `revenge.skippedTypes` never search, and a retreat abandons a running search.

The search adds no goal to mobs. The monster moves through its own navigation at `searchSpeed` (1.0 by default, no attribute change) to the last-seen block or, with `searchAttackPosition` on, to the first standing point with a clear block path and line of sight to it: the four cardinal and four diagonal offsets one block away, then the same directions on a ring at `searchRadius` (`searchRadiusHigh` at the second `searchLevels` entry, 12 at level 4 and up), nearest first, at most sixteen candidates checked once at the start, falling back to the last-seen block. On arrival it holds position and turns its look control every interval toward the next of four repeating directions around the last-seen position, until `searchDurationTicks` (`searchDurationTicksHigh` at level 4 and up) from the start. The search ends early when the monster sees its lost target again (one entity lookup and line-of-sight check per searching mob per interval), gets a new target by any means, starts a retreat, dies, leaves the level, or when `search.enabled` is false. It never sets a target itself and never makes a mob chase through a wall. With `searchRequiresLineOfSight` false the target position is recorded through walls and a valid lost target counts as visible through walls; with `searchAttackPosition` false the mob always walks to the exact last-seen block. The clean end state `SearchEnd.FINISHED_NOT_FOUND` is exposed for the patrol of section 4.21.

Cost, worst case: no entity queries and no per-tick work. The watch set is bounded by the chase tracker's capped per-player results; each interval does one map lookup per watched monster, one entity lookup and sight check per searching monster and at most one look-control call per arrived searching monster; a search start checks at most sixteen candidate points with bounded block rays once, with no pathfinding change. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#searching-the-last-seen-position).

### Patrolling the last-seen area

The `patrol` package implements the mechanic described in [MECHANICS.md 4.21](docs/MECHANICS.md#421-patrolling-the-last-seen-area). It listens through `SearchManager`'s public end listener for a search that ended by its duration without finding the target (`SearchEnd.FINISHED_NOT_FOUND`). At the first entry of `patrolLevels` ([3, 4]) or above, with `patrol.enabled` on, the type not in `revenge.skippedTypes`, no target, no retreat, no backoff, no giving-up cooldown and no running `patrolCooldownTicks` cooldown, the monster starts patrolling around the same last-seen position with the level the search ran at and the lost target the search recorded; the last-seen position and time are the search memory's, not a second memory. `patrolPoints` (3, from 1 to 4) waypoints are spaced evenly around the last-seen position at `patrolRadius` (8; `patrolRadiusHigh` 12 at the second `patrolLevels` entry), starting on the side the monster came from and falling back to +X when the direction is unknown. The monster walks through its own navigation at `patrolSpeed` (1.0, no attribute change) from one waypoint to the next, wrapping around the ring, and pauses `patrolWaypointPauseTicks` (20) on arrival while turning its look control around. A waypoint whose navigation finished early or that makes no progress for 40 ticks is skipped, and a full ring of unreachable waypoints ends the patrol.

The patrol lasts `patrolDurationTicks` (200), or `patrolDurationTicksHigh` (400) at the second `patrolLevels` entry, and ends early when the monster sees its lost target again (one entity lookup and line-of-sight check per interval), gets a new target, starts a retreat or a backoff, becomes a skipped type, dies, leaves the level, or `patrol.enabled` is false. The patrol never sets a target and never chases through a wall. After it ends, `patrolCooldownTicks` (200) must pass before the same monster patrols again. Revenge's re-acquire pass skips a patrolling monster through `PatrolManager.isPatrolling`, while a new hit still targets at once as usual. Types in `revenge.skippedTypes` never patrol, and the mechanic changes behaviour only: no attributes, sounds or abilities. Cost, worst case: no entity query and no per-tick work; the active set holds only mobs that are patrolling, and each `general.tickIntervalTicks` interval does one map lookup per patrolling mob, one entity lookup and line-of-sight check for its lost target, and at most one navigation, look or pause call; a patrol start builds at most four waypoints and issues one navigation move with no raycast. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#patrolling-the-last-seen-area).

### Strength in numbers

The `numbers` package implements the mechanic described in [MECHANICS.md 4.6](docs/MECHANICS.md#46-strength-in-numbers). A monster (`Monster`) compares the players it can see within `numbersRadius` (12) with the allies it can see within the same radius, using vanilla's eye-to-eye line of sight and excluding itself. Creative and spectator players do not count. An ally is a monster of the same entity type, and from pressure level 4 and up any `Monster`; types in `revenge.skippedTypes` never count and never back off. The monster is outnumbered when `visiblePlayers > visibleAllies + advantage`, with `numbersAdvantage` (2) below the second `numbersLevels` entry and `numbersAdvantageHigh` (1) at the second entry and above, so a lone monster backs off from three players at level 2, from two at level 3, and a pack of three stands against four. Level 1 does nothing. An outnumbered monster clears its target, stops its current navigation and walks through its own navigation at `numbersBackoffSpeed` (1.1, no attribute change) to a point `numbersBackoffDistance` (10) from the nearest counted player on the ray away from that player (or one block further away when already at least that far; +X when positions coincide) for `numbersBackoffTicks` (60), re-checking the point on the same interval. When `safePathing.enabled` is on, that destination is chosen from the seven candidate points around the nearest counted player (straight away, then 30, 60 and 90 degrees to either side, with no hiding preference) and a candidate at a hazard or over a drop deeper than `safePathMaxDrop` is skipped; the choice is re-made and re-checked on every numbers pass. The backoff ends early when the monster is no longer outnumbered, gets a target, dies, leaves the level, another behaviour takes over (retreat, search, giving-up cooldown, or a vanilla panic or avoid goal) or `numbers.enabled` is false. After a backoff ends by its duration, `numbersCooldownTicks` (100) must pass before the next one. The level is taken when the backoff starts and kept until it ends. It never sets a target and never changes how reinforcements, revenge or retreat start; revenge's re-acquire pass skips a backing-off monster via `NumbersManager.isBackingOff`, while a new hit still targets at once as usual.

The same mechanic gathers a group before the attack, controlled by `numbersGatherEnabled` (default true) with its own steps `numbersGatherLevels` ([2, 4]). A melee monster or creeper (`Monster` that is not a `RangedAttackMob`; ranged monsters such as skeletons never wait) that has a valid living player target it can see within `numbersGatherRadius` (12) and has arrived within `numbersHoldDistance` (6) of the player waits when another monster targets the player or is already waiting for it within the gather radius, the arrived or waiting group is below the target size, and an ally is still coming. The target size is `numbersGatherGroupSize` (3) below the second gather step and `numbersGatherGroupSizeHigh` (4) at it and above, plus `numbersGatherLeaderBonus` (2) when a living leader zombie is within `reinforcementRadius` of the player. A monster arriving while others are still coming waits only while the group is below the target; as soon as enough are there, or no other ally within the radius is still coming, the group is released. A lone monster never waits. While waiting the monster clears its target, stops its navigation, holds at `numbersHoldDistance` from the player (stepping back to it through its own navigation at speed 1.0 when closer, holding still when at or beyond) and looks at the player, so a creeper waits outside its 3-block swell range without starting its fuse. The wait lasts at most `numbersGatherWaitTicks` (80, or `numbersGatherWaitTicksHigh` 120 at the second gather step and above), and ends early when the group is released, nobody else targeting the player is left in the radius after others waited together, a living attacker hits the monster (it reacts at once as a new hit does), the player comes within `numbersHoldDistance` of it, the monster dies or leaves the level, the target dies or leaves, another behaviour takes over, or the gathering flag is off. On release the monster gets its remembered target back only when it is still valid (no creative or spectator players) and in line of sight; otherwise the wait is dropped and normal behaviour, where search can take over, resumes. While waiting the monster is skipped by revenge's re-acquire pass via `NumbersManager.isWaiting`, does not start a search, is not tracked as a chase for giving up, and is not backed off by the strength-in-numbers backoff or threat assessment. It changes no attribute, sound or ability and does not change the counting code.

The check adds no goals to mobs and runs on `numbersCheckTicks` (20) from the players: for each player one bounded box query of the largest of `numbersRadius`, `numbersGatherRadius` and `reinforcementRadius` around the player finds monsters, sorted by distance; at most the `maxAffectedMobs` nearest are evaluated for a backoff and at most the `maxAffectedMobs` nearest arriving monsters are evaluated for gathering, and the same query gives the gather group counts and leader check. Active backoffs are re-checked from a small per-server active set on the same pass, and active waits from a per-server waiting set using map lookups only and the group counts already built for that player. Each evaluated backoff monster does one bounded player query and one bounded monster query of radius `numbersRadius` around itself, with at most one line-of-sight check per player and per counted ally (stopping the ally count once it rules out being outnumbered). There is no per-tick work and no scan of loaded mobs beyond those bounded queries. Cost, worst case: one monster query per player (radius up to 64 blocks) plus up to `maxAffectedMobs` evaluated monsters per player for the backoff and up to `maxAffectedMobs` for the gather start check (each backoff monster with one player query and one monster query of radius `numbersRadius`), plus the active backoff and waiting sets; the waiting set holds at most the monsters started waiting within the last wait duration, at most `maxAffectedMobs` new per player per pass. A backoff destination selection also checks at most seven candidate columns with at most `2 + safePathMaxDrop + 1` block reads each when `safePathing.enabled` is on, at most once per evaluated monster per pass; the options are documented in [docs/CONFIG.md](docs/CONFIG.md#strength-in-numbers).

### Place memory

The `place` package implements the mechanic described in [MECHANICS.md 4.14](docs/MECHANICS.md#414-place-memory). The memory is session-only: when a mob dies on the server its position, entity type, dimension and the game time are recorded, with no living killer required (falls, lava and farms count too). Deaths of the same entity type within `placeMemoryRadius` of each other inside `placeMemoryDecaySeconds` build a danger spot of that type, which becomes active once `placeMemoryThreshold` deaths are in it and stays active until its newest death decays or the server stops; nothing is saved to disk. The list of spots is capped at `maxRememberedSpots` with the oldest spot evicted first. Nothing runs at pressure level 1, and `placeMemoryLevels` ([2, 4]) gates the base and high steps; from the second step the high radius (12) and decay (600 seconds) replace the base values, and the level is taken when a detour starts and kept until it ends. Types in `revenge.skippedTypes` are ignored.

On every `placeMemoryCheckTicks` (20), each player has the monsters within `placeMemoryCheckRadius` (16) queried once, only for types with an active spot within that radius, capped at `maxAffectedMonsters` (16) nearest per player; active detours are re-checked from a small per-server set on the same pass. A monster of the spot's type with a target outside its melee range that is not already attacking, not running a vanilla panic or avoid goal, and not retreating, recovering, searching, patrolling, backing off, hesitating or sheltering from the sun, whose straight line to its target crosses an active spot of its type, gets one of two tangent waypoints at `placeMemoryRadius` from the spot centre, on the side nearest the straight line. The waypoint is chosen with the shared danger-aware pathing check so the detour is not itself hazardous. The monster moves there through its own navigation at the `placeMemorySpeed` multiplier (1.0, no attribute change), re-issued on each pass until it is past the spot, the line no longer crosses it, the spot decays, the monster is in melee range or another behaviour takes over, for at most `placeMemoryDetourTicks` (100). It never sets or clears a target. A new hit clears the detour at once and revenge's re-acquire pass skips a detouring monster, while a new hit still targets at once. Flee, retreat, herd alarm, backoff and formation destination choices also skip candidates inside an active spot of the mob's type. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#place-memory).

Cost, worst case: a death costs a few map operations and one pressure-level read, no entity query; the map holds at most `maxRememberedSpots` (256). Each pass, each player has at most one bounded entity query of `placeMemoryCheckRadius` (16), capped at `maxAffectedMonsters` (16) nearest, plus the active detour set; each considered monster does map lookups (at most one type scan for the player and one segment lookup), and a detour start checks at most two tangent candidate columns with the shared block-read check when `safePathing.enabled` is on. There is no per-tick work and no scan of loaded mobs. The memory is dropped when the server stops.

### Threat assessment

The `threat` package implements the mechanic described in [MECHANICS.md 4.4](docs/MECHANICS.md#44-threat-assessment). It is off by default (`threat.enabled` false). At pressure level 3 or higher (the first entry of `threatLevels` [3, 4]), a monster (`Monster`) with a target it can see within `threatAssessRadius` (12 blocks) scores the opponent and itself before committing. The opponent score is `armourPoints / 20 * threatArmourWeight + weaponScore + (1 - opponentHealthFraction) * 0.5`, with weapon score 1.0 for a sword or axe, 0.6 for a bow, crossbow or trident and 0.2 for any other item, including an empty hand. The monster's own score is `0.5 + min(nearbyAllies, 6) * threatAllyWeight + ownHealthFraction * 0.5`, where nearby allies are living monsters within `threatAllyRadius` (12 blocks), same type plus any other `Monster` at level 4 and up, excluding types in `revenge.skippedTypes`; no line of sight is needed. The margin is opponent score minus own score plus a 0.5 level bonus at level 4 and up. A margin above 0 and at or below `threatBackOffMargin` (1.0) makes the monster wait; above the margin it backs off; equal or negative it attacks as normal. The level is taken when the hesitation or backoff starts and kept until it ends.

A waiting monster clears its target, stops navigating, looks at the opponent and stands its ground for up to `threatHesitationTicks` (40), forgetting its last-seen position so the last-seen search does not walk toward the opponent. The wait ends early when the opponent is farther than `threatAssessRadius`, re-assessment is no longer a wait, it is attacked again, its opponent dies or leaves, another behaviour takes over or `enabled` is false. A backing-off monster clears its target and moves through its own navigation at speed 1.1 (no attribute change) to `threatBackOffDistance` (10 blocks) from the opponent, re-chosen each pass with the shared danger-aware pathing check, for up to `threatBackOffTicks` (60). The backoff ends early when it gets a target, the opponent dies or leaves, it dies or leaves the level, another behaviour takes over (retreat or recovery, search, patrol, numbers backoff, giving-up cooldown or a vanilla panic or avoid goal) or `enabled` is false; after a backoff that timed out, `threatCooldownTicks` (100) must pass before it hesitates or backs off again. Revenge's re-acquire pass skips a hesitating or backing-off monster through `ThreatManager`, while a new hit still targets at once. No goal, mixin, attribute, sound or ability is added.

The check runs on `threatCheckTicks` (20) from the players: one bounded query per player of `threatAssessRadiusHigh` (16) for monsters with a target, capped at `maxAssessedMonsters` (16) nearest per player per pass, then one bounded ally query per assessed monster within `threatAllyRadius`; active hesitations and backoffs are re-checked from a per-server set with no entity query, resolving the opponent by UUID. There is no per-tick work and no scan of loaded mobs. Cost, worst case per pass: players × (`1` monster query + up to `maxAssessedMonsters` evaluated monsters, each with one ally query and one line-of-sight check) plus the active set; a backoff destination selection adds at most seven candidate columns with `2 + safePathMaxDrop + 1` block reads each when `safePathing.enabled` is on. The level gate and other options are documented in [docs/CONFIG.md](docs/CONFIG.md#threat-assessment).

### Front and back line

The `formation` package implements the mechanic described in [MECHANICS.md 4.2](docs/MECHANICS.md#42-front-and-back-line). A formation belongs to a living vanilla leader zombie within `leaderRadius` (16, or `leaderRadiusHigh` 24 from the second `battleLinesLevels` entry) of the monster; nothing happens without one. Monsters sharing the same target split into melee (`Monster` that is not a `RangedAttackMob`) and ranged (`RangedAttackMob`), up to `maxLineAllies` (4) nearest the target of each kind, excluding types in `revenge.skippedTypes`. Level 1 does nothing. A ranged monster with a melee ally sharing its target moves through its own navigation at `battleLinesSpeed` (1.1, no attribute change) to a standing point about two blocks behind the nearest melee ally on the line from the target through the ally, at most `rangedStandoffDistance` (8, or `rangedStandoffDistanceHigh` 12) from the target, re-issued on each `battleLinesCheckTicks` (20) pass; when the nearest melee ally is at or beyond the standoff it stays with the line and lets the vanilla ranged attack goal work, and while the ranged monster is drawing or charging (`isUsingItem`) navigation is not called and the move is issued only between shots. A melee monster with `meleeCohesionEnabled` true, another melee ally sharing its target within `cohesionRadius` (6) and a target farther than 2.5 blocks steers toward the group's centre, nudged toward the target and separated by a small distinct lateral offset per member. Steering ends when the target or leader is lost, the monster is in melee range, the vanilla goal is busy, the ally or its place in the cap is lost, the standoff is exceeded, it dies or leaves the level, or `battleLines.enabled` is false. The level is taken when a monster joins and kept until it leaves.

The formation adds no goals, mixins, attributes, sounds or attacks, and runs from the players: one bounded query per player within `battleLinesRadius` (24), capped at `maxAffectedMonsters` (16) nearest per player, plus the active set re-checked on the same pass. Each considered monster makes at most one ally query (radius `rangedStandoffDistanceHigh` for ranged or `cohesionRadius` for melee) and one leader query (`leaderRadiusHigh`), with no line-of-sight raycasts, no per-tick work and no scan of loaded mobs. Cost, worst case per pass: players × `maxAffectedMonsters` considered plus the active set, each with at most two bounded box queries; the options are documented in [docs/CONFIG.md](docs/CONFIG.md#front-and-back-line).

### Flanking and encircling

The `flank` package implements the mechanic described in [MECHANICS.md 4.1](docs/MECHANICS.md#41-flanking-and-encircling). When several living `Monster` entities share a target and a living vanilla leader zombie is within `flankLeaderRadius` (16 blocks; `flankLeaderRadiusHigh` 24 from the second `flankLevels` entry) of the target, up to `maxFlankers` (6; `maxFlankersHigh` 8 from the second entry) of them flank, chosen nearest the target first. Any type can take part, not only the same type, and types in `revenge.skippedTypes` are left out. Level 1 does nothing; the level is taken when a monster's flank steering starts and kept until it ends. The nearest flanker takes the straight line to the target, the next +90/-90 degrees, the next +45/-45, the next +135/-135, and so on, drawn from `flankAngleSpread` (180 degrees by default, both sides alternating, 0 to 360). Each flanker moves through its own navigation at `flankSpeed` (1.1, no attribute change) to a point 2.5 blocks from the target on that ray from the target through the monster, re-issued each `flankCheckTicks` (20) pass while the target is farther than 2.5 blocks; inside melee range steering stops and vanilla attack takes over. The approach point is checked with the shared danger-aware rules: if it is unsafe the next flank angle is tried, and if none is safe the monster is not steered that pass. Flanking never sets or clears a target and yields while the monster is retreating, recovering, searching, patrolling, backing off, hesitating, kiting, sheltering from the sun, moving under cover, detouring around a remembered danger spot or in a giving-up cooldown, or while a vanilla attack or panic goal is busy moving it. Killing the leader or moving it out of range stops all flanking of that group. The mechanic adds no goals, attributes, sounds or abilities.

It runs from the players: every `flankCheckTicks`, each player has the monsters with a target within `flankQueryRadius` (24) queried in one bounded box, capped at the nearest `maxAffectedMonsters` (16) per player, with active flankers re-checked from a per-server set on the same pass. Each candidate or active monster makes one bounded target-centred query of radius `max(flankRadius, leaderRadius)` for the group members sharing the target within `flankRadius` (12) and the nearest leader; at most `maxFlankersHigh` group members are assigned slots and steered, and the approach-point safety check reads at most `maxFlankersHigh` candidate columns through the shared safe-path helper. There is no per-tick work and no scan of loaded mobs. Cost, worst case per pass: players × (1 monster query + up to `maxAffectedMonsters` evaluated monsters plus the active set, each with one target-centred group-and-leader query and at most `maxFlankersHigh` destination-column checks). The options are documented in [docs/CONFIG.md](docs/CONFIG.md#flanking-and-encircling).

### Pack hunting

The `pack` package implements the mechanic described in [MECHANICS.md 4.17](docs/MECHANICS.md#417-pack-hunting). Wild wolves, foxes and hoglins that share the same prey target with at least one other wild hunter of the same entity type within `packHuntRadius` (16 blocks; `packHuntRadiusHigh` 20 from the second `packHuntLevels` entry) of the prey form a pack of at most `packHuntMax` (4; `packHuntMaxHigh` 6) hunters, nearest the prey first. Tamed wolves never join, and only `Animal` targets whose entity id is in `packHuntPreyTypes` (sheep, rabbit and chicken by default) count as prey; the mod never gives a hunter a new target. There is no leader requirement: the pack itself is the coordinator. One hunter, the nearest to the prey, takes the cut-off role while the others keep their normal chase. It moves through its own navigation at `packHuntSpeed` (1.1, no attribute change) to a point `packHuntInterceptDistance` (4) blocks from the prey on the far side of the prey from the nearest other hunter, re-issued on each `packHuntCheckTicks` (20) pass; if that point is dangerous by the shared danger-aware rules, the next candidate around the prey at the same distance, nearest to the far-side point first, is tried (four candidates in all), and if none is safe nobody cuts off that pass. Within 2.5 blocks of the prey steering stops and vanilla attack takes over. Other pack members are not steered, and the mechanic yields to vanilla attack and panic goals and to the other behaviours, never sets or clears a target and changes no attribute. Level 1 does nothing; level 2 and up is the base behaviour and from level 3 and up the radius and hunter cap widen. The in-world reason is the pack: herding prey together belongs to woods and caves at night, the Nether and old worlds, not to a fresh daylight surface.

Cost, worst case per pass: every `packHuntCheckTicks` (20), one bounded query per player within `packHuntQueryRadius` (24) for wild predators, capped at the nearest `maxAffectedHunters` (16) per player, with active cut-off hunters re-checked on the same pass; each hunter's target is read with no query and each hunter with a prey target makes one bounded same-type query around the prey of radius `packHuntRadiusHigh` (20) capped at `packHuntMaxHigh` (6), plus at most four destination-column safety checks when a cut-off point is chosen. There is no per-tick work and no scan of loaded mobs beyond those bounded queries. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#pack-hunting).

### Villagers run to the nearest iron golem

The `villagers` package implements the mechanic described in [MECHANICS.md 4.7](docs/MECHANICS.md#47-villagers-run-to-the-nearest-iron-golem). A villager is panicking when the game's own villager panic trigger reports it as recently hurt or near a hostile mob (`VillagerPanicTrigger.isHurt` or `VillagerPanicTrigger.hasHostile`). At pressure level 1 nothing changes; from the first entry of `villageShelterLevels` ([2, 3]) and up, a panicking villager with a living iron golem within `golemSearchRadius` (24 blocks) runs to a standing point about two blocks from the nearest golem on the ray from the golem toward the villager (with a +X fallback when their positions coincide). At the second entry and up the search radius is `golemSearchRadiusHigh` (32 blocks). The level is taken when the run starts and kept until it ends.

Villagers are brain-based mobs, so the mechanic adds no goal and makes no direct navigation call that the brain would replace: it sets the villager's brain `WALK_TARGET` memory to the standing point at the `villagerRunSpeed` multiplier (1.2, no attribute change), and the brain's own movement drives the villager's navigation. The destination is re-issued on every `villageShelterCheckTicks` pass; the vanilla panic activity sets a walk target only when none is present, so already-running vanilla panic movement is not fought between passes. The run lasts at most `villagerShelterDuration` (200 ticks) and ends early when the panic ends or the villager leaves the panic activity, when the golem is gone or dies, when the villager dies or leaves the level, or when `villageShelter.enabled` is false. After a run that timed out, `villagerShelterCooldownTicks` (100 ticks) must pass before the same villager runs to a golem again. The golem is not changed, no combat code is added, and the villager never fights and never gains an ability or a stat change. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#villagers-run-to-the-nearest-iron-golem).

Cost, worst case: every `villageShelterCheckTicks` (20 by default), one bounded entity query per player of `golemSearchRadiusHigh` (32 by default) blocks for villagers, with at most `maxAffectedVillagers` (16) nearest evaluated per player; each evaluated villager that is panicking makes one bounded golem query of the radius for its level (at most 32 blocks). Active shelter runs are re-checked from a small per-server active set on the same pass with one entity lookup by UUID each and no entity query. The active set is bounded by the villagers that started in the last `villagerShelterDuration` ticks (at most 16 per player over 10 passes with the defaults, 160 per player). There is no per-tick work, no scan of loaded mobs and no goal added to mobs.

### Shelter from sunlight

The `sun` package implements the mechanic described in [MECHANICS.md 4.10](docs/MECHANICS.md#410-shelter-from-sunlight). Undead mobs that the game burns in daylight (`BURN_IN_DAYLIGHT`: zombies, skeletons and their variants, among others) seek shade or water before they catch fire. At pressure level 1 nothing changes, so a new world's daylight surface lets undead burn as in vanilla. From the first entry of `sunShelterLevels` ([2, 3]) and up, an undead in daylight with sky light reaching its eyes and not in water or rain looks for the nearest usable shelter within `sunShelterRadius` (8 blocks; `sunShelterRadiusHigh` 12 from the second entry and up): a standing position where sky light does not reach its head (a roof, tree, overhang or cave mouth) or a water block it can stand in. The search samples sixteen angles on three rings at half, three quarters and the full radius around the mob at its own height, nearest first, at most 48 candidate checks in a constant; each candidate reads a few block states once and asks the level's own `canSeeSky` query, so no column scan and no scan of loaded mobs is made. If none is usable, nothing happens; no block is placed or broken. The mob moves through its own navigation at `sunShelterSpeed` (1.1, no attribute change) to the point, re-issued on each pass. The run ends when it no longer burns (night, rain, water or shade), when it is attacked by a living attacker directly or by projectile and reacts as usual (burning or other environmental damage does not count), when it dies, leaves the level, or when `sunShelter.enabled` is false; after a run ends, `sunShelterCooldownTicks` (60 ticks) must pass before it searches again. A mob already in water does nothing, and a mob whose vanilla goal is already moving it (an attack, panic, vanilla sun flee or other moving goal; idle wandering is ignored) is skipped for that pass. The level is taken when the run starts and kept until it ends. Types in `revenge.skippedTypes` are skipped. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#shelter-from-sunlight).

Cost, worst case: every `sunShelterSearchTicks` (40 by default), one bounded entity query per player of `sunShelterRadiusHigh` (12 by default) blocks for undead that burn in daylight, with at most `maxAffectedSunMobs` (16) nearest evaluated per player; each evaluated mob that passes the cheap daylight, sky-light and wet checks does one pressure-level read (at most once per `levelRefreshTicks`), the cooldown map lookup and at most 48 candidate checks (three block-state reads and one sky-light query each). Active shelter runs are re-checked from a small per-server active set on the same pass with no entity query; the set is bounded by the mobs that started in the last `sunShelterCooldownTicks` (60) ticks plus the per-player cap. There is no per-tick work, no scan of loaded mobs and no goal added to mobs.

### Danger-aware pathing

The `flee` package also holds the shared danger-aware pathing mechanic described in [MECHANICS.md 4.16](docs/MECHANICS.md#416-danger-aware-pathing). When a behaviour chooses a destination to run or step to, each candidate point is checked for danger at the destination using cheap block reads only, and a dangerous candidate is skipped and the next candidate in the existing order is tried. The checked hazards are lava, fire (including soul fire), cactus, sweet berry bushes and powder snow at the destination or one block above it, and a drop deeper than `safePathMaxDrop` blocks below the destination; the check looks down at most `safePathMaxDrop + 1` blocks for ground and treats a destination in an unloaded chunk as safe without loading it. If every candidate is dangerous, the behaviour falls back to the existing straight-away point so a cornered mob still moves.

The seven-candidate choice is used by flee, retreat, alarmed herd animals, the numbers backoff, the threat-assessment backoff and kiting; flanking uses the same check on its own candidate flank angles and tries the next angle, skipping the monster for that pass when none is safe. For once-chosen points (flee, retreat and alarmed animals) the check runs once at the start; for the numbers, threat and kiting destinations, re-issued on every pass, it runs on each pass. Among safe candidates the hiding preference is kept: a hidden safe candidate still wins over an earlier visible one, and with `tryToHide` off the first safe candidate in order wins. With `safePathing.enabled` false no block is read and destination choice is exactly as before. The check covers the destination column only and never scans along the whole path, so a mob may still cross a hazard on the way; pathfinding is unchanged and no mixins are used. The pure selection lives in `SafePath` with `HidePoint`, the block reads in `SafePathCheck` next to `HideSight`, and the options in `SafePathingTuning`. This is safety and not a harder behaviour, so it has no pressure level of its own; its in-world reason is that animals and mobs avoid fire, lava and cliffs. No separate `hazardCheckTicks` option is added: flee already runs on `fleeCheckTicks`, retreat checks on `general.tickIntervalTicks`, numbers on `numbersCheckTicks`, threat on `threatCheckTicks`, kiting on `kitingCheckTicks` and flanking on `flankCheckTicks`. Cost, worst case: at most seven candidates per start, numbers, threat or kiting pass, each with at most `2 + safePathMaxDrop + 1` block reads (6 reads per candidate and 42 per start at the default drop limit 3, up to 19 and 133 at the maximum 16), and no block reads when `safePathing.enabled` is false. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#danger-aware-pathing).

### Keeping distance

The `kiting` package implements the mechanic described in [MECHANICS.md 4.11](docs/MECHANICS.md#411-keeping-distance). It is off by default (`kiting.enabled` false) because kiting ranged monsters can frustrate melee players. A ranged monster (`RangedAttackMob`, such as a skeleton, stray, bogged or pillager) that has a target and is at pressure level 2 or higher backs away through its own navigation at `rangedKiteSpeed` (1.1, no attribute change) when the target is horizontally closer than `rangedMinDistance` (4). The destination is the point on the ray from the target through the monster at `rangedMaxDistance` (12) from the target, or `rangedMaxDistanceHigh` (16) from the second `kitingLevels` entry ([2, 3]) onward; the level is taken when the move starts and kept until it ends. The destination is re-issued on every `kitingCheckTicks` (20) pass while the move lasts, and the move ends when the target is at least the maximum distance away (within the navigation's waypoint tolerance), when the target is lost, or when another behaviour takes over. It never sets or clears a target.

When the straight-away destination is dangerous by the shared danger-aware rules (lava, fire including soul fire, cactus, sweet berry bush, powder snow, or a drop deeper than `safePathMaxDrop`), the next safe candidate in the seven-angle order used by fleeing is chosen (straight, then 30, 60 and 90 degrees to either side at the same distance), and when every candidate is dangerous the monster is cornered and stays put. The same `SafePath` and `SafePathCheck` helpers are used, with each considered monster reading its candidate columns at most once per pass. It does not run at pressure level 1, while the monster is retreating, backing off, searching, patrolling, in a giving-up cooldown or sheltering from the sun, and while a running vanilla ranged attack goal is drawing or charging a shot it does not call navigation and re-issues the destination on the next pass.

Cost, worst case: every `kitingCheckTicks` (20 by default), one bounded entity query per player of box side `2 * rangedMaxDistanceHigh` (32 blocks at the default 16) for living ranged monsters with a target, capped at `maxAffectedArchers` (16) nearest per player per pass, plus active kiting moves re-checked from a small per-server active set on the same pass. Each considered or active monster checks at most seven candidate columns with at most `2 + safePathMaxDrop + 1` block reads each (42 reads at the default drop limit 3, up to 133 at the maximum 16), or none when `safePathing.enabled` is false. There is no per-tick work, no goal added to mobs and no scan of loaded mobs beyond the bounded query. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#keeping-distance).

### Hide and ambush

The `ambush` package implements the mechanic described in [MECHANICS.md 4.13](docs/MECHANICS.md#413-hide-and-ambush). It is off by default (`ambush.enabled` false) because an unseen creeper behind a player is close to an unavoidable death. A creeper (`Creeper`) targeting a player at pressure level 3 or higher, at a distance between `ambushMinDistance` (6) and `ambushMaxDistance` (16), rolls once per creeper and target UUID against `ambushChance` (0.25, or `ambushChanceHigh` 0.5 from the second `ambushLevels` entry [3, 4] onward). A failed roll leaves it vanilla for that target; types in `revenge.skippedTypes` never stalk. The level is taken when an episode starts and kept until it ends.

The player is watching the creeper when the game's own look check (fixed cone tolerance 0.25, dot product above 0.75) and a block-collider raycast say the player sees it. While watched, the stalker stops advancing and once per watch episode tries the first safe hidden point among seven candidates around itself within `ambushRepositionRadius` (6, or `ambushRepositionRadiusHigh` 8 from the second step onward), using the shared hiding raycast and danger-aware checks; when it cannot hide it holds still. It waits at most `ambushWaitTicks` (100) watched in the episode, after which vanilla takes over for `ambushCooldownTicks` (200). While the player looks away, it moves through its own navigation at `ambushSpeed` (1.0, no attribute change) toward the point about two blocks behind the player, or to a safe hidden candidate near the player when that point is dangerous, and holds still if none is usable; the destination is re-issued each `ambushCheckTicks` (20) pass. Within three blocks of the player it breaks off and vanilla creeper behaviour takes over completely. It never sets or clears a target, never triggers or extends a fuse, and ends when the target is lost, the creeper is hit, dies or leaves the level, the mechanic is off, or the creeper is retreating, recovering, searching, patrolling, backing off, hesitating, under cover, in a flanking group or sheltering. It adds no goal, mixin, attribute, sound or ability.

Cost, worst case: every `ambushCheckTicks` (20 by default), one bounded entity query per player of `ambushMaxDistance` (16) for living creepers targeting that player, capped at `maxAffectedCreepers` (8) nearest per player per pass, plus the active stalkers re-checked from a small per-server active set on the same pass. Each active stalker makes at most one lookup with one block-collider raycast per pass, and at most seven hidden-candidate raycasts plus danger column checks once per watch episode or when the behind point is unsafe (and none when the behind point is safe). There is no per-tick work and no scan of loaded mobs beyond the bounded query. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#hide-and-ambush).
### Advancing under cover

The `cover` package implements the mechanic described in [MECHANICS.md 4.20](docs/MECHANICS.md#420-advancing-under-cover). It is off by default (`coverApproach.enabled` false) until the cover search is shown not to stall mobs. A monster (`Monster`) with a target farther than `coverMinDistance` (4 blocks) and not in melee range picks the nearest safe hidden candidate standing point around itself at pressure level 2 or higher, walks there through its own navigation at `coverSpeed` (1.1, no attribute change), re-evaluates from the new position on each `coverCheckTicks` (20) pass, and breaks cover to attack when the target is within the minimum distance or melee range. The candidates are at most sixteen standing points: eight directions at half and full radius (`coverSearchRadius` 8, or `coverSearchRadiusHigh` 12 from the second `coverLevels` entry, level 4 by default), nearest first. Each candidate must be safe by the shared danger-aware check, outside an active place-memory danger spot of its type when that package is present, no farther than `coverMaxDetour` (12) extra blocks over the current distance to the target, and hidden from the target's eye by the shared block raycast; a candidate also hidden at feet height is preferred over one hidden only at the monster's eye height. If none exists, steering stops for `coverCooldownTicks` (100) and the monster keeps its normal movement. Steering stops while retreating, recovering, searching, patrolling, backing off, hesitating, sheltering from the sun, kiting or in a giving-up cooldown, and never calls navigation while a vanilla attack or panic goal is moving the monster; it never sets or clears a target. If the monster makes less than one block of progress toward its current waypoint within `coverStallTicks` (40), or cannot reach two waypoints in a row, that waypoint is dropped and steering stops for the cooldown; it resumes after it. Types in `revenge.skippedTypes` are skipped, and revenge's re-acquire pass skips a monster moving under cover while a new hit still targets at once. The pure rules live in `CoverRules` and `CoverTuning`.

Cost, worst case: every `coverCheckTicks` (20 by default), one bounded entity query per player of `coverQueryRadius` (24 by default) for living monsters with a target, capped at `maxAffectedMonsters` (16) nearest per player per pass, plus the active steering set re-checked on the same pass. Each considered or steered monster checks at most 16 candidates with the shared destination-column safety reads, one optional place-memory lookup, the detour test and, only for candidates that pass those, at most two block-collider raycasts each, at most 32 raycasts per steered monster per pass (within the 112 bound of seven per candidate). There is no per-tick work, no goal added to mobs and no scan of loaded mobs beyond the bounded query. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#advancing-under-cover).

### Dodging projectiles

The `dodge` package implements the mechanic described in [MECHANICS.md 4.12](docs/MECHANICS.md#412-dodging-projectiles). It is off by default (`dodge.enabled` false) because it makes ranged combat unreliable. Every `dodgeCheckTicks` (5, range 1 to 20) the mechanic works from the players: each player has one bounded query of radius `dodgeQueryRadius` (16) for moving arrows, spectral arrows and tridents (`AbstractArrow`) within it, capped at the `maxProjectiles` (32) nearest per player per pass. For each projectile the straight path over `dodgeLookaheadTicks` (5) is predicted from its delta movement, and one bounded query around that path finds at most the `maxDodgingMobs` (8) nearest living monsters. At pressure level 2 or higher (level 1 never runs), a monster whose bounding box is within `dodgeRadius` (3, or `dodgeRadiusHigh` 4 from the second `dodgeLevels` entry [2, 3]) of the predicted path and toward which the projectile is heading is rolled once for that projectile against `dodgeChance` (0.35, or `dodgeChanceHigh` 0.5 at the second step). On success it sidesteps `dodgeDistance` (2.5) blocks perpendicular to the projectile's horizontal direction through its own navigation at `dodgeSpeed` (1.3, no attribute change), toward the left side or the right side when the left destination is unsafe by the shared danger-aware rules (lava, fire, cactus, sweet berry bush, powder snow or a drop deeper than `safePathMaxDrop`); when both sides are unsafe it does not dodge. Each monster has a per-server cooldown of `dodgeCooldownTicks` (40) between dodges. The level is taken when the dodge starts and kept until it ends.

The mechanic adds no goal, mixin, attribute, sound or ability and never alters a projectile. Types in `revenge.skippedTypes` are skipped, and it does not run while the monster is retreating, recovering, searching, patrolling, backing off, hesitating, kiting, sheltering from the sun or in a giving-up cooldown, or while a vanilla attack or panic goal is busy. The dodge ends on arrival or when navigation finishes, when another behaviour or vanilla goal takes over, when the monster dies or leaves the level, or when the mechanic is off; it never sets or clears a target. Its in-world reason is experience and the surroundings: reacting to a projectile is the skill of a creature that has been shot at before, so it belongs to caves and night and to an old world, not to a fresh daylight surface. Cost, worst case: every `dodgeCheckTicks` (5 by default), one bounded projectile query per player, at most `maxProjectiles` predictions and one bounded monster query per projectile capped at `maxDodgingMobs`, with at most two destination-column safety checks per dodge start and at most one navigation call per dodging monster; there is no per-tick work and no scan of loaded mobs beyond those bounded queries. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#dodging-projectiles).

### Mobbing: breaching obstacles

The `breach` package implements the mechanic described in [MECHANICS.md 4.19](docs/MECHANICS.md#419-mobbing-breaching-obstacles). It is on by default (`breach.enabled` true) by the owner's request: **it destroys blocks** it breaches and can be switched off. A creeper (`Creeper`) with a player target breaches only on a living leader zombie's orders within `breachLeaderRadius` (16 blocks, or `breachLeaderRadiusHigh` 24 from the second `breachLevels` entry) and with at least `breachMinGroup` (3, counting the creeper) non-skipped monsters sharing its target within `breachGroupRadius` (8) of it. The target position is where the player is now when at least one monster targeting that player can see them, otherwise the most recent last-seen position of that player in the mod's memory when fresh within `breachLastSeenSeconds` (30); with no fresh last-seen position nothing happens. The obstacle is the first collidable block on a block-collider raycast from the creeper's eyes toward the target position up to `breachRadius` (6, or `breachRadiusHigh` 8 from the second step): it must have blast resistance at most `breachMaxBlastResistance` (3.0, or `breachMaxBlastResistanceHigh` 6.0 from the second step) and must not be air, liquid, bedrock, barrier or a block entity, the block the creeper stands in or the block directly under the target. A clear line or a too-strong first block leaves the creeper alone.

The creeper moves through its own navigation at `breachSpeed` (1.1, no attribute change) toward the obstacle face until within about two blocks, then starts its own vanilla fuse and waits for it; the mod never creates an explosion, changes the fuse length or explosion power, or stops a creeper already swelling. Once the fuse starts the vanilla explosion happens and can kill the creeper and hurt allies. If the leader dies or leaves range, the target is lost, the group drops below the minimum or the obstacle stops qualifying before the fuse starts, the creeper simply stops being steered. While moving to breach or waiting on the fuse it is marked as breaching (`BreachManager.isBreaching`), so the other steering mechanics do not steer it. Level 1 does nothing; the level is taken when an order starts and kept until it ends. Types in `revenge.skippedTypes` never breach and never count in the group or as a leader. The pure rules live in `BreachRules` and `BreachTuning`, separate from the server pass in `BreachManager`; no goal, mixin or access-widener change is needed for the creeper's fuse.

Cost, worst case per pass: every `breachCheckTicks` (20 by default), one bounded query per player within `breachQueryRadius` (24) for monsters targeting that player, used for both the line-of-sight test and to pick the nearest `maxAffectedCreepers` (8) creepers per player, plus active breachers from a small per-server set. Each considered or active creeper makes one bounded group query within `breachGroupRadius` (8), one bounded leader query within `breachLeaderRadiusHigh` (24) and one block-collider raycast of at most `breachRadiusHigh` (8) blocks. There is no per-tick work and no scan of loaded mobs. The options are documented in [docs/CONFIG.md](docs/CONFIG.md#mobbing-breaching-obstacles).

### Memory and difficulty

Every mechanic builds on two packages, `memory` and `difficulty`:

- **The memory record** (`MobMemory`) holds what a mob remembers: who last hurt it and when, where it last saw its target, who that target was and when, the pressure level and age step of its current grudge, the pressure level and place tier it last had and when they were computed, the earliest time of its next retreat and the next herd alarm time. Each entry that expires stores the game time at which it was set. The reading method takes the current game time and the lifetime from the config, so no pass over the loaded mobs is needed to expire an entry.
- **The memory store** (`MemoryStore`) holds the records of the running server, by the mob's UUID. A record is created the first time a mechanic asks for the mob and removed when the entity leaves its level. Nothing is kept from one server to the next.
- **The pressure level** (`MobDifficulty`) follows rule 5 of the design principles: world stage + (place tier - 1), capped at 4. Past stage 4 the age step keeps rising with the game day and raises the extra leader chance and the high revenge and reinforcement numbers up to their maxima without changing the pressure level; `Difficulty` also holds the pure age-step, extra-leader-chance and scaling functions, covered by unit tests for every boundary. `MobDifficulty` reads the facts for a mob on the server: the dimension, whether it is day, whether the sky light reaches the mob, whether it is in a late-game structure, and the game day. How each fact is read is in [`docs/CONFIG.md`](docs/CONFIG.md#how-the-place-tier-is-read).

The level is computed only when a mechanic asks for it and the mob's stored level is older than `general.levelRefreshTicks`. Nothing runs per tick, and nothing scans the loaded mobs.

Cost, worst case: one map lookup each time a mechanic reads or creates a record, one map removal for each entity that leaves a level, and for each level that is computed four small reads at the mob's position plus one pass over the structure references of the mob's chunk. The last happens at most once per `levelRefreshTicks` for each mob a mechanic asks about, and never for a mob no mechanic asks about.

## Configuration

The mod is configured in `config/smartmobs.json` in the server directory. The file is created with the default values the first time the server starts, a value that is not valid never stops the server, and `smartmobs reload` in the server console reads it again. Every option is described in [`docs/CONFIG.md`](docs/CONFIG.md).

## Requirements

- Java 25 (Temurin 25 was used; any JDK 25 should work).
- No Gradle installation: the Gradle wrapper in this repository downloads the
  pinned Gradle version.
- Internet access to `maven.fabricmc.net` and `repo1.maven.org` on the first build.

In the development workspace for this repository the JDK lives outside Git under
`.tools/`. On Linux, run `source .tools/env.sh` before the first Gradle command.

## Building and testing

### Linux and macOS

```sh
./gradlew build      # compile, unit tests, game tests, and build/libs/smartmobs-<version>.jar
./gradlew test       # unit tests only
./gradlew gameTest   # game tests only: starts a headless dedicated server with the mod
```

A successful GitHub Actions build uploads the built mod jar as a build artifact. On the run's page in the Actions tab, or with `gh run download <run-id> --repo ZBVirus/SmartMobs -n smartmobs-jar`, it is available as `smartmobs-jar` (the sources jar is excluded, and artifacts are kept for 14 days).

### Windows

```bat
gradlew.bat build
gradlew.bat test
gradlew.bat gameTest
```

### What the game test does

`gameTest` starts a real Minecraft 26.3 dedicated server without a window, loads
the mod together with a small test mod from `src/gametest`, runs the game tests
there and stops. The build fails if the mod does not load or a test fails. The
server's log goes to the console, and a per-test report is written to
`build/reports/gametest.xml`.

The server run directory is `build/run/gameTest`. Running the game tests accepts
the Minecraft EULA (https://aka.ms/MinecraftEULA) by writing `eula=true` to
`build/run/gameTest/eula.txt`.

To try the mod on a normal development server, run `./gradlew runServer`. It
starts a server in `run/` and waits for commands on the console; type `stop` to
shut it down. That directory needs its own `run/eula.txt` containing `eula=true`.
The mod's config file is `run/config/smartmobs.json` there.

## Project layout

```
.github/
    pull_request_template.md      What a pull request description must cover
    workflows/build.yml           CI: ./gradlew build on every push and pull request
build.gradle                     Gradle build: dependencies, source sets, tasks
gradle.properties                Pinned versions and Gradle memory settings
settings.gradle                  Project name and plugin repositories
gradlew, gradlew.bat, gradle/    Gradle wrapper, pinned to one Gradle version
src/main/java/io/github/zbvirus/smartmobs/
    SmartMobs.java               Mod id, logger and version helper
    VersionInfo.java             Parses the mod version
    Startup.java                 Server entrypoint; logs "Smart Mobs <version> loaded" and
                                 registers the config, the memory store, alarm sounds, revenge, reinforcements
                                 and leaders, retreat, flee, giving up, the last-seen search, the last-seen patrol,
                                 strength in numbers, place memory, threat assessment, villagers running to the
                                 nearest iron golem, keeping distance, hiding and ambushing, dodging projectiles,
                                 advancing under cover, the front and back line formation, flanking, pack hunting,
                                 shelter from sunlight and mobbing: breaching obstacles
    config/
        ConfigOptions.java       Every option and the schema of the config file
        ConfigOption.java        One option: group, key, type, default and range
        ConfigSchema.java        The groups of the file and their order
        SmartMobsConfig.java     The validated values, read through typed getters
        ConfigLoader.java        Reads, validates and writes smartmobs.json
        ConfigManager.java       Loads the file at server start, holds the values, reloads
        ReloadCommand.java       The "smartmobs reload" console command
        Correction.java          One value the file got wrong and what is used instead
    revenge/
        RevengeManager.java       The server-side hooks: damage event recording and the
                                  per-server grudge set checked on an interval
        RevengeRules.java         The pure revenge rules: grudge level, target validity, hit
                                  targeting, expiry and re-acquire
        RevengeTuning.java        The revenge options of one hit or pass, without Minecraft classes
    reinforcements/
        ReinforcementsManager.java The server side: one bounded query on the hit, memory updates,
                                  immediate targeting and mixed groups
        ReinforcementsRules.java  The pure reinforcement rules: alert level, with and without a
                                  leader, mixed groups, skipped types, candidate selection and
                                  targeting
        ReinforcementsTuning.java The reinforcement options of one hit, without Minecraft classes
        LeaderManager.java        Recognises vanilla leader zombies and rolls the extra leader chance
                                  on fresh zombie spawns from Fabric's entity load event
        LeaderRules.java          The pure leader rules: modifier recognition and the extra spawn roll
        AlertCandidate.java       One possible responder with the facts the rules need
        LeaderCandidate.java      One possible leader with the facts the rules need
    memory/
        MobMemory.java            What one mob remembers, with the game time of each entry
        MemoryStore.java          The records of the running server, by mob UUID; creates and
                                  removes them, and drops them when the server stops
    difficulty/
        Difficulty.java           The pressure level from plain facts: place tier, world stage,
                                  age step and the age-based scaling
        PlaceFacts.java           The facts of a mob's place that decide its tier
        Dimension.java            The dimension of a mob, reduced to the four cases of the rule
        MobDifficulty.java        Reads the facts for a mob on the server and keeps the mob's
                                  stored level up to date
    retreat/
        RetreatManager.java       The server-side event and tick hooks, active retreats, recoveries, state and
                                  isRetreating and isRecovering for revenge
        RetreatRules.java         The pure start, end, escape-point and cooldown rules
        RetreatTuning.java        The retreat options, without Minecraft classes
        RetreatState.java         One monster's active retreat and the level it started with
        RetreatEnd.java           Why a retreat ended, with DURATION allowing recovery
        RecoverRules.java         The pure recovery start, end, new-hit and cooldown hand-off rules
        RecoverTuning.java        The recovery options, without Minecraft classes
        RecoverState.java         One monster's active recovery and the kept retreat level
        RecoverEnd.java           Why a recovery ended
    flee/
        FleeManager.java          The server-side pass: player queries, active flee states and
                                  navigation; yields to vanilla panic and avoid goals
        FleeRules.java            The pure threat, skip, destination and start/continue/stop rules
        FleeTuning.java           The flee options of one pass, without Minecraft classes
        FleeState.java            One animal's active flee and the level it started with
        FleeAction.java           What one pass decided for an animal
        ThreatCandidate.java      One possible threat with its facts, such as line of sight
        ThreatKind.java           Remembered attacker, monster or player
        HerdAlarm.java            The server-side alarm query around a flee start and the line-of-sight chain
        HerdAlarmRules.java       The pure herd alarm rules: ring and chain eligibility, nearest-first cap, state
        HerdAlarmTuning.java      The herd alarm options of one pass, without Minecraft classes
        AlarmCandidate.java       One possible herd-mate with the facts the alarm rules need
        SafePath.java             The pure danger-aware selection: skip dangerous candidates, keep hiding among safe ones, straight-away fallback
        SafePathCheck.java        The server-side cheap block reads for hazards and the drop below a candidate destination
        SafePathingTuning.java    The safe pathing options, without Minecraft classes
    alarm/
        AlarmSounds.java          The thin server call that plays a mob's own vanilla ambient
                                  sound and keeps the shared per-server sound cooldown
        AlarmSoundRules.java      The pure sound rules: master switch, cooldown gate, volume,
                                  which mob speaks and nearest-to-threat chain speaker
        AlarmSoundTuning.java     The alarm sound options, without Minecraft classes
    chase/
        ChaseManager.java         The server-side tracker: player queries on an interval, chase
                                  state by mob UUID, giving up and the revenge cooldown check
        ChaseRules.java           The pure giving-up rules: start/reset, limits per level, distance,
                                  time, cooldown and skipped types
        ChaseTuning.java          The giving-up options of one pass or hit, without Minecraft classes
        ChaseState.java           One monster's chase state and the level it started with
    search/
        SearchManager.java        The server-side watch and active sets on an interval, target
                                  observation hook, navigation, look-around and early end state
        SearchRules.java          The pure search rules: start, candidate points, look-around cycle,
                                  per-level values, end reasons and skipped types
        SearchTuning.java         The search options, without Minecraft classes
        SearchState.java          One monster's active search and the level it started with
        SearchPoint.java          A block position for the pure search rules
        SearchEnd.java            Why a search ended, including FINISHED_NOT_FOUND for the patrol
        SearchEndListener.java    Called when a search ends; the patrol listens for FINISHED_NOT_FOUND
        SearchSight.java          Server-side standing, path and line-of-sight checks for attack points
    patrol/
        PatrolManager.java        The server-side patrol on an interval, active set, navigation, pause,
                                  unreachable-waypoint skip, cooldown and isPatrolling for revenge
        PatrolRules.java          The pure patrol rules: start, waypoints, progression, skip, end and cooldown
        PatrolTuning.java         The patrol options, without Minecraft classes
        PatrolState.java          One monster's active patrol and the kept level and waypoints
        PatrolEnd.java            Why a patrol ended
        PatrolAction.java         What one interval check should do for a patrolling monster
    numbers/
        NumbersManager.java       The server-side pass from the players, active backoffs and cooldowns,
                                  the waiting set for gathering, isBackingOff and isWaiting for other mechanics
        NumbersRules.java         The pure strength-in-numbers rules: outnumbered comparison, ally rule,
                                  destination, start and end conditions, cooldown and skipped types
        NumbersTuning.java        The numbers options, without Minecraft classes
        NumbersEnd.java           Why a backoff ended
        GatherRules.java          The pure gathering rules: who waits, group size with a leader, hold position,
                                  start and end conditions and target restore
        GatherTuning.java         The gathering options, without Minecraft classes
        GatherEnd.java            Why a gather wait ended
    place/
        PlaceMemoryManager.java   The server-side death recording, player pass, active detours,
                                  candidate blocking for other mechanics and isDetouring for revenge
        PlaceMemoryRules.java     The pure detour geometry, side choice, line crossing, past-spot,
                                  start and end conditions
        PlaceMemory.java          The pure session-only store of remembered spots: threshold,
                                  proximity, decay, oldest-first eviction and lookups
        PlaceMemoryTuning.java    The place memory options, without Minecraft classes
        PlaceMemoryEnd.java       Why a detour ended
    threat/
        ThreatManager.java        The server-side assessment pass from the players, active hesitations and
                                  backoffs, navigation, look control and the revenge skip checks
        ThreatRules.java          The pure threat-assessment rules: strength scores, margin and decision,
                                  ally rule, destination, start and end conditions, cooldown, skipped types
        ThreatTuning.java         The threat options, without Minecraft classes
        ThreatDecision.java       Attack, wait or back off
        ThreatMode.java           Hesitation or backoff
        ThreatWeaponKind.java     Melee, ranged or other main-hand weapon class
        ThreatEnd.java            Why a hesitation or backoff ended
    kiting/
        KitingManager.java        The server-side pass from the players, active kiting moves and
                                  navigation, yielding to vanilla ranged attacks
        KitingRules.java          The pure keeping-distance rules: start, end, destination choice
                                  with danger skipping and cornered stay, and level-1 guard
        KitingTuning.java         The kiting options, without Minecraft classes
        KitingEnd.java            Why a kiting move ended
    ambush/
        AmbushManager.java        The server-side pass from the players, per-target roll, watch state,
                                  navigation, vanilla MOVE goal suspension and active stalkers
        AmbushRules.java          The pure hide-and-ambush rules: roll, watch cone, behind-player and
                                  hiding geometry, start and end conditions and per-level values
        AmbushTuning.java         The ambush options, without Minecraft classes
        AmbushWatchState.java     One episode's watch state machine and accumulated watched time
        AmbushEnd.java            Why an ambush episode ended
    cover/
        CoverManager.java         The server-side pass from the players, candidate facts, active
                                  steering, stall protection and cooldown, yielding to vanilla goals
        CoverRules.java           The pure advancing-under-cover rules: candidate ring, waypoint
                                  choice, progress and stall, end conditions and per-level values
        CoverTuning.java          The cover approach options, without Minecraft classes
        CoverEnd.java             Why cover steering ended
        CoverSight.java           The server-side cover raycast helper for the feet-height test
    dodge/
        DodgeManager.java         The server-side pass from the players: projectile query, straight-line
                                  prediction, capped monster query, roll, side choice with safe-path,
                                  navigation and active dodge set
        DodgeRules.java           The pure dodging rules: level gate, chance and radius per step, roll,
                                  cooldown, side choice and unsafe fallback, end conditions
        DodgeGeometry.java        The pure straight-line prediction and heading test
        DodgeTuning.java          The dodge options, without Minecraft classes
        DodgeEnd.java             Why a dodge ended
    flank/
        FlankManager.java         The server-side pass from the players, target-centred group and leader
                                  query, active flankers, navigation, safe approach point and yields
        FlankRules.java           The pure flanking rules: slot angles, approach point, safe fallback,
                                  member selection and caps, start and end conditions
        FlankTuning.java          The flank options, without Minecraft classes
        FlankEnd.java             Why a flanker stopped being steered
    pack/
        PackHuntManager.java      The server-side pass from the players, predator query, same-type prey
                                  group query, active cut-off hunters, navigation, safe cut-off point and yields
        PackHuntRules.java        The pure pack hunting rules: pack membership, cut-off role, cut-off point
                                  geometry, safe fallback, start and end conditions and per-level checks
        PackHuntTuning.java       The pack hunting options, without Minecraft classes
        PackHuntEnd.java          Why a hunter stopped cutting off
    villagers/
        VillageShelterManager.java The server-side pass from the players, active shelter runs, brain walk
                                   target steering and the cooldown
        VillageShelterRules.java   The pure village shelter rules: start conditions, nearest golem choice,
                                   standing point, end conditions, cooldown and per-level values
        VillageShelterTuning.java  The village shelter options, without Minecraft classes
        VillageShelterState.java   One villager's active shelter run and the level it started with
        VillageShelterEnd.java     Why a shelter run ended
    breach/
        BreachManager.java        The server-side pass from the players, player target queries, active
                                  breachers, order state, vanilla fuse start and isBreaching for other mechanics
        BreachRules.java          The pure breaching rules: leader and group checks, target position choice,
                                  block eligibility, order approach/fuse/stop state machine and per-level values
        BreachTuning.java         The breaching options, without Minecraft classes
    formation/
        BattleLinesManager.java   The server-side pass from the players, leader and ally queries, active
                                  formation members, navigation and the yield to vanilla attack goals
        BattleLinesRules.java     The pure front-and-back-line rules: member selection and caps, ranged
                                  standing point, melee centre point and lateral offsets, start/end conditions
        BattleLinesTuning.java    The battle line options, without Minecraft classes
        BattleLinesEnd.java       Why a formation member stopped being steered
    sun/
        SunShelterManager.java     The server-side pass from the players, active shelter runs, bounded
                                   candidate checks and navigation
        SunShelterRules.java       The pure sun shelter rules: start and end conditions, candidate points,
                                   shade and water choice, per-level values and cooldown
        SunShelterTuning.java      The sun shelter options, without Minecraft classes
        SunShelterState.java       One undead mob's active shelter run and the level it started with
        SunShelterEnd.java         Why a shelter run ended
src/main/resources/fabric.mod.json
src/main/resources/smartmobs.accesswidener  Widens Mob.getAmbientSound so the alarm sound can use the mob's own sound at a chosen volume
src/test/java/                   Unit tests (JUnit 5, no server needed), including the pure
                                 revenge rules in revenge/RevengeRulesTest, the reinforcement rules
                                  in reinforcements/ReinforcementsRulesTest and
                                  reinforcements/LeaderRulesTest, the new reinforcement and leader
                                  rules, the retreat rules in
                                  retreat/RetreatRulesTest, the recovery rules in
                                  retreat/RecoverRulesTest with its config options in
                                  retreat/RecoverConfigTest, the flee rules in flee/FleeRulesTest,
                                  the herd alarm rules in flee/HerdAlarmRulesTest, the alarm sound
                                  rules in alarm/AlarmSoundRulesTest and its options in
                                  alarm/AlarmSoundsConfigTest, the giving-up rules in
                                  chase/ChaseRulesTest and its config options in
                                  chase/GivingUpConfigTest, the search rules in
                                  search/SearchRulesTest with its config options in
                                  search/SearchConfigTest, the patrol rules in
                                  patrol/PatrolRulesTest with its config options in
                                  patrol/PatrolConfigTest, the strength-in-numbers rules in
                                  numbers/NumbersRulesTest with its config options in
                                  numbers/NumbersConfigTest, the gathering rules in
                                  numbers/GatherRulesTest with their config options in
                                  numbers/GatherConfigTest, the place memory store, rules and config in
                                  place/PlaceMemoryTest, place/PlaceMemoryRulesTest and
                                  place/PlaceMemoryConfigTest, the village shelter rules in
                                  villagers/VillageShelterRulesTest with its config options in
                                  villagers/VillageShelterConfigTest, the keeping-distance rules in
                                  kiting/KitingRulesTest with its config options in
                                  kiting/KitingConfigTest, the dodging-projectile geometry, rules and options in
                                  dodge/DodgeGeometryTest, dodge/DodgeRulesTest and
                                  dodge/DodgeConfigTest, the advancing-under-cover rules in
                                  cover/CoverRulesTest with its config options in
                                  cover/CoverConfigTest, the hide-and-ambush rules in
                                  ambush/AmbushRulesTest with its config options in
                                  ambush/AmbushConfigTest, the mobbing-breaching rules in
                                  breach/BreachRulesTest with its config options in
                                  breach/BreachConfigTest, the flanking rules in
                                  flank/FlankRulesTest with its config options in
                                  flank/FlankConfigTest, the pack hunting rules in
                                  pack/PackHuntRulesTest with its config options in
                                  pack/PackHuntConfigTest, the front-and-back-line rules in
                                  formation/BattleLinesRulesTest with its config options in
                                  formation/BattleLinesConfigTest, the sun shelter rules in
                                  sun/SunShelterRulesTest with its config options in
                                  sun/SunShelterConfigTest, the threat assessment rules in
                                  threat/ThreatRulesTest with its config options in
                                  threat/ThreatConfigTest, and the danger-aware pathing
                                  selection and rules in flee/SafePathTest,
                                  flee/SafePathingRulesTest and flee/SafePathingConfigTest
src/gametest/                    Game tests and their own fabric.mod.json, including
                                  RevengeGameTest, ReinforcementsGameTest, RetreatGameTest,
                                  RecoverGameTest, FleeGameTest, HerdAlarmGameTest, ChaseGameTest,
                                  SearchGameTest, PatrolGameTest, NumbersGameTest, GatherGameTest, PlaceMemoryGameTest,
                                  VillageShelterGameTest, BattleLinesGameTest, FlankGameTest, PackHuntGameTest,
                                  SunShelterGameTest, ThreatGameTest, DangerAwarePathingGameTest, KitingGameTest,
                                  CoverGameTest, DodgeGameTest, AmbushGameTest and BreachGameTest
src/gametest/resources/data/     The test environments of the game tests, such as a fixed
                                  time of day
docs/                            Design documents and the config reference, listed under Design documents
CONTRIBUTING.md                  Branch model, what a change must include, releases
CHANGELOG.md                     What each release contains
```

### Adding a mechanic

Read [`docs/DESIGN-PRINCIPLES.md`](docs/DESIGN-PRINCIPLES.md) first. It states the
rules every mechanic must follow, including the pressure levels its steps run at.

1. Put the mechanic's code in its own package, for example
   `src/main/java/io/github/zbvirus/smartmobs/<mechanic>/`.
2. If it needs to run when the server starts, give it a class that implements
   `DedicatedServerModInitializer` and add the class to the `server` list under
   `entrypoints` in `src/main/resources/fabric.mod.json`. The list can hold any
   number of entrypoints.
3. If it uses a Fabric API module, add the module as a dependency in
   `build.gradle` and list its id under `depends` in `fabric.mod.json`. Only list
   modules the mod actually uses.
4. Add its options to `ConfigOptions` in the `config` package, in a group named
   after the mechanic, and document them in [`docs/CONFIG.md`](docs/CONFIG.md).
   Read them in the mechanic through `ConfigManager.config()`.
5. Add unit tests for logic that needs no server in `src/test/java`, and game
   tests for behaviour that needs running mobs in `src/gametest`.
6. Get the mob's memory record with `MemoryStore.memory(mob)`. The first call
   creates it, and it is removed for you when the mob leaves its level, so you
   never remove it yourself. Store the game time next to anything that expires
   and read it back with the lifetime from the config, as `MobMemory` does for
   the attacker. If the mechanic needs a field that `MobMemory` does not have,
   add it there in the mechanic's own change, with its game time if it expires.
7. Get the mob's pressure level with `MobDifficulty.level(mob)` when a behaviour
   of the mechanic starts, and keep that level until the behaviour ends: the
   method may return a new level the next time, because the stored level is
   computed again when it is older than `general.levelRefreshTicks`. Compare the
   level with the mechanic's `<name>Levels` option to decide which step of the
   behaviour runs. Do not compute the place tier or the world stage yourself.

Unit tests that touch Minecraft classes work without extra setup because they run
under Fabric Loader (`fabric-loader-junit`).

A game test that changes the clock or the config while it runs names its own
test environment in
`src/gametest/resources/data/smartmobs-gametest/test_environment/`. Tests that
share an environment run at the same time, and environments run one after
another, so a test that changes the clock is alone in its environment.

Two rules keep such a game test stable; `DifficultyGameTest` shows both:

- Set the clock in the step in which the test reads the time of day, and bring
  the level's sky brightness up to date afterwards, as the next tick would
  (`setClock`). The clock an environment sets when its batch starts has moved
  on by the time the test reads it: on a fast or unthrottled server, game time
  runs through thousands of ticks in the first seconds after the start.
- Wait for the light to settle before asserting on it (`waitFor`). The light
  engine computes the shadow of placed blocks in the ticks after they are
  placed, so a fixed number of ticks is not enough.

## Contributing

Work happens on short-lived branches and arrives on `main` through pull requests
that are squash merged after the build check passes. See
[CONTRIBUTING.md](CONTRIBUTING.md) for the branch model, a worked example, commit
message style and how releases are made.

## Design documents

- [`docs/BEHAVIOUR.md`](docs/BEHAVIOUR.md): the short reference of what each mob does.
- [`docs/CONFIG.md`](docs/CONFIG.md): the reference for every config option, the validation rules of the config file and the reload command.
- [`docs/MECHANICS.md`](docs/MECHANICS.md): the mechanics with their grades,
  scores and risks, the recommendations and the open questions.
- [`docs/DESIGN-PRINCIPLES.md`](docs/DESIGN-PRINCIPLES.md): the rules every
  mechanic must follow, and the difficulty model.
- [`docs/TOP-10.md`](docs/TOP-10.md): the ten highest-scoring mechanics and the
  suggested order of work.
- [`docs/BACKLOG.md`](docs/BACKLOG.md): the remaining mechanics, by score.

## Versions

| Component | Version |
| --- | --- |
| Minecraft | 26.3 |
| Fabric Loader | 0.20.1 |
| Fabric API | 0.169.0+26.3 |
| Fabric Loom | 1.19.7 |
| Gradle | 9.8.0 |
| JUnit | 5.14.2 |

The versions are pinned in `gradle.properties` and `gradle/wrapper/gradle-wrapper.properties`.
The mod version is set in `src/main/resources/fabric.mod.json`; the built jar is
named after it.

## Licence

MIT. See [LICENSE](LICENSE).
