package dev.zbvirus.smartmobs.config;

import java.util.Locale;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import dev.zbvirus.smartmobs.core.api.PerformanceProfile;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;

/** JSON serialization and defensive parsing for {@link SmartMobsConfig}. */
final class ConfigCodec {
	private static final Gson GSON = new GsonBuilder()
			.setPrettyPrinting()
			.disableHtmlEscaping()
			.create();

	private ConfigCodec() {
	}

	static String toJson(SmartMobsConfig config) {
		JsonObject json = new JsonObject();
		json.addProperty("schemaVersion", config.schemaVersion());
		json.addProperty("masterEnabled", config.masterEnabled());
		json.addProperty("animalsEnabled", config.animalsEnabled());
		json.addProperty("monstersEnabled", config.monstersEnabled());
		json.addProperty("leadersEnabled", config.leadersEnabled());
		json.addProperty("debugDefault", config.debugDefault());
		json.addProperty("performanceProfile", config.performanceProfile().name().toLowerCase(Locale.ROOT));
		json.addProperty("leaderSpawnMaxNaturalChance", config.leaderSpawnMaxNaturalChance());
		json.addProperty("leaderSpawnMinNearbyMonsters", config.leaderSpawnMinNearbyMonsters());
		json.addProperty("leaderSpawnNeedRadius", config.leaderSpawnNeedRadius());
		json.addProperty("memoryAttackerGrudgeTicks", config.memoryAttackerGrudgeTicks());
		json.addProperty("memoryLastKnownTicks", config.memoryLastKnownTicks());
		json.addProperty("memoryDeathSiteMemoryTicks", config.memoryDeathSiteMemoryTicks());
		json.addProperty("memoryDeathSiteTriggerCount", config.memoryDeathSiteTriggerCount());
		json.addProperty("memoryDeathSiteWindowTicks", config.memoryDeathSiteWindowTicks());
		json.addProperty("memoryDeathSiteRadius", config.memoryDeathSiteRadius());
		json.addProperty("debugPermissionLevel", config.debugPermissionLevel());
		json.addProperty("debugMobStateCooldownTicks", config.debugMobStateCooldownTicks());
		json.addProperty("debugChatCooldownTicks", config.debugChatCooldownTicks());
		return GSON.toJson(json);
	}

