package io.github.zbvirus.smartmobs.debug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.config.ConfigOption;
import io.github.zbvirus.smartmobs.config.ConfigLoader.LoadResult;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.Correction;
import io.github.zbvirus.smartmobs.config.Correction.Reason;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The debug options in the config schema: defaults, ranges and the relaxed string-list
 * rule for the mechanic filter.
 */
class DebugConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheDebugGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject debug = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("debug");
		assertTrue(debug != null, "the default file should have a debug group");
		assertFalse(config.get(ConfigOptions.DEBUG_ENABLED));
		assertTrue(config.get(ConfigOptions.DEBUG_TO_CHAT));
		assertTrue(config.get(ConfigOptions.DEBUG_TO_SERVER_LOG));
		assertEquals(32, config.get(ConfigOptions.DEBUG_CHAT_RADIUS));
		assertEquals(20, config.get(ConfigOptions.DEBUG_CHAT_COOLDOWN_TICKS));
		assertEquals(List.of(), config.get(ConfigOptions.DEBUG_MECHANICS));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writeDebug(String json) throws Exception {
		Files.writeString(file(), "{\"debug\": " + json + "}", StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validDebugValuesAreAcceptedIncludingPlainMechanicNames() throws Exception {
		Path file = writeDebug("{\"enabled\": true, \"toChat\": false, \"toServerLog\": false,"
				+ " \"chatRadius\": 64, \"chatCooldownTicks\": 5,"
				+ " \"mechanics\": [\"search\", \"Gather\", \"not an identifier\", \"Breach\"]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertTrue(result.config().get(ConfigOptions.DEBUG_ENABLED));
		assertFalse(result.config().get(ConfigOptions.DEBUG_TO_CHAT));
		assertFalse(result.config().get(ConfigOptions.DEBUG_TO_SERVER_LOG));
		assertEquals(64, result.config().get(ConfigOptions.DEBUG_CHAT_RADIUS));
		assertEquals(5, result.config().get(ConfigOptions.DEBUG_CHAT_COOLDOWN_TICKS));
		assertEquals(List.of("search", "Gather", "not an identifier", "Breach"),
				result.config().get(ConfigOptions.DEBUG_MECHANICS));
	}

	@Test
	void debugRangesAllowTheirLimitsAndClampOutside() throws Exception {
		Path file = writeDebug("{\"chatRadius\": 128, \"chatCooldownTicks\": 0}");
		assertEquals(0, ConfigLoader.load(file, ConfigOptions.SCHEMA).config().correctionCount());

		file = writeDebug("{\"chatRadius\": 129}");
		LoadResult clamped = ConfigLoader.load(file, ConfigOptions.SCHEMA);
		assertEquals(1, clamped.config().correctionCount());
		assertEquals(128, clamped.config().get(ConfigOptions.DEBUG_CHAT_RADIUS));
		assertEquals(Reason.OUT_OF_RANGE, clamped.config().corrections().getFirst().reason());

		file = writeDebug("{\"chatRadius\": 3, \"chatCooldownTicks\": 1201}");
		LoadResult low = ConfigLoader.load(file, ConfigOptions.SCHEMA);
		assertEquals(2, low.config().correctionCount());
		assertEquals(4, low.config().get(ConfigOptions.DEBUG_CHAT_RADIUS));
		assertEquals(1200, low.config().get(ConfigOptions.DEBUG_CHAT_COOLDOWN_TICKS));
	}

	@Test
	void aWrongTypeDebugValueUsesTheDefaultWithAWarning() throws Exception {
		Path file = writeDebug("{\"enabled\": \"true\", \"chatCooldownTicks\": \"20\"}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(2, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.DEBUG_ENABLED));
		assertEquals(20, result.config().get(ConfigOptions.DEBUG_CHAT_COOLDOWN_TICKS));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theMechanicFilterFallsBackToEmptyWhenItIsNotAListOfStrings() throws Exception {
		Path file = writeDebug("{\"mechanics\": [\"search\", 3]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("debug.mechanics", correction.path());
		assertEquals(Reason.INVALID, correction.reason());
		assertEquals(List.of(), result.config().get(ConfigOptions.DEBUG_MECHANICS));
	}

	@Test
	void skippedTypesStillRequireIdentifiers() throws Exception {
		Files.writeString(file(), "{\"revenge\": {\"skippedTypes\": [\"Zombie\"]}}", StandardCharsets.UTF_8);
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("revenge.skippedTypes", result.config().corrections().getFirst().path());
	}

	@Test
	void aPlainStringListAcceptsNamesThatAreNotIdentifiers() {
		ConfigOption.StringList plain = new ConfigOption.StringList("test", "mechanics", List.of("search"), false);
		assertEquals(List.of("search"), plain.defaultValue());
		org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
				() -> new ConfigOption.StringList("test", "ids", List.of("not an id")));
	}
}
