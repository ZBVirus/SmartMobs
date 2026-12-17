package io.github.zbvirus.smartmobs.kiting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.config.ConfigLoader.LoadResult;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.Correction;
import io.github.zbvirus.smartmobs.config.Correction.Reason;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The keeping-distance options in the config schema: their defaults, ranges and list rule,
 * read through the loader without a server.
 */
class KitingConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheKitingGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject group = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("kiting");
		assertNotNull(group, "the default file should have a kiting group");
		assertFalse(config.get(ConfigOptions.KITING_ENABLED), "kiting is off by default");
		assertEquals(4, config.get(ConfigOptions.RANGED_MIN_DISTANCE));
		assertEquals(12, config.get(ConfigOptions.RANGED_MAX_DISTANCE));
		assertEquals(16, config.get(ConfigOptions.RANGED_MAX_DISTANCE_HIGH));
		assertEquals(1.1, config.get(ConfigOptions.RANGED_KITE_SPEED));
		assertEquals(List.of(2, 3), config.get(ConfigOptions.KITING_LEVELS));
		assertEquals(20, config.get(ConfigOptions.KITING_CHECK_TICKS));
		assertEquals(16, config.get(ConfigOptions.MAX_AFFECTED_ARCHERS));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writeKiting(String json) throws Exception {
		Files.writeString(file(), "{\"kiting\": " + json + "}", StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validKitingValuesAreAccepted() throws Exception {
		Path file = writeKiting("{\"enabled\": true, \"rangedMinDistance\": 2, \"rangedMaxDistance\": 6,"
				+ " \"rangedMaxDistanceHigh\": 9, \"rangedKiteSpeed\": 1.5, \"kitingLevels\": [3, 4],"
				+ " \"kitingCheckTicks\": 5, \"maxAffectedArchers\": 4}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertTrue(result.config().get(ConfigOptions.KITING_ENABLED));
		assertEquals(2, result.config().get(ConfigOptions.RANGED_MIN_DISTANCE));
		assertEquals(6, result.config().get(ConfigOptions.RANGED_MAX_DISTANCE));
		assertEquals(9, result.config().get(ConfigOptions.RANGED_MAX_DISTANCE_HIGH));
		assertEquals(1.5, result.config().get(ConfigOptions.RANGED_KITE_SPEED));
		assertEquals(List.of(3, 4), result.config().get(ConfigOptions.KITING_LEVELS));
		assertEquals(5, result.config().get(ConfigOptions.KITING_CHECK_TICKS));
		assertEquals(4, result.config().get(ConfigOptions.MAX_AFFECTED_ARCHERS));
	}

	@ParameterizedTest(name = "clamps kiting value {0} to the nearest limit")
	@ValueSource(strings = {"rangedMinDistance|0|1", "rangedMinDistance|65|64", "rangedMaxDistance|0|1",
			"rangedMaxDistance|65|64", "rangedMaxDistanceHigh|0|1", "rangedMaxDistanceHigh|65|64",
			"rangedKiteSpeed|0.4|0.5", "rangedKiteSpeed|3.1|3.0", "kitingCheckTicks|1|2", "kitingCheckTicks|201|200",
			"maxAffectedArchers|0|1", "maxAffectedArchers|129|128"})
	void outOfRangeKitingValuesAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double expected = Double.parseDouble(parts[2]);
		Path file = writeKiting("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("kiting." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "rangedMinDistance" -> result.config().get(ConfigOptions.RANGED_MIN_DISTANCE);
			case "rangedMaxDistance" -> result.config().get(ConfigOptions.RANGED_MAX_DISTANCE);
			case "rangedMaxDistanceHigh" -> result.config().get(ConfigOptions.RANGED_MAX_DISTANCE_HIGH);
			case "rangedKiteSpeed" -> result.config().get(ConfigOptions.RANGED_KITE_SPEED);
			case "kitingCheckTicks" -> result.config().get(ConfigOptions.KITING_CHECK_TICKS);
			case "maxAffectedArchers" -> result.config().get(ConfigOptions.MAX_AFFECTED_ARCHERS);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
		assertEquals(expected, Double.parseDouble(correction.usedValue()), 1.0e-9);
	}

	@ParameterizedTest(name = "invalid kitingLevels {0} falls back to [2, 3]")
	@ValueSource(strings = {"[3, 2]", "[2, 2]", "[2]", "[2, 3, 4]", "[]", "[0, 3]", "[2, 5]", "[2, \"3\"]", "3", "null"})
	void invalidKitingLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writeKiting("{\"kitingLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("kiting.kitingLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(2, 3), result.config().get(ConfigOptions.KITING_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeKiting("{\"enabled\": \"true\", \"rangedMinDistance\": \"4\", \"rangedKiteSpeed\": \"fast\","
				+ " \"kitingLevels\": [2, 3]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(3, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.KITING_ENABLED));
		assertEquals(4, result.config().get(ConfigOptions.RANGED_MIN_DISTANCE));
		assertEquals(1.1, result.config().get(ConfigOptions.RANGED_KITE_SPEED));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptionsAndKeepsMaximumsAtOrAboveTheMinimum() throws Exception {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		KitingTuning tuning = KitingTuning.from(defaults);

		assertFalse(tuning.enabled());
		assertEquals(4, tuning.minDistance());
		assertEquals(12, tuning.maxDistance());
		assertEquals(16, tuning.maxDistanceHigh());
		assertEquals(12, tuning.maxDistanceFor(2));
		assertEquals(16, tuning.maxDistanceFor(3));
		assertEquals(1.1, tuning.speed());
		assertEquals(2, tuning.baseLevel());
		assertEquals(3, tuning.highLevel());
		assertEquals(20, tuning.checkTicks());
		assertEquals(16, tuning.maxAffectedArchers());

		Path file = writeKiting("{\"rangedMinDistance\": 20, \"rangedMaxDistance\": 4, \"rangedMaxDistanceHigh\": 4}");
		LoadResult loaded = ConfigLoader.load(file, ConfigOptions.SCHEMA);
		assertEquals(0, loaded.config().correctionCount(), "each value is inside its own option range");
		KitingTuning safe = KitingTuning.from(loaded.config());
		assertEquals(20, safe.minDistance());
		assertEquals(20, safe.maxDistance(), "a maximum below the minimum is raised to the minimum");
		assertEquals(20, safe.maxDistanceHigh(), "a high maximum below the minimum is raised to the minimum");
	}
}
