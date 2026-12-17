package io.github.zbvirus.smartmobs.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
 * The search options in the config schema: their defaults, ranges and list rule, read
 * through the loader without a server.
 */
class SearchConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheSearchGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject search = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("search");
		assertTrue(search != null, "the default file should have a search group");
		assertTrue(config.get(ConfigOptions.SEARCH_ENABLED));
		assertEquals(30, config.get(ConfigOptions.SEARCH_MEMORY_SECONDS));
		assertEquals(100, config.get(ConfigOptions.SEARCH_DURATION_TICKS));
		assertEquals(200, config.get(ConfigOptions.SEARCH_DURATION_TICKS_HIGH));
		assertEquals(8, config.get(ConfigOptions.SEARCH_RADIUS));
		assertEquals(12, config.get(ConfigOptions.SEARCH_RADIUS_HIGH));
		assertEquals(1.0, config.get(ConfigOptions.SEARCH_SPEED));
		assertEquals(List.of(2, 4), config.get(ConfigOptions.SEARCH_LEVELS));
		assertTrue(config.get(ConfigOptions.SEARCH_REQUIRES_LINE_OF_SIGHT));
		assertTrue(config.get(ConfigOptions.SEARCH_ATTACK_POSITION));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writeSearch(String json) throws Exception {
		String text = "{\"search\": " + json + "}";
		Files.writeString(file(), text, StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validSearchValuesAreAccepted() throws Exception {
		Path file = writeSearch("{\"enabled\": false, \"searchMemorySeconds\": 5, \"searchDurationTicks\": 20,"
				+ " \"searchDurationTicksHigh\": 40, \"searchRadius\": 2, \"searchRadiusHigh\": 4,"
				+ " \"searchSpeed\": 1.5, \"searchLevels\": [1, 3], \"searchRequiresLineOfSight\": false,"
				+ " \"searchAttackPosition\": false}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertEquals(false, result.config().get(ConfigOptions.SEARCH_ENABLED));
		assertEquals(5, result.config().get(ConfigOptions.SEARCH_MEMORY_SECONDS));
		assertEquals(20, result.config().get(ConfigOptions.SEARCH_DURATION_TICKS));
		assertEquals(40, result.config().get(ConfigOptions.SEARCH_DURATION_TICKS_HIGH));
		assertEquals(2, result.config().get(ConfigOptions.SEARCH_RADIUS));
		assertEquals(4, result.config().get(ConfigOptions.SEARCH_RADIUS_HIGH));
		assertEquals(1.5, result.config().get(ConfigOptions.SEARCH_SPEED));
		assertEquals(List.of(1, 3), result.config().get(ConfigOptions.SEARCH_LEVELS));
		assertEquals(false, result.config().get(ConfigOptions.SEARCH_REQUIRES_LINE_OF_SIGHT));
		assertEquals(false, result.config().get(ConfigOptions.SEARCH_ATTACK_POSITION));
	}

	@ParameterizedTest(name = "clamps search value {0} to the nearest limit")
	@ValueSource(strings = {"searchMemorySeconds|0|1", "searchMemorySeconds|301|300",
			"searchDurationTicks|0|1", "searchDurationTicks|1201|1200",
			"searchDurationTicksHigh|0|1", "searchDurationTicksHigh|1201|1200",
			"searchRadius|0|1", "searchRadius|65|64", "searchRadiusHigh|0|1", "searchRadiusHigh|65|64",
			"searchSpeed|0.4|0.5", "searchSpeed|3.1|3.0"})
	void outOfRangeSearchNumbersAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double written = Double.parseDouble(parts[1]);
		double expected = Double.parseDouble(parts[2]);
		Path file = writeSearch("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("search." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "searchMemorySeconds" -> result.config().get(ConfigOptions.SEARCH_MEMORY_SECONDS);
			case "searchDurationTicks" -> result.config().get(ConfigOptions.SEARCH_DURATION_TICKS);
			case "searchDurationTicksHigh" -> result.config().get(ConfigOptions.SEARCH_DURATION_TICKS_HIGH);
			case "searchRadius" -> result.config().get(ConfigOptions.SEARCH_RADIUS);
			case "searchRadiusHigh" -> result.config().get(ConfigOptions.SEARCH_RADIUS_HIGH);
			case "searchSpeed" -> result.config().get(ConfigOptions.SEARCH_SPEED);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
	}

	@ParameterizedTest(name = "invalid searchLevels {0} falls back to [2, 4]")
	@ValueSource(strings = {"[4, 2]", "[2, 2]", "[2]", "[2, 4, 4]", "[]", "[0, 4]", "[2, 5]", "[2, \"4\"]", "2", "null"})
	void invalidSearchLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writeSearch("{\"searchLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("search.searchLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(2, 4), result.config().get(ConfigOptions.SEARCH_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeSearch("{\"enabled\": \"true\", \"searchMemorySeconds\": \"30\", \"searchRadius\": 4.5,"
				+ " \"searchRequiresLineOfSight\": 1, \"searchLevels\": [2, 4]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(4, result.config().correctionCount());
		assertEquals(true, result.config().get(ConfigOptions.SEARCH_ENABLED));
		assertEquals(30, result.config().get(ConfigOptions.SEARCH_MEMORY_SECONDS));
		assertEquals(8, result.config().get(ConfigOptions.SEARCH_RADIUS));
		assertEquals(true, result.config().get(ConfigOptions.SEARCH_REQUIRES_LINE_OF_SIGHT));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptionsAndRevengeSkippedTypes() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		SearchTuning tuning = SearchTuning.from(defaults);

		assertTrue(tuning.enabled());
		assertEquals(600, tuning.memoryTicks(), "30 seconds");
		assertEquals(100, tuning.durationTicksFor(2));
		assertEquals(100, tuning.durationTicksFor(3));
		assertEquals(200, tuning.durationTicksFor(4));
		assertEquals(8, tuning.radiusFor(2));
		assertEquals(12, tuning.radiusFor(4));
		assertEquals(1.0, tuning.speed());
		assertEquals(List.of(2, 4), tuning.levels());
		assertTrue(tuning.requiresLineOfSight());
		assertTrue(tuning.attackPosition());
		assertTrue(tuning.isSkipped("minecraft:wither"));
		assertTrue(tuning.isSkipped("minecraft:warden"));
		assertTrue(tuning.isSkipped("minecraft:zombified_piglin"));
	}
}
