package dev.zbvirus.smartmobs.config;

import java.util.List;
import java.util.Locale;

import dev.zbvirus.smartmobs.core.api.PerformanceProfile;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;

/**
 * Supported configuration key paths shared by the {@code /smartmobs config} command,
 * the JSON codec, and the client configuration screen.
 */
public final class ConfigKeys {
	public static final String MASTER_ENABLED = "masterEnabled";
	public static final String ANIMALS_ENABLED = "animalsEnabled";
	public static final String MONSTERS_ENABLED = "monstersEnabled";
	public static final String LEADERS_ENABLED = "leadersEnabled";
	public static final String DEBUG_DEFAULT = "debugDefault";
	public static final String PERFORMANCE_PROFILE = "performanceProfile";
	public static final String LEADER_SPAWN_MAX_NATURAL_CHANCE = "leaderSpawnMaxNaturalChance";
	public static final String LEADER_SPAWN_MIN_NEARBY_MONSTERS = "leaderSpawnMinNearbyMonsters";
	public static final String LEADER_SPAWN_NEED_RADIUS = "leaderSpawnNeedRadius";
	public static final String MEMORY_ATTACKER_GRUDGE_TICKS = "memoryAttackerGrudgeTicks";
	public static final String MEMORY_LAST_KNOWN_TICKS = "memoryLastKnownTicks";
	public static final String MEMORY_DEATH_SITE_MEMORY_TICKS = "memoryDeathSiteMemoryTicks";
	public static final String MEMORY_DEATH_SITE_TRIGGER_COUNT = "memoryDeathSiteTriggerCount";
	public static final String MEMORY_DEATH_SITE_WINDOW_TICKS = "memoryDeathSiteWindowTicks";
	public static final String MEMORY_DEATH_SITE_RADIUS = "memoryDeathSiteRadius";
	public static final String DEBUG_PERMISSION_LEVEL = "debugPermissionLevel";
	public static final String DEBUG_MOB_STATE_COOLDOWN_TICKS = "debugMobStateCooldownTicks";
	public static final String DEBUG_CHAT_COOLDOWN_TICKS = "debugChatCooldownTicks";

	private static final List<String> SUPPORTED_KEYS = List.of(
			MASTER_ENABLED,
			ANIMALS_ENABLED,
			MONSTERS_ENABLED,
			LEADERS_ENABLED,
			DEBUG_DEFAULT,
			PERFORMANCE_PROFILE,
			LEADER_SPAWN_MAX_NATURAL_CHANCE,
			LEADER_SPAWN_MIN_NEARBY_MONSTERS,
			LEADER_SPAWN_NEED_RADIUS,
			MEMORY_ATTACKER_GRUDGE_TICKS,
			MEMORY_LAST_KNOWN_TICKS,
			MEMORY_DEATH_SITE_MEMORY_TICKS,
			MEMORY_DEATH_SITE_TRIGGER_COUNT,
			MEMORY_DEATH_SITE_WINDOW_TICKS,
			MEMORY_DEATH_SITE_RADIUS,
			DEBUG_PERMISSION_LEVEL,
			DEBUG_MOB_STATE_COOLDOWN_TICKS,
			DEBUG_CHAT_COOLDOWN_TICKS);

	private ConfigKeys() {
	}

	public static List<String> supportedKeys() {
		return SUPPORTED_KEYS;
	}

	public static boolean isSupported(String key) {
		return key != null && SUPPORTED_KEYS.contains(key);
	}

