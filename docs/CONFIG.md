# Configuration

Smart Mobs is configured in one JSON file. Every mechanic has an on/off option, and every number a mechanic depends on is an option with a default. This document is the reference for every option: what it means, its range and its default.

## The file

The file is `config/smartmobs.json` in the server directory, next to `server.properties`. In single-player it is in the world's save folder. In development it is `run/config/smartmobs.json`.

- When the server starts and the file does not exist, it is created with the default values.
- The file is read when the server has started. A value that is used in the file is not valid, the mod uses a safe value instead, logs a warning and keeps starting. A problem in the file never stops the server.
- A valid file is never rewritten by the mod. Values the mod corrected are used in memory only, so the file stays as it was written.
- An option that is missing from the file gets its default, without a warning. After an update adds options, copy them from this document to use something other than the default.

The file as it is created:

```json
{
  "general": {
    "schemaVersion": 1,
    "tickIntervalTicks": 10,
    "worldStageDays": [8, 24, 48],
    "worldAgeStepDays": 24,
    "levelRefreshTicks": 200,
    "decisionRetryTicks": 60,
    "maxDecisionMemory": 4096
  },
  "revenge": {
    "enabled": true,
    "grudgeMemorySeconds": 45,
    "revengeRadius": 32,
    "grudgeMemorySecondsHigh": 90,
    "revengeRadiusHigh": 48,
    "grudgeMemorySecondsMax": 180,
    "revengeRadiusMax": 64,
    "revengeLevels": [2, 3],
    "skippedTypes": ["minecraft:wither", "minecraft:warden", "minecraft:zombified_piglin"]
  },
  "reinforcements": {
    "enabled": true,
    "reinforcementRadius": 16,
    "reinforcementChance": 0.75,
    "maxReinforcements": 6,
    "reinforcementsLevels": [2, 3],
    "reinforcementChanceHigh": 0.9,
    "maxReinforcementsHigh": 8,
    "reinforcementChanceMax": 1.0,
    "maxReinforcementsMax": 12,
    "reinforcementChanceNoLeader": 0.5,
    "maxReinforcementsNoLeader": 2,
    "leaderChance": 0.05,
    "leaderChanceMax": 0.3,
    "mixedGroupsFromStage": 3,
    "leaderAlertCooldownTicks": 100
  },
  "retreat": {
    "enabled": true,
    "retreatChance": 0.85,
    "tryToHide": true,
    "retreatHealthFraction": 0.35,
    "retreatDurationTicks": 50,
    "retreatCooldownTicks": 220,
    "retreatCooldownTicksHigh": 140,
    "retreatLevels": [3, 4],
    "retreatDistance": 14,
    "retreatSpeed": 1.3,
    "retreatGiveUpDistance": 28,
    "skippedTypes": ["minecraft:wither", "minecraft:warden"]
  },
  "recover": {
    "enabled": true,
    "startChance": 0.8,
    "recoverHealthFraction": 0.6,
    "recoverMaxTicks": 200,
    "recoverSafeDistance": 16,
    "recoverSpeed": 1.0,
    "recoverLevels": [4]
  },
  "flee": {
    "enabled": true,
    "tryToHide": true,
    "hideChance": 0.85,
    "passiveFleeRadius": 10,
    "waryPlayerRadius": 7,
    "waryPlayerRadiusHigh": 10,
    "fleeDistance": 10,
    "fleeSpeed": 1.25,
    "minFleeTicks": 30,
    "fleeStopDistance": 15,
    "fleeMemoryTicks": 200,
    "waryOfArmedPlayers": true,
    "fleeCheckTicks": 20,
    "fleeLevels": [1, 3],
    "maxAffectedAnimals": 16
  },
  "herdAlarm": {
    "enabled": true,
    "herdAlarmRadius": 12,
    "herdAlarmHopDistance": 12,
    "herdAlarmMax": 8,
    "herdAlarmCooldownTicks": 100,
    "herdAlarmLevels": [2]
  },
  "giveUp": {
    "enabled": true,
    "giveUpChance": 0.9,
    "giveUpSeconds": 30,
    "giveUpDistance": 48,
    "giveUpSecondsHigh": 60,
    "giveUpDistanceHigh": 96,
    "giveUpSecondsMax": 120,
    "giveUpDistanceMax": 192,
    "giveUpLevels": [3, 4],
    "giveUpCooldownTicks": 100,
    "giveUpCheckTicks": 20,
    "giveUpTrackingRadius": 64,
    "maxTrackedMobs": 32
  },
  "alarmSounds": {
    "enabled": true,
    "alarmSoundVolume": 1.0,
    "alarmSoundCooldownTicks": 40
  },
  "search": {
    "enabled": true,
    "startChance": 0.85,
    "searchMemorySeconds": 30,
    "searchDurationTicks": 100,
    "searchDurationTicksHigh": 200,
    "searchRadius": 8,
    "searchRadiusHigh": 12,
    "searchSpeed": 1.0,
    "searchLevels": [2, 4],
    "searchRequiresLineOfSight": true,
    "searchAttackPosition": true
  },
  "patrol": {
    "enabled": true,
    "startChance": 0.8,
    "patrolRadius": 8,
    "patrolRadiusHigh": 12,
    "patrolPoints": 3,
    "patrolDurationTicks": 200,
    "patrolDurationTicksHigh": 400,
    "patrolSpeed": 1.0,
    "patrolWaypointPauseTicks": 20,
    "patrolCooldownTicks": 200,
    "patrolLevels": [3, 4]
  },
  "numbers": {
    "enabled": true,
    "backOffChance": 0.75,
    "gatherChance": 0.7,
    "numbersRadius": 12,
    "numbersAdvantage": 2,
    "numbersAdvantageHigh": 1,
    "numbersLevels": [2, 3],
    "numbersBackoffTicks": 60,
    "numbersBackoffDistance": 10,
    "numbersBackoffSpeed": 1.1,
    "numbersCooldownTicks": 100,
    "numbersCheckTicks": 20,
    "maxAffectedMobs": 16,
    "numbersGatherEnabled": true,
    "numbersGatherLevels": [2, 4],
    "numbersGatherRadius": 12,
    "numbersGatherGroupSize": 3,
    "numbersGatherGroupSizeHigh": 4,
    "numbersGatherLeaderBonus": 2,
    "numbersGatherWaitTicks": 80,
    "numbersGatherWaitTicksHigh": 120,
    "numbersHoldDistance": 6
  },
  "placeMemory": {
    "enabled": true,
    "detourChance": 0.9,
    "placeMemoryRadius": 8,
    "placeMemoryRadiusHigh": 12,
    "placeMemoryDecaySeconds": 300,
    "placeMemoryDecaySecondsHigh": 600,
    "placeMemoryThreshold": 3,
    "placeMemoryCheckTicks": 20,
    "placeMemoryCheckRadius": 16,
    "placeMemorySpeed": 1.0,
    "placeMemoryDetourTicks": 100,
    "placeMemoryLevels": [2, 4],
    "maxRememberedSpots": 256,
    "maxAffectedMonsters": 16
  },
  "villageShelter": {
    "enabled": true,
    "startChance": 0.9,
    "golemSearchRadius": 24,
    "golemSearchRadiusHigh": 32,
    "villagerShelterDuration": 200,
    "villagerShelterCooldownTicks": 100,
    "villagerRunSpeed": 1.2,
    "villageShelterLevels": [2, 3],
    "villageShelterCheckTicks": 20,
    "maxAffectedVillagers": 16
  },
  "battleLines": {
    "enabled": true,
    "startChance": 0.85,
    "leaderRadius": 16,
    "leaderRadiusHigh": 24,
    "rangedStandoffDistance": 8,
    "rangedStandoffDistanceHigh": 12,
    "maxLineAllies": 4,
    "meleeCohesionEnabled": true,
    "cohesionRadius": 6,
    "battleLinesRadius": 24,
    "battleLinesSpeed": 1.1,
    "battleLinesLevels": [2, 3],
    "battleLinesCheckTicks": 20,
    "maxAffectedMonsters": 16
  },
  "sunShelter": {
    "enabled": true,
    "startChance": 0.9,
    "sunShelterRadius": 8,
    "sunShelterRadiusHigh": 12,
    "sunShelterSearchTicks": 40,
    "sunShelterSpeed": 1.1,
    "sunShelterLevels": [2, 3],
    "sunShelterCooldownTicks": 60,
    "maxAffectedSunMobs": 16
  },
  "safePathing": {
    "enabled": true,
    "safePathMaxDrop": 3
  },
  "threat": {
    "enabled": false,
    "hesitateChance": 0.6,
    "backOffChance": 0.75,
    "threatArmourWeight": 0.5,
    "threatAllyWeight": 0.5,
    "threatBackOffMargin": 1.0,
    "threatHesitationTicks": 40,
    "threatBackOffTicks": 60,
    "threatBackOffDistance": 10,
    "threatCooldownTicks": 100,
    "threatAllyRadius": 12,
    "threatAssessRadius": 12,
    "threatAssessRadiusHigh": 16,
    "threatLevels": [3, 4],
    "threatCheckTicks": 20,
    "maxAssessedMonsters": 16
  },
  "kiting": {
    "enabled": false,
    "startChance": 0.85,
    "rangedMinDistance": 4,
    "rangedMaxDistance": 12,
    "rangedMaxDistanceHigh": 16,
    "rangedKiteSpeed": 1.1,
    "kitingLevels": [2, 3],
    "kitingCheckTicks": 20,
    "maxAffectedArchers": 16
  },
  "ambush": {
    "enabled": false,
    "ambushMinDistance": 6,
    "ambushMaxDistance": 16,
    "ambushChance": 0.25,
    "ambushChanceHigh": 0.5,
    "ambushWaitTicks": 100,
    "ambushCooldownTicks": 200,
    "ambushRepositionRadius": 6,
    "ambushRepositionRadiusHigh": 8,
    "ambushSpeed": 1.0,
    "ambushLevels": [3, 4],
    "ambushCheckTicks": 20,
    "maxAffectedCreepers": 8
  },
  "coverApproach": {
    "enabled": false,
    "startChance": 0.8,
    "coverSearchRadius": 8,
    "coverSearchRadiusHigh": 12,
    "coverMinDistance": 4,
    "coverMaxDetour": 12,
    "coverSpeed": 1.1,
    "coverLevels": [2, 4],
    "coverCheckTicks": 20,
    "coverQueryRadius": 24,
    "coverStallTicks": 40,
    "coverCooldownTicks": 100,
    "maxAffectedMonsters": 16
  },
  "flank": {
    "enabled": true,
    "startChance": 0.85,
    "flankLeaderRadius": 16,
    "flankLeaderRadiusHigh": 24,
    "flankRadius": 12,
    "flankAngleSpread": 180.0,
    "maxFlankers": 6,
    "maxFlankersHigh": 8,
    "flankSpeed": 1.1,
    "flankLevels": [2, 3],
    "flankCheckTicks": 20,
    "flankQueryRadius": 24,
    "maxAffectedMonsters": 16
  },
  "packHunt": {
    "enabled": true,
    "cutOffChance": 0.8,
    "packHuntRadius": 16,
    "packHuntRadiusHigh": 20,
    "packHuntMax": 4,
    "packHuntMaxHigh": 6,
    "packHuntPreyTypes": ["minecraft:sheep", "minecraft:rabbit", "minecraft:chicken"],
    "packHuntSpeed": 1.1,
    "packHuntInterceptDistance": 4,
    "packHuntLevels": [2, 3],
    "packHuntCheckTicks": 20,
    "packHuntQueryRadius": 24,
    "maxAffectedHunters": 16
  },
  "dodge": {
    "enabled": false,
    "dodgeChance": 0.35,
    "dodgeChanceHigh": 0.5,
    "dodgeRadius": 3,
    "dodgeRadiusHigh": 4,
    "dodgeDistance": 2.5,
    "dodgeSpeed": 1.3,
    "dodgeLookaheadTicks": 5,
    "dodgeCooldownTicks": 40,
    "dodgeLevels": [2, 3],
    "dodgeCheckTicks": 5,
    "dodgeQueryRadius": 16,
    "maxProjectiles": 32,
    "maxDodgingMobs": 8
  },
  "breach": {
    "enabled": true,
    "orderChance": 0.9,
    "breachLeaderRadius": 16,
    "breachLeaderRadiusHigh": 24,
    "breachMinGroup": 3,
    "breachGroupRadius": 8,
    "breachRadius": 6,
    "breachRadiusHigh": 8,
    "breachMaxBlastResistance": 3.0,
    "breachMaxBlastResistanceHigh": 6.0,
    "breachSpeed": 1.1,
    "breachLevels": [2, 3],
    "breachCheckTicks": 20,
    "breachQueryRadius": 24,
    "maxAffectedCreepers": 8,
    "breachLastSeenSeconds": 30
  },
  "leader": {
    "enabled": true,
    "leaderKeepDistance": 10,
    "leaderFollowBand": 4,
    "leaderSpeed": 1.0,
    "leaderCheckTicks": 20,
    "leaderQueryRadius": 32,
    "maxAffectedLeaders": 8
  },
  "debug": {
    "enabled": false,
    "toChat": true,
    "toServerLog": true,
    "chatRadius": 32,
    "chatCooldownTicks": 20,
    "mechanics": []
  }
}
```

Each mechanic has its own object, named after the mechanic. `enabled` switches the mechanic off as a whole; its other options are listed in the same object and arrive with the mechanic.

## Reloading

```
smartmobs reload
```

Run this in the server console, in chat as a single-player world host (cheats are not required), or as a player with permission level 2 or higher (operator / cheats enabled). Ordinary players on a multiplayer server do not see it and cannot run it. It reads the file again while the server runs, validates it with the same rules as at start, and reports how many values it corrected, for example `Smart Mobs config reloaded: 2 corrections`. Each correction is logged as a warning.

Mechanics read their options through the loaded config each time they need a value, so a reload takes effect without a restart.

## Validation rules

The file must be strict JSON: no comments, no trailing commas, names in double quotes.

| Problem in the file | What the mod uses | Logged |
| --- | --- | --- |
| A number outside its range | The nearest limit of the range | A warning |
| A value of the wrong type, such as `"10"` for an integer or `"true"` for a boolean | The option's default | A warning |
| A list that breaks its rule, such as the wrong length, values that are not increasing or an entry that is not an identifier | The option's default | A warning |
| An unknown key or an unknown group | Nothing; the key is ignored | A warning |
| A missing option | The option's default | Nothing |
| A `schemaVersion` newer than this version of the mod reads | The whole file is replaced with the defaults | A warning |
| A file that is not valid JSON, or not a JSON object | The whole file is replaced with the defaults | An error |

Each warning is logged once per load and names the option, the value in the file and the value used instead, for example:

```
[WARN] Config option 'general.tickIntervalTicks' has the value 5000, which is outside the allowed range (a whole number from 1 to 200). Using 200 instead.
[WARN] Config option 'revenge.enabled' has the value "yes", but must be true or false. Using true (the default) instead.
```

Before an unreadable file is replaced, it is renamed to `smartmobs.json.bak`. If that name exists, the next free name of `smartmobs.json.bak.1`, `smartmobs.json.bak.2` and so on is used, so no earlier backup is overwritten. The log says where the file was moved.

## Options

### General

Shared by every mechanic. The group is `general`.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `schemaVersion` | The version of the file's layout. Raise it only as the documentation of a newer version says. A file with a newer version than this build reads is replaced. | `1` | `1` |
| `tickIntervalTicks` | How many server ticks pass between two runs of the shared periodic pass of the mechanics. 20 ticks are one second. | 1 to 200 | 10 |
| `worldStageDays` | The first game day of world stages 2, 3 and 4, in that order. Stage 1 is everything before the first entry. | Three whole numbers, each from 0 to 100000, each greater than the one before | `[8, 24, 48]` |
| `worldAgeStepDays` | How many game days past the last entry of `worldStageDays` add one age step. The age step starts at `worldStage - 1` (0 in stage 1, 1 in stage 2, 2 in stage 3, 3 in stage 4) and rises without limit with this many days per step. It raises only numbers that are already options, up to their maxima, and never changes the pressure level (see [DESIGN-PRINCIPLES.md](DESIGN-PRINCIPLES.md) rule 5). | 1 to 1000 | `24` |
| `levelRefreshTicks` | How old a mob's stored pressure level may be, in server ticks, before it is computed again the next time a mechanic asks for it. 20 ticks are one second. The level is never computed on its own; it is only computed when a mechanic asks for it and the stored level is at least this old. A behaviour keeps the level it started with until it ends. | 20 to 1200 | `200` |
| `decisionRetryTicks` | How long, in server ticks, a mechanic waits after a failed decision roll before it may roll the same decision for the same mob again. 20 ticks are one second. | 10 to 400 | `60` |
| `maxDecisionMemory` | Cap on the per-server map of mob decision retry entries. When the map is full, the oldest entry is evicted first. | 1 to 65536 | `4096` |

The world stages and the pressure levels they lead to are described in [DESIGN-PRINCIPLES.md](DESIGN-PRINCIPLES.md). The default days are starting points and have not been playtested.

#### Shared decision rolls

Every mechanic that newly starts an episode first rolls its start chance through one shared rule. The roll happens only when the mechanic's own start conditions are met and only for a new start, never on a continuation pass, so an active behaviour is not interrupted by a failed roll. A passing roll lets the mechanic start as before and clears any pending retry for that mob and mechanic. A failing roll leaves that mechanic not started this time; other mechanics still roll their own chances, so overlapping decisions can alternate. It records a retry time `decisionRetryTicks` from now for that mob and mechanic, and that mechanic does not roll for that mob again until the retry time has passed. The retry entries live in one map per server, keyed by mob and mechanic, capped at `maxDecisionMemory` entries with the oldest evicted first; entries are removed when the mob unloads or the server stops. The lookup costs one map get per start check and no entity query or per-tick work. Flee is the exception to "not started": a failed `flee.hideChance` roll still starts the flee but uses the straight-away safe destination; ambush and dodge already have their own chance options and keep them. The leader, alarm sounds and the reinforcement alert itself add no roll.

#### How the place tier is read

The mod computes the place tier of a mob from four facts it reads where the mob stands:

| Tier | When |
| --- | --- |
| 4 | The mob is in the End. Or the block the mob stands on is inside a piece of a bastion remnant, an ancient city, a trial chamber, a woodland mansion or an ocean monument. |
| 3 | The mob is in the Nether and not in a bastion remnant. |
| 2 | The mob is in the Overworld and it is night, or the sky light does not reach the mob. The mob is in a dimension added by another mod. |
| 1 | The mob is in the Overworld, it is day and the sky light reaches the mob. |

- **Day or night** is what the game itself uses to decide whether a bed can be used: it is day while the sky light level of the world is 12 or higher out of 15. Rain at noon lowers it to 12 and the day stays day. A thunderstorm lowers it to 10 and counts as night, so the surface is tier 2 during a thunderstorm, as it is after sunset and before sunrise.
- **Sky light** reaches the mob when the sky light at the block of the mob's eyes is full, the same test the game uses to decide whether a mob can see the sky. Glass above the mob and a single block directly overhead still let the light in from the side. A roof of a few blocks does not. Water or leaves in the block of the eyes, or directly above it, dim the light below full, so they do not count either; a mob wading in water below its eyes, or under a canopy that is higher, still has full sky light at its eyes and stays in tier 1.
- **A late-game structure** is detected the way the game checks its own structures: the block is inside the bounding box of a piece of the structure. A mob standing on the roof of a mansion or on the ground above a buried ancient city is not inside it. All six structures of the design principles can be detected this way. End cities are not checked separately because the whole End is tier 4.
- **The game day** of the world stage is the Overworld clock divided by the length of a day, 24000 ticks. It is the day number the debug screen shows, and `/time set` changes it. It is the same in every dimension.

The tier, the game day and the resulting pressure level are read only when a mechanic asks for the level of a mob and the stored level is older than `levelRefreshTicks`. Nothing checks the loaded mobs on its own.

### Revenge

