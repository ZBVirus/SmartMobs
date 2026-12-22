package io.github.zbvirus.smartmobs.config;

import java.util.List;

/**
 * Every option of the config file, and the schema that puts them in the file. A new
 * mechanic adds its options here, in its own group, and documents them in
 * {@code docs/CONFIG.md}. Nothing else needs to change for the option to be read, written
 * and validated.
 */
public final class ConfigOptions {
	/**
	 * The schema version this build reads. Raise it when the layout of the file changes in
	 * a way an older build must not read; a file with a higher version is replaced.
	 */
	public static final int SCHEMA_VERSION = 1;

	public static final ConfigOption.Int SCHEMA_VERSION_OPTION = new ConfigOption.Int("general", "schemaVersion", 1, 1,
			SCHEMA_VERSION);

	/** How many server ticks pass between two runs of the shared periodic pass of the mechanics. */
	public static final ConfigOption.Int TICK_INTERVAL_TICKS = new ConfigOption.Int("general", "tickIntervalTicks", 10, 1, 200);

	/** The first game day of world stages 2, 3 and 4. */
	public static final ConfigOption.IntList WORLD_STAGE_DAYS = new ConfigOption.IntList("general", "worldStageDays",
			List.of(8, 24, 48), 0, 100000, 3, true);

	/** How many game days past the last stage day add one age step. */
	public static final ConfigOption.Int WORLD_AGE_STEP_DAYS = new ConfigOption.Int("general", "worldAgeStepDays", 24, 1, 1000);

	/**
	 * How old a mob's cached pressure level may be, in server ticks, before a mechanic that
	 * asks for it has it computed again from the mob's surroundings.
	 */
	public static final ConfigOption.Int LEVEL_REFRESH_TICKS = new ConfigOption.Int("general", "levelRefreshTicks", 200, 20,
			1200);

	/** How long a mechanic waits before rolling a failed decision for the same mob again, in server ticks. */
	public static final ConfigOption.Int DECISION_RETRY_TICKS = new ConfigOption.Int("general", "decisionRetryTicks", 60, 10,
			400);

	/** Cap on the per-server map of pending decision retries, evicting the oldest entry first. */
	public static final ConfigOption.Int MAX_DECISION_MEMORY = new ConfigOption.Int("general", "maxDecisionMemory", 4096, 1,
			65536);

	public static final ConfigOption.Bool REVENGE_ENABLED = new ConfigOption.Bool("revenge", "enabled", true);
	public static final ConfigOption.Int REVENGE_GRUDGE_MEMORY_SECONDS = new ConfigOption.Int("revenge", "grudgeMemorySeconds", 45, 1,
			300);
	public static final ConfigOption.Int REVENGE_RADIUS = new ConfigOption.Int("revenge", "revengeRadius", 32, 1, 64);
	public static final ConfigOption.Int REVENGE_GRUDGE_MEMORY_SECONDS_HIGH = new ConfigOption.Int("revenge",
			"grudgeMemorySecondsHigh", 90, 1, 300);
	public static final ConfigOption.Int REVENGE_RADIUS_HIGH = new ConfigOption.Int("revenge", "revengeRadiusHigh", 48, 1, 64);
	public static final ConfigOption.Int REVENGE_GRUDGE_MEMORY_SECONDS_MAX = new ConfigOption.Int("revenge",
			"grudgeMemorySecondsMax", 180, 1, 300);
	public static final ConfigOption.Int REVENGE_RADIUS_MAX = new ConfigOption.Int("revenge", "revengeRadiusMax", 64, 1, 64);
	public static final ConfigOption.IntList REVENGE_LEVELS = new ConfigOption.IntList("revenge", "revengeLevels", List.of(2, 3), 1,
			4, 2, true);
	public static final ConfigOption.StringList REVENGE_SKIPPED_TYPES = new ConfigOption.StringList("revenge", "skippedTypes",
			List.of("minecraft:wither", "minecraft:warden", "minecraft:zombified_piglin"));
	public static final ConfigOption.Bool REINFORCEMENTS_ENABLED = new ConfigOption.Bool("reinforcements", "enabled", true);
	public static final ConfigOption.Int REINFORCEMENT_RADIUS = new ConfigOption.Int("reinforcements", "reinforcementRadius", 16, 1, 64);
	public static final ConfigOption.Decimal REINFORCEMENT_CHANCE = new ConfigOption.Decimal("reinforcements",
			"reinforcementChance", 0.75, 0.0, 1.0);
	public static final ConfigOption.Int MAX_REINFORCEMENTS = new ConfigOption.Int("reinforcements", "maxReinforcements", 6, 1, 128);
	public static final ConfigOption.IntList REINFORCEMENTS_LEVELS = new ConfigOption.IntList("reinforcements",
			"reinforcementsLevels", List.of(2, 3), 1, 4, 2, true);
	public static final ConfigOption.Decimal REINFORCEMENT_CHANCE_HIGH = new ConfigOption.Decimal("reinforcements",
			"reinforcementChanceHigh", 0.9, 0.0, 1.0);
	public static final ConfigOption.Int MAX_REINFORCEMENTS_HIGH = new ConfigOption.Int("reinforcements",
			"maxReinforcementsHigh", 8, 1, 128);
	public static final ConfigOption.Decimal REINFORCEMENT_CHANCE_MAX = new ConfigOption.Decimal("reinforcements",
			"reinforcementChanceMax", 1.0, 0.0, 1.0);
	public static final ConfigOption.Int MAX_REINFORCEMENTS_MAX = new ConfigOption.Int("reinforcements",
			"maxReinforcementsMax", 12, 1, 128);
	public static final ConfigOption.Decimal REINFORCEMENT_CHANCE_NO_LEADER = new ConfigOption.Decimal("reinforcements",
			"reinforcementChanceNoLeader", 0.5, 0.0, 1.0);
	public static final ConfigOption.Int MAX_REINFORCEMENTS_NO_LEADER = new ConfigOption.Int("reinforcements",
			"maxReinforcementsNoLeader", 2, 1, 128);
	public static final ConfigOption.Decimal LEADER_CHANCE = new ConfigOption.Decimal("reinforcements", "leaderChance", 0.05,
			0.0, 1.0);
	public static final ConfigOption.Decimal LEADER_CHANCE_MAX = new ConfigOption.Decimal("reinforcements", "leaderChanceMax",
			0.30, 0.0, 1.0);
	public static final ConfigOption.Int MIXED_GROUPS_FROM_STAGE = new ConfigOption.Int("reinforcements",
			"mixedGroupsFromStage", 3, 1, 4);
	public static final ConfigOption.Int LEADER_ALERT_COOLDOWN_TICKS = new ConfigOption.Int("reinforcements",
			"leaderAlertCooldownTicks", 100, 1, 1200);
	public static final ConfigOption.Bool RETREAT_ENABLED = new ConfigOption.Bool("retreat", "enabled", true);
	public static final ConfigOption.Decimal RETREAT_CHANCE = new ConfigOption.Decimal("retreat", "retreatChance", 0.85, 0.0,
			1.0);
	public static final ConfigOption.Bool RETREAT_TRY_TO_HIDE = new ConfigOption.Bool("retreat", "tryToHide", true);
	public static final ConfigOption.Decimal RETREAT_HEALTH_FRACTION = new ConfigOption.Decimal("retreat", "retreatHealthFraction",
			0.35, 0.05, 1.0);
	public static final ConfigOption.Int RETREAT_DURATION_TICKS = new ConfigOption.Int("retreat", "retreatDurationTicks", 50, 1,
			1200);
	public static final ConfigOption.Int RETREAT_COOLDOWN_TICKS = new ConfigOption.Int("retreat", "retreatCooldownTicks", 220, 1,
			1200);
	public static final ConfigOption.Int RETREAT_COOLDOWN_TICKS_HIGH = new ConfigOption.Int("retreat",
			"retreatCooldownTicksHigh", 140, 1, 1200);
	public static final ConfigOption.IntList RETREAT_LEVELS = new ConfigOption.IntList("retreat", "retreatLevels",
			List.of(3, 4), 1, 4, 2, true);
	public static final ConfigOption.Int RETREAT_DISTANCE = new ConfigOption.Int("retreat", "retreatDistance", 14, 1, 64);
	public static final ConfigOption.Decimal RETREAT_SPEED = new ConfigOption.Decimal("retreat", "retreatSpeed", 1.3, 0.5, 3.0);
	public static final ConfigOption.Int RETREAT_GIVE_UP_DISTANCE = new ConfigOption.Int("retreat", "retreatGiveUpDistance", 28,
			1, 64);
	public static final ConfigOption.StringList RETREAT_SKIPPED_TYPES = new ConfigOption.StringList("retreat", "skippedTypes",
			List.of("minecraft:wither", "minecraft:warden"));
	public static final ConfigOption.Bool RECOVER_ENABLED = new ConfigOption.Bool("recover", "enabled", true);
	public static final ConfigOption.Decimal RECOVER_START_CHANCE = new ConfigOption.Decimal("recover", "startChance", 0.8,
			0.0, 1.0);
	public static final ConfigOption.Decimal RECOVER_HEALTH_FRACTION = new ConfigOption.Decimal("recover",
			"recoverHealthFraction", 0.6, 0.05, 1.0);
	public static final ConfigOption.Int RECOVER_MAX_TICKS = new ConfigOption.Int("recover", "recoverMaxTicks", 200, 20,
			1200);
	public static final ConfigOption.Int RECOVER_SAFE_DISTANCE = new ConfigOption.Int("recover", "recoverSafeDistance",
			16, 1, 64);
	public static final ConfigOption.Decimal RECOVER_SPEED = new ConfigOption.Decimal("recover", "recoverSpeed", 1.0, 0.5,
			3.0);
	public static final ConfigOption.IntList RECOVER_LEVELS = new ConfigOption.IntList("recover", "recoverLevels",
			List.of(4), 1, 4, 1, true);
	public static final ConfigOption.Bool FLEE_ENABLED = new ConfigOption.Bool("flee", "enabled", true);
	public static final ConfigOption.Bool FLEE_TRY_TO_HIDE = new ConfigOption.Bool("flee", "tryToHide", true);
	public static final ConfigOption.Decimal FLEE_HIDE_CHANCE = new ConfigOption.Decimal("flee", "hideChance", 0.85, 0.0, 1.0);
	public static final ConfigOption.Int PASSIVE_FLEE_RADIUS = new ConfigOption.Int("flee", "passiveFleeRadius", 10, 1, 64);
	public static final ConfigOption.Int WARY_PLAYER_RADIUS = new ConfigOption.Int("flee", "waryPlayerRadius", 7, 1, 64);
	public static final ConfigOption.Int WARY_PLAYER_RADIUS_HIGH = new ConfigOption.Int("flee", "waryPlayerRadiusHigh", 10, 1, 64);
	public static final ConfigOption.Int FLEE_DISTANCE = new ConfigOption.Int("flee", "fleeDistance", 10, 1, 64);
	public static final ConfigOption.Decimal FLEE_SPEED = new ConfigOption.Decimal("flee", "fleeSpeed", 1.25, 0.5, 3.0);
	public static final ConfigOption.Int FLEE_MIN_TICKS = new ConfigOption.Int("flee", "minFleeTicks", 30, 1, 200);
	public static final ConfigOption.Int FLEE_STOP_DISTANCE = new ConfigOption.Int("flee", "fleeStopDistance", 15, 1, 64);
	public static final ConfigOption.Int FLEE_MEMORY_TICKS = new ConfigOption.Int("flee", "fleeMemoryTicks", 200, 20, 1200);
	public static final ConfigOption.Bool WARY_OF_ARMED_PLAYERS = new ConfigOption.Bool("flee", "waryOfArmedPlayers", true);
	public static final ConfigOption.Int FLEE_CHECK_TICKS = new ConfigOption.Int("flee", "fleeCheckTicks", 20, 2, 200);
	public static final ConfigOption.IntList FLEE_LEVELS = new ConfigOption.IntList("flee", "fleeLevels", List.of(1, 3), 1, 4, 2, true);
	public static final ConfigOption.Int MAX_AFFECTED_ANIMALS = new ConfigOption.Int("flee", "maxAffectedAnimals", 16, 1, 128);

