package io.github.zbvirus.smartmobs.cover;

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
 * The advancing-under-cover options in the config schema: their defaults, ranges and list
 * rule, read through the loader without a server.
 */
class CoverConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheCoverApproachGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject group = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("coverApproach");
		assertNotNull(group, "the default file should have a coverApproach group");
		assertFalse(config.get(ConfigOptions.COVER_APPROACH_ENABLED), "cover approach is off by default");
		assertEquals(8, config.get(ConfigOptions.COVER_SEARCH_RADIUS));
		assertEquals(12, config.get(ConfigOptions.COVER_SEARCH_RADIUS_HIGH));
		assertEquals(4, config.get(ConfigOptions.COVER_MIN_DISTANCE));
		assertEquals(12, config.get(ConfigOptions.COVER_MAX_DETOUR));
		assertEquals(1.1, config.get(ConfigOptions.COVER_SPEED));
		assertEquals(List.of(2, 4), config.get(ConfigOptions.COVER_LEVELS));
		assertEquals(20, config.get(ConfigOptions.COVER_CHECK_TICKS));
		assertEquals(24, config.get(ConfigOptions.COVER_QUERY_RADIUS));
		assertEquals(40, config.get(ConfigOptions.COVER_STALL_TICKS));
		assertEquals(100, config.get(ConfigOptions.COVER_COOLDOWN_TICKS));
		assertEquals(16, config.get(ConfigOptions.MAX_AFFECTED_COVER_MONSTERS));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writeCover(String json) throws Exception {
		Files.writeString(file(), "{\"coverApproach\": " + json + "}", StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validCoverValuesAreAccepted() throws Exception {
		Path file = writeCover("{\"enabled\": true, \"coverSearchRadius\": 6, \"coverSearchRadiusHigh\": 10,"
				+ " \"coverMinDistance\": 3, \"coverMaxDetour\": 5, \"coverSpeed\": 1.5, \"coverLevels\": [2, 3],"
				+ " \"coverCheckTicks\": 5, \"coverQueryRadius\": 16, \"coverStallTicks\": 20,"
				+ " \"coverCooldownTicks\": 40, \"maxAffectedMonsters\": 4}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertTrue(result.config().get(ConfigOptions.COVER_APPROACH_ENABLED));
		assertEquals(6, result.config().get(ConfigOptions.COVER_SEARCH_RADIUS));
		assertEquals(10, result.config().get(ConfigOptions.COVER_SEARCH_RADIUS_HIGH));
		assertEquals(3, result.config().get(ConfigOptions.COVER_MIN_DISTANCE));
		assertEquals(5, result.config().get(ConfigOptions.COVER_MAX_DETOUR));
		assertEquals(1.5, result.config().get(ConfigOptions.COVER_SPEED));
		assertEquals(List.of(2, 3), result.config().get(ConfigOptions.COVER_LEVELS));
		assertEquals(5, result.config().get(ConfigOptions.COVER_CHECK_TICKS));
		assertEquals(16, result.config().get(ConfigOptions.COVER_QUERY_RADIUS));
		assertEquals(20, result.config().get(ConfigOptions.COVER_STALL_TICKS));
		assertEquals(40, result.config().get(ConfigOptions.COVER_COOLDOWN_TICKS));
		assertEquals(4, result.config().get(ConfigOptions.MAX_AFFECTED_COVER_MONSTERS));
	}

	@ParameterizedTest(name = "clamps cover value {0} to the nearest limit")
	@ValueSource(strings = {"coverSearchRadius|0|1", "coverSearchRadius|65|64", "coverSearchRadiusHigh|0|1",
			"coverSearchRadiusHigh|65|64", "coverMinDistance|0|1", "coverMinDistance|65|64", "coverMaxDetour|-1|0",
			"coverMaxDetour|65|64", "coverSpeed|0.4|0.5", "coverSpeed|3.1|3.0", "coverCheckTicks|1|2",
			"coverCheckTicks|201|200", "coverQueryRadius|0|1", "coverQueryRadius|65|64", "coverStallTicks|0|1",
			"coverStallTicks|1201|1200", "coverCooldownTicks|-1|0", "coverCooldownTicks|1201|1200",
			"maxAffectedMonsters|0|1", "maxAffectedMonsters|129|128"})
	void outOfRangeCoverValuesAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double expected = Double.parseDouble(parts[2]);
		Path file = writeCover("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("coverApproach." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "coverSearchRadius" -> result.config().get(ConfigOptions.COVER_SEARCH_RADIUS);
			case "coverSearchRadiusHigh" -> result.config().get(ConfigOptions.COVER_SEARCH_RADIUS_HIGH);
			case "coverMinDistance" -> result.config().get(ConfigOptions.COVER_MIN_DISTANCE);
			case "coverMaxDetour" -> result.config().get(ConfigOptions.COVER_MAX_DETOUR);
			case "coverSpeed" -> result.config().get(ConfigOptions.COVER_SPEED);
			case "coverCheckTicks" -> result.config().get(ConfigOptions.COVER_CHECK_TICKS);
			case "coverQueryRadius" -> result.config().get(ConfigOptions.COVER_QUERY_RADIUS);
			case "coverStallTicks" -> result.config().get(ConfigOptions.COVER_STALL_TICKS);
			case "coverCooldownTicks" -> result.config().get(ConfigOptions.COVER_COOLDOWN_TICKS);
			case "maxAffectedMonsters" -> result.config().get(ConfigOptions.MAX_AFFECTED_COVER_MONSTERS);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
		assertEquals(expected, Double.parseDouble(correction.usedValue()), 1.0e-9);
	}

	@ParameterizedTest(name = "invalid coverLevels {0} falls back to [2, 4]")
	@ValueSource(strings = {"[4, 2]", "[2, 2]", "[2]", "[2, 3, 4]", "[]", "[0, 4]", "[2, 5]", "[2, \"4\"]", "2", "null"})
	void invalidCoverLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writeCover("{\"coverLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("coverApproach.coverLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(2, 4), result.config().get(ConfigOptions.COVER_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeCover("{\"enabled\": \"true\", \"coverSearchRadius\": \"8\", \"coverSpeed\": \"fast\","
				+ " \"coverLevels\": [2, 4]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(3, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.COVER_APPROACH_ENABLED));
		assertEquals(8, result.config().get(ConfigOptions.COVER_SEARCH_RADIUS));
		assertEquals(1.1, result.config().get(ConfigOptions.COVER_SPEED));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptionsAndRevengeSkippedTypes() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		CoverTuning tuning = CoverTuning.from(defaults);

		assertFalse(tuning.enabled());
		assertEquals(8, tuning.searchRadius());
		assertEquals(12, tuning.searchRadiusHigh());
		assertEquals(4, tuning.minDistance());
		assertEquals(12, tuning.maxDetour());
		assertEquals(1.1, tuning.speed());
		assertEquals(List.of(2, 4), tuning.levels());
		assertEquals(20, tuning.checkTicks());
		assertEquals(24, tuning.queryRadius());
		assertEquals(40, tuning.stallTicks());
		assertEquals(100, tuning.cooldownTicks());
		assertEquals(16, tuning.maxAffectedMonsters());
		assertEquals(2, tuning.baseLevel());
		assertEquals(4, tuning.highLevel());
		assertEquals(8, tuning.radiusFor(2));
		assertEquals(8, tuning.radiusFor(3));
		assertEquals(12, tuning.radiusFor(4));
		assertTrue(tuning.isSkipped("minecraft:wither"));
		assertTrue(tuning.isSkipped("minecraft:warden"));
		assertTrue(tuning.isSkipped("minecraft:zombified_piglin"));
		assertFalse(tuning.isSkipped("minecraft:zombie"));
	}
}