The group is `revenge`. The mechanic is described in [MECHANICS.md](MECHANICS.md#31-revenge). It is implemented in this build: every living mob remembers the living attacker that hurt it, the game time and the last position where it saw the attacker, and a monster at pressure level 2 or higher keeps a grudge that sets its target at once if it has none and re-acquires the attacker when it has no target, can see it and it is within the radius. A monster that is retreating is not targeted by the hit and is not re-acquired while the retreat runs. Level 1 does nothing, and bosses and brain-based mobs listed in `skippedTypes` never take a grudge.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the revenge mechanic runs. When false, revenge sets no grudge and re-targets nothing; the damage event still records the attacker in memory for flee and reinforcements. | `true` or `false` | `true` |
| `grudgeMemorySeconds` | How long a grudge lasts at the base step (the first entry of `revengeLevels` and up to the step before the second entry), in seconds. 20 ticks are one second. | 1 to 300 | `45` |
| `revengeRadius` | Radius in blocks within which the attacker is re-acquired at the base step. | 1 to 64 | `32` |
| `grudgeMemorySecondsHigh` | How long a grudge lasts at the stronger step (the second entry of `revengeLevels` and up), in seconds. | 1 to 300 | `90` |
| `revengeRadiusHigh` | Radius in blocks within which the attacker is re-acquired at the stronger step. | 1 to 64 | `48` |
| `grudgeMemorySecondsMax` | The memory time the stronger step grows to as the world's age step rises from 3 to 11 (rule 5). | 1 to 300 | `180` |
| `revengeRadiusMax` | The radius the stronger step grows to as the world's age step rises from 3 to 11 (rule 5). | 1 to 64 | `64` |
| `revengeLevels` | The lowest pressure level of each active step, in order: the base behaviour, then the stronger memory time and radius. Below the first entry nothing runs. | Two whole numbers from 1 to 4, each greater than the one before | `[2, 3]` |
| `skippedTypes` | Entity ids that never take a grudge, never alert, never alert others and are never made a leader, in namespace:path form. Defaults to the Wither and the Warden, the boss and brain-based mobs of rule 8, and the Zombified Piglin, which is neutral and whose anger works differently. | A list of entity ids, each in namespace:path form such as `minecraft:zombie`; an empty list is allowed | `["minecraft:wither", "minecraft:warden", "minecraft:zombified_piglin"]` |

### Reinforcements

The group is `reinforcements`. The mechanic is described in [MECHANICS.md](MECHANICS.md#32-reinforcements). It is implemented in this build: when a living mob is hit by a living attacker, nearby mobs within `reinforcementRadius` of the victim may be alerted. The alert runs at the pressure level the victim had at the hit, and the world's age step is taken at the same moment. Monsters of the same type are alerted even without a leader, with `reinforcementChanceNoLeader` and up to `maxReinforcementsNoLeader`. With a living leader within the radius (of any type; only a zombie can be a leader) the chance is `reinforcementChance` and the cap `maxReinforcements`, and at the second entry of `reinforcementsLevels` and above the high chance and cap apply, growing with the age step toward `reinforcementChanceMax` and `maxReinforcementsMax`. From world stage `mixedGroupsFromStage` and with a leader within the radius, the alert reaches monsters of every type within the radius, not only the same type. Animals alert at the first entry of `fleeLevels` (1 by default) and above, need no leader and stay same-type. Each candidate is shuffled and gets its own roll against the chance. Monsters do nothing at level 1, and a type listed in `revenge.skippedTypes` is never alerted and never alerts others. Each living leader can issue a reinforcement alert only once per `leaderAlertCooldownTicks`: while that cooldown runs, a hit near the leader raises no alert at all and no sound plays. The shared `alarmSounds.alarmSoundCooldownTicks` still governs only sound playback.

A monster with no target, a valid attacker (the same validity rule as revenge, including no creative or spectator players) and line of sight targets the attacker at once; otherwise it only remembers the attacker and its last position, and revenge can re-acquire it when it sees the attacker. An alerted monster is registered with revenge so that later re-acquisition works, keeping the age step taken at the hit. Animals only remember the attacker, and flee does the rest. An alerted mob never alerts others, so there is no chain reaction. If at least one monster is alerted, the nearest living leader within the radius plays its own vanilla ambient sound through the alarm sound rules in [Alarm sounds](#alarm-sounds) (the `alarmSounds` group, shared cooldown and master switch); killing a leader stops it enabling new alerts, while mobs already alerted keep their target.

A leader is the game's own leader zombie: a `Zombie` that is not a `ZombifiedPiglin` and whose `SPAWN_REINFORCEMENTS_CHANCE` attribute has the `minecraft:leader_zombie_bonus` modifier. The game adds the modifier, with a max health modifier of the same id, when its own roll makes a leader; the modifiers are saved with the mob. The mod never names mobs, and a custom name never makes a leader; a mob named by an earlier build is an ordinary named mob. As the exception to rule 1 in the design principles, when a zombie (including a husk, drowned or zombie villager) spawns fresh at the first entry of `reinforcementsLevels` or above, on Normal or Hard difficulty (never on Easy), and the game did not already make it a leader, the mod rolls the extra chance `min(leaderChanceMax, leaderChance * ageStep)` at the world's age step. On success it applies the same two attribute modifiers with the same id and the same random ranges, sets the mob to break doors and sets its health to the maximum. A new world has age step 0 and so gets only the game's own leaders; a mob loaded from disk is never rolled again. Animals never have leaders.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the reinforcements mechanic runs. When false, nothing is alerted and no new leaders are made. | `true` or `false` | `true` |
| `reinforcementRadius` | Radius in blocks around the mob that was hit in which candidate mobs are alerted and a living leader of any type enables a monster alert or mixed groups. | 1 to 64 | `16` |
| `reinforcementChance` | Chance for each candidate at the base step (the first entry of `reinforcementsLevels` up to the step before the second entry) when a leader is within the radius. | 0.0 to 1.0 | `0.75` |
| `maxReinforcements` | Cap on responders at the base step when a leader is within the radius. | 1 to 128 | `6` |
| `reinforcementsLevels` | The lowest pressure level of each active step, in order: the base behaviour, then the higher chance and cap. Below the first entry nothing runs. | Two whole numbers from 1 to 4, each greater than the one before | `[2, 3]` |
| `reinforcementChanceHigh` | Chance for each candidate at the stronger step (the second entry of `reinforcementsLevels` and up) when a leader is within the radius. The high value grows with the age step toward `reinforcementChanceMax`. | 0.0 to 1.0 | `0.9` |
| `maxReinforcementsHigh` | Cap on responders at the stronger step when a leader is within the radius. The high value grows with the age step toward `maxReinforcementsMax`. | 1 to 128 | `8` |
| `reinforcementChanceMax` | The chance the stronger step grows to as the world's age step rises from 3 to 11 (rule 5). | 0.0 to 1.0 | `1.0` |
| `maxReinforcementsMax` | The cap the stronger step grows to as the world's age step rises from 3 to 11 (rule 5). | 1 to 128 | `12` |
| `reinforcementChanceNoLeader` | Chance for each same-type candidate when no leader is within the radius. | 0.0 to 1.0 | `0.5` |
| `maxReinforcementsNoLeader` | Cap on same-type responders when no leader is within the radius. | 1 to 128 | `2` |
| `leaderChance` | Base extra chance that a fresh zombie spawn at the first entry of `reinforcementsLevels` or above becomes a leader, multiplied by the world's age step. | 0.0 to 1.0 | `0.05` |
| `leaderChanceMax` | Cap on the extra leader chance as the world ages. | 0.0 to 1.0 | `0.30` |
| `mixedGroupsFromStage` | World stage from which a leader within the radius lets a monster alert reach monsters of every type, not only the same type. | 1 to 4 | `3` |
| `leaderAlertCooldownTicks` | Per-leader minimum time between two reinforcement alerts it issues, in server ticks. While it runs, a hit near that leader alerts nobody and plays no sound. 20 ticks are one second. | 1 to 1200 | `100` |

Reinforcements also uses `revenge.skippedTypes` (see [Revenge](#revenge)): a type listed there is never alerted and never alerts others, and is never made a leader. A list of its own is not added. The default includes `minecraft:zombified_piglin`, because it is neutral and its anger works differently.

### Alarm sounds

The group is `alarmSounds`. The mechanic is described in [MECHANICS.md](MECHANICS.md#418-alarm-calls-you-can-hear) (section 4.18). It is implemented in this build: alarm sounds are feedback that make the herd alarm and the leader alert readable. No new sound file is added; the mob plays its own vanilla ambient sound from its position at the configured volume and its normal voice pitch, server-side only. When an animal starts a herd alarm, the animal that saw the threat plays its sound; each chain pass plays at most one sound, from the newly alarmed animal nearest the threat; when reinforcements alert monsters and a living leader is present, the leader plays its sound. One shared per-server cooldown of `alarmSoundCooldownTicks` gates every alarm sound together, so a sound fewer ticks after any other alarm sound is skipped. The mechanic has no pressure level of its own: it follows the behaviours that trigger it, and turning it off changes no behaviour. It changes no mob stat or ability and adds one sound event per alert or alarm pass when the cooldown allows it, with no queries and no per-tick work.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether alarm sounds play at all. When false, no alarm sound plays, including the leader's alert sound; the behaviours (alerts, alarms, fleeing) are unchanged. | `true` or `false` | `true` |
| `alarmSoundVolume` | Volume passed to the mob's own vanilla ambient sound. A volume of 0 effectively turns the sound off. | 0.0 to 4.0 | `1.0` |
| `alarmSoundCooldownTicks` | Shared per-server minimum time between any two alarm sounds (leader alert, herd alarm start and chain pass), in server ticks. 20 ticks are one second. | 1 to 400 | `40` |

### Retreat

The group is `retreat`. The mechanic is described in [MECHANICS.md](MECHANICS.md#33-retreat). It is implemented in this build: a monster that takes damage from a living attacker while strictly below `retreatHealthFraction` of its health, at the base pressure level or higher and past its retreat cooldown, turns away from that attacker. The attacker is the entity that landed the hit, or the shooter of a projectile; the monster's current target is cleared and is not used as the threat. The retreat runs for up to `retreatDurationTicks`, moves the monster through its own navigation to a point `retreatDistance` blocks from the threat at the `retreatSpeed` multiplier, and clears the target again on each check so another behaviour that sets a target does not cancel it. When `tryToHide` is on, the monster checks seven points at that distance around the threat in order (straight away, then 30, 60 and 90 degrees to either side), chooses the first the threat cannot see, and falls back to straight away when all seven are visible; the point is chosen once at the start and kept for the retreat, and barrier blocks never count as cover because they are invisible test and map walls, not real hiding places. No attribute is changed and no sound is played. The retreat ends after its duration, when the threat is farther than `retreatGiveUpDistance`, when the monster or the threat dies, when the monster leaves the level, or when the mechanic is switched off. After it ends the cooldown applies from the time it ended: `retreatCooldownTicks` at the base level, `retreatCooldownTicksHigh` at the stronger level. A retreat starts only from a hit; a monster does not start one later without a new hit. A type listed in `skippedTypes` is left alone. Nothing runs at pressure levels 1 and 2; level 3 and up is the base behaviour and `retreatLevels` gives the lowest level of each step. The level is taken when the retreat starts and kept for its duration and cooldown. Its in-world reason is the surroundings and the world's age, as described in MECHANICS.md: caves, the Nether and the End are home ground with somewhere to go, and on the daylight surface it is the hardened monsters of an old world. The retreat runs from the damage event and from a small per-server set of retreating monsters checked every `general.tickIntervalTicks`; it adds no goals to mobs and makes no entity query.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the retreat mechanic runs. | `true` or `false` | `true` |
| `retreatChance` | Chance that a hurt monster below the health fraction and past its cooldown starts a retreat on a hit. A failed roll leaves the monster to react normally. | 0.0 to 1.0 | `0.85` |
| `tryToHide` | Whether the monster prefers an escape point the threat cannot see. When true it checks the seven points at `retreatDistance` from the threat in order (straight away, then 30, 60 and 90 degrees to either side), takes the first the threat cannot see, and uses straight away when none is hidden; when false it runs straight away with no visibility raycasts. Barrier blocks do not count as cover. Danger-aware pathing skips dangerous candidates among the seven when `safePathing.enabled` is on. | `true` or `false` | `true` |
| `retreatHealthFraction` | Health fraction below which a hurt monster starts a retreat. The fraction must be strictly below this value. | 0.05 to 1.0 | `0.35` |
| `retreatDurationTicks` | How long a retreat lasts, in server ticks. 20 ticks are one second. | 1 to 1200 | `50` |
| `retreatCooldownTicks` | How long after a retreat at the base level the monster must wait before it can retreat again, in server ticks. | 1 to 1200 | `220` |
| `retreatCooldownTicksHigh` | The cooldown after a retreat at the stronger level (`retreatLevels`' second entry), in server ticks. | 1 to 1200 | `140` |
| `retreatLevels` | The lowest pressure level of each active step, in order: the base behaviour, then the shorter `retreatCooldownTicksHigh`. Below the first entry nothing runs. | Two whole numbers from 1 to 4, each greater than the one before | `[3, 4]` |
| `retreatDistance` | How many blocks of distance the monster tries to put between itself and the threat: the escape point lies this far from the threat. With `tryToHide` the point may be up to 90 degrees to either side of the ray from the threat through the monster; otherwise it is on that ray. When the monster is already at least this far away, the escape point is one block further from the threat than the monster. | 1 to 64 | `14` |
| `retreatSpeed` | Navigation speed multiplier while retreating. The mob's movement speed attribute is not changed. | 0.5 to 3.0 | `1.3` |
| `retreatGiveUpDistance` | Distance in blocks beyond which the threat no longer holds the retreat. | 1 to 64 | `28` |
| `skippedTypes` | Entity ids that never start a retreat. Defaults to the Wither and the Warden, the boss and brain-based mobs of rule 8. | A list of entity ids, each in namespace:path form such as `minecraft:zombie`; an empty list is allowed | `["minecraft:wither", "minecraft:warden"]` |

A type listed in `skippedTypes` never starts a retreat. The escape point goes through the shared danger-aware pathing check (see [Danger-aware pathing](#danger-aware-pathing)) when a retreat starts: a candidate at lava, fire, cactus, sweet berry bush, powder snow or over a drop deeper than `safePathMaxDrop` is skipped and the next candidate in order is used, falling back to straight away when every candidate is dangerous. The check covers the destination only, so the path can still cross a hazard.

### Retreating to recover

The group is `recover`. The mechanic is described in [MECHANICS.md 4.5](MECHANICS.md#45-retreating-to-recover). It is implemented in this build as an extension of the retreat in the `retreat` package rather than a separate behaviour: when a retreat ends because its duration ran out (not because the threat got too far, the monster died or left, or the retreat mechanic was switched off), the monster's health is still strictly below `recoverHealthFraction`, and the pressure level kept from the retreat start is at the first entry of `recoverLevels` or above, the monster enters a recovering state instead of returning at once. The target stays cleared. If the threat can see the monster at the moment recovery starts, the monster moves once through its own navigation at the `recoverSpeed` multiplier (no attribute change) to the best safe point from the existing hiding candidates around the threat at `retreatDistance`, using the same hiding and danger-aware helpers as retreat; if the threat cannot see it, it holds position and does not move. Recovery lasts at most `recoverMaxTicks` on the shared `general.tickIntervalTicks` pass and ends early when the threat is farther than `recoverSafeDistance` or is gone, when a new hit from a living attacker lands (which restarts the normal reaction, and a new retreat may start if its cooldown allows), when the monster dies or leaves the level, or when `recover.enabled` or the retreat mechanic is off. No healing is applied and no stats or effects are changed; natural regeneration stays whatever the game gives the mob. The retreat cooldown starts when the recovery ends, so the total wait is the retreat duration plus the recovery and the monster cannot chain recoveries without a new hit. While recovering the monster is not re-acquired by revenge's re-acquire pass and search, patrol and backoff do not move it (it is treated as retreating by those rules), while a new hit still reacts at once. The level is taken when the retreat starts and kept through the recovery and its cooldown. Nothing runs below level 4 by default. A type in `retreat.skippedTypes` never retreats and so never recovers; recovery has no skipped-type list of its own.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the recovery extension runs. When false a retreat ending by its duration sets its cooldown as before and no recovery starts, and an active recovery ends. | `true` or `false` | `true` |
| `startChance` | Chance that a retreat ending by its duration with health still below the fraction and at the recovery level enters recovery. A failed roll leaves the monster to return as before. | 0.0 to 1.0 | `0.8` |
| `recoverHealthFraction` | Health fraction below which a retreat that ended by its duration enters recovery instead of returning. The fraction must be strictly below this value. | 0.05 to 1.0 | `0.6` |
| `recoverMaxTicks` | How long a recovery lasts at most, in server ticks. 20 ticks are one second. | 20 to 1200 | `200` |
| `recoverSafeDistance` | Distance in blocks from the threat beyond which the recovery ends early. The threat being gone ends it too. | 1 to 64 | `16` |
| `recoverSpeed` | Navigation speed multiplier for the one hiding move when the threat can see the monster at the start of recovery. The mob's movement speed attribute is not changed. | 0.5 to 3.0 | `1.0` |
| `recoverLevels` | The lowest pressure level of each active step, in order: the start of recovery. Below the first entry nothing recovers; with `[4]` only pressure level 4 recovers. | One whole number from 1 to 4 | `[4]` |

### Flee

The group is `flee`. The mechanic is described in [MECHANICS.md](MECHANICS.md#34-flee). It is implemented in this build: passive animals run from a visible threat from pressure level 1 and up, and work is done around the players on an interval. When `tryToHide` is on, a fleeing animal or an animal alarmed by the herd alarm checks the seven points at `fleeDistance` from the threat in order (straight away, then 30, 60 and 90 degrees to either side), chooses the first the threat cannot see, and falls back to straight away when all are visible; a chained alarm uses the same rule for the threat position it was given, the point is chosen once at the start and kept for the flee, and barrier blocks never count as cover. On each flee start the shared danger-aware pathing check (see [Danger-aware pathing](#danger-aware-pathing)) skips candidates at hazards or over a drop deeper than `safePathMaxDrop`, keeping the hiding preference among safe ones; with `safePathing.enabled` false the old choice is unchanged.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the flee mechanic runs. | `true` or `false` | `true` |
| `tryToHide` | Whether a fleeing animal prefers an escape point the threat cannot see. When true it checks the seven points at `fleeDistance` from the threat in order (straight away, then 30, 60 and 90 degrees to either side), takes the first the threat cannot see, and uses straight away when none is hidden; when false it runs straight away with no visibility raycasts. Alarmed animals and chained alarms use the same rule. Barrier blocks do not count as cover. Danger-aware pathing skips dangerous candidates among the seven when `safePathing.enabled` is on. | `true` or `false` | `true` |
| `hideChance` | Chance that a new flee start attempts the hiding choice its `tryToHide` option describes. On a failed roll the animal still flees but uses the straight-away safe destination; normal hiding resumes at the next flee start whose roll passes. Alarmed animals and chained alarms roll it too. | 0.0 to 1.0 | `0.85` |
| `passiveFleeRadius` | Radius in blocks for a remembered attacker and a monster to count as a threat. | 1 to 64 | `10` |
| `waryPlayerRadius` | Radius in blocks for a threatening player at the base step. A player counts when sprinting or, when `waryOfArmedPlayers` is on, holding a sword or axe in the main hand. | 1 to 64 | `7` |
| `waryPlayerRadiusHigh` | The wider player radius at the stronger step (`fleeLevels`' second entry). | 1 to 64 | `10` |
| `fleeDistance` | How many blocks of distance the animal tries to put between itself and the threat: the escape point lies this far from the threat. With `tryToHide` the point may be up to 90 degrees to either side of the line from the threat through the animal; otherwise it is on that line. When the animal is already at least this far away, the escape point is one block further from the threat than the animal. | 1 to 64 | `10` |
| `fleeSpeed` | Navigation speed multiplier while fleeing. The mob's movement speed attribute is not changed. | 0.5 to 3.0 | `1.25` |
| `minFleeTicks` | The minimum time a flee lasts, in server ticks. 20 ticks are one second. | 1 to 200 | `30` |
| `fleeStopDistance` | Distance in blocks beyond which a threat no longer keeps a flee going. A threat within this distance and in line of sight extends the flee. | 1 to 64 | `15` |
| `fleeMemoryTicks` | How long a remembered attacker counts as a threat for flee, in server ticks. The default of 200 ticks (10 seconds) is a plain starting value and is not playtested. | 20 to 1200 | `200` |
| `waryOfArmedPlayers` | Whether holding a sword or axe in the main hand makes a player a threat. When false, a sprinting player still counts. | `true` or `false` | `true` |
| `fleeCheckTicks` | How many server ticks pass between two runs of the flee check. | 2 to 200 | `20` |
| `fleeLevels` | The lowest pressure level of each active step, in order: the base behaviour, then the wider `waryPlayerRadiusHigh`. Below the first entry nothing runs. | Two whole numbers from 1 to 4, each greater than the one before | `[1, 3]` |
| `maxAffectedAnimals` | Cap on the number of new animals evaluated around one player in one check. Animals already fleeing are re-evaluated separately. | 1 to 128 | `16` |

### Herd alarm

The group is `herdAlarm`. The mechanic is described in [MECHANICS.md 4.8](MECHANICS.md#48-animals-spread-the-alarm). It is implemented in this build: when an animal starts to flee, other animals of the same entity type within `herdAlarmRadius` are alarmed too, even through a wall, because the alarm is a signal from a herd-mate rather than knowledge of the threat. Only a real flee start starts this distance-only first ring; an animal that was itself alarmed never starts another ring. On the next flee check pass after an animal was alarmed, it passes the alarm on to same-type animals it can see (eye-to-eye vanilla raycast) within `herdAlarmHopDistance`, up to `herdAlarmMax` nearest first. Each newly alarmed animal does the same on its next pass, so the alarm can travel any distance along a chain of animals that can see each other, and stops at a gap where no same-type animal is in sight and within the hop distance. A herd-mate is left alone if it is already fleeing, was alarmed in this chain, leashed, riding or ridden, in love, running a vanilla panic or avoid goal, or still inside its `herdAlarmCooldownTicks` cooldown, so an animal is alarmed at most once per cooldown. At most `herdAlarmMax` are alarmed per alarm or per alarmed animal, nearest first. An alarmed animal flees from the threat position of the animal that alarmed it, with the same escape point and normal flee stop rules, and keeps the pressure level of the animal that saw the threat. The alarm runs at the pressure levels at which `herdAlarmLevels` applies (the first entry and up, 2 by default), so flee starts at level 1 but the herd alarm waits until level 2; its in-world reason is the herd: an animal bolts when its herd-mates bolt. With `enabled` false, or with flee off, the alarm does nothing and flee works as it does without it.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the herd alarm runs when an animal starts to flee. | `true` or `false` | `true` |
| `herdAlarmRadius` | Radius in blocks around the fleeing animal in which herd-mates of the same entity type are alarmed by the first ring. Distance only; a wall does not block the alarm. | 1 to 64 | `12` |
| `herdAlarmHopDistance` | Maximum distance in blocks between an alarmed animal and a herd-mate it can pass the alarm on to. Requires eye-to-eye line of sight; the chain can still cover any total distance. | 1 to 64 | `12` |
| `herdAlarmMax` | Cap on the number of herd-mates one flee start may alarm, and on the number one alarmed animal may pass the alarm to on its next pass, nearest first. | 1 to 128 | `8` |
| `herdAlarmCooldownTicks` | How long an animal must wait, in server ticks, before it can be alarmed again. 20 ticks are one second. | 1 to 1200 | `100` |
| `herdAlarmLevels` | The lowest pressure level at which the herd alarm runs. A list with one whole number; the alarm runs at that level and up. | One whole number from 1 to 4 | `[2]` |

### Giving up

The group is `giveUp`. The mechanic is described in [MECHANICS.md 4.15](MECHANICS.md#415-giving-up). It is implemented in this build: a monster (`Monster`) of any kind, including a vanilla chase the mod did not start, that keeps a target near a player is tracked from the players on an interval. Every `giveUpCheckTicks`, each player has the monsters with a target within `giveUpTrackingRadius` blocks of it queried in one bounded box, and at most the `maxTrackedMobs` nearest per player are evaluated. A per-server map keeps, by mob UUID, the time the current chase was first seen, the mob's position at that time, the target's UUID, the pressure level taken when the chase started and `giveUpUntil`. A chase starts the first time the mob is seen with a target, restarts when the target changes, and restarts with the timer, start position and level taken again on a new hit (any damage to the mob from a living attacker), which also clears `giveUpUntil`. A record is dropped when the mob has no target and is not in a cooldown, when it leaves the level, or when the server stops. A type in `revenge.skippedTypes` is never tracked for giving up.

The time limit ends a chase that has lasted for at least `giveUpSeconds` at pressure levels below the first `giveUpLevels` entry, `giveUpSecondsHigh` at the first entry and up, and `giveUpSecondsMax` at the second entry and up. The distance limit ends a chase when the current target is farther than the matching distance option from where the mob was when the chase started. The level taken at the chase start is kept for the whole chase. Giving up clears the target, stops the mob's navigation and sets `giveUpUntil` to `giveUpCooldownTicks` from then. While that cooldown is running, revenge does not re-acquire the attacker on its interval pass and does not target it on a hit; a new hit is the exception because it clears the cooldown and restarts the chase. A mob that is retreating is still not re-targeted by revenge. Giving up changes behaviour only: no attribute, sound or ability is changed.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the giving-up mechanic runs. When false, no chase is tracked and no cooldown is kept. | `true` or `false` | `true` |
| `giveUpChance` | Chance, checked when a chase reaches its time or distance limit, that the monster gives up. On a failed roll the chase continues and its timers restart from that moment. | 0.0 to 1.0 | `0.9` |
| `giveUpSeconds` | How long a chase lasts at the base step (every pressure level below the first entry of `giveUpLevels`), in seconds. 20 ticks are one second. | 1 to 300 | `30` |
| `giveUpDistance` | How far the target may get from where the mob was when the chase started at the base step, in blocks. The chase ends when the target is farther than this. | 1 to 256 | `48` |
| `giveUpSecondsHigh` | How long a chase lasts at the stronger step (the first entry of `giveUpLevels` and up), in seconds. | 1 to 300 | `60` |
| `giveUpDistanceHigh` | The distance limit at the stronger step, in blocks. | 1 to 256 | `96` |
| `giveUpSecondsMax` | How long a chase lasts at the strongest step (the second entry of `giveUpLevels` and up), in seconds. | 1 to 300 | `120` |
| `giveUpDistanceMax` | The distance limit at the strongest step, in blocks. | 1 to 256 | `192` |
| `giveUpLevels` | The lowest pressure level of the two steps above the base, in order: the high limits, then the maximum limits. The base limits apply below the first entry. | Two whole numbers from 1 to 4, each greater than the one before | `[3, 4]` |
| `giveUpCooldownTicks` | How long after giving up revenge must wait before it may re-acquire that attacker, in server ticks. 0 means no cooldown. A new hit clears the cooldown. | 0 to 1200 | `100` |
| `giveUpCheckTicks` | How many server ticks pass between two runs of the chase tracker. 20 ticks are one second. | 2 to 200 | `20` |
| `giveUpTrackingRadius` | Radius in blocks around each player in which monsters with a target are queried. | 1 to 64 | `64` |
| `maxTrackedMobs` | Cap on the nearest monsters evaluated around one player in one tracking pass. | 1 to 128 | `32` |

Giving up also uses `revenge.skippedTypes` (see [Revenge](#revenge)): a type listed there is never tracked for giving up, so its chases are left alone. A list of its own is not added.

### Searching the last-seen position

The group is `search`. The mechanic is described in [MECHANICS.md 4.3](MECHANICS.md#43-searching-the-last-seen-position). It is implemented in this build: `MobMemory` holds the last-seen position, the time it was seen and the target's UUID. A hit records a visible attacker (or through walls when `searchRequiresLineOfSight` is false), and the giving-up chase tracker updates the last-seen position whenever a monster with a target near a player can see its target, on the same bounded per-player query. A monster at the first entry of `searchLevels` (2) or above that loses its target (its target becomes null) while the last-seen position is younger than `searchMemorySeconds` starts searching at the pressure level taken at that moment, unless its type is in `revenge.skippedTypes`, it is retreating, it is backing off under strength in numbers or threat assessment (or hesitating under threat assessment), or it is in a giving-up cooldown. A backoff blocks the start of a search for its whole duration; once it ends, a search can start only if the last-seen position is still fresh within `searchMemorySeconds`, and no remembered target is carried across the backoff. Level 1 does nothing. The mob walks through its own navigation at the `searchSpeed` multiplier (no attribute is changed) to the last-seen block or, with `searchAttackPosition` on, to the first standing point with a clear block path and line of sight to it: the four cardinal and four diagonal offsets one block away, then the same directions on a ring at `searchRadius` (`searchRadiusHigh` at the second entry of `searchLevels`), nearest first, at most sixteen candidates checked once at the start, falling back to the last-seen block. When it arrives it holds position and turns its look control toward the next of four repeating directions around the last-seen position each interval. The search ends after `searchDurationTicks` (`searchDurationTicksHigh` at the second entry and up) from the start, or early when the monster sees its lost target again (one entity lookup and line-of-sight check per interval), gets a new target by any means, starts a retreat, dies, leaves the level, or when `enabled` is false. It never sets a target itself and never makes a mob chase through a wall. With `searchRequiresLineOfSight` false the mob records the target's position through walls and treats a valid lost target as visible through walls (kept for parity with the option list; the default true is the normal behaviour). With `searchAttackPosition` false it always walks to the exact last-seen block. The search records its clean not-found end state for a later patrol.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the last-seen search runs. When false no search starts and any running search ends and stops navigating. | `true` or `false` | `true` |
| `startChance` | Chance that a monster that lost its target starts searching its fresh last-seen position. A failed roll leaves it not searching this time. | 0.0 to 1.0 | `0.85` |
| `searchMemorySeconds` | How long a last-seen position stays fresh enough to start a search, in seconds. 20 ticks are one second. | 1 to 300 | `30` |
| `searchDurationTicks` | How long a search lasts at the base step (the first entry of `searchLevels` up to the step before the second entry), in server ticks. 20 ticks are one second. | 1 to 1200 | `100` |
| `searchDurationTicksHigh` | How long a search lasts at the stronger step (the second entry of `searchLevels` and up), in server ticks. | 1 to 1200 | `200` |
| `searchRadius` | Radius in blocks of the outer ring of candidate attack standing points around the last-seen position at the base step. | 1 to 64 | `8` |
| `searchRadiusHigh` | Radius in blocks of the outer ring of candidate attack standing points at the stronger step. | 1 to 64 | `12` |
| `searchSpeed` | Navigation speed multiplier while searching. The mob's movement speed attribute is not changed. | 0.5 to 3.0 | `1.0` |
| `searchLevels` | The lowest pressure level of each active step, in order: the base search, then the longer `searchDurationTicksHigh` and wider `searchRadiusHigh`. Below the first entry nothing runs. | Two whole numbers from 1 to 4, each greater than the one before | `[2, 4]` |
| `searchRequiresLineOfSight` | Whether recording the last-seen position and checking whether the lost target is seen again require line of sight. When false the target's position is recorded through walls and a valid lost target counts as seen through walls. | `true` or `false` | `true` |
| `searchAttackPosition` | Whether the monster prefers a nearby standing point with a clear block path and line of sight to the last-seen position. When false it walks to the last-seen block itself. | `true` or `false` | `true` |

The search also uses `general.tickIntervalTicks` for its interval work and `revenge.skippedTypes` (see [Revenge](#revenge)): a type listed there never searches. A list of its own is not added.

### Patrolling the last-seen area

The group is `patrol`. The mechanic is described in [MECHANICS.md 4.21](MECHANICS.md#421-patrolling-the-last-seen-area). It is implemented in this build: after a search that ended by its duration without finding the target (`SearchEnd.FINISHED_NOT_FOUND`), a monster at the first entry of `patrolLevels` (3) or above patrols around the same last-seen position. It does not start when `enabled` is false, the type is in `revenge.skippedTypes`, the mob has a target, is retreating, is backing off, is in a giving-up cooldown, or is still in its `patrolCooldownTicks` cooldown. The patrol reuses the search's level, last-seen position and lost target; it keeps no second memory. It picks `patrolPoints` waypoints spaced evenly around the last-seen position at `patrolRadius` (`patrolRadiusHigh` at the second `patrolLevels` entry), starting on the side the monster came from and falling back to +X when the direction is unknown. The mob walks to each waypoint through its own navigation at the `patrolSpeed` multiplier (no attribute change), pauses `patrolWaypointPauseTicks` and turns its look control around on arrival, then goes on to the next, wrapping around the ring. The patrol ends after `patrolDurationTicks` (`patrolDurationTicksHigh` at the second `patrolLevels` entry) or early when the monster sees its lost target again, gets a new target, starts a retreat or a backoff, becomes a skipped type, dies, leaves the level, or `enabled` is false. A waypoint whose navigation finished early or that makes no progress for 40 ticks is skipped; a full ring of unreachable waypoints ends the patrol. After any patrol ends, `patrolCooldownTicks` must pass before the same monster patrols again. It never sets a target and never chases through a wall. Revenge's re-acquire pass skips a patrolling monster, while a new hit still targets at once as usual.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the last-seen patrol runs. When false no patrol starts and any running patrol ends and stops navigating. | `true` or `false` | `true` |
| `startChance` | Chance that a search that ended cleanly without finding its target starts a patrol. A failed roll leaves the monster idle. | 0.0 to 1.0 | `0.8` |
| `patrolRadius` | Radius in blocks of the ring of waypoints around the last-seen position at the base step (the first entry of `patrolLevels` up to the step before the second entry). | 1 to 64 | `8` |
| `patrolRadiusHigh` | Radius in blocks of the waypoint ring at the stronger step (the second entry of `patrolLevels` and up). | 1 to 64 | `12` |
| `patrolPoints` | How many waypoints are spaced evenly around the last-seen position. | 1 to 4 | `3` |
| `patrolDurationTicks` | How long a patrol lasts at the base step, in server ticks. 20 ticks are one second. | 1 to 1200 | `200` |
| `patrolDurationTicksHigh` | How long a patrol lasts at the stronger step, in server ticks. | 1 to 1200 | `400` |
| `patrolSpeed` | Navigation speed multiplier while patrolling. The mob's movement speed attribute is not changed. | 0.5 to 3.0 | `1.0` |
| `patrolWaypointPauseTicks` | How long the monster pauses and turns its look control around on reaching a waypoint, in server ticks. 0 means no pause. | 0 to 200 | `20` |
| `patrolCooldownTicks` | How long after a patrol ends the same monster must wait before it can patrol again, in server ticks. 0 means no cooldown. | 0 to 1200 | `200` |
| `patrolLevels` | The lowest pressure level of each active step, in order: the base patrol, then the longer `patrolDurationTicksHigh` and wider `patrolRadiusHigh`. Below the first entry nothing runs. | Two whole numbers from 1 to 4, each greater than the one before | `[3, 4]` |

The patrol also uses `general.tickIntervalTicks` for its interval work and `revenge.skippedTypes` (see [Revenge](#revenge)): a type listed there never patrols. A list of its own is not added.

### Strength in numbers

The group is `numbers`. The mechanic is described in [MECHANICS.md 4.6](MECHANICS.md#46-strength-in-numbers). It is implemented in this build: every `numbersCheckTicks`, each player has the monsters within the largest of `numbersRadius`, `numbersGatherRadius` and `reinforcementRadius` queried in one bounded box, sorted by distance; at most the `maxAffectedMobs` nearest are evaluated for a backoff, with active backoffs re-checked on the same pass from a small per-server set, and the same query gives the gather group counts and the leader check. Each evaluated backoff monster counts the living non-creative, non-spectator players within `numbersRadius` in line of sight from its eyes to their eyes, and the living allies within the radius in line of sight, excluding itself: same entity type, and at pressure level 4 and up any `Monster`, except types in `revenge.skippedTypes`. It is outnumbered when `visiblePlayers > visibleAllies + advantage`, with `numbersAdvantage` below the second `numbersLevels` entry and `numbersAdvantageHigh` at the second entry and up. An outnumbered monster clears its target, stops its current navigation and moves through its own navigation at `numbersBackoffSpeed` (no attribute change) to a point `numbersBackoffDistance` from the nearest counted player on the ray away from that player (or one block further away when already at least that far; +X when positions coincide), re-chosen each pass, for up to `numbersBackoffTicks`. When `safePathing.enabled` is on, each re-chosen destination is selected from the seven candidate points around the nearest counted player (straight away, then 30, 60 and 90 degrees to either side) with dangerous candidates skipped (see [Danger-aware pathing](#danger-aware-pathing)); the check runs again on each pass. Nothing happens at pressure level 1. The backoff ends early when the monster is no longer outnumbered, gets a target, dies, leaves the level, another behaviour takes over (retreat, search, giving-up cooldown, or a vanilla panic or avoid goal) or `enabled` is false; after a backoff ends by its duration, `numbersCooldownTicks` must pass before it backs off again. The level is taken at the start and kept until the end. It never sets a target and never changes how reinforcements, revenge or retreat start; revenge's re-acquire pass skips a monster that is backing off (a new hit still targets at once).

The same pass gathers groups before the attack, with its own `numbersGatherEnabled` flag. A melee monster or creeper (`Monster` that is not a `RangedAttackMob`; ranged monsters such as skeletons never wait) that has a valid living player target it can see within `numbersGatherRadius` and has arrived within `numbersHoldDistance` of the player waits when at least one other monster targeting that player or already waiting for it is within `numbersGatherRadius`, the group of arrived or waiting monsters is below the group size target, and an ally is still coming. It does not start while the monster is backing off, retreating or recovering, searching, patrolling, hesitating, kiting, moving under cover, sheltering from the sun, breaching, in a giving-up cooldown or in a threat or pack state. The group size target is `numbersGatherGroupSize` below the second `numbersGatherLevels` entry and `numbersGatherGroupSizeHigh` at that entry and above, plus `numbersGatherLeaderBonus` when a living leader zombie is within `reinforcementRadius` of the player. A monster that arrives while the others are still coming waits only while the arrived or waiting group is below that target; as soon as enough are there, or no other ally within the radius is still coming, the group is released. A lone monster never waits. While waiting the monster clears its target, stops its navigation, stands at its hold position (stepping back to `numbersHoldDistance` on the ray away from the player through its own navigation at speed 1.0 when closer, or holding still when at or beyond it) and looks at the player, so a creeper holds outside its 3-block swell range and does not start its fuse. The wait ends when the group is released, nobody else targeting the player is left in the radius after others waited together, a living attacker hits the monster, the player comes within `numbersHoldDistance` of it, `numbersGatherWaitTicks` (or `numbersGatherWaitTicksHigh` at the second `numbersGatherLevels` entry and up) runs out, the monster dies or leaves the level, the target dies or leaves, another behaviour takes over, or `numbersGatherEnabled` is false. On release it gets its remembered target back only if it is still valid and in line of sight (no creative or spectator players), otherwise the wait is dropped and normal behaviour, including search, takes over. While waiting the monster is skipped by revenge's re-acquire pass, does not start a search, is not tracked as a chase for giving up, and is not backed off by the strength-in-numbers backoff or threat assessment. It does not change the counting code. Nothing happens for gathering at pressure level 1.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the strength-in-numbers backoff runs. When false any running backoff ends, stops navigating and the cooldown is cleared; gathering has its own flag. | `true` or `false` | `true` |
| `backOffChance` | Chance that an outnumbered monster starts a backoff on an evaluation pass. A failed roll leaves it attacking normally. | 0.0 to 1.0 | `0.75` |
| `gatherChance` | Chance that a melee monster or creeper that otherwise qualifies starts waiting for nearby allies to gather. A failed roll leaves it to attack normally. | 0.0 to 1.0 | `0.7` |
| `numbersRadius` | Radius in blocks around a monster and around a player for counting players and allies and for finding monsters to evaluate. | 1 to 64 | `12` |
| `numbersAdvantage` | The advantage in extra players at the base step (below the second `numbersLevels` entry): the monster is outnumbered only when visible players are strictly more than visible allies plus this. Equal is not outnumbered. | 0 to 16 | `2` |
| `numbersAdvantageHigh` | The advantage in extra players at the second `numbersLevels` entry and above. | 0 to 16 | `1` |
| `numbersLevels` | The lowest pressure level of each step, in order: the base behaviour, then the higher advantage. Below the first entry nothing runs; from pressure level 4 any non-skipped `Monster` also counts as an ally. | Two whole numbers from 1 to 4, each greater than the one before | `[2, 3]` |
| `numbersBackoffTicks` | How long a backoff lasts, in server ticks. 20 ticks are one second. | 1 to 1200 | `60` |
| `numbersBackoffDistance` | Distance in blocks from the nearest counted player at which the backoff point lies on the ray away from that player. When the monster is already at least this far away, the point is one block further from the player than the monster. | 1 to 64 | `10` |
| `numbersBackoffSpeed` | Navigation speed multiplier while backing off. The mob's movement speed attribute is not changed. | 0.5 to 3.0 | `1.1` |
| `numbersCooldownTicks` | How long after a backoff that ended by its duration the monster must wait before backing off again, in server ticks. 0 means no cooldown. | 0 to 1200 | `100` |
| `numbersCheckTicks` | How many server ticks pass between two runs of the numbers check. 20 ticks are one second. | 2 to 200 | `20` |
| `maxAffectedMobs` | Cap on the nearest monsters evaluated around one player in one check. Active backoffs are re-evaluated separately on the same pass. | 1 to 128 | `16` |
| `numbersGatherEnabled` | Whether the gathering behaviour runs. When false any running wait ends and gives its target back if it is still in sight. | `true` or `false` | `true` |
| `numbersGatherLevels` | The lowest pressure level of each gather step, in order: the base wait, then the higher group size and wait time. Below the first entry nothing waits. | Two whole numbers from 1 to 4, each greater than the one before | `[2, 4]` |
| `numbersGatherRadius` | Radius in blocks around the player for the group of allies it waits for. | 1 to 64 | `12` |
| `numbersGatherGroupSize` | Waiting group size target at the base step, counting the waiting monster itself, before any leader bonus. | 2 to 12 | `3` |
| `numbersGatherGroupSizeHigh` | Waiting group size target at the second `numbersGatherLevels` entry and above, before any leader bonus. | 2 to 12 | `4` |
| `numbersGatherLeaderBonus` | Extra monsters added to the group size target when a living leader zombie is within `reinforcementRadius` of the player. | 0 to 8 | `2` |
| `numbersGatherWaitTicks` | How long a wait lasts at the base step, in server ticks. 20 ticks are one second. | 20 to 400 | `80` |
| `numbersGatherWaitTicksHigh` | How long a wait lasts at the second `numbersGatherLevels` entry and above, in server ticks. | 20 to 400 | `120` |
| `numbersHoldDistance` | Distance in blocks from the player at which a waiting monster holds and steps back to, and the distance at which the player coming closer releases the wait. | 3 to 16 | `6` |

The mechanic also uses `revenge.skippedTypes` (see [Revenge](#revenge)): a listed type never backs off, never waits and never counts as an ally. A list of its own is not added.

### Place memory

The group is `placeMemory`. The mechanic is described in [MECHANICS.md 4.14](MECHANICS.md#414-place-memory). It is implemented in this build as a session-only memory with no goals added to mobs. When a mob dies, the server records its position, entity type, dimension and the current game time, with or without a living killer, so falls, lava and farms count too. Deaths of the same entity type in the same dimension within `placeMemoryRadius` of each other inside `placeMemoryDecaySeconds` build a danger spot of that type: it becomes active once `placeMemoryThreshold` deaths are in it and stays active until its newest death decays or the server stops. Nothing is saved to disk and the memory is dropped when the server stops. The remembered spot count is capped at `maxRememberedSpots`, evicting the oldest spot first. Types in `revenge.skippedTypes` are ignored, and nothing is recorded at pressure level 1; `placeMemoryLevels` gates the base step at level 2 and the high step at level 4, from which `placeMemoryRadiusHigh` and `placeMemoryDecaySecondsHigh` replace the base radius and decay for deaths at that level. The level of a detour is taken when it starts and kept until it ends.

Every `placeMemoryCheckTicks`, each player has the monsters within `placeMemoryCheckRadius` queried in one bounded box, only for entity types that have an active spot within that radius of the player, capped at the `maxAffectedMonsters` nearest per player; active detours are re-checked from a small per-server set on the same pass. A monster of the spot's type with a target outside its melee range that is not already attacking (not aggressive, not using an item and not running a vanilla attack goal), not running a vanilla panic or avoid goal, and not retreating, recovering, searching, patrolling, backing off, hesitating or sheltering from the sun, whose straight line to its target passes through an active spot of its type, gets one of two tangent waypoints at `placeMemoryRadius` from the spot centre, on the side nearest the straight line. The two candidates are checked with the shared danger-aware pathing check so the detour is not itself hazardous when `safePathing.enabled` is on; when both are dangerous the nearer one is still used. The monster moves through its own navigation at the `placeMemorySpeed` multiplier (no attribute change), re-issued on each pass, until it is past the spot, the line no longer crosses it, the spot decays, it is in melee range, another behaviour takes over, or `placeMemoryDetourTicks` runs out. It never sets or clears a target. A new hit on the monster clears its detour at once and it reacts as usual; revenge's re-acquire pass skips a detouring monster while a new hit still targets at once. Flee, retreat, herd alarm, backoff and formation destination choices also skip candidates inside an active danger spot of the mob's type when the spot is closer than the radius for its level to the candidate.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the place memory mechanic runs. When false no death is recorded, no detour starts and any running detour ends and stops navigating. | `true` or `false` | `true` |
| `detourChance` | Chance that a monster whose path crosses an active danger spot starts a detour. A failed roll leaves it on its normal path this time. | 0.0 to 1.0 | `0.9` |
| `placeMemoryRadius` | Radius in blocks at the base step (below the second `placeMemoryLevels` entry): deaths within this distance of a spot's centre join it, and the detour waypoint lies this far from the spot's centre. Also the radius for the other mechanics' candidate skip and the spot radius for a detour started at this step. | 1 to 64 | `8` |
| `placeMemoryRadiusHigh` | The radius in blocks at the second `placeMemoryLevels` entry and up. | 1 to 64 | `12` |
| `placeMemoryDecaySeconds` | How long a spot lasts after its newest death at the base step (below the second `placeMemoryLevels` entry), in seconds. 20 ticks are one second. | 1 to 3600 | `300` |
| `placeMemoryDecaySecondsHigh` | How long a spot lasts after its newest death for deaths and detours at the second `placeMemoryLevels` entry and up, in seconds. | 1 to 3600 | `600` |
| `placeMemoryThreshold` | How many deaths of the same entity type in one spot are needed to form a danger spot. | 1 to 16 | `3` |
| `placeMemoryCheckTicks` | How many server ticks pass between two runs of the steering pass. 20 ticks are one second. | 2 to 200 | `20` |
| `placeMemoryCheckRadius` | Radius in blocks around a player in which monsters and active spots are looked for on each pass. | 1 to 64 | `16` |
| `placeMemorySpeed` | Navigation speed multiplier while detouring. The mob's movement speed attribute is not changed. | 0.5 to 3.0 | `1.0` |
| `placeMemoryDetourTicks` | How long one detour lasts at most, in server ticks. 20 ticks are one second. | 1 to 1200 | `100` |
| `placeMemoryLevels` | The lowest pressure level of each active step, in order: the base behaviour, then the high radius and decay. Below the first entry nothing runs. | Two whole numbers from 1 to 4, each greater than the one before | `[2, 4]` |
| `maxRememberedSpots` | Cap on the remembered death spots (active and pending). When the cap is exceeded the oldest spot is evicted first. | 1 to 4096 | `256` |
| `maxAffectedMonsters` | Cap on the nearest monsters evaluated around one player in one pass. Active detours are re-checked separately on the same pass. | 1 to 128 | `16` |

Place memory also uses `revenge.skippedTypes` (see [Revenge](#revenge)): a listed type never forms or joins a spot and never detours or counts as blocked. A list of its own is not added. A new hit clears the detour. The exact behaviour is also described in [BEHAVIOUR.md](BEHAVIOUR.md).

### Front and back line

The group is `battleLines`. The mechanic is described in [MECHANICS.md 4.2](MECHANICS.md#42-front-and-back-line). It is implemented in this build: a formation belongs to a living leader zombie (the game's own `leader_zombie_bonus` leader) within `leaderRadius` (16 blocks) at the base step, or `leaderRadiusHigh` (24 blocks) from the second `battleLinesLevels` entry. Nothing happens at pressure level 1; the level is taken when a monster joins the formation and kept until it leaves. Every `battleLinesCheckTicks`, each player has the monsters within `battleLinesRadius` queried in one bounded box and at most the `maxAffectedMonsters` nearest are evaluated, with active formation members re-checked from a small per-server set on the same pass. The formation splits monsters sharing the same target into ranged monsters (`RangedAttackMob`, such as skeletons, strays, bogged and pillagers) and melee monsters (`Monster` that is not a `RangedAttackMob`), taking up to `maxLineAllies` nearest the target of each kind. Types in `revenge.skippedTypes` are left out.

A ranged monster with a target and at least one melee ally sharing that target moves through its own navigation at the `battleLinesSpeed` multiplier (no attribute change) to a standing point about two blocks behind the nearest melee ally on the line from the target through the ally, at most `rangedStandoffDistance` from the target (`rangedStandoffDistanceHigh` from the second `battleLinesLevels` entry). When the nearest melee ally is at or beyond the standoff distance from the target, it stays with the line and lets the vanilla ranged attack goal work. While the vanilla ranged attack goal is busy (`isUsingItem`, drawing a bow or charging a crossbow) the mod does not call navigation and issues its move only between shots. If the target pushes past the melee line, the standing point is recomputed on the next pass. A melee monster whose target is farther than 2.5 blocks (outside its vanilla attack range) and that has at least one other melee ally sharing the target within `cohesionRadius` steers, when `meleeCohesionEnabled` is true, toward the group's centre: the average position of the selected melee members, nudged 0.5 blocks toward the target, with a distinct lateral offset of 0.4 blocks per slot so members do not stack on one block. Both destinations are re-issued on each pass. Steering ends when the monster loses its target or leader, has no ally sharing the target, is capped out of `maxLineAllies`, loses cohesion, is in melee attack range, the ranged goal is busy, the nearest ally is at or beyond the standoff, it dies or leaves the level, or `battleLines.enabled` is false. No goal, mixin, attribute, sound or attack is added.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the front-and-back-line mechanic runs. When false any running formation ends, stops navigating and is cleared. | `true` or `false` | `true` |
| `startChance` | Chance that a ranged or melee monster that otherwise qualifies joins its leader's formation. A failed roll leaves it to fight normally. | 0.0 to 1.0 | `0.85` |
| `leaderRadius` | Radius in blocks around a monster for the living leader check at the base step (below the second `battleLinesLevels` entry). | 1 to 64 | `16` |
| `leaderRadiusHigh` | The leader check radius at the second `battleLinesLevels` entry and up. | 1 to 64 | `24` |
| `rangedStandoffDistance` | Distance in blocks from the target of the standing point behind the nearest melee ally at the base step. Also the radius around a ranged monster for finding allies sharing its target. | 1 to 64 | `8` |
| `rangedStandoffDistanceHigh` | The standoff distance and ranged ally query radius at the second `battleLinesLevels` entry and up. | 1 to 64 | `12` |
| `maxLineAllies` | Cap on the number of selected members of each kind nearest the target; a monster outside the cap is not steered. | 1 to 16 | `4` |
| `meleeCohesionEnabled` | Whether melee monsters steer toward their group's centre. When false the melee monsters are not grouped (ranged monsters can still hold behind them). | `true` or `false` | `true` |
| `cohesionRadius` | Radius in blocks around a melee monster for finding melee allies sharing its target and forming the group centre. | 1 to 64 | `6` |
| `battleLinesRadius` | Radius in blocks around a player in which monsters are considered on each pass. | 1 to 64 | `24` |
| `battleLinesSpeed` | Navigation speed multiplier while moving in formation. The mob's movement speed attribute is not changed. | 0.5 to 3.0 | `1.1` |
| `battleLinesLevels` | The lowest pressure level of each active step, in order: the base formation, then the wider high leader radius and standoff distance. Below the first entry nothing runs. | Two whole numbers from 1 to 4, each greater than the one before | `[2, 3]` |
| `battleLinesCheckTicks` | How many server ticks pass between two runs of the formation check. 20 ticks are one second. | 2 to 200 | `20` |
| `maxAffectedMonsters` | Cap on the nearest monsters evaluated around one player in one pass. Active formation members are re-checked separately on the same pass. | 1 to 128 | `16` |

The mechanic also uses `revenge.skippedTypes` (see [Revenge](#revenge)): a listed type never joins a formation, never counts as an ally and is never a leader for it. A list of its own is not added.

### Villagers run to the nearest iron golem

The group is `villageShelter`. The mechanic is described in [MECHANICS.md 4.7](MECHANICS.md#47-villagers-run-to-the-nearest-iron-golem). It is implemented in this build: every `villageShelterCheckTicks`, each player has the villagers within `golemSearchRadiusHigh` queried in one bounded box and at most the `maxAffectedVillagers` nearest are evaluated, with active shelter runs re-checked from a small per-server set on the same pass. A villager is panicking when the game's own villager panic trigger sees it as recently hurt or near a hostile mob (`VillagerPanicTrigger.isHurt` or `VillagerPanicTrigger.hasHostile`); the mod does not run at level 1 and does nothing when no living iron golem is within the radius for the level. From the first entry of `villageShelterLevels` (2) and up, a panicking villager with a golem within `golemSearchRadius` runs to a standing point about two blocks from the nearest golem on the ray toward the villager (with a +X fallback when they share a position). The level is taken at the start and kept until the run ends; at the second entry and up the search radius is `golemSearchRadiusHigh` instead.

Villagers are brain-based mobs, so the mod sets the villager's brain `WALK_TARGET` memory at the `villagerRunSpeed` multiplier on each pass rather than calling navigation directly: the vanilla panic activity sets a walk target only when none is present, and the brain's own movement then drives the villager's navigation without any attribute change. The run lasts at most `villagerShelterDuration` and ends early when the panic ends or the villager leaves the panic activity, when the golem is gone or dies, when the villager dies or leaves the level, or when the mechanic is switched off. After a run that timed out, the same villager waits `villagerShelterCooldownTicks` before it runs to a golem again. The golem is not changed, no combat code is added and the villager's stats are untouched. Already-running vanilla panic movement is not fought between passes, and the destination is re-issued toward the golem on each pass.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the village shelter mechanic runs. When false any running shelter run ends and its movement is cleared. | `true` or `false` | `true` |
| `startChance` | Chance that a panicking villager with a golem in range starts running to the nearest iron golem. A failed roll leaves it to panic as vanilla. | 0.0 to 1.0 | `0.9` |
| `golemSearchRadius` | Radius in blocks around a villager in which the nearest living iron golem is found at the base step (below the second `villageShelterLevels` entry). | 1 to 64 | `24` |
| `golemSearchRadiusHigh` | The golem search radius at the second `villageShelterLevels` entry and up. The per-player query that finds villagers to evaluate also uses this radius around the player. | 1 to 64 | `32` |
| `villagerShelterDuration` | How long a shelter run lasts at most, in server ticks. 20 ticks are one second. | 1 to 1200 | `200` |
| `villagerShelterCooldownTicks` | How long after a shelter run that timed out the same villager must wait before it runs to a golem again, in server ticks. 0 means no cooldown. | 0 to 1200 | `100` |
| `villagerRunSpeed` | Brain walk speed multiplier while running to the golem. The villager's movement speed attribute is not changed. | 0.5 to 3.0 | `1.2` |
| `villageShelterLevels` | The lowest pressure level of each active step, in order: the start of the base shelter run, then the wider `golemSearchRadiusHigh`. Below the first entry nothing runs. | Two whole numbers from 1 to 4, each greater than the one before | `[2, 3]` |
| `villageShelterCheckTicks` | How many server ticks pass between two runs of the village shelter check. | 2 to 200 | `20` |
| `maxAffectedVillagers` | Cap on the nearest villagers evaluated around one player in one check. Active shelter runs are re-checked separately on the same pass. | 1 to 128 | `16` |

### Shelter from sunlight

The group is `sunShelter`. The mechanic is described in [MECHANICS.md 4.10](MECHANICS.md#410-shelter-from-sunlight). It is implemented in this build: undead mobs that the game's own `BURN_IN_DAYLIGHT` entity type tag marks as burning in daylight (zombies, skeletons and their variants, among others) seek shade or water before they catch fire. Every `sunShelterSearchTicks`, each player has the undead mobs that burn in daylight within `sunShelterRadiusHigh` queried in one bounded box, and at most the nearest `maxAffectedSunMobs` per player are evaluated; active shelter runs are re-checked from a small per-server set on the same pass. A mob is considered only at the first entry of `sunShelterLevels` (2) or above, in daylight (`Level.isBrightOutside`), with sky light reaching its eyes (`Level.canSeeSky` at the eye block), not in water or rain (`isInWaterOrRain`) and not already sheltered. A mob already in water does nothing, and a mob whose vanilla goal is already moving it (an attack, panic, vanilla sun flee or other moving goal; idle wandering is ignored) is skipped for that pass.

The search samples a fixed set of candidate standing positions around the mob at its own block height: sixteen angles on three rings at half, three quarters and the full search radius (`sunShelterRadius` below the second entry of `sunShelterLevels`, `sunShelterRadiusHigh` at the second entry and up), nearest first and deduplicated, at most 48 candidate checks in a constant (`SunShelterRules.CANDIDATE_CHECKS`). Each candidate reads its feet, head and floor blocks once and asks the level's own sky-light query whether sky light misses its head block; a candidate is usable when the mob can stand there (passable feet and head, floor below) and either the head is shaded (a roof, tree, overhang or cave mouth) or the feet or the block just below is water. The level's own sky-light query is used instead of scanning the column. The nearest usable point is kept; if none is found, nothing happens and no blocks are placed or broken. The mob moves through its own navigation at the `sunShelterSpeed` multiplier (no attribute change) to the point and is re-issued the destination on each pass. The run ends when the mob no longer burns (night, rain, water or shade), when it is attacked by a living attacker (directly or by a projectile they shot; the damage event stops the navigation so it reacts as usual, while burning or other environmental damage does not count), dies, leaves the level, or when `enabled` is false. After a run ends, `sunShelterCooldownTicks` must pass before the same mob searches again. The level is taken when the run starts and kept until it ends. The mechanic changes behaviour only: no attributes, sounds, new abilities or daylight-burning rule changes, and it reuses `revenge.skippedTypes` (a listed type never seeks shelter).

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the sun shelter mechanic runs. When false any running shelter run ends and stops navigating. | `true` or `false` | `true` |
| `startChance` | Chance that a sun-burning undead that found a shelter point starts moving to it. A failed roll leaves it to burn and behave normally this time. | 0.0 to 1.0 | `0.9` |
| `sunShelterRadius` | Search radius in blocks at the base step (below the second `sunShelterLevels` entry): how far from the mob sampled standing points and water are checked. | 1 to 64 | `8` |
| `sunShelterRadiusHigh` | Search radius in blocks at the second `sunShelterLevels` entry and up. The per-player query that finds mobs to evaluate also uses this radius around the player. | 1 to 64 | `12` |
| `sunShelterSearchTicks` | How many server ticks pass between two runs of the sun shelter check. 20 ticks are one second. | 4 to 400 | `40` |
| `sunShelterSpeed` | Navigation speed multiplier while moving to shelter. The mob's movement speed attribute is not changed. | 0.5 to 3.0 | `1.1` |
| `sunShelterLevels` | The lowest pressure level of each active step, in order: the base shelter behaviour, then the wider `sunShelterRadiusHigh`. Below the first entry nothing runs. | Two whole numbers from 1 to 4, each greater than the one before | `[2, 3]` |
| `sunShelterCooldownTicks` | How long after a shelter run ends the same mob must wait before it searches for shelter again, in server ticks. 0 means no cooldown. | 0 to 1200 | `60` |
| `maxAffectedSunMobs` | Cap on the nearest sun-burning undead evaluated around one player in one check. Active shelter runs are re-checked separately on the same pass. | 1 to 128 | `16` |

The mechanic also uses `revenge.skippedTypes` (see [Revenge](#revenge)): a listed type never seeks shelter. A list of its own is not added.

### Danger-aware pathing

The group is `safePathing`. The mechanic is described in [MECHANICS.md](MECHANICS.md#416-danger-aware-pathing) (section 4.16). It is implemented in this build: the shared destination choice of flee (including alarmed herd animals and chained alarms), retreat, strength-in-numbers backoff, the threat-assessment backoff and keeping-distance kiting skips obviously fatal destination points before moving. Each behaviour keeps its existing candidate order: seven points around the threat for flee, retreat and alarmed animals, and seven points around the nearest counted player or opponent for numbers, threat backoff and kiting. With hiding on, a hidden safe candidate still wins over an earlier visible safe one; with hiding off, the first safe candidate in order is used. A candidate is dangerous at lava, fire (including soul fire), cactus, sweet berry bush or powder snow when one of those blocks is at the destination or one block above it, or when the first ground block is deeper than `safePathMaxDrop` blocks below the destination. A dangerous candidate is skipped and the next safe candidate in the existing order is tried; when every candidate is dangerous, the straight-away point is used so a cornered mob still moves. With `enabled` false no block is read and destination choice is exactly as before.

The check covers the destination column only, never the whole path, so a mob may still cross a hazard on the way. It uses cheap block reads only: two reads at the destination for hazards and at most `safePathMaxDrop + 1` downward reads for ground, so at most `2 + safePathMaxDrop + 1` reads per candidate (6 at the default drop limit of 3, 19 at the maximum of 16) and at most seven candidates per flee or retreat start or numbers, threat or kiting pass (42 reads per start at the default, 133 at the maximum). For once-chosen destinations (flee, retreat and alarmed animals) the check runs once at the start; for the numbers, threat backoff and kiting destinations, re-issued on every pass, it runs on each pass. A destination in an unloaded chunk is treated as safe and is not loaded. No separate `hazardCheckTicks` option is added: flee passes already run on `fleeCheckTicks`, retreat checks on `general.tickIntervalTicks`, numbers on `numbersCheckTicks`, threat on `threatCheckTicks` and kiting on `kitingCheckTicks`. This is safety and not a harder behaviour, so it has no pressure level of its own; it runs wherever the behaviours it serves run. Its in-world reason is that animals and mobs avoid fire, lava and cliffs.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether candidate destinations are checked for hazards and deep drops. When false no block is read and destination choice is exactly as before. | `true` or `false` | `true` |
| `safePathMaxDrop` | The deepest drop below a destination that is still considered safe, in blocks. A destination whose first ground block is more than this many blocks below the standing spot is dangerous. | 0 to 16 | `3` |

### Advancing under cover

The group is `coverApproach`. The mechanic is described in [MECHANICS.md 4.20](MECHANICS.md#420-advancing-under-cover). It is implemented in this build but switched off by default until the cover search is shown not to stall mobs. A monster (`Monster`) with a living target farther than `coverMinDistance` tries to approach behind cover instead of crossing open ground. Every `coverCheckTicks`, each player has the monsters with a target within `coverQueryRadius` queried in one bounded box, and at most the nearest `maxAffectedMonsters` per player are evaluated; monsters already being steered are re-checked from a small per-server active set on the same pass. The level is taken when steering starts and kept until it ends. Nothing runs at pressure level 1; from the first `coverLevels` entry (2) the base behaviour runs, and from the second entry (4) `coverSearchRadiusHigh` replaces `coverSearchRadius`.

The waypoint is chosen among at most sixteen candidate standing points around the monster's block: eight directions at half and full radius (`coverSearchRadius`, or `coverSearchRadiusHigh` at the second step), nearest first. A candidate must be safe by the shared danger-aware rules (no lava, fire, cactus, sweet berry bush, powder snow or drop deeper than `safePathMaxDrop`), outside an active remembered danger spot of its type when place memory is present and active, and no farther than `coverMaxDetour` blocks of extra horizontal distance over the monster's current distance to the target. It must also be hidden from the target's eye by the shared block raycast. A candidate hidden at both eye and feet height is preferred; otherwise the nearest candidate hidden at the monster's eye height is used. If none exists, steering stops, navigation is stopped and the monster is left to its normal movement for `coverCooldownTicks`.

The monster walks to the waypoint through its own navigation at the `coverSpeed` multiplier (no attribute change) and re-evaluates from its new position on each pass. It never sets or clears a target. Steering stops when the target is within `coverMinDistance` or the monster can attack in melee range, when the target is lost, when the monster dies or leaves the level, while it is retreating, recovering, searching, patrolling, backing off, hesitating, sheltering from the sun, kiting, or in a giving-up cooldown, and while a vanilla attack or panic goal is moving it; navigation is never called in those cases. Stall protection: if the monster has not moved at least one block toward its current waypoint within `coverStallTicks`, that waypoint is dropped and steering stops for `coverCooldownTicks`; a monster that cannot reach two waypoints in a row also stops for the cooldown. A type in `revenge.skippedTypes` is skipped, and revenge's re-acquire pass skips a monster that is moving under cover, while a new hit still targets at once.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the advancing-under-cover mechanic runs. Off by default as section 6 recommends until the cover search is shown not to stall mobs. When false no steering starts and active steering stops its navigation. | `true` or `false` | `false` |
| `startChance` | Chance that a monster that otherwise qualifies starts steering under cover. A failed roll leaves it to approach normally. | 0.0 to 1.0 | `0.8` |
| `coverSearchRadius` | Radius in blocks of the candidate standing points around the monster at the base step (below the second `coverLevels` entry). Eight directions are sampled at half and full radius, at most 16 candidates. | 1 to 64 | `8` |
| `coverSearchRadiusHigh` | Radius in blocks of the candidate standing points at the second `coverLevels` entry and up. | 1 to 64 | `12` |
| `coverMinDistance` | Horizontal distance in blocks at or below which cover steering stops and vanilla attack takes over. A waypoint is chosen only when the target is farther than this and not in melee range. | 1 to 64 | `4` |
| `coverMaxDetour` | Extra horizontal distance in blocks over the monster's current distance to the target that a candidate waypoint may be. 0 allows only candidates no farther than the current distance. | 0 to 64 | `12` |
| `coverSpeed` | Navigation speed multiplier while moving under cover. The mob's movement speed attribute is not changed. | 0.5 to 3.0 | `1.1` |
| `coverLevels` | The lowest pressure level of each active step, in order: the base behaviour, then the wider `coverSearchRadiusHigh`. Level 1 never runs. | Two whole numbers from 1 to 4, each greater than the one before | `[2, 4]` |
| `coverCheckTicks` | How many server ticks pass between two runs of the cover check and the waypoint re-evaluation. 20 ticks are one second. | 2 to 200 | `20` |
| `coverQueryRadius` | Radius in blocks around each player in which monsters with a target are queried. | 1 to 64 | `24` |
| `coverStallTicks` | How long a monster may go without moving at least one block toward its current waypoint before that waypoint is dropped and steering stops for the cooldown, in server ticks. 20 ticks are one second. | 1 to 1200 | `40` |
| `coverCooldownTicks` | How long after no candidate, a stall or two unreachable waypoints in a row the same monster must wait before cover steering starts again, in server ticks. 0 means no cooldown. | 0 to 1200 | `100` |
| `maxAffectedMonsters` | Cap on the nearest monsters with a target evaluated around one player in one pass. Active cover-steering monsters are re-checked separately on the same pass. | 1 to 128 | `16` |

The mechanic also uses `revenge.skippedTypes` (see [Revenge](#revenge)): a listed type never uses cover steering. A list of its own is not added.

### Threat assessment

The group is `threat`. The mechanic is described in [MECHANICS.md 4.4](MECHANICS.md#44-threat-assessment). It is implemented in this build, off by default: a monster at the first entry of `threatLevels` ([3, 4]) or above with a target it can see within `threatAssessRadius` scores the opponent and itself before committing. The opponent score is `armourPoints / 20 * threatArmourWeight + weaponScore + (1 - opponentHealthFraction) * 0.5`, where `weaponScore` is 1.0 for a sword or axe, 0.6 for a bow, crossbow or trident and 0.2 for any other item (including an empty hand). The monster's own score is `0.5 + min(nearbyAllies, 6) * threatAllyWeight + ownHealthFraction * 0.5`, counting living monsters within `threatAllyRadius`, same entity type plus any other `Monster` from the second `threatLevels` entry and up, excluding types in `revenge.skippedTypes` (which never assess either). The margin is `opponentStrength - ownStrength + levelBonus`, with the 0.5 `levelBonus` from the second step and up. A margin above 0 and at or below `threatBackOffMargin` makes the monster wait; above the margin it backs off; equal or negative it attacks as normal. The level is taken when the hesitation or backoff starts and kept until it ends.

A waiting monster clears its target, stops navigating, looks at the opponent and stands its ground for up to `threatHesitationTicks`; the wait ends early when the opponent is farther than `threatAssessRadius`, re-assessment is no longer a wait, it is attacked again, its opponent dies or leaves, another behaviour takes over, or `enabled` is false. While waiting it forgets its last-seen position so the last-seen search does not walk toward the opponent, and revenge's re-acquire pass skips it, while a new hit still targets at once. A backing-off monster clears its target and moves through its own navigation at speed 1.1 (no attribute change) to a point `threatBackOffDistance` from the opponent, re-chosen each pass with the shared danger-aware pathing check (see [Danger-aware pathing](#danger-aware-pathing)), for up to `threatBackOffTicks`. The backoff ends early when it gets a target, the opponent dies or leaves, it dies or leaves the level, another behaviour takes over (retreat or recovery, search, patrol, numbers backoff, giving-up cooldown or a vanilla panic or avoid goal) or `enabled` is false; after a backoff that times out, `threatCooldownTicks` must pass before the monster hesitates or backs off again. Revenge's re-acquire pass skips a backing-off monster, while a new hit still targets at once. No attribute, sound or ability is changed.

Every `threatCheckTicks`, each player has the monsters with a target within `threatAssessRadiusHigh` queried in one bounded box, and at most the `maxAssessedMonsters` nearest per player are evaluated; each evaluated monster makes one bounded ally query within `threatAllyRadius` and one line-of-sight check to its target. Active hesitations and backoffs are re-checked from a per-server set on the same pass with no entity query, resolving the opponent by UUID. Nothing runs per tick and no scan of loaded mobs is made. The mechanic reuses `revenge.skippedTypes`; a list of its own is not added.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the threat-assessment mechanic runs. When false no monster is assessed and any running hesitation or backoff ends. | `true` or `false` | `false` |
| `hesitateChance` | Chance that an assessed monster whose decision is WAIT hesitates. A failed roll means it attacks as normal this time. | 0.0 to 1.0 | `0.6` |
| `backOffChance` | Chance that an assessed monster whose decision is BACK_OFF backs off. A failed roll means it attacks as normal this time. | 0.0 to 1.0 | `0.75` |
| `threatArmourWeight` | Weight of the opponent's armour points in `opponentStrength`: full 20 armour points add this value (`armourPoints / 20 * threatArmourWeight`). | 0.0 to 2.0 | `0.5` |
| `threatAllyWeight` | Weight of each counted nearby ally in `ownStrength`, capped at six allies. | 0.0 to 2.0 | `0.5` |
| `threatBackOffMargin` | The margin above which the monster backs off instead of waiting. A margin at or below this value but above 0 waits; 0 or below attacks. | 0.0 to 10.0 | `1.0` |
| `threatHesitationTicks` | How long a hesitation lasts at most, in server ticks. 20 ticks are one second. | 1 to 1200 | `40` |
| `threatBackOffTicks` | How long a backoff lasts at most, in server ticks. 20 ticks are one second. | 1 to 1200 | `60` |
| `threatBackOffDistance` | How many blocks from the opponent the backoff point lies on the ray away from it; when already at least that far away, the point is one block further from the opponent. | 1 to 64 | `10` |
| `threatCooldownTicks` | How long after a backoff that ended by its duration the same monster must wait before it hesitates or backs off again, in server ticks. 0 means no cooldown. | 0 to 1200 | `100` |
| `threatAllyRadius` | Radius in blocks around the monster in which living monsters are counted as nearby allies. | 1 to 64 | `12` |
| `threatAssessRadius` | Radius in blocks within which a monster assesses its target and within which a hesitation keeps the opponent; a target farther than this is not assessed and ends a hesitation. | 1 to 64 | `12` |
| `threatAssessRadiusHigh` | Radius in blocks around each player in which monsters with a target are queried for assessment. | 1 to 64 | `16` |
| `threatLevels` | The lowest pressure level of each active step, in order: the base assessment, then the 0.5 level bonus and any-monster allies. Below the first entry nothing runs. | Two whole numbers from 1 to 4, each greater than the one before | `[3, 4]` |
| `threatCheckTicks` | How many server ticks pass between two runs of the assessment check. 20 ticks are one second. | 2 to 200 | `20` |
| `maxAssessedMonsters` | Cap on the nearest monsters evaluated around one player in one check. Active hesitations and backoffs are re-checked separately on the same pass. | 1 to 128 | `16` |

## Adding an option

1. Add a constant to `ConfigOptions` in `src/main/java/io/github/zbvirus/smartmobs/config/`, in the mechanic's group. The type of the constant decides how the value is read, written and validated: a boolean, an integer, a decimal, a list of integers or a list of entity identifier strings, each with its default and, for numbers, its range. A string list is used only if every entry is an identifier in `namespace:path` form with lowercase letters, digits and `_-.` in the namespace and `/_.-` in the path; otherwise the default is used with a warning.
2. Read the value in the mechanic through `ConfigManager.config()` and the typed getter for the option.
3. Add the option to the mechanic's table in this document, in the same change.

## Cost

The file is read twice at most per server session: once when the server has started, and once for each `smartmobs reload`. The mod does nothing with the file per tick. The values are held in memory after they are read.

`ambushCheckTicks` bounds the cost of hide and ambush. Each pass, for each player, one bounded entity query looks for living creepers targeting that player in a box of `ambushMaxDistance` (16 by default) around the player, and at most `maxAffectedCreepers` (8) nearest are evaluated, plus the active stalkers from a per-server set on the same pass. Each evaluated creeper that is not skipped, is at level 3 or higher, is in the trigger distance and has not already rolled for this target does one pressure-level read, one navigation check and at most one random roll; starting an episode suspends the creeper's vanilla MOVE goals until the episode ends. Each active stalker makes at most one fixed-cone look check with its block-collider line-of-sight raycast per pass; a watched pass chooses hiding candidates once per watch episode with at most seven candidate columns and at most seven block-collider raycasts (only when `safePathing.enabled` is on are the columns checked, at most `2 + safePathMaxDrop + 1` reads each); an unwatched pass behind a dangerous behind point checks at most seven candidate columns and returns at most seven hiding raycasts, and when the behind point is safe no raycast is made. There is no per-tick work and no scan of loaded mobs beyond the bounded box per player.

`levelRefreshTicks` bounds the cost of the pressure level. The level of one mob is computed when a mechanic asks for it and at most once per `levelRefreshTicks`: four small reads at the mob's position and one lookup of the structure references of the mob's chunk. No mob has its level computed unless a mechanic asks for it.

`fleeCheckTicks` bounds the cost of flee. On each check, for each player, one entity query looks for animals in a box of `max(passiveFleeRadius, waryPlayerRadius, waryPlayerRadiusHigh)` blocks around the player, and at most `maxAffectedAnimals` of the nearest are evaluated. For each evaluated animal, up to one monster query and one player query within the trigger radius (or `fleeStopDistance` while it is already fleeing) are made, capped by `maxAffectedAnimals` nearest candidates, plus one line-of-sight check per candidate. Animals already fleeing are re-evaluated from a small active set. A flee start adds at most seven block-collider raycasts when `flee.tryToHide` is on, and none when it is off or on later checks while the flee runs. The cost grows with the number of players and the animals near them, not with the number of loaded animals; no goals are added to mobs.

`tickIntervalTicks` bounds the cost of retreat and of recovery. It makes no entity query at all: the damage event only updates the retreat record of the monster and, if the hit starts a retreat, reads its pressure level (at most once per `levelRefreshTicks` per monster) and sets a navigation path. A retreat start adds at most seven block-collider raycasts when `retreat.tryToHide` is on, and none when it is off or on later ticks while the retreat runs. On each tick interval a per-server set of monsters that are actually retreating is checked; each entry clears the target, looks up the stored threat by UUID in its level, and updates the navigation path. A small per-server recovering set is checked on the same interval: one map lookup per recovering mob, one entity lookup of the stored threat by UUID, at most one line-of-sight check and a few destination block reads once at the start when the threat can see the monster (at most seven hiding raycasts and the same destination-column reads as a retreat start when `safePathing.enabled` is on), and no navigation call on later intervals. There is no scan of loaded mobs and no per-tick work. The cost grows with the number of monsters that take damage and the number that are retreating or recovering, not with the number of loaded monsters, and there are no goals added to mobs.

`villageShelterCheckTicks` bounds the cost of the village shelter check. On each check, for each player one bounded entity query looks for villagers within `golemSearchRadiusHigh` (32 by default) blocks of the player and evaluates at most the `maxAffectedVillagers` (16) nearest per player. Each evaluated villager that is panicking makes one bounded entity query for iron golems within the radius for its pressure level (at most `golemSearchRadiusHigh`, 32 by default), and only a panicking villager at an active level makes that query. Active shelter runs are re-checked from the per-server active set on the same pass: each does one entity lookup of its golem by UUID and re-issues the brain walk target, with no entity query. The active set is bounded by the villagers that started in the last `villagerShelterDuration` ticks, at most `maxAffectedVillagers` per player per pass over `ceil(villagerShelterDuration / villageShelterCheckTicks)` passes (16 per player over 10 passes with the defaults, 160 per player). There is no per-tick work and no scan of loaded mobs, and no goals are added to mobs.

`tickIntervalTicks` bounds the cost of revenge's re-acquire pass. The pass holds a per-server set of the monsters that have a valid grudge and checks only those, every `tickIntervalTicks`: at most one map lookup, one entity lookup and one line-of-sight check per mob in the set, with no entity query or scan of the loaded mobs. A mob enters the set when a monster is hit at an active pressure level and leaves it when the grudge expires, when a later hit does not qualify, when it leaves its level or when the server stops. The worst case is bounded by the number of monsters damaged in the last grudge memory time (90 seconds by default, up to `grudgeMemorySecondsHigh` growing toward `grudgeMemorySecondsMax`, or `grudgeMemorySeconds`, as configured); there is no per-tick work. Recording on damage is one memory store lookup and one line-of-sight check per damaging hit.

The herd alarm adds one bounded entity query per flee start: a box of `herdAlarmRadius` around the animal that started, affecting at most `herdAlarmMax` nearest herd-mates by distance only. It also adds one bounded entity query per animal that was alarmed in the previous pass: a box of `herdAlarmHopDistance` around that animal, with at most `herdAlarmMax` line-of-sight raycasts from its eyes to the nearest eligible candidates, alarming at most `herdAlarmMax` visible same-type animals. Animals alarmed in the same pass do not pass the alarm on until the next pass, so the chain advances one hop per `fleeCheckTicks`. In one pass at most `maxAffectedAnimals` per player can start a flee; the worst case is at most `maxAffectedAnimals` first-ring queries per player plus one query and `herdAlarmMax` raycasts for each animal that was alarmed in the previous pass (in a large herd, at most `maxAffectedAnimals` new alarms per player per pass, plus the chain from the previous pass), each query affecting at most `herdAlarmMax` animals. Each animal alarmed by the first ring or the chain gets its escape point with at most seven block-collider raycasts when `flee.tryToHide` is on, for the same per-start bound as a normal flee. There is no per-tick work.

`numbersCheckTicks` bounds the cost of strength in numbers. Each pass, for each player, one entity query looks for monsters in a box of `max(numbersRadius, numbersGatherRadius, reinforcementRadius)` around the player; at most the `maxAffectedMobs` nearest are evaluated for a backoff and at most the `maxAffectedMobs` nearest arriving monsters are evaluated for gathering, and the same list gives the gather group counts and the leader check without another entity query. Each evaluated monster makes one bounded player query and one bounded monster query of radius `numbersRadius` around itself, with at most one eye-to-eye line-of-sight check per player and per counted ally; the ally checks stop once the ally count rules out being outnumbered. Monsters already backing off are re-evaluated from the active set on the same pass, each with the same two bounded queries. Waiting monsters are re-checked from the per-server waiting set with map lookups only: each resolves its player by UUID and uses the group counts already built for that player's query, then makes at most one navigation move and one look call. There is no per-tick work and no scan of loaded mobs beyond the bounded box per player and per evaluated monster. The worst case is one monster query per player (radius up to 64 blocks) plus up to `maxAffectedMobs` evaluated monsters per player for the backoff and up to `maxAffectedMobs` for the gather start check (each backoff monster doing one player query and one monster query of side `2 * numbersRadius + mob width`), plus the active backoff and waiting sets; the waiting set holds at most the monsters started waiting within the last wait duration, at most `maxAffectedMobs` new per player per pass. The options are documented above and in [MECHANICS.md 4.6](MECHANICS.md#46-strength-in-numbers).

`threatCheckTicks` bounds the cost of threat assessment. Each pass, for each player, one bounded entity query looks for monsters with a target in a box of `threatAssessRadiusHigh` (16 by default) around the player, and at most the `maxAssessedMonsters` (16) nearest are evaluated. Each evaluated monster makes one bounded ally query of `threatAllyRadius` (12 by default), one line-of-sight check to its target and reads the target's armour, main-hand item and health. Active hesitations and backoffs are re-checked from the per-server active set on the same pass with no entity query: each resolves its opponent by UUID, recomputes the opponent and own scores (using the ally count taken at the start), and re-issues at most one navigation move or look call; a backoff's re-chosen destination also runs the shared danger-aware check (at most seven candidate columns with `2 + safePathMaxDrop + 1` block reads each when `safePathing.enabled` is on). There is no per-tick work and no scan of loaded mobs beyond the bounded box per player and the bounded ally query per evaluated monster. The worst case per pass is one monster query per player plus up to `maxAssessedMonsters` evaluated monsters per player, each with one ally query of radius `threatAllyRadius`, plus the active set; a damaging hit on an active monster costs one map lookup. The options are documented above and in [MECHANICS.md 4.4](MECHANICS.md#44-threat-assessment).

`battleLinesCheckTicks` bounds the cost of the front and back line. Each pass, for each player, one bounded entity query looks for monsters in a box of `battleLinesRadius` around the player, and at most `maxAffectedMonsters` nearest are evaluated. Each considered monster (each new one from the cap and each monster already in the active set) makes one bounded query for monsters sharing its target around itself (radius `rangedStandoffDistanceHigh` for ranged, `cohesionRadius` for melee) and one bounded query for living leaders in `leaderRadiusHigh` around itself. There are no line-of-sight raycasts, no per-tick work and no scan of loaded mobs beyond those bounded queries. The worst case per pass is one query per player plus up to `maxAffectedMonsters` considered monsters per player plus the active set, each with at most two bounded box queries of those radii; the active set holds only monsters that joined from earlier capped queries and still have a target, a leader and an ally sharing it. The options are documented above and in [MECHANICS.md 4.2](MECHANICS.md#42-front-and-back-line).

The patrol is event-driven from the clean search end, with no entity query and no per-tick work. A per-server active set holds only mobs actually patrolling; each interval does one map lookup per patrolling mob, one entity lookup and line-of-sight check for its lost target, and at most one navigation, look or pause call. A patrol start builds at most four waypoints and issues one navigation move with no raycast. Its cost grows with the mobs that are patrolling, not with loaded mobs.

`coverCheckTicks` bounds the cost of advancing under cover. Each pass, for each player, one bounded entity query looks for monsters with a target in a box of `coverQueryRadius` (24 by default) around the player, and at most the `maxAffectedMonsters` (16) nearest are evaluated; the active steering set is re-checked on the same pass. Each considered or active monster checks at most sixteen candidate standing points, each with the shared destination-column safety reads (at most `2 + safePathMaxDrop + 1` block reads when `safePathing.enabled` is on, none when off), one optional place-memory danger-spot lookup, the detour test, and, only for candidates that pass those, at most two block-collider raycasts (one to eye height by the shared `HideSight` helper and one to feet height). The worst case per steered or considered monster per pass is therefore 16 candidate checks and at most 32 raycasts (well under the 112-raycast bound of seven per candidate), and per pass one bounded query per player plus `maxAffectedMonsters` evaluations per player plus the active set. There is no per-tick work, no scan of loaded mobs beyond those bounded queries and no goal added to mobs.

`tickIntervalTicks` bounds the cost of the search. The last-seen position is updated without any extra query: a hit costs one memory update and one line-of-sight check (none when `searchRequiresLineOfSight` is false), and the giving-up chase tracker's existing bounded per-player query calls the search recording for each monster near a player with a target, capped by `maxTrackedMobs` per player. A per-server watch set holds those monsters; each interval does one map lookup per watched monster to notice a lost target and at most one pressure-level read per start (at most once per `levelRefreshTicks` per monster). A search start evaluates at most sixteen candidate standing points, each with a few block-state reads and two bounded block-collider rays (no entity query, no pathfinding change), once. Each interval then checks the active searching monsters (only mobs that are actually searching): one entity lookup and one line-of-sight check for the lost target, one look-control call when arrived, and at most one navigation re-issue when the path has stopped before arrival. There is no per-tick work and no scan of loaded mobs beyond the chase tracker's capped box queries.

`giveUpCheckTicks` bounds the cost of giving up. Every pass, each player has one entity query in a box of `giveUpTrackingRadius` blocks around it, and at most `maxTrackedMobs` nearest monsters with a target are evaluated per player. Tracked records are re-evaluated from a per-server map on the same pass, one per mob seen near players or kept only for its cooldown, bounded by the number of players times `maxTrackedMobs` plus the monsters that gave up within `giveUpCooldownTicks`. Starting a chase reads the mob's pressure level (at most once per `levelRefreshTicks` per monster); a hit costs one map lookup and updates the map; revenge's re-acquire and hit checks cost one map lookup each. There is no per-tick work and no scan of loaded mobs beyond the bounded box per player.

`placeMemoryCheckTicks` bounds the cost of place memory. A death costs a pressure-level read (at most once per `levelRefreshTicks` per mob) and a few map operations over at most `maxRememberedSpots` entries, with no entity query. Each pass, each player with an active spot within `placeMemoryCheckRadius` has one bounded entity query of that radius, capped at `maxAffectedMonsters` nearest; each considered monster does map lookups and at most one segment lookup over the capped spot list, and a detour start checks at most two tangent destination columns with the shared danger-aware block reads (at most `2 + safePathMaxDrop + 1` each when `safePathing.enabled` is on). Active detours are re-checked from a small per-server set on the same pass with no entity query. There is no per-tick work, no scan of loaded mobs and the memory is dropped when the server stops. The memory also adds a few map lookups to the candidate destination choices of flee, retreat, herd alarm, numbers backoff, threat-assessment backoff, kiting and formation, bounded by their existing seven candidates and spot cap.

Reinforcements makes one bounded entity query per damaging hit from a living attacker: a box of `reinforcementRadius` around the victim's bounding box, over living mobs of every type, so that a zombie leader of any type is found and mixed groups can be considered. The leader check and the candidates are folded into that same query, so there is no second query. At most the applicable cap responders are chosen and alerted, each with one memory store update and, for monsters, one line-of-sight check and one attacker-validity check. There is no per-tick work. The worst case is one box query of side `2 * reinforcementRadius + victim width` per damaging hit, bounded by all living mobs loaded inside that box, affecting at most the cap (at most `maxReinforcementsMax` at the strongest and oldest step); in a dense farm every hit can pay one such query. A leader sound adds no query. The extra leader roll runs only when a fresh zombie is added to the world, with no entity query: it reads the zombie's pressure level, world stage and age step and rolls one random number.

`leaderCheckTicks` bounds the cost of the leader command pass. Each pass, for each player, one bounded entity query looks for leader zombies within `leaderQueryRadius` (32 by default), capped at the `maxAffectedLeaders` (8) nearest per player per pass, plus the active leaders from a small per-server set re-checked on the same pass. Each evaluated leader clears its target, scans the already loaded player list for the nearest living non-creative/non-spectator player in sight, and when moving makes at most seven destination-column safety checks when `safePathing.enabled` is on and one navigation call. There is no per-tick work and no scan of loaded mobs beyond the bounded box per player.

`flankCheckTicks` bounds the cost of flanking. Each pass, for each player, one bounded entity query looks for monsters with a target in a box of `flankQueryRadius` (24 by default) around the player, and at most the `maxAffectedMonsters` (16) nearest per player are evaluated. Each candidate or active monster makes one bounded query around its target of radius `max(flankRadius, leaderRadiusHigh)` (24 at most with the defaults) for the monsters sharing the target within `flankRadius` and the nearest living leader; at most `maxFlankersHigh` (8) of those group members are selected and steered, and when `safePathing.enabled` is on the approach point check reads at most `maxFlankersHigh` candidate columns with the shared `2 + safePathMaxDrop + 1` block reads each (48 reads at the defaults). The active set holds only selected flankers that joined from earlier capped queries and still have a target, a leader and a place in their group. There is no per-tick work and no scan of loaded mobs beyond the bounded queries. The worst case per pass is one query per player plus up to `maxAffectedMonsters` evaluated monsters per player plus the active set, each with one target-centred monster query of radius `max(flankRadius, leaderRadiusHigh)` and at most `maxFlankersHigh` destination-column checks. The options are documented above and in [MECHANICS.md 4.1](MECHANICS.md#41-flanking-and-encircling).

`packHuntCheckTicks` bounds the cost of pack hunting. Each pass, for each player, one bounded entity query looks for wild wolves, foxes and hoglins in a box of `packHuntQueryRadius` (24 by default) around the player, and at most the `maxAffectedHunters` (16) nearest per player are evaluated; each hunter's target is read from the entity with no query. Each evaluated hunter or active cut-off hunter whose target is an allowed prey animal makes one bounded query around the prey of radius `packHuntRadiusHigh` (20 by default) for same-type wild hunters sharing that target, capped by the hunter cap (`packHuntMaxHigh` at most, 6 by default), and when a cut-off point is chosen at most four candidate columns are checked with the shared `2 + safePathMaxDrop + 1` block reads each when `safePathing.enabled` is on. The active set holds only cut-off hunters that joined from earlier capped queries and still have a pack, a target and the cut-off role. There is no per-tick work and no scan of loaded mobs beyond those bounded queries. The worst case per pass is one predator query per player plus up to `maxAffectedHunters` evaluated hunters per player plus the active set, each with one bounded same-type query around the prey of radius `packHuntRadiusHigh` and at most four destination-column checks. The options are documented above and in [MECHANICS.md 4.17](MECHANICS.md#417-pack-hunting).

`dodgeCheckTicks` bounds the cost of dodging projectiles. Each pass, for each player, one bounded entity query looks for moving projectiles within `dodgeQueryRadius` around the player, capped at the `maxProjectiles` nearest per player per pass. For each considered projectile the straight path over `dodgeLookaheadTicks` is predicted, one bounded entity query looks for living monsters around that path, capped at the `maxDodgingMobs` nearest, and each considered monster costs one prediction geometry test and, at most, one chance roll and (only for a successful dodge start) two destination-column safety checks with the shared block reads (at most `2 + safePathMaxDrop + 1` reads each when `safePathing.enabled` is on, none when it is off) and one navigation call. Active dodges are re-checked from a small per-server active set on the same pass with no entity query. There is no per-tick work and no scan of loaded mobs beyond those bounded queries. The per-monster records are removed when the mob dies or unloads, and the active set holds only monsters currently sidestepping.

### Keeping distance

The group is `kiting`. The mechanic is described in [MECHANICS.md 4.11](MECHANICS.md#411-keeping-distance). It is implemented in this build but switched off by default: ranged monsters (`RangedAttackMob`, such as skeletons, strays, bogged and pillagers) that have a target back away through their own navigation when the target gets horizontally closer than `rangedMinDistance`, and keep moving away only until the target is at least the maximum distance away, within the navigation's waypoint tolerance. The destination is the point on the ray from the target through the monster at `rangedMaxDistance` from the target (`rangedMaxDistanceHigh` from the second `kitingLevels` entry), re-issued on every `kitingCheckTicks` pass while the move lasts. If the monster is already at or beyond that distance there is no move. When the straight-away point is unsafe by the danger-aware pathing rules (lava, fire, cactus, sweet berry bush, powder snow, or a drop deeper than `safePathMaxDrop`), the next safe candidate in the seven-angle order used by fleeing is chosen, and when every candidate is unsafe the monster is cornered and does not move. It never sets or clears a target, changes no attribute and makes no sound. While a vanilla ranged attack goal is drawing or charging a shot, navigation is not called and the destination is re-issued on the next pass. It does not run at pressure level 1, while another behaviour owns the monster (retreat, numbers backoff, search, patrol, sun shelter or a giving-up cooldown), or when `safePathing.enabled` is off it uses the straight-away destination without block reads. The level is taken when a kiting move starts and kept until it ends. Work happens on the interval from the players: each player has one bounded query of radius `rangedMaxDistanceHigh` for ranged monsters with a target, capped at `maxAffectedArchers` nearest per player per pass, plus the active kiting set re-checked on the same pass; each considered monster reads candidate columns through the shared safe-path helper at most once per pass. There is no per-tick work and no scan of loaded mobs.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the keeping-distance mechanic runs. Off by default as section 6 recommends. When false no kiting move starts and active moves stop their navigation. | `true` or `false` | `false` |
| `startChance` | Chance that a ranged monster that otherwise qualifies starts a kiting move. A failed roll leaves it to fight at range normally. | 0.0 to 1.0 | `0.85` |
| `rangedMinDistance` | Horizontal distance in blocks below which a target starts a kiting move. | 1 to 64 | `4` |
| `rangedMaxDistance` | Horizontal distance in blocks from the target at which the base kiting move ends. | 1 to 64 | `12` |
| `rangedMaxDistanceHigh` | Horizontal distance in blocks from the target at which the kiting move ends from the second `kitingLevels` entry and up. | 1 to 64 | `16` |
| `rangedKiteSpeed` | Navigation speed multiplier while kiting. No attribute is changed. | 0.5 to 3.0 | `1.1` |
| `kitingLevels` | The lowest pressure level of each active step, in order: the base behaviour, then `rangedMaxDistanceHigh`. Level 1 never runs. | Two whole numbers from 1 to 4, each greater than the one before | `[2, 3]` |
| `kitingCheckTicks` | How often the kiting pass runs and the destination is re-issued, in server ticks. 20 ticks are one second. | 2 to 200 | `20` |
| `maxAffectedArchers` | Cap on ranged monsters considered around one player in one pass. | 1 to 128 | `16` |

### Hide and ambush

The group is `ambush`. The mechanic is described in [MECHANICS.md 4.13](MECHANICS.md#413-hide-and-ambush). It is implemented in this build and switched off by default (`ambush.enabled` false) because it is deliberately unfair. A creeper (`Creeper`) that targets a player, is at pressure level 3 or higher and is at a distance from that player between `ambushMinDistance` and `ambushMaxDistance` rolls once per creeper and target UUID against `ambushChance` (`ambushChanceHigh` from the second `ambushLevels` entry and up). A failed roll leaves the creeper as vanilla for that target. A creeper whose roll passes becomes a stalker and keeps the pressure level taken when the episode starts until it ends.

The player is watching the creeper when the angle between the player's view direction and the direction from the player's eyes to the creeper's eyes is within the game's fixed look cone (tolerance 0.25, a dot product above 0.75) and a block-collider raycast from the player's eyes hits no block before the creeper. While watched, the stalker stops advancing, and once per watch episode tries to move to the first safe hidden candidate among seven points around itself within `ambushRepositionRadius` (`ambushRepositionRadiusHigh` at the second step), using the shared hiding raycast and danger-aware check; when it cannot hide it holds still. Watched time is limited by `ambushWaitTicks`; when it runs out the episode ends and vanilla creeper behaviour takes over for `ambushCooldownTicks`. While the player looks away, the stalker moves through its own navigation at `ambushSpeed` (no attribute change) toward the point about two blocks behind the player (far side from the player's facing direction), or to a safe hidden candidate near the player when that point is dangerous, and holds still when none is usable. It re-issues the destination each `ambushCheckTicks` pass. Within three blocks of the target (the vanilla creeper swell range) the episode breaks off and vanilla creeper behaviour takes over completely; the mod never sets or clears a target, never triggers or extends a fuse and adds no attribute, sound or ability. An episode also ends when the target is lost, the creeper is hit, dies or leaves the level, the mechanic is off, or the creeper is retreating, recovering, searching, patrolling, backing off, hesitating, under cover, in a flanking group or sheltering from the sun; types in `revenge.skippedTypes` are skipped. A creeper with a failed roll for its target behaves as in vanilla. The level is taken when an episode starts and kept until it ends. Its in-world reason is that stalking is the mark of a creature that knows its prey: it belongs to caves and the Nether from the start and to the surface only in an old world, never to a fresh daylight one.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether hide and ambush runs. Off by default because an unseen creeper behind a player is close to an unavoidable death. When false active stalkers end and no creeper rolls. | `true` or `false` | `false` |
| `ambushMinDistance` | Minimum distance in blocks from its target at which a creeper may start stalking. Distances within the vanilla swell range (3 blocks) never start. | 1 to 64 | `6` |
| `ambushMaxDistance` | Maximum distance in blocks from its target within which a creeper queries, starts and keeps stalking; beyond it the episode ends. | 1 to 64 | `16` |
| `ambushChance` | Chance of the once-per-creeper-and-target roll at the base step (the first `ambushLevels` entry up to the step before the second). | 0.0 to 1.0 | `0.25` |
| `ambushChanceHigh` | Chance of the roll from the second `ambushLevels` entry and up. | 0.0 to 1.0 | `0.5` |
| `ambushWaitTicks` | How long a stalker may spend watched in total in one episode before the episode ends, in server ticks. 20 ticks are one second. | 1 to 1200 | `100` |
| `ambushCooldownTicks` | How long vanilla creeper behaviour runs after a wait timeout before the same creeper may start a new episode, in server ticks. 0 means no cooldown. | 0 to 1200 | `200` |
| `ambushRepositionRadius` | Radius around the stalker in blocks for the seven hiding candidates it tries once per watch episode at the base step. | 1 to 64 | `6` |
| `ambushRepositionRadiusHigh` | Radius around the stalker for the hiding candidates from the second `ambushLevels` entry and up. | 1 to 64 | `8` |
| `ambushSpeed` | Navigation speed multiplier while stalking. No attribute is changed. | 0.5 to 3.0 | `1.0` |
| `ambushLevels` | The lowest pressure level of each active step, in order: the base behaviour, then the high chance and hiding radius. Levels 1 and 2 never run even if lowered. | Two whole numbers from 1 to 4, each greater than the one before | `[3, 4]` |
| `ambushCheckTicks` | How often the ambush pass runs and the destination is re-issued, in server ticks. 20 ticks are one second. | 2 to 200 | `20` |
| `maxAffectedCreepers` | Cap on creepers targeting the player considered around one player in one pass. Active stalkers are re-checked separately on the same pass. | 1 to 128 | `8` |

Hide and ambush also uses `revenge.skippedTypes` (a listed type never stalks) and the shared `safePathing` options for its danger checks and reposition radius column reads. A list of its own is not added.
### Flanking and encircling

The group is `flank`. The mechanic is described in [MECHANICS.md 4.1](MECHANICS.md#41-flanking-and-encircling). It is implemented in this build: when several living `Monster` entities share a target and a living leader zombie is within `flankLeaderRadius` of the target, up to `maxFlankers` of them (nearest the target first) flank. Nothing happens at pressure level 1; the level is taken when a monster's flank steering starts and kept until it ends. From the second `flankLevels` entry and up, `flankLeaderRadiusHigh` replaces `flankLeaderRadius` and `maxFlankersHigh` replaces `maxFlankers`. The group is the non-skipped monsters sharing the target within `flankRadius` of the target; any type can take part, not only the same type, and types in `revenge.skippedTypes` are left out. The nearest flanker takes slot 0 (the straight line to the target), the next slots are +90 and -90 degrees, then +45 and -45, then +135 and -135, and so on, with the angles drawn from `flankAngleSpread`: slot angles are the fractions 1/2, 1/4, 3/4, 1/8, ... of the spread, positive and negative alternately. Each flanker aims for a point `FlankRules.MELEE_DISTANCE` (2.5) blocks from the target on that ray from the target through the monster, and moves there through its own navigation at the `flankSpeed` multiplier (no attribute change), re-issued every `flankCheckTicks` pass while the target is farther than 2.5 blocks. Inside melee range steering stops and vanilla attack takes over. If the approach point is dangerous by the shared danger-aware rules (lava, fire, cactus, sweet berry bush, powder snow, or a drop deeper than `safePathMaxDrop`), the next flank angle is tried, and if none is safe the monster is not steered that pass. It never sets or clears a target. It does not start or continue while the monster is retreating, recovering, searching, patrolling, moving under cover, detouring around a remembered danger spot, backing off (numbers or threat), hesitating, kiting, sheltering from the sun or in a giving-up cooldown, or while a vanilla attack or panic goal is busy moving it. If the leader dies or moves out of range, all flanking of that group stops. Every `flankCheckTicks`, each player has the monsters with a target within `flankQueryRadius` queried in one bounded box and at most the `maxAffectedMonsters` nearest per player are evaluated, with active flankers re-checked from a per-server active set on the same pass; each candidate or active monster makes one bounded query around its target for the group and the nearest leader. On the leader's death or unload the active flankers of its group stop at once.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the flanking mechanic runs. When false any running flanking ends, stops navigating and is cleared. | `true` or `false` | `true` |
| `startChance` | Chance that a monster selected as a flanker starts flanking. A failed roll leaves it to approach normally. | 0.0 to 1.0 | `0.85` |
| `flankLeaderRadius` | Radius in blocks around the target in which a living leader zombie enables flanking at the base step (below the second `flankLevels` entry). | 1 to 64 | `16` |
| `flankLeaderRadiusHigh` | The leader radius around the target from the second `flankLevels` entry and up. | 1 to 64 | `24` |
| `flankRadius` | Radius in blocks around the target within which monsters sharing the target form the flanking group. The target-centred group query uses `max(flankRadius, leaderRadius)`. | 1 to 64 | `12` |
| `flankAngleSpread` | Angular spread in degrees from which the slot angles are drawn: 0 puts every flanker on the straight line; the default 180 gives the slot angles 0, +90, -90, +45, -45, +135, -135 degrees, both sides used with positive and negative sides alternating; 360 is a full turn and wraps into (-180, 180]. | 0 to 360 | `180` |
| `maxFlankers` | Cap on flankers nearest the target at the base step; monsters outside the cap behave normally. | 1 to 16 | `6` |
| `maxFlankersHigh` | Cap on flankers nearest the target from the second `flankLevels` entry and up. Also the number of candidate flank angles checked by the danger-aware check per pass. | 1 to 16 | `8` |
| `flankSpeed` | Navigation speed multiplier while flanking. The mob's movement speed attribute is not changed. | 0.5 to 3.0 | `1.1` |
| `flankLevels` | The lowest pressure level of each active step, in order: the base behaviour, then the wider leader radius and flanker cap. Level 1 never runs. | Two whole numbers from 1 to 4, each greater than the one before | `[2, 3]` |
| `flankCheckTicks` | How many server ticks pass between two runs of the flanking pass. 20 ticks are one second. | 2 to 200 | `20` |
| `flankQueryRadius` | Radius in blocks around a player in which monsters with a target are considered on each pass. | 1 to 64 | `24` |
| `maxAffectedMonsters` | Cap on the nearest monsters evaluated around one player in one pass. Active flankers are re-checked separately on the same pass. | 1 to 128 | `16` |

The mechanic also uses `revenge.skippedTypes` (see [Revenge](#revenge)): a listed type never flanks and never counts as a group member or a leader for it. A list of its own is not added.

### Pack hunting

The group is `packHunt`. The mechanic is described in [MECHANICS.md 4.17](MECHANICS.md#417-pack-hunting). It is implemented in this build: wild wolves, foxes and hoglins that share the same prey target with at least one other wild hunter of the same entity type within `packHuntRadius` of the prey form a small pack, at most `packHuntMax` hunters, nearest the prey first. Tamed wolves never join (a tamed `TamableAnimal`, or an owned `OwnableEntity`). Only `Animal` targets whose entity id is in `packHuntPreyTypes` count as prey; the mechanic never gives a hunter a new target and only coordinates hunters that already share the prey as their target. One hunter, the one nearest the prey, takes the cut-off role and moves through its own navigation at the `packHuntSpeed` multiplier (no attribute change) to a point `packHuntInterceptDistance` blocks from the prey on the far side of the prey from the nearest other hunter; if that point is dangerous by the shared danger-aware rules, the next candidate around the prey at the same distance, nearest to the far-side point first, is tried (four candidates in all), and if none is safe nobody cuts off that pass. Within 2.5 blocks of the prey steering stops and vanilla attack takes over. Other pack members are not steered. It never sets or clears a target and yields while the hunter is retreating, recovering, searching, patrolling, backing off, hesitating, kiting, moving under cover, detouring around a remembered danger spot, sheltering from the sun or in a giving-up cooldown, or while a vanilla attack or panic goal is moving it. Nothing runs at pressure level 1; from the first `packHuntLevels` entry (2) the base behaviour runs, and from the second entry (3) `packHuntRadiusHigh` replaces `packHuntRadius` and `packHuntMaxHigh` replaces `packHuntMax`. The level is taken when a cut-off starts and kept until it ends. Its in-world reason is the pack: pack hunters herd prey together, and that coordination belongs to woods and caves at night, the Nether and old worlds, not to a fresh daylight surface. Every `packHuntCheckTicks`, each player has the wild predators within `packHuntQueryRadius` queried in one bounded box, capped at the `maxAffectedHunters` nearest per player; each hunter's target is then read from the entity with no query, and a hunter with a prey target makes one bounded query around the prey for same-type wild hunters sharing that target within the pack radius, capped at the hunter cap, plus at most four destination-column checks when a cut-off point is chosen. There is no per-tick work and no scan of loaded mobs.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the pack hunting mechanic runs. When false any running cut-off ends, stops navigating and is cleared. | `true` or `false` | `true` |
| `cutOffChance` | Chance that the hunter selected to cut off the prey starts its cut-off move. A failed roll leaves it to chase normally. | 0.0 to 1.0 | `0.8` |
| `packHuntRadius` | Radius in blocks around the prey in which same-type wild hunters form a pack at the base step (below the second `packHuntLevels` entry). | 1 to 64 | `16` |
| `packHuntRadiusHigh` | The pack radius around the prey from the second `packHuntLevels` entry and up. | 1 to 64 | `20` |
| `packHuntMax` | Cap on pack hunters nearest the prey at the base step; only the nearest one cuts off and the rest keep their normal chase. | 1 to 16 | `4` |
| `packHuntMaxHigh` | Cap on pack hunters nearest the prey from the second `packHuntLevels` entry and up. | 1 to 16 | `6` |
| `packHuntPreyTypes` | Entity ids that count as prey when the target entity is an `Animal`. Only hunters that already target one of these animals are coordinated; the mod never gives a hunter a new target. An entry that is not an identifier in `namespace:path` form falls back to the default list with a warning. | A list of entity ids, each in namespace:path form; an empty list is allowed | `["minecraft:sheep", "minecraft:rabbit", "minecraft:chicken"]` |
| `packHuntSpeed` | Navigation speed multiplier while cutting off. The mob's movement speed attribute is not changed. | 0.5 to 3.0 | `1.1` |
| `packHuntInterceptDistance` | Distance in blocks from the prey of the cut-off point on the far side from the nearest other hunter, and of the three fallback points around the prey. | 1 to 64 | `4` |
| `packHuntLevels` | The lowest pressure level of each active step, in order: the base behaviour, then the wider `packHuntRadiusHigh` and larger `packHuntMaxHigh`. Level 1 never runs. | Two whole numbers from 1 to 4, each greater than the one before | `[2, 3]` |
| `packHuntCheckTicks` | How many server ticks pass between two runs of the pack hunting pass. 20 ticks are one second. | 2 to 200 | `20` |
| `packHuntQueryRadius` | Radius in blocks around a player in which wild hunters are queried on each pass. | 1 to 64 | `24` |
| `maxAffectedHunters` | Cap on the nearest wild hunters evaluated around one player in one pass. Active cut-off hunters are re-checked separately on the same pass. | 1 to 128 | `16` |

The mechanic also uses `revenge.skippedTypes` (see [Revenge](#revenge)): a listed type never hunts in a pack. A list of its own is not added. `packHuntPreyTypes` uses the same list validation as `revenge.skippedTypes`: if any entry is not an identifier in `namespace:path` form, the whole option falls back to its default list with a warning. Pack hunting changes behaviour only, with no attributes, sounds or abilities, and adds no goals or mixins.

### Dodging projectiles

The group is `dodge`. The mechanic is described in [MECHANICS.md 4.12](MECHANICS.md#412-dodging-projectiles). It is implemented in this build but switched off by default because it makes ranged combat unreliable. A monster (`Monster`) that is targeted by a moving arrow, spectral arrow or trident (`AbstractArrow`) predicted to pass within the radius for its level over the next `dodgeLookaheadTicks` is rolled once for that projectile against the chance for its level; on success it sidesteps `dodgeDistance` blocks perpendicular to the projectile's horizontal direction through its own navigation at the `dodgeSpeed` multiplier, toward the left side or the right side when the left destination is unsafe by the shared danger-aware rules (lava, fire, cactus, sweet berry bush, powder snow or a drop deeper than `safePathMaxDrop`); if both sides are unsafe it does not dodge. Each monster has a per-server cooldown of `dodgeCooldownTicks` between dodges. It never runs at pressure level 1, skips types in `revenge.skippedTypes`, and does not run while the monster is retreating, recovering, searching, patrolling, backing off, hesitating, kiting, sheltering from the sun or in a giving-up cooldown, or while a vanilla attack or panic goal is busy. It never sets or clears a target, changes no attribute or sound, adds no goal or mixin and never alters a projectile. Work happens every `dodgeCheckTicks` from the players: one bounded projectile query per player of radius `dodgeQueryRadius`, capped at the `maxProjectiles` nearest per player per pass, and one bounded monster query per projectile around the predicted path, capped at the `maxDodgingMobs` nearest. The level is taken when the dodge starts and kept until it ends.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the dodging-projectile mechanic runs. Off by default because it makes ranged combat unreliable. When false no dodge starts and active dodges stop their navigation. | `true` or `false` | `false` |
| `dodgeChance` | Chance, from 0 to 1, that a targeted monster sidesteps at the base step (below the second `dodgeLevels` entry). | 0.0 to 1.0 | `0.35` |
| `dodgeChanceHigh` | Chance, from 0 to 1, that a targeted monster sidesteps from the second `dodgeLevels` entry and up. | 0.0 to 1.0 | `0.5` |
| `dodgeRadius` | Distance in blocks from the projectile's predicted path within which a monster is targeted at the base step. | 1 to 64 | `3` |
| `dodgeRadiusHigh` | Distance in blocks from the projectile's predicted path within which a monster is targeted from the second `dodgeLevels` entry and up. | 1 to 64 | `4` |
| `dodgeDistance` | How far sideways the sidestep moves, in blocks, perpendicular to the projectile's horizontal direction. | 0.5 to 16.0 | `2.5` |
| `dodgeSpeed` | Navigation speed multiplier while dodging. The movement speed attribute is not changed. | 0.5 to 3.0 | `1.3` |
| `dodgeLookaheadTicks` | How many server ticks ahead the straight-line projectile path is predicted. 20 ticks are one second. | 1 to 20 | `5` |
| `dodgeCooldownTicks` | How many server ticks the same monster must wait between dodges. 0 means no cooldown. | 0 to 1200 | `40` |
| `dodgeLevels` | The lowest pressure level of each active step, in order: the base chance and radius, then `dodgeChanceHigh` and `dodgeRadiusHigh`. Level 1 never runs. | Two whole numbers from 1 to 4, each greater than the one before | `[2, 3]` |
| `dodgeCheckTicks` | How many server ticks pass between two runs of the projectile check. 20 ticks are one second. | 1 to 20 | `5` |
| `dodgeQueryRadius` | Radius in blocks around each player in which moving projectiles are queried. | 1 to 64 | `16` |
| `maxProjectiles` | Cap on the nearest moving projectiles considered around one player in one pass. | 1 to 128 | `32` |
| `maxDodgingMobs` | Cap on the nearest monsters evaluated around the predicted path of one projectile. | 1 to 128 | `8` |

The mechanic also uses `revenge.skippedTypes` (see [Revenge](#revenge)): a listed type never dodges. A list of its own is not added.

### Mobbing: breaching obstacles

The group is `breach`. The mechanic is described in [MECHANICS.md 4.19](MECHANICS.md#419-mobbing-breaching-obstacles). It is implemented in this build and on by default (`breach.enabled` true): **it destroys blocks it breaches and can be switched off.** A creeper (`Creeper`) with a player as its target breaches only on a living leader zombie's orders within `breachLeaderRadius` (16 blocks, or `breachLeaderRadiusHigh` 24 from the second `breachLevels` entry), with at least `breachMinGroup` (3, counting the creeper) non-skipped monsters sharing its target within `breachGroupRadius` (8) of the creeper. The target position is where the player is now when at least one monster targeting that player can see them, otherwise the most recent last-seen position of the player in the mod's memory when fresh within `breachLastSeenSeconds` (30); with no fresh last-seen position nothing happens. The obstacle is the first collidable block on a block-collider raycast from the creeper's eyes toward the target position up to `breachRadius` (6, or `breachRadiusHigh` 8 from the second step): it must have blast resistance at most `breachMaxBlastResistance` (3.0, or `breachMaxBlastResistanceHigh` 6.0 from the second step) and must not be air, liquid, bedrock, barrier or a block entity, the block the creeper is standing in or the block directly under the target. A clear line or a too-strong first block does nothing. With the server's `mobGriefing` game rule false, breaching never starts and an approaching order stops before the fuse, because the creeper would ignite and open nothing.

The creeper moves through its own navigation at the `breachSpeed` multiplier (no attribute change) toward the obstacle face until within about two blocks, then starts its own vanilla fuse (`Creeper.ignite()`) and waits for it; the mod never creates an explosion, changes the fuse length or power, or stops a fuse already running. While approaching or waiting on the fuse it is marked breaching (`BreachManager.isBreaching`) so the other steering mechanics do not steer it. If the leader, target, group or obstacle stops holding before the fuse starts, the creeper stops being steered and vanilla behaviour continues. Level 1 does nothing; the level is taken when a breaching order starts and kept until it ends. Types in `revenge.skippedTypes` never breach and never count in a group or as a leader. Work runs every `breachCheckTicks` from the players: one bounded query per player of `breachQueryRadius` for monsters targeting that player, used both for the line-of-sight test and to pick the nearest `maxAffectedCreepers` creepers, plus active breachers; each considered or active creeper makes one bounded group query, one bounded leader query and one block-collider raycast of at most `breachRadiusHigh` blocks. Nothing runs per tick and no scan of loaded mobs is made.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the breaching mechanic runs. On by default at the owner's request: it destroys blocks and can be switched off. When false no new order starts and active ones stop steering (a fuse already started still explodes as vanilla). | `true` or `false` | `true` |
| `orderChance` | Chance that a creeper under a leader's order and otherwise qualified starts breaching an obstacle. Rolled once per creeper per obstacle/order attempt, not per pass; a failed roll means the creeper ignores this order and still moves only when a roll passes. | 0.0 to 1.0 | `0.9` |
| `breachLeaderRadius` | Radius in blocks around the creeper for the living leader zombie check at the base step (below the second `breachLevels` entry). | 1 to 64 | `16` |
| `breachLeaderRadiusHigh` | The leader check radius from the second `breachLevels` entry and up. | 1 to 64 | `24` |
| `breachMinGroup` | Minimum number of non-skipped monsters sharing the creeper's player target, counting the creeper, within `breachGroupRadius`. | 1 to 12 | `3` |
| `breachGroupRadius` | Radius in blocks around the creeper in which monsters sharing its target are counted. | 1 to 64 | `8` |
| `breachRadius` | Maximum length in blocks of the obstacle raycast from the creeper's eyes toward the target position at the base step. | 1 to 64 | `6` |
| `breachRadiusHigh` | The obstacle raycast length from the second `breachLevels` entry and up. | 1 to 64 | `8` |
| `breachMaxBlastResistance` | Highest block blast resistance the creeper may breach at the base step. Stone and stronger are above the default 3.0; wooden planks are at it. | 0.0 to 1200.0 | `3.0` |
| `breachMaxBlastResistanceHigh` | Highest block blast resistance the creeper may breach from the second `breachLevels` entry and up; the default 6.0 includes stone. | 0.0 to 1200.0 | `6.0` |
| `breachSpeed` | Navigation speed multiplier while moving to the obstacle. The mob's movement speed attribute is not changed. | 0.5 to 3.0 | `1.1` |
| `breachLevels` | The lowest pressure level of each active step, in order: the base behaviour, then the wider leader radius and raycast and the higher blast-resistance limit. Level 1 never runs. | Two whole numbers from 1 to 4, each greater than the one before | `[2, 3]` |
| `breachCheckTicks` | How many server ticks pass between two runs of the breaching check. 20 ticks are one second. | 2 to 200 | `20` |
| `breachQueryRadius` | Radius in blocks around each player in which monsters targeting that player are queried; this also bounds the line-of-sight test for the current target position. | 1 to 64 | `24` |
| `maxAffectedCreepers` | Cap on the nearest creepers targeting one player evaluated in one pass. Active breachers are re-checked separately on the same pass. | 1 to 128 | `8` |
| `breachLastSeenSeconds` | How long a last-seen position of the player in the mod's memory stays fresh enough to serve as the target position when no monster targeting the player can see them, in seconds. 20 ticks are one second. | 1 to 300 | `30` |

The mechanic also uses `revenge.skippedTypes` (see [Revenge](#revenge)): a listed type never breaches, never counts in the group and is never a leader for it. A list of its own is not added.

### Leader commands

The group is `leader`. The mechanic is described in [MECHANICS.md 3.2](MECHANICS.md#32-reinforcements) and [BEHAVIOUR.md](BEHAVIOUR.md). It keeps a leader zombie commanding from a distance instead of brawling. Every `leaderCheckTicks`, each player has the living leader zombies within `leaderQueryRadius` queried in one bounded box, capped at the `maxAffectedLeaders` nearest per player per pass, and active leaders are re-checked from a small per-server set on the same pass. For each leader the target is cleared; the nearest living non-creative, non-spectator player it can see within the query radius is used. The leader keeps a distance band from that player: it holds still and looks at the player between `leaderKeepDistance` and `leaderKeepDistance + leaderFollowBand`, moves away when the player is closer than `leaderKeepDistance`, and follows when the player is farther than the upper edge. Moves go through its own navigation at the `leaderSpeed` multiplier (no attribute change) to a point `leaderKeepDistance` from the player on the ray away or toward, checked against the shared danger-aware candidate fallback in seven-angle order; when no candidate is safe it holds. The band keeps a leader within `reinforcementRadius` (16) of the group, so it still enables stronger alerts, flanking, formation, breaching and the gather bonus. The pass does not steer a leader that is retreating, recovering, searching, patrolling, sheltering from the sun, under cover, kiting or breaching, or that another steering behaviour owns. A leader never takes or keeps a player target in revenge or reinforcements, never attacks, and changes no stats, sounds or abilities. There is no pressure-level gate: leaders exist only where the game or the mod makes them, and a leader always commands from a distance. Its in-world reason is that a leader's value is command, not brawling. The mechanic reuses `revenge.skippedTypes` (a listed type is never a leader or commanded). The in-game alert cooldown is `reinforcements.leaderAlertCooldownTicks`, documented under [Reinforcements](#reinforcements).

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the leader command pass runs. When false active leader steering stops and leaders are left alone. | `true` or `false` | `true` |
| `leaderKeepDistance` | Distance in blocks the leader keeps from the nearest visible player: it moves away when closer and follows when farther than `leaderKeepDistance + leaderFollowBand`. | 3 to 32 | `10` |
| `leaderFollowBand` | Width in blocks of the hold band above `leaderKeepDistance`. Inside `leaderKeepDistance` to `leaderKeepDistance + leaderFollowBand` the leader holds still and looks at the player. | 1 to 16 | `4` |
| `leaderSpeed` | Navigation speed multiplier for leader movement. The mob's movement speed attribute is not changed. | 0.5 to 3.0 | `1.0` |
| `leaderCheckTicks` | How many server ticks pass between two runs of the leader command pass. 20 ticks are one second. | 2 to 200 | `20` |
| `leaderQueryRadius` | Radius in blocks around each player in which leader zombies are queried. | 1 to 64 | `32` |
| `maxAffectedLeaders` | Cap on the nearest leader zombies evaluated around one player per pass. Active leaders are re-checked separately on the same pass. | 1 to 128 | `8` |

### Debug output

The group is `debug`. It is off by default and adds no behaviour: when `enabled` is true, one readable line is emitted per notable decision, to nearby players' chat and to the mod logger. Every line starts with the mob's display name and block coordinates, then the decision and its result. Chance-roll lines show the rolled value, the chance, pass or fail and whether a retry wait was set, for example `Zombie (312, 64, -88): search roll 0.42/0.85 -> pass (no retry)`. Non-roll lines cover reinforcement alerts, leader target clear/command, breaching orders and fuse start, gather wait start and end, retreat/recovery start and end, giving up, patrol start, a search ending not found and alarm sounds played. Chat lines are prefixed `[Smart Mobs] `; log lines use the mod logger at INFO. One shared per-server `chatCooldownTicks` keeps chat calm in a busy fight: lines that arrive during the cooldown are not sent to chat, only logged when `toServerLog` is on.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Master switch for debug output. When false every debug helper call returns after one boolean check and nothing is emitted. | `true` or `false` | `false` |
| `toChat` | When enabled, send each line in chat to players within `chatRadius` of the mob. | `true` or `false` | `true` |
| `toServerLog` | When enabled, write each line to the mod logger at INFO. | `true` or `false` | `true` |
| `chatRadius` | Radius in blocks around the mob within which players receive the chat line. | 4 to 128 | `32` |
| `chatCooldownTicks` | Shared per-server minimum time between two chat lines, in server ticks. 0 turns the cooldown off; 20 ticks are one second. | 0 to 1200 | `20` |
| `mechanics` | When non-empty, only decisions whose mechanic key is listed are emitted. Entries are plain strings matched case-insensitively (for example `"search"`, `"breach"`, `"gather"`, `"retreat"`, `"leader"`, `"reinforcements"`, `"alarm"`); no identifier format is required. An empty list emits every decision. | A list of plain strings, each matched case-insensitively; an empty list is allowed | `[]` |

## Code

The config lives in the package `io.github.zbvirus.smartmobs.config`.

| Class | Role |
| --- | --- |
| `ConfigOptions` | Every option and the schema of the file. A mechanic adds its options here. |
| `ConfigOption` | One option: its group, key, type, default and range. |
| `ConfigSchema` | The groups of the file and their order. |
| `SmartMobsConfig` | The validated values, read through typed getters. |
| `ConfigLoader` | Reads, validates and writes the file. It has no dependency on Minecraft. |
| `ConfigManager` | Loads the file when the server has started, holds the values in use and reloads them. |
| `ReloadCommand` | The `smartmobs reload` command. |