	public static final ConfigOption.Bool HERD_ALARM_ENABLED = new ConfigOption.Bool("herdAlarm", "enabled", true);
	public static final ConfigOption.Int HERD_ALARM_RADIUS = new ConfigOption.Int("herdAlarm", "herdAlarmRadius", 12, 1, 64);
	public static final ConfigOption.Int HERD_ALARM_HOP_DISTANCE = new ConfigOption.Int("herdAlarm", "herdAlarmHopDistance", 12, 1,
			64);
	public static final ConfigOption.Int HERD_ALARM_MAX = new ConfigOption.Int("herdAlarm", "herdAlarmMax", 8, 1, 128);
	public static final ConfigOption.Int HERD_ALARM_COOLDOWN_TICKS = new ConfigOption.Int("herdAlarm", "herdAlarmCooldownTicks", 100, 1,
			1200);
	public static final ConfigOption.IntList HERD_ALARM_LEVELS = new ConfigOption.IntList("herdAlarm", "herdAlarmLevels",
			List.of(2), 1, 4, 1, true);

	public static final ConfigOption.Bool GIVE_UP_ENABLED = new ConfigOption.Bool("giveUp", "enabled", true);
	public static final ConfigOption.Decimal GIVE_UP_CHANCE = new ConfigOption.Decimal("giveUp", "giveUpChance", 0.9, 0.0,
			1.0);
	public static final ConfigOption.Int GIVE_UP_SECONDS = new ConfigOption.Int("giveUp", "giveUpSeconds", 30, 1, 300);
	public static final ConfigOption.Int GIVE_UP_DISTANCE = new ConfigOption.Int("giveUp", "giveUpDistance", 48, 1, 256);
	public static final ConfigOption.Int GIVE_UP_SECONDS_HIGH = new ConfigOption.Int("giveUp", "giveUpSecondsHigh", 60, 1, 300);
	public static final ConfigOption.Int GIVE_UP_DISTANCE_HIGH = new ConfigOption.Int("giveUp", "giveUpDistanceHigh", 96, 1,
			256);
	public static final ConfigOption.Int GIVE_UP_SECONDS_MAX = new ConfigOption.Int("giveUp", "giveUpSecondsMax", 120, 1,
			300);
	public static final ConfigOption.Int GIVE_UP_DISTANCE_MAX = new ConfigOption.Int("giveUp", "giveUpDistanceMax", 192, 1,
			256);
	public static final ConfigOption.IntList GIVE_UP_LEVELS = new ConfigOption.IntList("giveUp", "giveUpLevels",
			List.of(3, 4), 1, 4, 2, true);
	public static final ConfigOption.Int GIVE_UP_COOLDOWN_TICKS = new ConfigOption.Int("giveUp", "giveUpCooldownTicks", 100,
			0, 1200);
	public static final ConfigOption.Int GIVE_UP_CHECK_TICKS = new ConfigOption.Int("giveUp", "giveUpCheckTicks", 20, 2, 200);
	public static final ConfigOption.Int GIVE_UP_TRACKING_RADIUS = new ConfigOption.Int("giveUp", "giveUpTrackingRadius", 64,
			1, 64);
	public static final ConfigOption.Int MAX_TRACKED_MOBS = new ConfigOption.Int("giveUp", "maxTrackedMobs", 32, 1, 128);

	public static final ConfigOption.Bool ALARM_SOUNDS_ENABLED = new ConfigOption.Bool("alarmSounds", "enabled", true);
	public static final ConfigOption.Decimal ALARM_SOUND_VOLUME = new ConfigOption.Decimal("alarmSounds",
			"alarmSoundVolume", 1.0, 0.0, 4.0);
	public static final ConfigOption.Int ALARM_SOUND_COOLDOWN_TICKS = new ConfigOption.Int("alarmSounds",
			"alarmSoundCooldownTicks", 40, 1, 400);