	public static String getValue(SmartMobsConfig config, String key) {
		if (!isSupported(key)) {
			throw unsupported(key);
		}
		return switch (key) {
			case MASTER_ENABLED -> Boolean.toString(config.masterEnabled());
			case ANIMALS_ENABLED -> Boolean.toString(config.animalsEnabled());
			case MONSTERS_ENABLED -> Boolean.toString(config.monstersEnabled());
			case LEADERS_ENABLED -> Boolean.toString(config.leadersEnabled());
			case DEBUG_DEFAULT -> Boolean.toString(config.debugDefault());
			case PERFORMANCE_PROFILE -> config.performanceProfile().name().toLowerCase(Locale.ROOT);
			case LEADER_SPAWN_MAX_NATURAL_CHANCE -> Double.toString(config.leaderSpawnMaxNaturalChance());
			case LEADER_SPAWN_MIN_NEARBY_MONSTERS -> Integer.toString(config.leaderSpawnMinNearbyMonsters());
			case LEADER_SPAWN_NEED_RADIUS -> Double.toString(config.leaderSpawnNeedRadius());
			case MEMORY_ATTACKER_GRUDGE_TICKS -> Integer.toString(config.memoryAttackerGrudgeTicks());
			case MEMORY_LAST_KNOWN_TICKS -> Integer.toString(config.memoryLastKnownTicks());
			case MEMORY_DEATH_SITE_MEMORY_TICKS -> Integer.toString(config.memoryDeathSiteMemoryTicks());
			case MEMORY_DEATH_SITE_TRIGGER_COUNT -> Integer.toString(config.memoryDeathSiteTriggerCount());
			case MEMORY_DEATH_SITE_WINDOW_TICKS -> Integer.toString(config.memoryDeathSiteWindowTicks());
			case MEMORY_DEATH_SITE_RADIUS -> Double.toString(config.memoryDeathSiteRadius());
			case DEBUG_PERMISSION_LEVEL -> Integer.toString(config.debugPermissionLevel());
			case DEBUG_MOB_STATE_COOLDOWN_TICKS -> Integer.toString(config.debugMobStateCooldownTicks());
			case DEBUG_CHAT_COOLDOWN_TICKS -> Integer.toString(config.debugChatCooldownTicks());
			default -> throw unsupported(key);
		};
	}

	/**
	 * Applies a strict single-key update, rejecting malformed or out-of-range values.
	 *
	 * @throws IllegalArgumentException when the key is unsupported or the value is invalid
	 */
	public static SmartMobsConfig withValue(SmartMobsConfig config, String key, String rawValue) {
		if (!isSupported(key)) {
			throw unsupported(key);
		}
		if (rawValue == null) {
			throw new IllegalArgumentException("Missing value for " + key);
		}
		String raw = rawValue.trim();
		Values values = new Values(config);
		switch (key) {
			case MASTER_ENABLED -> values.masterEnabled = parseBoolean(key, raw);
			case ANIMALS_ENABLED -> values.animalsEnabled = parseBoolean(key, raw);
			case MONSTERS_ENABLED -> values.monstersEnabled = parseBoolean(key, raw);
			case LEADERS_ENABLED -> values.leadersEnabled = parseBoolean(key, raw);
			case DEBUG_DEFAULT -> values.debugDefault = parseBoolean(key, raw);
			case PERFORMANCE_PROFILE -> values.performanceProfile = parseProfile(key, raw);
			case LEADER_SPAWN_MAX_NATURAL_CHANCE ->
					values.leaderSpawnMaxNaturalChance = parseFiniteDouble(key, raw, 0.0, 1.0);
			case LEADER_SPAWN_MIN_NEARBY_MONSTERS ->
					values.leaderSpawnMinNearbyMonsters = parseFiniteInt(key, raw, 1, Integer.MAX_VALUE);
			case LEADER_SPAWN_NEED_RADIUS ->
					values.leaderSpawnNeedRadius = parseFiniteDouble(key, raw, 1.0, Double.MAX_VALUE);
			case MEMORY_ATTACKER_GRUDGE_TICKS ->
					values.memoryAttackerGrudgeTicks = parseFiniteInt(key, raw, 0, Integer.MAX_VALUE);
			case MEMORY_LAST_KNOWN_TICKS ->
					values.memoryLastKnownTicks = parseFiniteInt(key, raw, 0, Integer.MAX_VALUE);
			case MEMORY_DEATH_SITE_MEMORY_TICKS ->
					values.memoryDeathSiteMemoryTicks = parseFiniteInt(key, raw, 1, Integer.MAX_VALUE);
			case MEMORY_DEATH_SITE_TRIGGER_COUNT ->
					values.memoryDeathSiteTriggerCount = parseFiniteInt(key, raw, 1, Integer.MAX_VALUE);
			case MEMORY_DEATH_SITE_WINDOW_TICKS ->
					values.memoryDeathSiteWindowTicks = parseFiniteInt(key, raw, 1, Integer.MAX_VALUE);
			case MEMORY_DEATH_SITE_RADIUS ->
					values.memoryDeathSiteRadius = parseFiniteDouble(key, raw, 1.0, Double.MAX_VALUE);
			case DEBUG_PERMISSION_LEVEL -> values.debugPermissionLevel = parseFiniteInt(key, raw,
					SmartMobsConfig.MIN_DEBUG_PERMISSION_LEVEL, SmartMobsConfig.MAX_DEBUG_PERMISSION_LEVEL);
			case DEBUG_MOB_STATE_COOLDOWN_TICKS ->
					values.debugMobStateCooldownTicks = parseFiniteInt(key, raw, 0, Integer.MAX_VALUE);
			case DEBUG_CHAT_COOLDOWN_TICKS ->
					values.debugChatCooldownTicks = parseFiniteInt(key, raw, 0, Integer.MAX_VALUE);
			default -> throw unsupported(key);
		}
		return values.toConfig();
	}

