package io.github.zbvirus.smartmobs.flank;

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
 * The flanking options in the config schema: their defaults, ranges, list rule and the
 * tuning read through the loader without a server.
 */
class FlankConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheFlankGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject flank = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("flank");
		assertNotNull(flank, "the default file should have a flank group");
		assertTrue(config.get(ConfigOptions.FLANK_ENABLED));
		assertEquals(16, config.get(ConfigOptions.FLANK_LEADER_RADIUS));
		assertEquals(24, config.get(ConfigOptions.FLANK_LEADER_RADIUS_HIGH));
		assertEquals(12, config.get(ConfigOptions.FLANK_RADIUS));
		assertEquals(180.0, config.get(ConfigOptions.FLANK_ANGLE_SPREAD));
		assertEquals(6, config.get(ConfigOptions.FLANK_MAX_FLANKERS));
		assertEquals(8, config.get(ConfigOptions.FLANK_MAX_FLANKERS_HIGH));
		assertEquals(1.1, config.get(ConfigOptions.FLANK_SPEED));
		assertEquals(List.of(2, 3), config.get(ConfigOptions.FLANK_LEVELS));
		assertEquals(20, config.get(ConfigOptions.FLANK_CHECK_TICKS));
		assertEquals(24, config.get(ConfigOptions.FLANK_QUERY_RADIUS));
		assertEquals(16, config.get(ConfigOptions.FLANK_MAX_AFFECTED_MONSTERS));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writeFlank(String json) throws Exception {
		Files.writeString(file(), "{\"flank\": " + json + "}", StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validFlankValuesAreAccepted() throws Exception {
		Path file = writeFlank("{\"enabled\": false, \"flankLeaderRadius\": 5, \"flankLeaderRadiusHigh\": 30,"
				+ " \"flankRadius\": 8, \"flankAngleSpread\": 90.5, \"maxFlankers\": 2, \"maxFlankersHigh\": 4,"
				+ " \"flankSpeed\": 1.5, \"flankLevels\": [1, 4], \"flankCheckTicks\": 2,"
				+ " \"flankQueryRadius\": 10, \"maxAffectedMonsters\": 1}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.FLANK_ENABLED));
		assertEquals(5, result.config().get(ConfigOptions.FLANK_LEADER_RADIUS));
		assertEquals(30, result.config().get(ConfigOptions.FLANK_LEADER_RADIUS_HIGH));
		assertEquals(8, result.config().get(ConfigOptions.FLANK_RADIUS));
		assertEquals(90.5, result.config().get(ConfigOptions.FLANK_ANGLE_SPREAD));
		assertEquals(2, result.config().get(ConfigOptions.FLANK_MAX_FLANKERS));
		assertEquals(4, result.config().get(ConfigOptions.FLANK_MAX_FLANKERS_HIGH));
		assertEquals(1.5, result.config().get(ConfigOptions.FLANK_SPEED));
		assertEquals(List.of(1, 4), result.config().get(ConfigOptions.FLANK_LEVELS));
		assertEquals(2, result.config().get(ConfigOptions.FLANK_CHECK_TICKS));
		assertEquals(10, result.config().get(ConfigOptions.FLANK_QUERY_RADIUS));
		assertEquals(1, result.config().get(ConfigOptions.FLANK_MAX_AFFECTED_MONSTERS));
	}

	@ParameterizedTest(name = "clamps flank value {0} to the nearest limit")
	@ValueSource(strings = {"flankLeaderRadius|0|1", "flankLeaderRadius|65|64", "flankLeaderRadiusHigh|0|1",
			"flankLeaderRadiusHigh|65|64", "flankRadius|0|1", "flankRadius|65|64", "flankAngleSpread|-0.1|0.0",
			"flankAngleSpread|361|360", "maxFlankers|0|1", "maxFlankers|17|16", "maxFlankersHigh|0|1",
			"maxFlankersHigh|17|16", "flankSpeed|0.4|0.5", "flankSpeed|3.1|3.0", "flankCheckTicks|1|2",
			"flankCheckTicks|201|200", "flankQueryRadius|0|1", "flankQueryRadius|65|64", "maxAffectedMonsters|0|1",
			"maxAffectedMonsters|129|128"})
	void outOfRangeFlankValuesAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double expected = Double.parseDouble(parts[2]);
		Path file = writeFlank("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("flank." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "flankLeaderRadius" -> result.config().get(ConfigOptions.FLANK_LEADER_RADIUS);
			case "flankLeaderRadiusHigh" -> result.config().get(ConfigOptions.FLANK_LEADER_RADIUS_HIGH);
			case "flankRadius" -> result.config().get(ConfigOptions.FLANK_RADIUS);
			case "flankAngleSpread" -> result.config().get(ConfigOptions.FLANK_ANGLE_SPREAD);
			case "maxFlankers" -> result.config().get(ConfigOptions.FLANK_MAX_FLANKERS);
			case "maxFlankersHigh" -> result.config().get(ConfigOptions.FLANK_MAX_FLANKERS_HIGH);
			case "flankSpeed" -> result.config().get(ConfigOptions.FLANK_SPEED);
			case "flankCheckTicks" -> result.config().get(ConfigOptions.FLANK_CHECK_TICKS);
			case "flankQueryRadius" -> result.config().get(ConfigOptions.FLANK_QUERY_RADIUS);
			case "maxAffectedMonsters" -> result.config().get(ConfigOptions.FLANK_MAX_AFFECTED_MONSTERS);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
		assertEquals(expected, Double.parseDouble(correction.usedValue()), 1.0e-9);
	}

	@ParameterizedTest(name = "invalid flankLevels {0} falls back to [2, 3]")
	@ValueSource(strings = {"[3, 2]", "[2, 2]", "[2]", "[2, 3, 4]", "[]", "[0, 3]", "[2, 5]", "[2, \"3\"]", "3", "null"})
	void invalidFlankLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writeFlank("{\"flankLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("flank.flankLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(2, 3), result.config().get(ConfigOptions.FLANK_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeFlank("{\"enabled\": \"true\", \"flankLeaderRadius\": \"16\", \"flankSpeed\": \"fast\","
				+ " \"flankLevels\": [2, 3]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(3, result.config().correctionCount());
		assertTrue(result.config().get(ConfigOptions.FLANK_ENABLED));
		assertEquals(16, result.config().get(ConfigOptions.FLANK_LEADER_RADIUS));
		assertEquals(1.1, result.config().get(ConfigOptions.FLANK_SPEED));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptionsAndRevengeSkippedTypes() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		FlankTuning tuning = FlankTuning.from(defaults);

		assertTrue(tuning.enabled());
		assertEquals(16, tuning.leaderRadiusFor(2));
		assertEquals(24, tuning.leaderRadiusFor(3));
		assertEquals(12, tuning.flankRadius());
		assertEquals(180.0, tuning.angleSpread());
		assertEquals(6, tuning.maxFlankersFor(2));
		assertEquals(8, tuning.maxFlankersFor(3));
		assertEquals(1.1, tuning.speed());
		assertEquals(List.of(2, 3), tuning.levels());
		assertEquals(20, tuning.checkTicks());
		assertEquals(24, tuning.queryRadius());
		assertEquals(16, tuning.maxAffectedMonsters());
		assertTrue(tuning.isSkipped("minecraft:wither"));
		assertTrue(tuning.isSkipped("minecraft:warden"));
		assertTrue(tuning.isSkipped("minecraft:zombified_piglin"));
	}
}