	public static final ConfigOption.Bool SEARCH_ENABLED = new ConfigOption.Bool("search", "enabled", true);
	public static final ConfigOption.Decimal SEARCH_START_CHANCE = new ConfigOption.Decimal("search", "startChance", 0.85,
			0.0, 1.0);
	public static final ConfigOption.Int SEARCH_MEMORY_SECONDS = new ConfigOption.Int("search", "searchMemorySeconds", 30, 1, 300);
	public static final ConfigOption.Int SEARCH_DURATION_TICKS = new ConfigOption.Int("search", "searchDurationTicks", 100, 1, 1200);
	public static final ConfigOption.Int SEARCH_DURATION_TICKS_HIGH = new ConfigOption.Int("search",
			"searchDurationTicksHigh", 200, 1, 1200);
	public static final ConfigOption.Int SEARCH_RADIUS = new ConfigOption.Int("search", "searchRadius", 8, 1, 64);
	public static final ConfigOption.Int SEARCH_RADIUS_HIGH = new ConfigOption.Int("search", "searchRadiusHigh", 12, 1, 64);
	public static final ConfigOption.Decimal SEARCH_SPEED = new ConfigOption.Decimal("search", "searchSpeed", 1.0, 0.5, 3.0);
	public static final ConfigOption.IntList SEARCH_LEVELS = new ConfigOption.IntList("search", "searchLevels",
			List.of(2, 4), 1, 4, 2, true);
	public static final ConfigOption.Bool SEARCH_REQUIRES_LINE_OF_SIGHT = new ConfigOption.Bool("search",
			"searchRequiresLineOfSight", true);
	public static final ConfigOption.Bool SEARCH_ATTACK_POSITION = new ConfigOption.Bool("search", "searchAttackPosition", true);

	public static final ConfigOption.Bool PATROL_ENABLED = new ConfigOption.Bool("patrol", "enabled", true);
	public static final ConfigOption.Decimal PATROL_START_CHANCE = new ConfigOption.Decimal("patrol", "startChance", 0.8,
			0.0, 1.0);
	public static final ConfigOption.Int PATROL_RADIUS = new ConfigOption.Int("patrol", "patrolRadius", 8, 1, 64);
	public static final ConfigOption.Int PATROL_RADIUS_HIGH = new ConfigOption.Int("patrol", "patrolRadiusHigh", 12, 1, 64);
	public static final ConfigOption.Int PATROL_POINTS = new ConfigOption.Int("patrol", "patrolPoints", 3, 1, 4);
	public static final ConfigOption.Int PATROL_DURATION_TICKS = new ConfigOption.Int("patrol", "patrolDurationTicks", 200, 1,
			1200);
	public static final ConfigOption.Int PATROL_DURATION_TICKS_HIGH = new ConfigOption.Int("patrol",
			"patrolDurationTicksHigh", 400, 1, 1200);
	public static final ConfigOption.Decimal PATROL_SPEED = new ConfigOption.Decimal("patrol", "patrolSpeed", 1.0, 0.5, 3.0);
	public static final ConfigOption.Int PATROL_WAYPOINT_PAUSE_TICKS = new ConfigOption.Int("patrol",
			"patrolWaypointPauseTicks", 20, 0, 200);
	public static final ConfigOption.Int PATROL_COOLDOWN_TICKS = new ConfigOption.Int("patrol", "patrolCooldownTicks", 200,
			0, 1200);
	public static final ConfigOption.IntList PATROL_LEVELS = new ConfigOption.IntList("patrol", "patrolLevels",
			List.of(3, 4), 1, 4, 2, true);

	public static final ConfigOption.Bool NUMBERS_ENABLED = new ConfigOption.Bool("numbers", "enabled", true);
	public static final ConfigOption.Decimal NUMBERS_BACK_OFF_CHANCE = new ConfigOption.Decimal("numbers", "backOffChance",
			0.75, 0.0, 1.0);
	public static final ConfigOption.Decimal NUMBERS_GATHER_CHANCE = new ConfigOption.Decimal("numbers", "gatherChance", 0.7,
			0.0, 1.0);
	public static final ConfigOption.Int NUMBERS_RADIUS = new ConfigOption.Int("numbers", "numbersRadius", 12, 1, 64);
	public static final ConfigOption.Int NUMBERS_ADVANTAGE = new ConfigOption.Int("numbers", "numbersAdvantage", 2, 0, 16);
	public static final ConfigOption.Int NUMBERS_ADVANTAGE_HIGH = new ConfigOption.Int("numbers", "numbersAdvantageHigh", 1,
			0, 16);
	public static final ConfigOption.IntList NUMBERS_LEVELS = new ConfigOption.IntList("numbers", "numbersLevels",
			List.of(2, 3), 1, 4, 2, true);
	public static final ConfigOption.Int NUMBERS_BACKOFF_TICKS = new ConfigOption.Int("numbers", "numbersBackoffTicks", 60, 1,
			1200);
	public static final ConfigOption.Int NUMBERS_BACKOFF_DISTANCE = new ConfigOption.Int("numbers", "numbersBackoffDistance",
			10, 1, 64);
	public static final ConfigOption.Decimal NUMBERS_BACKOFF_SPEED = new ConfigOption.Decimal("numbers",
			"numbersBackoffSpeed", 1.1, 0.5, 3.0);
	public static final ConfigOption.Int NUMBERS_COOLDOWN_TICKS = new ConfigOption.Int("numbers", "numbersCooldownTicks", 100,
			0, 1200);
	public static final ConfigOption.Int NUMBERS_CHECK_TICKS = new ConfigOption.Int("numbers", "numbersCheckTicks", 20, 2,
			200);
	public static final ConfigOption.Int MAX_AFFECTED_MOBS = new ConfigOption.Int("numbers", "maxAffectedMobs", 16, 1, 128);
	public static final ConfigOption.Bool NUMBERS_GATHER_ENABLED = new ConfigOption.Bool("numbers", "numbersGatherEnabled",
			true);
	public static final ConfigOption.IntList NUMBERS_GATHER_LEVELS = new ConfigOption.IntList("numbers",
			"numbersGatherLevels", List.of(2, 4), 1, 4, 2, true);
	public static final ConfigOption.Int NUMBERS_GATHER_RADIUS = new ConfigOption.Int("numbers", "numbersGatherRadius", 12,
			1, 64);
	public static final ConfigOption.Int NUMBERS_GATHER_GROUP_SIZE = new ConfigOption.Int("numbers",
			"numbersGatherGroupSize", 3, 2, 12);
	public static final ConfigOption.Int NUMBERS_GATHER_GROUP_SIZE_HIGH = new ConfigOption.Int("numbers",
			"numbersGatherGroupSizeHigh", 4, 2, 12);
	public static final ConfigOption.Int NUMBERS_GATHER_LEADER_BONUS = new ConfigOption.Int("numbers",
			"numbersGatherLeaderBonus", 2, 0, 8);
	public static final ConfigOption.Int NUMBERS_GATHER_WAIT_TICKS = new ConfigOption.Int("numbers",
			"numbersGatherWaitTicks", 80, 20, 400);
	public static final ConfigOption.Int NUMBERS_GATHER_WAIT_TICKS_HIGH = new ConfigOption.Int("numbers",
			"numbersGatherWaitTicksHigh", 120, 20, 400);
	public static final ConfigOption.Int NUMBERS_HOLD_DISTANCE = new ConfigOption.Int("numbers", "numbersHoldDistance", 6, 3,
			16);

	public static final ConfigOption.Bool PLACE_MEMORY_ENABLED = new ConfigOption.Bool("placeMemory", "enabled", true);
	public static final ConfigOption.Decimal PLACE_MEMORY_DETOUR_CHANCE = new ConfigOption.Decimal("placeMemory",
			"detourChance", 0.9, 0.0, 1.0);
	public static final ConfigOption.Int PLACE_MEMORY_RADIUS = new ConfigOption.Int("placeMemory", "placeMemoryRadius", 8, 1,
			64);
	public static final ConfigOption.Int PLACE_MEMORY_RADIUS_HIGH = new ConfigOption.Int("placeMemory",
			"placeMemoryRadiusHigh", 12, 1, 64);
	public static final ConfigOption.Int PLACE_MEMORY_DECAY_SECONDS = new ConfigOption.Int("placeMemory",
			"placeMemoryDecaySeconds", 300, 1, 3600);
	public static final ConfigOption.Int PLACE_MEMORY_DECAY_SECONDS_HIGH = new ConfigOption.Int("placeMemory",
			"placeMemoryDecaySecondsHigh", 600, 1, 3600);
	public static final ConfigOption.Int PLACE_MEMORY_THRESHOLD = new ConfigOption.Int("placeMemory",
			"placeMemoryThreshold", 3, 1, 16);
	public static final ConfigOption.Int PLACE_MEMORY_CHECK_TICKS = new ConfigOption.Int("placeMemory",
			"placeMemoryCheckTicks", 20, 2, 200);
	public static final ConfigOption.Int PLACE_MEMORY_CHECK_RADIUS = new ConfigOption.Int("placeMemory",
			"placeMemoryCheckRadius", 16, 1, 64);
	public static final ConfigOption.Decimal PLACE_MEMORY_SPEED = new ConfigOption.Decimal("placeMemory",
			"placeMemorySpeed", 1.0, 0.5, 3.0);
	public static final ConfigOption.Int PLACE_MEMORY_DETOUR_TICKS = new ConfigOption.Int("placeMemory",
			"placeMemoryDetourTicks", 100, 1, 1200);
	public static final ConfigOption.IntList PLACE_MEMORY_LEVELS = new ConfigOption.IntList("placeMemory",
			"placeMemoryLevels", List.of(2, 4), 1, 4, 2, true);
	public static final ConfigOption.Int MAX_REMEMBERED_SPOTS = new ConfigOption.Int("placeMemory", "maxRememberedSpots",
			256, 1, 4096);
	public static final ConfigOption.Int PLACE_MEMORY_MAX_AFFECTED_MONSTERS = new ConfigOption.Int("placeMemory",
			"maxAffectedMonsters", 16, 1, 128);