	/**
	 * Applies a single-key update for UI input: type errors are rejected, while finite
	 * numbers outside the valid range are clamped to the nearest valid bound.
	 */
	public static SmartMobsConfig withValueClamped(SmartMobsConfig config, String key, String rawValue) {
		if (!isSupported(key)) {
			throw unsupported(key);
		}
		if (rawValue == null) {
			throw new IllegalArgumentException("Missing value for " + key);
		}
		String raw = rawValue.trim();
		Values values = new Values(config);
		switch (key) {
			case MASTER_ENABLED -> values.masterEnabled = parseBoolean(key, raw);
			case ANIMALS_ENABLED -> values.animalsEnabled = parseBoolean(key, raw);
			case MONSTERS_ENABLED -> values.monstersEnabled = parseBoolean(key, raw);
			case LEADERS_ENABLED -> values.leadersEnabled = parseBoolean(key, raw);
			case DEBUG_DEFAULT -> values.debugDefault = parseBoolean(key, raw);
			case PERFORMANCE_PROFILE -> values.performanceProfile = parseProfile(key, raw);
			case LEADER_SPAWN_MAX_NATURAL_CHANCE ->
					values.leaderSpawnMaxNaturalChance = clamp(parseDouble(key, raw), 0.0, 1.0);
			case LEADER_SPAWN_MIN_NEARBY_MONSTERS ->
					values.leaderSpawnMinNearbyMonsters = clamp(parseInt(key, raw), 1, Integer.MAX_VALUE);
			case LEADER_SPAWN_NEED_RADIUS ->
					values.leaderSpawnNeedRadius = clamp(parseDouble(key, raw), 1.0, Double.MAX_VALUE);
			case MEMORY_ATTACKER_GRUDGE_TICKS ->
					values.memoryAttackerGrudgeTicks = clamp(parseInt(key, raw), 0, Integer.MAX_VALUE);
			case MEMORY_LAST_KNOWN_TICKS ->
					values.memoryLastKnownTicks = clamp(parseInt(key, raw), 0, Integer.MAX_VALUE);
			case MEMORY_DEATH_SITE_MEMORY_TICKS ->
					values.memoryDeathSiteMemoryTicks = clamp(parseInt(key, raw), 1, Integer.MAX_VALUE);
			case MEMORY_DEATH_SITE_TRIGGER_COUNT ->
					values.memoryDeathSiteTriggerCount = clamp(parseInt(key, raw), 1, Integer.MAX_VALUE);
			case MEMORY_DEATH_SITE_WINDOW_TICKS ->
					values.memoryDeathSiteWindowTicks = clamp(parseInt(key, raw), 1, Integer.MAX_VALUE);
			case MEMORY_DEATH_SITE_RADIUS ->
					values.memoryDeathSiteRadius = clamp(parseDouble(key, raw), 1.0, Double.MAX_VALUE);
			case DEBUG_PERMISSION_LEVEL -> values.debugPermissionLevel = clamp(parseInt(key, raw),
					SmartMobsConfig.MIN_DEBUG_PERMISSION_LEVEL, SmartMobsConfig.MAX_DEBUG_PERMISSION_LEVEL);
			case DEBUG_MOB_STATE_COOLDOWN_TICKS ->
					values.debugMobStateCooldownTicks = clamp(parseInt(key, raw), 0, Integer.MAX_VALUE);
			case DEBUG_CHAT_COOLDOWN_TICKS ->
					values.debugChatCooldownTicks = clamp(parseInt(key, raw), 0, Integer.MAX_VALUE);
			default -> throw unsupported(key);
		}
		return values.toConfig();
	}

	private static IllegalArgumentException unsupported(String key) {
		return new IllegalArgumentException("Unsupported config key '" + key + "'. Supported keys: "
				+ String.join(", ", SUPPORTED_KEYS));
	}

	private static boolean parseBoolean(String key, String raw) {
		if ("true".equalsIgnoreCase(raw)) {
			return true;
		}
		if ("false".equalsIgnoreCase(raw)) {
			return false;
		}
		throw new IllegalArgumentException("Key '" + key + "' expects true or false, got '" + raw + "'");
	}