	/**
	 * Parses a configuration document. Missing fields fall back to defaults; finite
	 * out-of-range numbers are clamped. Malformed JSON, wrong value types, and unknown
	 * performance profiles are rejected so the caller can back up the file.
	 */
	static SmartMobsConfig fromJson(String text) throws ParseException {
		JsonElement root;
		try {
			root = JsonParser.parseString(text);
		} catch (RuntimeException e) {
			throw new ParseException("Malformed JSON", e);
		}
		if (root == null || !root.isJsonObject()) {
			throw new ParseException("Config root must be a JSON object");
		}
		JsonObject json = root.getAsJsonObject();
		SmartMobsConfig defaults = SmartMobsConfig.defaults();
		int schemaVersion = readInt(json, "schemaVersion", defaults.schemaVersion());
		boolean masterEnabled = readBoolean(json, "masterEnabled", defaults.masterEnabled());
		boolean animalsEnabled = readBoolean(json, "animalsEnabled", defaults.animalsEnabled());
		boolean monstersEnabled = readBoolean(json, "monstersEnabled", defaults.monstersEnabled());
		boolean leadersEnabled = readBoolean(json, "leadersEnabled", defaults.leadersEnabled());
		boolean debugDefault = readBoolean(json, "debugDefault", defaults.debugDefault());
		PerformanceProfile performanceProfile = readProfile(json, "performanceProfile",
				defaults.performanceProfile());
		double leaderSpawnMaxNaturalChance = readDouble(json, "leaderSpawnMaxNaturalChance",
				defaults.leaderSpawnMaxNaturalChance());
		int leaderSpawnMinNearbyMonsters = readInt(json, "leaderSpawnMinNearbyMonsters",
				defaults.leaderSpawnMinNearbyMonsters());
		double leaderSpawnNeedRadius = readDouble(json, "leaderSpawnNeedRadius",
				defaults.leaderSpawnNeedRadius());
		int memoryAttackerGrudgeTicks = readInt(json, "memoryAttackerGrudgeTicks",
				defaults.memoryAttackerGrudgeTicks());
		int memoryLastKnownTicks = readInt(json, "memoryLastKnownTicks",
				defaults.memoryLastKnownTicks());
		int memoryDeathSiteMemoryTicks = readInt(json, "memoryDeathSiteMemoryTicks",
				defaults.memoryDeathSiteMemoryTicks());
		int memoryDeathSiteTriggerCount = readInt(json, "memoryDeathSiteTriggerCount",
				defaults.memoryDeathSiteTriggerCount());
		int memoryDeathSiteWindowTicks = readInt(json, "memoryDeathSiteWindowTicks",
				defaults.memoryDeathSiteWindowTicks());
		double memoryDeathSiteRadius = readDouble(json, "memoryDeathSiteRadius",
				defaults.memoryDeathSiteRadius());
		int debugPermissionLevel = readInt(json, "debugPermissionLevel",
				defaults.debugPermissionLevel());
		int debugMobStateCooldownTicks = readInt(json, "debugMobStateCooldownTicks",
				defaults.debugMobStateCooldownTicks());
		int debugChatCooldownTicks = readInt(json, "debugChatCooldownTicks",
				defaults.debugChatCooldownTicks());
		return SmartMobsConfig.sanitized(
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

	private static JsonElement field(JsonObject json, String key) {
		if (!json.has(key)) {
			return null;
		}
		JsonElement element = json.get(key);
		if (element == null || element.isJsonNull()) {
			return null;
		}
		return element;
	}

	private static boolean readBoolean(JsonObject json, String key, boolean defaultValue) throws ParseException {
		JsonElement element = field(json, key);
		if (element == null) {
			return defaultValue;
		}
		if (!element.isJsonPrimitive() || !((JsonPrimitive) element).isBoolean()) {
			throw new ParseException("Field '" + key + "' must be a boolean");
		}
		return element.getAsBoolean();
	}

	private static String readString(JsonObject json, String key) throws ParseException {
		JsonElement element = field(json, key);
		if (element == null) {
			return null;
		}
		if (!element.isJsonPrimitive() || !((JsonPrimitive) element).isString()) {
			throw new ParseException("Field '" + key + "' must be a string");
		}
		return element.getAsString();
	}

	private static double readDouble(JsonObject json, String key, double defaultValue) throws ParseException {
		JsonElement element = field(json, key);
		if (element == null) {
			return defaultValue;
		}
		if (!element.isJsonPrimitive() || !((JsonPrimitive) element).isNumber()) {
			throw new ParseException("Field '" + key + "' must be a number");
		}
		double value;
		try {
			value = element.getAsDouble();
		} catch (RuntimeException e) {
			throw new ParseException("Field '" + key + "' must be a number", e);
		}
		if (!Double.isFinite(value)) {
			throw new ParseException("Field '" + key + "' must be a finite number");
		}
		return value;
	}

	private static int readInt(JsonObject json, String key, int defaultValue) throws ParseException {
		double value = readDouble(json, key, defaultValue);
		if (value >= Integer.MAX_VALUE) {
			return Integer.MAX_VALUE;
		}
		if (value <= Integer.MIN_VALUE) {
			return Integer.MIN_VALUE;
		}
		return (int) value;
	}

	private static PerformanceProfile readProfile(JsonObject json, String key, PerformanceProfile defaultValue)
			throws ParseException {
		String raw = readString(json, key);
		if (raw == null) {
			return defaultValue;
		}
		try {
			return PerformanceProfile.valueOf(raw.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			throw new ParseException("Field '" + key + "' must be LOW, BALANCED, or HIGH");
		}
	}

	static final class ParseException extends Exception {
		private static final long serialVersionUID = 1L;

		ParseException(String message) {
			super(message);
		}

		ParseException(String message, Throwable cause) {
			super(message, cause);
		}
	}
}