	public static final ConfigOption.Bool VILLAGE_SHELTER_ENABLED = new ConfigOption.Bool("villageShelter", "enabled", true);
	public static final ConfigOption.Decimal VILLAGE_SHELTER_START_CHANCE = new ConfigOption.Decimal("villageShelter",
			"startChance", 0.9, 0.0, 1.0);
	public static final ConfigOption.Int GOLEM_SEARCH_RADIUS = new ConfigOption.Int("villageShelter", "golemSearchRadius", 24, 1,
			64);
	public static final ConfigOption.Int GOLEM_SEARCH_RADIUS_HIGH = new ConfigOption.Int("villageShelter",
			"golemSearchRadiusHigh", 32, 1, 64);
	public static final ConfigOption.Int VILLAGER_SHELTER_DURATION = new ConfigOption.Int("villageShelter",
			"villagerShelterDuration", 200, 1, 1200);
	public static final ConfigOption.Int VILLAGER_SHELTER_COOLDOWN_TICKS = new ConfigOption.Int("villageShelter",
			"villagerShelterCooldownTicks", 100, 0, 1200);
	public static final ConfigOption.Decimal VILLAGER_RUN_SPEED = new ConfigOption.Decimal("villageShelter",
			"villagerRunSpeed", 1.2, 0.5, 3.0);
	public static final ConfigOption.IntList VILLAGE_SHELTER_LEVELS = new ConfigOption.IntList("villageShelter",
			"villageShelterLevels", List.of(2, 3), 1, 4, 2, true);
	public static final ConfigOption.Int VILLAGE_SHELTER_CHECK_TICKS = new ConfigOption.Int("villageShelter",
			"villageShelterCheckTicks", 20, 2, 200);
	public static final ConfigOption.Int MAX_AFFECTED_VILLAGERS = new ConfigOption.Int("villageShelter",
			"maxAffectedVillagers", 16, 1, 128);

	public static final ConfigOption.Bool BATTLE_LINES_ENABLED = new ConfigOption.Bool("battleLines", "enabled", true);
	public static final ConfigOption.Decimal BATTLE_LINES_START_CHANCE = new ConfigOption.Decimal("battleLines",
			"startChance", 0.85, 0.0, 1.0);
	public static final ConfigOption.Int LEADER_RADIUS = new ConfigOption.Int("battleLines", "leaderRadius", 16, 1, 64);
	public static final ConfigOption.Int LEADER_RADIUS_HIGH = new ConfigOption.Int("battleLines", "leaderRadiusHigh", 24, 1,
			64);
	public static final ConfigOption.Int RANGED_STANDOFF_DISTANCE = new ConfigOption.Int("battleLines",
			"rangedStandoffDistance", 8, 1, 64);
	public static final ConfigOption.Int RANGED_STANDOFF_DISTANCE_HIGH = new ConfigOption.Int("battleLines",
			"rangedStandoffDistanceHigh", 12, 1, 64);
	public static final ConfigOption.Int MAX_LINE_ALLIES = new ConfigOption.Int("battleLines", "maxLineAllies", 4, 1, 16);
	public static final ConfigOption.Bool MELEE_COHESION_ENABLED = new ConfigOption.Bool("battleLines",
			"meleeCohesionEnabled", true);
	public static final ConfigOption.Int COHESION_RADIUS = new ConfigOption.Int("battleLines", "cohesionRadius", 6, 1, 64);
	public static final ConfigOption.Int BATTLE_LINES_RADIUS = new ConfigOption.Int("battleLines", "battleLinesRadius", 24,
			1, 64);
	public static final ConfigOption.Decimal BATTLE_LINES_SPEED = new ConfigOption.Decimal("battleLines",
			"battleLinesSpeed", 1.1, 0.5, 3.0);
	public static final ConfigOption.IntList BATTLE_LINES_LEVELS = new ConfigOption.IntList("battleLines",
			"battleLinesLevels", List.of(2, 3), 1, 4, 2, true);
	public static final ConfigOption.Int BATTLE_LINES_CHECK_TICKS = new ConfigOption.Int("battleLines",
			"battleLinesCheckTicks", 20, 2, 200);
	public static final ConfigOption.Int MAX_AFFECTED_MONSTERS = new ConfigOption.Int("battleLines",
			"maxAffectedMonsters", 16, 1, 128);

	public static final ConfigOption.Bool SUN_SHELTER_ENABLED = new ConfigOption.Bool("sunShelter", "enabled", true);
	public static final ConfigOption.Decimal SUN_SHELTER_START_CHANCE = new ConfigOption.Decimal("sunShelter", "startChance",
			0.9, 0.0, 1.0);
	public static final ConfigOption.Int SUN_SHELTER_RADIUS = new ConfigOption.Int("sunShelter", "sunShelterRadius", 8, 1, 64);
	public static final ConfigOption.Int SUN_SHELTER_RADIUS_HIGH = new ConfigOption.Int("sunShelter", "sunShelterRadiusHigh", 12,
			1, 64);
	public static final ConfigOption.Int SUN_SHELTER_SEARCH_TICKS = new ConfigOption.Int("sunShelter", "sunShelterSearchTicks",
			40, 4, 400);
	public static final ConfigOption.Decimal SUN_SHELTER_SPEED = new ConfigOption.Decimal("sunShelter", "sunShelterSpeed",
			1.1, 0.5, 3.0);
	public static final ConfigOption.IntList SUN_SHELTER_LEVELS = new ConfigOption.IntList("sunShelter", "sunShelterLevels",
			List.of(2, 3), 1, 4, 2, true);
	public static final ConfigOption.Int SUN_SHELTER_COOLDOWN_TICKS = new ConfigOption.Int("sunShelter",
			"sunShelterCooldownTicks", 60, 0, 1200);
	public static final ConfigOption.Int MAX_AFFECTED_SUN_MOBS = new ConfigOption.Int("sunShelter", "maxAffectedSunMobs", 16, 1,
			128);

	public static final ConfigOption.Bool SAFE_PATHING_ENABLED = new ConfigOption.Bool("safePathing", "enabled", true);
	public static final ConfigOption.Int SAFE_PATH_MAX_DROP = new ConfigOption.Int("safePathing", "safePathMaxDrop", 3, 0, 16);