	private static PerformanceProfile parseProfile(String key, String raw) {
		try {
			return PerformanceProfile.valueOf(raw.toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException(
					"Key '" + key + "' expects LOW, BALANCED, or HIGH, got '" + raw + "'");
		}
	}

	private static double parseFiniteDouble(String key, String raw, double min, double max) {
		double value = parseDouble(key, raw);
		if (value < min || value > max) {
			throw new IllegalArgumentException("Key '" + key + "' must be between " + min + " and " + max
					+ ", got " + raw);
		}
		return value;
	}

	private static int parseFiniteInt(String key, String raw, int min, int max) {
		int value = parseInt(key, raw);
		if (value < min || value > max) {
			throw new IllegalArgumentException("Key '" + key + "' must be between " + min + " and " + max
					+ ", got " + raw);
		}
		return value;
	}

	private static double parseDouble(String key, String raw) {
		if (raw.isEmpty()) {
			throw new IllegalArgumentException("Key '" + key + "' expects a number, got an empty value");
		}
		double value;
		try {
			value = Double.parseDouble(raw);
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("Key '" + key + "' expects a number, got '" + raw + "'");
		}
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException("Key '" + key + "' expects a finite number, got '" + raw + "'");
		}
		return value;
	}

	private static int parseInt(String key, String raw) {
		if (raw.isEmpty()) {
			throw new IllegalArgumentException("Key '" + key + "' expects an integer, got an empty value");
		}
		try {
			return Integer.parseInt(raw);
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("Key '" + key + "' expects an integer, got '" + raw + "'");
		}
	}

	private static double clamp(double value, double min, double max) {
		return Math.max(min, Math.min(max, value));
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}

	private static final class Values {
		private int schemaVersion;
		private boolean masterEnabled;
		private boolean animalsEnabled;
		private boolean monstersEnabled;
		private boolean leadersEnabled;
		private boolean debugDefault;
		private PerformanceProfile performanceProfile;
		private double leaderSpawnMaxNaturalChance;
		private int leaderSpawnMinNearbyMonsters;
		private double leaderSpawnNeedRadius;
		private int memoryAttackerGrudgeTicks;
		private int memoryLastKnownTicks;
		private int memoryDeathSiteMemoryTicks;
		private int memoryDeathSiteTriggerCount;
		private int memoryDeathSiteWindowTicks;
		private double memoryDeathSiteRadius;
		private int debugPermissionLevel;
		private int debugMobStateCooldownTicks;
		private int debugChatCooldownTicks;

		private Values(SmartMobsConfig config) {
			this.schemaVersion = config.schemaVersion();
			this.masterEnabled = config.masterEnabled();
			this.animalsEnabled = config.animalsEnabled();
			this.monstersEnabled = config.monstersEnabled();
			this.leadersEnabled = config.leadersEnabled();
			this.debugDefault = config.debugDefault();
			this.performanceProfile = config.performanceProfile();
			this.leaderSpawnMaxNaturalChance = config.leaderSpawnMaxNaturalChance();
			this.leaderSpawnMinNearbyMonsters = config.leaderSpawnMinNearbyMonsters();
			this.leaderSpawnNeedRadius = config.leaderSpawnNeedRadius();
			this.memoryAttackerGrudgeTicks = config.memoryAttackerGrudgeTicks();
			this.memoryLastKnownTicks = config.memoryLastKnownTicks();
			this.memoryDeathSiteMemoryTicks = config.memoryDeathSiteMemoryTicks();
			this.memoryDeathSiteTriggerCount = config.memoryDeathSiteTriggerCount();
			this.memoryDeathSiteWindowTicks = config.memoryDeathSiteWindowTicks();
			this.memoryDeathSiteRadius = config.memoryDeathSiteRadius();
			this.debugPermissionLevel = config.debugPermissionLevel();
			this.debugMobStateCooldownTicks = config.debugMobStateCooldownTicks();
			this.debugChatCooldownTicks = config.debugChatCooldownTicks();
		}

		private SmartMobsConfig toConfig() {
			return new SmartMobsConfig(
					schemaVersion,
					masterEnabled,
					animalsEnabled,
					monstersEnabled,
					leadersEnabled,
					debugDefault,
					performanceProfile,
					leaderSpawnMaxNaturalChance,
					leaderSpawnMinNearbyMonsters,
					leaderSpawnNeedRadius,
					memoryAttackerGrudgeTicks,
					memoryLastKnownTicks,
					memoryDeathSiteMemoryTicks,
					memoryDeathSiteTriggerCount,
					memoryDeathSiteWindowTicks,
					memoryDeathSiteRadius,
					debugPermissionLevel,
					debugMobStateCooldownTicks,
					debugChatCooldownTicks);
		}
	}
}