	public static final ConfigOption.Bool THREAT_ENABLED = new ConfigOption.Bool("threat", "enabled", false);
	public static final ConfigOption.Decimal THREAT_HESITATE_CHANCE = new ConfigOption.Decimal("threat", "hesitateChance",
			0.6, 0.0, 1.0);
	public static final ConfigOption.Decimal THREAT_BACK_OFF_CHANCE = new ConfigOption.Decimal("threat", "backOffChance",
			0.75, 0.0, 1.0);
	public static final ConfigOption.Decimal THREAT_ARMOUR_WEIGHT = new ConfigOption.Decimal("threat",
			"threatArmourWeight", 0.5, 0.0, 2.0);
	public static final ConfigOption.Decimal THREAT_ALLY_WEIGHT = new ConfigOption.Decimal("threat", "threatAllyWeight", 0.5,
			0.0, 2.0);
	public static final ConfigOption.Decimal THREAT_BACK_OFF_MARGIN = new ConfigOption.Decimal("threat",
			"threatBackOffMargin", 1.0, 0.0, 10.0);
	public static final ConfigOption.Int THREAT_HESITATION_TICKS = new ConfigOption.Int("threat", "threatHesitationTicks", 40, 1,
			1200);
	public static final ConfigOption.Int THREAT_BACK_OFF_TICKS = new ConfigOption.Int("threat", "threatBackOffTicks", 60, 1,
			1200);
	public static final ConfigOption.Int THREAT_BACK_OFF_DISTANCE = new ConfigOption.Int("threat", "threatBackOffDistance", 10,
			1, 64);
	public static final ConfigOption.Int THREAT_COOLDOWN_TICKS = new ConfigOption.Int("threat", "threatCooldownTicks", 100, 0,
			1200);
	public static final ConfigOption.Int THREAT_ALLY_RADIUS = new ConfigOption.Int("threat", "threatAllyRadius", 12, 1, 64);
	public static final ConfigOption.Int THREAT_ASSESS_RADIUS = new ConfigOption.Int("threat", "threatAssessRadius", 12, 1,
			64);
	public static final ConfigOption.Int THREAT_ASSESS_RADIUS_HIGH = new ConfigOption.Int("threat",
			"threatAssessRadiusHigh", 16, 1, 64);
	public static final ConfigOption.IntList THREAT_LEVELS = new ConfigOption.IntList("threat", "threatLevels",
			List.of(3, 4), 1, 4, 2, true);
	public static final ConfigOption.Int THREAT_CHECK_TICKS = new ConfigOption.Int("threat", "threatCheckTicks", 20, 2, 200);
	public static final ConfigOption.Int MAX_ASSESSED_MONSTERS = new ConfigOption.Int("threat", "maxAssessedMonsters", 16, 1,
128);

	public static final ConfigOption.Bool FLANK_ENABLED = new ConfigOption.Bool("flank", "enabled", true);
	public static final ConfigOption.Decimal FLANK_START_CHANCE = new ConfigOption.Decimal("flank", "startChance", 0.85, 0.0,
			1.0);
	public static final ConfigOption.Int FLANK_LEADER_RADIUS = new ConfigOption.Int("flank", "flankLeaderRadius", 16, 1, 64);
	public static final ConfigOption.Int FLANK_LEADER_RADIUS_HIGH = new ConfigOption.Int("flank", "flankLeaderRadiusHigh", 24, 1,
			64);
	public static final ConfigOption.Int FLANK_RADIUS = new ConfigOption.Int("flank", "flankRadius", 12, 1, 64);
	public static final ConfigOption.Decimal FLANK_ANGLE_SPREAD = new ConfigOption.Decimal("flank", "flankAngleSpread",
			180.0, 0.0, 360.0);
	public static final ConfigOption.Int FLANK_MAX_FLANKERS = new ConfigOption.Int("flank", "maxFlankers", 6, 1, 16);
	public static final ConfigOption.Int FLANK_MAX_FLANKERS_HIGH = new ConfigOption.Int("flank", "maxFlankersHigh", 8, 1, 16);
	public static final ConfigOption.Decimal FLANK_SPEED = new ConfigOption.Decimal("flank", "flankSpeed", 1.1, 0.5, 3.0);
	public static final ConfigOption.IntList FLANK_LEVELS = new ConfigOption.IntList("flank", "flankLevels", List.of(2, 3), 1,
			4, 2, true);
	public static final ConfigOption.Int FLANK_CHECK_TICKS = new ConfigOption.Int("flank", "flankCheckTicks", 20, 2, 200);
	public static final ConfigOption.Int FLANK_QUERY_RADIUS = new ConfigOption.Int("flank", "flankQueryRadius", 24, 1, 64);
	public static final ConfigOption.Int FLANK_MAX_AFFECTED_MONSTERS = new ConfigOption.Int("flank", "maxAffectedMonsters",
			16, 1, 128);

	public static final ConfigOption.Bool PACK_HUNT_ENABLED = new ConfigOption.Bool("packHunt", "enabled", true);
	public static final ConfigOption.Decimal PACK_HUNT_CUT_OFF_CHANCE = new ConfigOption.Decimal("packHunt", "cutOffChance",
			0.8, 0.0, 1.0);
	public static final ConfigOption.Int PACK_HUNT_RADIUS = new ConfigOption.Int("packHunt", "packHuntRadius", 16, 1, 64);
	public static final ConfigOption.Int PACK_HUNT_RADIUS_HIGH = new ConfigOption.Int("packHunt", "packHuntRadiusHigh", 20, 1,
			64);
	public static final ConfigOption.Int PACK_HUNT_MAX = new ConfigOption.Int("packHunt", "packHuntMax", 4, 1, 16);
	public static final ConfigOption.Int PACK_HUNT_MAX_HIGH = new ConfigOption.Int("packHunt", "packHuntMaxHigh", 6, 1, 16);
	public static final ConfigOption.StringList PACK_HUNT_PREY_TYPES = new ConfigOption.StringList("packHunt",
			"packHuntPreyTypes", List.of("minecraft:sheep", "minecraft:rabbit", "minecraft:chicken"));
	public static final ConfigOption.Decimal PACK_HUNT_SPEED = new ConfigOption.Decimal("packHunt", "packHuntSpeed", 1.1, 0.5,
			3.0);
	public static final ConfigOption.Int PACK_HUNT_INTERCEPT_DISTANCE = new ConfigOption.Int("packHunt",
			"packHuntInterceptDistance", 4, 1, 64);
	public static final ConfigOption.IntList PACK_HUNT_LEVELS = new ConfigOption.IntList("packHunt", "packHuntLevels",
			List.of(2, 3), 1, 4, 2, true);
	public static final ConfigOption.Int PACK_HUNT_CHECK_TICKS = new ConfigOption.Int("packHunt", "packHuntCheckTicks", 20, 2,
			200);
	public static final ConfigOption.Int PACK_HUNT_QUERY_RADIUS = new ConfigOption.Int("packHunt", "packHuntQueryRadius", 24,
			1, 64);
	public static final ConfigOption.Int MAX_AFFECTED_HUNTERS = new ConfigOption.Int("packHunt", "maxAffectedHunters", 16, 1,
			128);

	public static final ConfigOption.Bool KITING_ENABLED = new ConfigOption.Bool("kiting", "enabled", false);
	public static final ConfigOption.Decimal KITING_START_CHANCE = new ConfigOption.Decimal("kiting", "startChance", 0.85,
			0.0, 1.0);
	public static final ConfigOption.Int RANGED_MIN_DISTANCE = new ConfigOption.Int("kiting", "rangedMinDistance", 4, 1, 64);
	public static final ConfigOption.Int RANGED_MAX_DISTANCE = new ConfigOption.Int("kiting", "rangedMaxDistance", 12, 1, 64);
	public static final ConfigOption.Int RANGED_MAX_DISTANCE_HIGH = new ConfigOption.Int("kiting", "rangedMaxDistanceHigh", 16, 1,
			64);
	public static final ConfigOption.Decimal RANGED_KITE_SPEED = new ConfigOption.Decimal("kiting", "rangedKiteSpeed", 1.1,
			0.5, 3.0);
	public static final ConfigOption.IntList KITING_LEVELS = new ConfigOption.IntList("kiting", "kitingLevels",
			List.of(2, 3), 1, 4, 2, true);
	public static final ConfigOption.Int KITING_CHECK_TICKS = new ConfigOption.Int("kiting", "kitingCheckTicks", 20, 2, 200);
	public static final ConfigOption.Int MAX_AFFECTED_ARCHERS = new ConfigOption.Int("kiting", "maxAffectedArchers", 16, 1,
128);

	public static final ConfigOption.Bool AMBUSH_ENABLED = new ConfigOption.Bool("ambush", "enabled", false);
	public static final ConfigOption.Int AMBUSH_MIN_DISTANCE = new ConfigOption.Int("ambush", "ambushMinDistance", 6, 1, 64);
	public static final ConfigOption.Int AMBUSH_MAX_DISTANCE = new ConfigOption.Int("ambush", "ambushMaxDistance", 16, 1, 64);
	public static final ConfigOption.Decimal AMBUSH_CHANCE = new ConfigOption.Decimal("ambush", "ambushChance", 0.25, 0.0,
			1.0);
	public static final ConfigOption.Decimal AMBUSH_CHANCE_HIGH = new ConfigOption.Decimal("ambush", "ambushChanceHigh",
			0.5, 0.0, 1.0);
	public static final ConfigOption.Int AMBUSH_WAIT_TICKS = new ConfigOption.Int("ambush", "ambushWaitTicks", 100, 1, 1200);
	public static final ConfigOption.Int AMBUSH_COOLDOWN_TICKS = new ConfigOption.Int("ambush", "ambushCooldownTicks", 200, 0,
			1200);
	public static final ConfigOption.Int AMBUSH_REPOSITION_RADIUS = new ConfigOption.Int("ambush",
			"ambushRepositionRadius", 6, 1, 64);
	public static final ConfigOption.Int AMBUSH_REPOSITION_RADIUS_HIGH = new ConfigOption.Int("ambush",
			"ambushRepositionRadiusHigh", 8, 1, 64);
	public static final ConfigOption.Decimal AMBUSH_SPEED = new ConfigOption.Decimal("ambush", "ambushSpeed", 1.0, 0.5, 3.0);
	public static final ConfigOption.IntList AMBUSH_LEVELS = new ConfigOption.IntList("ambush", "ambushLevels",
			List.of(3, 4), 1, 4, 2, true);
	public static final ConfigOption.Int AMBUSH_CHECK_TICKS = new ConfigOption.Int("ambush", "ambushCheckTicks", 20, 2, 200);
	public static final ConfigOption.Int MAX_AFFECTED_CREEPERS = new ConfigOption.Int("ambush", "maxAffectedCreepers", 8, 1,
			128);
	public static final ConfigOption.Bool COVER_APPROACH_ENABLED = new ConfigOption.Bool("coverApproach", "enabled", false);
	public static final ConfigOption.Decimal COVER_START_CHANCE = new ConfigOption.Decimal("coverApproach", "startChance",
			0.8, 0.0, 1.0);
	public static final ConfigOption.Int COVER_SEARCH_RADIUS = new ConfigOption.Int("coverApproach", "coverSearchRadius", 8, 1,
			64);
	public static final ConfigOption.Int COVER_SEARCH_RADIUS_HIGH = new ConfigOption.Int("coverApproach",
			"coverSearchRadiusHigh", 12, 1, 64);
	public static final ConfigOption.Int COVER_MIN_DISTANCE = new ConfigOption.Int("coverApproach", "coverMinDistance", 4, 1,
			64);
	public static final ConfigOption.Int COVER_MAX_DETOUR = new ConfigOption.Int("coverApproach", "coverMaxDetour", 12, 0,
			64);
	public static final ConfigOption.Decimal COVER_SPEED = new ConfigOption.Decimal("coverApproach", "coverSpeed", 1.1, 0.5,
			3.0);
	public static final ConfigOption.IntList COVER_LEVELS = new ConfigOption.IntList("coverApproach", "coverLevels",
			List.of(2, 4), 1, 4, 2, true);
	public static final ConfigOption.Int COVER_CHECK_TICKS = new ConfigOption.Int("coverApproach", "coverCheckTicks", 20, 2,
			200);
	public static final ConfigOption.Int COVER_QUERY_RADIUS = new ConfigOption.Int("coverApproach", "coverQueryRadius", 24, 1,
			64);
	public static final ConfigOption.Int COVER_STALL_TICKS = new ConfigOption.Int("coverApproach", "coverStallTicks", 40, 1,
			1200);
	public static final ConfigOption.Int COVER_COOLDOWN_TICKS = new ConfigOption.Int("coverApproach", "coverCooldownTicks",
			100, 0, 1200);
	public static final ConfigOption.Int MAX_AFFECTED_COVER_MONSTERS = new ConfigOption.Int("coverApproach",
			"maxAffectedMonsters", 16, 1, 128);

	public static final ConfigOption.Bool DODGE_ENABLED = new ConfigOption.Bool("dodge", "enabled", false);
	public static final ConfigOption.Decimal DODGE_CHANCE = new ConfigOption.Decimal("dodge", "dodgeChance", 0.35, 0.0, 1.0);
	public static final ConfigOption.Decimal DODGE_CHANCE_HIGH = new ConfigOption.Decimal("dodge", "dodgeChanceHigh", 0.5, 0.0,
			1.0);
	public static final ConfigOption.Int DODGE_RADIUS = new ConfigOption.Int("dodge", "dodgeRadius", 3, 1, 64);
	public static final ConfigOption.Int DODGE_RADIUS_HIGH = new ConfigOption.Int("dodge", "dodgeRadiusHigh", 4, 1, 64);
	public static final ConfigOption.Decimal DODGE_DISTANCE = new ConfigOption.Decimal("dodge", "dodgeDistance", 2.5, 0.5,
			16.0);
	public static final ConfigOption.Decimal DODGE_SPEED = new ConfigOption.Decimal("dodge", "dodgeSpeed", 1.3, 0.5, 3.0);
	public static final ConfigOption.Int DODGE_LOOKAHEAD_TICKS = new ConfigOption.Int("dodge", "dodgeLookaheadTicks", 5, 1,
			20);
	public static final ConfigOption.Int DODGE_COOLDOWN_TICKS = new ConfigOption.Int("dodge", "dodgeCooldownTicks", 40, 0,
			1200);
	public static final ConfigOption.IntList DODGE_LEVELS = new ConfigOption.IntList("dodge", "dodgeLevels",
			List.of(2, 3), 1, 4, 2, true);
	public static final ConfigOption.Int DODGE_CHECK_TICKS = new ConfigOption.Int("dodge", "dodgeCheckTicks", 5, 1, 20);
	public static final ConfigOption.Int DODGE_QUERY_RADIUS = new ConfigOption.Int("dodge", "dodgeQueryRadius", 16, 1, 64);
	public static final ConfigOption.Int MAX_PROJECTILES = new ConfigOption.Int("dodge", "maxProjectiles", 32, 1, 128);
	public static final ConfigOption.Int MAX_DODGING_MOBS = new ConfigOption.Int("dodge", "maxDodgingMobs", 8, 1, 128);

	public static final ConfigOption.Bool BREACH_ENABLED = new ConfigOption.Bool("breach", "enabled", true);
	public static final ConfigOption.Decimal BREACH_ORDER_CHANCE = new ConfigOption.Decimal("breach", "orderChance", 0.9,
			0.0, 1.0);
	public static final ConfigOption.Int BREACH_LEADER_RADIUS = new ConfigOption.Int("breach", "breachLeaderRadius", 16, 1,
			64);
	public static final ConfigOption.Int BREACH_LEADER_RADIUS_HIGH = new ConfigOption.Int("breach",
			"breachLeaderRadiusHigh", 24, 1, 64);
	public static final ConfigOption.Int BREACH_MIN_GROUP = new ConfigOption.Int("breach", "breachMinGroup", 3, 1, 12);
	public static final ConfigOption.Int BREACH_GROUP_RADIUS = new ConfigOption.Int("breach", "breachGroupRadius", 8, 1,
			64);
	public static final ConfigOption.Int BREACH_RADIUS = new ConfigOption.Int("breach", "breachRadius", 6, 1, 64);
	public static final ConfigOption.Int BREACH_RADIUS_HIGH = new ConfigOption.Int("breach", "breachRadiusHigh", 8, 1,
			64);
	public static final ConfigOption.Decimal BREACH_MAX_BLAST_RESISTANCE = new ConfigOption.Decimal("breach",
			"breachMaxBlastResistance", 3.0, 0.0, 1200.0);
	public static final ConfigOption.Decimal BREACH_MAX_BLAST_RESISTANCE_HIGH = new ConfigOption.Decimal("breach",
			"breachMaxBlastResistanceHigh", 6.0, 0.0, 1200.0);
	public static final ConfigOption.Decimal BREACH_SPEED = new ConfigOption.Decimal("breach", "breachSpeed", 1.1, 0.5,
			3.0);
	public static final ConfigOption.IntList BREACH_LEVELS = new ConfigOption.IntList("breach", "breachLevels",
			List.of(2, 3), 1, 4, 2, true);
	public static final ConfigOption.Int BREACH_CHECK_TICKS = new ConfigOption.Int("breach", "breachCheckTicks", 20, 2,
			200);
	public static final ConfigOption.Int BREACH_QUERY_RADIUS = new ConfigOption.Int("breach", "breachQueryRadius", 24, 1,
			64);
	public static final ConfigOption.Int BREACH_MAX_AFFECTED_CREEPERS = new ConfigOption.Int("breach",
			"maxAffectedCreepers", 8, 1, 128);
	public static final ConfigOption.Int BREACH_LAST_SEEN_SECONDS = new ConfigOption.Int("breach",
			"breachLastSeenSeconds", 30, 1, 300);

	public static final ConfigOption.Bool LEADER_ENABLED = new ConfigOption.Bool("leader", "enabled", true);
	public static final ConfigOption.Int LEADER_KEEP_DISTANCE = new ConfigOption.Int("leader", "leaderKeepDistance", 10, 3,
			32);
	public static final ConfigOption.Int LEADER_FOLLOW_BAND = new ConfigOption.Int("leader", "leaderFollowBand", 4, 1,
			16);
	public static final ConfigOption.Decimal LEADER_SPEED = new ConfigOption.Decimal("leader", "leaderSpeed", 1.0, 0.5,
			3.0);
	public static final ConfigOption.Int LEADER_CHECK_TICKS = new ConfigOption.Int("leader", "leaderCheckTicks", 20, 2,
			200);
	public static final ConfigOption.Int LEADER_QUERY_RADIUS = new ConfigOption.Int("leader", "leaderQueryRadius", 32, 1,
			64);
	public static final ConfigOption.Int MAX_AFFECTED_LEADERS = new ConfigOption.Int("leader", "maxAffectedLeaders", 8, 1,
			128);

	public static final ConfigOption.Bool DEBUG_ENABLED = new ConfigOption.Bool("debug", "enabled", false);
	public static final ConfigOption.Bool DEBUG_TO_CHAT = new ConfigOption.Bool("debug", "toChat", true);
	public static final ConfigOption.Bool DEBUG_TO_SERVER_LOG = new ConfigOption.Bool("debug", "toServerLog", true);
	public static final ConfigOption.Int DEBUG_CHAT_RADIUS = new ConfigOption.Int("debug", "chatRadius", 32, 4, 128);
	public static final ConfigOption.Int DEBUG_CHAT_COOLDOWN_TICKS = new ConfigOption.Int("debug", "chatCooldownTicks",
			20, 0, 1200);
	public static final ConfigOption.StringList DEBUG_MECHANICS = new ConfigOption.StringList("debug", "mechanics",
			List.of(), false);

	public static final ConfigSchema SCHEMA = ConfigSchema.builder()
			.group("general")
			.add(SCHEMA_VERSION_OPTION, TICK_INTERVAL_TICKS, WORLD_STAGE_DAYS, WORLD_AGE_STEP_DAYS, LEVEL_REFRESH_TICKS,
					DECISION_RETRY_TICKS, MAX_DECISION_MEMORY)
			.schemaVersion(SCHEMA_VERSION_OPTION)
			.group("revenge")
			.add(REVENGE_ENABLED, REVENGE_GRUDGE_MEMORY_SECONDS, REVENGE_RADIUS, REVENGE_GRUDGE_MEMORY_SECONDS_HIGH,
					REVENGE_RADIUS_HIGH, REVENGE_GRUDGE_MEMORY_SECONDS_MAX, REVENGE_RADIUS_MAX, REVENGE_LEVELS,
					REVENGE_SKIPPED_TYPES)
			.group("reinforcements")
			.add(REINFORCEMENTS_ENABLED, REINFORCEMENT_RADIUS, REINFORCEMENT_CHANCE, MAX_REINFORCEMENTS,
					REINFORCEMENTS_LEVELS, REINFORCEMENT_CHANCE_HIGH, MAX_REINFORCEMENTS_HIGH, REINFORCEMENT_CHANCE_MAX,
					MAX_REINFORCEMENTS_MAX, REINFORCEMENT_CHANCE_NO_LEADER, MAX_REINFORCEMENTS_NO_LEADER, LEADER_CHANCE,
					LEADER_CHANCE_MAX, MIXED_GROUPS_FROM_STAGE, LEADER_ALERT_COOLDOWN_TICKS)
			.group("retreat")
			.add(RETREAT_ENABLED, RETREAT_CHANCE, RETREAT_TRY_TO_HIDE, RETREAT_HEALTH_FRACTION, RETREAT_DURATION_TICKS,
					RETREAT_COOLDOWN_TICKS, RETREAT_COOLDOWN_TICKS_HIGH, RETREAT_LEVELS, RETREAT_DISTANCE, RETREAT_SPEED,
					RETREAT_GIVE_UP_DISTANCE, RETREAT_SKIPPED_TYPES)
			.group("recover")
			.add(RECOVER_ENABLED, RECOVER_START_CHANCE, RECOVER_HEALTH_FRACTION, RECOVER_MAX_TICKS, RECOVER_SAFE_DISTANCE,
					RECOVER_SPEED, RECOVER_LEVELS)
			.group("flee")
			.add(FLEE_ENABLED, FLEE_TRY_TO_HIDE, FLEE_HIDE_CHANCE, PASSIVE_FLEE_RADIUS, WARY_PLAYER_RADIUS,
					WARY_PLAYER_RADIUS_HIGH, FLEE_DISTANCE, FLEE_SPEED, FLEE_MIN_TICKS, FLEE_STOP_DISTANCE,
					FLEE_MEMORY_TICKS, WARY_OF_ARMED_PLAYERS, FLEE_CHECK_TICKS, FLEE_LEVELS, MAX_AFFECTED_ANIMALS)
			.group("herdAlarm")
			.add(HERD_ALARM_ENABLED, HERD_ALARM_RADIUS, HERD_ALARM_HOP_DISTANCE, HERD_ALARM_MAX, HERD_ALARM_COOLDOWN_TICKS,
					HERD_ALARM_LEVELS)
			.group("giveUp")
			.add(GIVE_UP_ENABLED, GIVE_UP_CHANCE, GIVE_UP_SECONDS, GIVE_UP_DISTANCE, GIVE_UP_SECONDS_HIGH,
					GIVE_UP_DISTANCE_HIGH, GIVE_UP_SECONDS_MAX, GIVE_UP_DISTANCE_MAX, GIVE_UP_LEVELS,
					GIVE_UP_COOLDOWN_TICKS, GIVE_UP_CHECK_TICKS, GIVE_UP_TRACKING_RADIUS, MAX_TRACKED_MOBS)
			.group("alarmSounds")
			.add(ALARM_SOUNDS_ENABLED, ALARM_SOUND_VOLUME, ALARM_SOUND_COOLDOWN_TICKS)
			.group("search")
			.add(SEARCH_ENABLED, SEARCH_START_CHANCE, SEARCH_MEMORY_SECONDS, SEARCH_DURATION_TICKS, SEARCH_DURATION_TICKS_HIGH,
					SEARCH_RADIUS, SEARCH_RADIUS_HIGH, SEARCH_SPEED, SEARCH_LEVELS, SEARCH_REQUIRES_LINE_OF_SIGHT,
					SEARCH_ATTACK_POSITION)
			.group("patrol")
			.add(PATROL_ENABLED, PATROL_START_CHANCE, PATROL_RADIUS, PATROL_RADIUS_HIGH, PATROL_POINTS,
					PATROL_DURATION_TICKS, PATROL_DURATION_TICKS_HIGH, PATROL_SPEED, PATROL_WAYPOINT_PAUSE_TICKS,
					PATROL_COOLDOWN_TICKS, PATROL_LEVELS)
			.group("numbers")
			.add(NUMBERS_ENABLED, NUMBERS_BACK_OFF_CHANCE, NUMBERS_GATHER_CHANCE, NUMBERS_RADIUS, NUMBERS_ADVANTAGE,
					NUMBERS_ADVANTAGE_HIGH, NUMBERS_LEVELS, NUMBERS_BACKOFF_TICKS, NUMBERS_BACKOFF_DISTANCE,
					NUMBERS_BACKOFF_SPEED, NUMBERS_COOLDOWN_TICKS, NUMBERS_CHECK_TICKS, MAX_AFFECTED_MOBS,
					NUMBERS_GATHER_ENABLED, NUMBERS_GATHER_LEVELS, NUMBERS_GATHER_RADIUS, NUMBERS_GATHER_GROUP_SIZE,
					NUMBERS_GATHER_GROUP_SIZE_HIGH, NUMBERS_GATHER_LEADER_BONUS, NUMBERS_GATHER_WAIT_TICKS,
					NUMBERS_GATHER_WAIT_TICKS_HIGH, NUMBERS_HOLD_DISTANCE)
			.group("placeMemory")
			.add(PLACE_MEMORY_ENABLED, PLACE_MEMORY_DETOUR_CHANCE, PLACE_MEMORY_RADIUS, PLACE_MEMORY_RADIUS_HIGH,
					PLACE_MEMORY_DECAY_SECONDS, PLACE_MEMORY_DECAY_SECONDS_HIGH, PLACE_MEMORY_THRESHOLD,
					PLACE_MEMORY_CHECK_TICKS, PLACE_MEMORY_CHECK_RADIUS, PLACE_MEMORY_SPEED, PLACE_MEMORY_DETOUR_TICKS,
					PLACE_MEMORY_LEVELS, MAX_REMEMBERED_SPOTS, PLACE_MEMORY_MAX_AFFECTED_MONSTERS)
			.group("villageShelter")
			.add(VILLAGE_SHELTER_ENABLED, VILLAGE_SHELTER_START_CHANCE, GOLEM_SEARCH_RADIUS, GOLEM_SEARCH_RADIUS_HIGH,
					VILLAGER_SHELTER_DURATION, VILLAGER_SHELTER_COOLDOWN_TICKS, VILLAGER_RUN_SPEED,
					VILLAGE_SHELTER_LEVELS, VILLAGE_SHELTER_CHECK_TICKS, MAX_AFFECTED_VILLAGERS)
			.group("battleLines")
			.add(BATTLE_LINES_ENABLED, BATTLE_LINES_START_CHANCE, LEADER_RADIUS, LEADER_RADIUS_HIGH,
					RANGED_STANDOFF_DISTANCE, RANGED_STANDOFF_DISTANCE_HIGH, MAX_LINE_ALLIES, MELEE_COHESION_ENABLED,
					COHESION_RADIUS, BATTLE_LINES_RADIUS, BATTLE_LINES_SPEED, BATTLE_LINES_LEVELS,
					BATTLE_LINES_CHECK_TICKS, MAX_AFFECTED_MONSTERS)
			.group("sunShelter")
			.add(SUN_SHELTER_ENABLED, SUN_SHELTER_START_CHANCE, SUN_SHELTER_RADIUS, SUN_SHELTER_RADIUS_HIGH,
					SUN_SHELTER_SEARCH_TICKS, SUN_SHELTER_SPEED, SUN_SHELTER_LEVELS, SUN_SHELTER_COOLDOWN_TICKS,
					MAX_AFFECTED_SUN_MOBS)
			.group("safePathing")
			.add(SAFE_PATHING_ENABLED, SAFE_PATH_MAX_DROP)
			.group("threat")
			.add(THREAT_ENABLED, THREAT_HESITATE_CHANCE, THREAT_BACK_OFF_CHANCE, THREAT_ARMOUR_WEIGHT, THREAT_ALLY_WEIGHT,
					THREAT_BACK_OFF_MARGIN, THREAT_HESITATION_TICKS, THREAT_BACK_OFF_TICKS, THREAT_BACK_OFF_DISTANCE,
					THREAT_COOLDOWN_TICKS, THREAT_ALLY_RADIUS, THREAT_ASSESS_RADIUS, THREAT_ASSESS_RADIUS_HIGH,
					THREAT_LEVELS, THREAT_CHECK_TICKS, MAX_ASSESSED_MONSTERS)
			.group("kiting")
			.add(KITING_ENABLED, KITING_START_CHANCE, RANGED_MIN_DISTANCE, RANGED_MAX_DISTANCE, RANGED_MAX_DISTANCE_HIGH,
					RANGED_KITE_SPEED, KITING_LEVELS, KITING_CHECK_TICKS, MAX_AFFECTED_ARCHERS)
			.group("ambush")
			.add(AMBUSH_ENABLED, AMBUSH_MIN_DISTANCE, AMBUSH_MAX_DISTANCE, AMBUSH_CHANCE, AMBUSH_CHANCE_HIGH,
					AMBUSH_WAIT_TICKS, AMBUSH_COOLDOWN_TICKS, AMBUSH_REPOSITION_RADIUS, AMBUSH_REPOSITION_RADIUS_HIGH,
					AMBUSH_SPEED, AMBUSH_LEVELS, AMBUSH_CHECK_TICKS, MAX_AFFECTED_CREEPERS)
			.group("coverApproach")
			.add(COVER_APPROACH_ENABLED, COVER_START_CHANCE, COVER_SEARCH_RADIUS, COVER_SEARCH_RADIUS_HIGH,
					COVER_MIN_DISTANCE, COVER_MAX_DETOUR, COVER_SPEED, COVER_LEVELS, COVER_CHECK_TICKS,
					COVER_QUERY_RADIUS, COVER_STALL_TICKS, COVER_COOLDOWN_TICKS, MAX_AFFECTED_COVER_MONSTERS)
			.group("flank")
			.add(FLANK_ENABLED, FLANK_START_CHANCE, FLANK_LEADER_RADIUS, FLANK_LEADER_RADIUS_HIGH, FLANK_RADIUS,
					FLANK_ANGLE_SPREAD, FLANK_MAX_FLANKERS, FLANK_MAX_FLANKERS_HIGH, FLANK_SPEED, FLANK_LEVELS,
					FLANK_CHECK_TICKS, FLANK_QUERY_RADIUS, FLANK_MAX_AFFECTED_MONSTERS)
			.group("packHunt")
			.add(PACK_HUNT_ENABLED, PACK_HUNT_CUT_OFF_CHANCE, PACK_HUNT_RADIUS, PACK_HUNT_RADIUS_HIGH, PACK_HUNT_MAX,
					PACK_HUNT_MAX_HIGH, PACK_HUNT_PREY_TYPES, PACK_HUNT_SPEED, PACK_HUNT_INTERCEPT_DISTANCE,
					PACK_HUNT_LEVELS, PACK_HUNT_CHECK_TICKS, PACK_HUNT_QUERY_RADIUS, MAX_AFFECTED_HUNTERS)
			.group("dodge")
			.add(DODGE_ENABLED, DODGE_CHANCE, DODGE_CHANCE_HIGH, DODGE_RADIUS, DODGE_RADIUS_HIGH, DODGE_DISTANCE,
					DODGE_SPEED, DODGE_LOOKAHEAD_TICKS, DODGE_COOLDOWN_TICKS, DODGE_LEVELS, DODGE_CHECK_TICKS,
					DODGE_QUERY_RADIUS, MAX_PROJECTILES, MAX_DODGING_MOBS)
			.group("breach")
			.add(BREACH_ENABLED, BREACH_ORDER_CHANCE, BREACH_LEADER_RADIUS, BREACH_LEADER_RADIUS_HIGH, BREACH_MIN_GROUP,
					BREACH_GROUP_RADIUS, BREACH_RADIUS, BREACH_RADIUS_HIGH, BREACH_MAX_BLAST_RESISTANCE,
					BREACH_MAX_BLAST_RESISTANCE_HIGH, BREACH_SPEED, BREACH_LEVELS, BREACH_CHECK_TICKS,
					BREACH_QUERY_RADIUS, BREACH_MAX_AFFECTED_CREEPERS, BREACH_LAST_SEEN_SECONDS)
			.group("leader")
			.add(LEADER_ENABLED, LEADER_KEEP_DISTANCE, LEADER_FOLLOW_BAND, LEADER_SPEED, LEADER_CHECK_TICKS,
					LEADER_QUERY_RADIUS, MAX_AFFECTED_LEADERS)
			.group("debug")
			.add(DEBUG_ENABLED, DEBUG_TO_CHAT, DEBUG_TO_SERVER_LOG, DEBUG_CHAT_RADIUS, DEBUG_CHAT_COOLDOWN_TICKS,
					DEBUG_MECHANICS)
			.build();

	private ConfigOptions() {
	}
}
