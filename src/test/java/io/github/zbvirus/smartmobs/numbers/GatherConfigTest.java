package io.github.zbvirus.smartmobs.numbers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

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
 * The gathering options in the numbers group of the config schema: their defaults, ranges,
 * list rule and tuning, read through the loader without a server.
 */
class GatherConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	private Path writeNumbers(String json) throws Exception {
		String text = "{\"numbers\": " + json + "}";
		Files.writeString(file(), text, StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void theDefaultFileHasTheGatherDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		assertEquals(0, config.correctionCount());
		assertTrue(config.get(ConfigOptions.NUMBERS_GATHER_ENABLED));
		assertEquals(List.of(2, 4), config.get(ConfigOptions.NUMBERS_GATHER_LEVELS));
		assertEquals(12, config.get(ConfigOptions.NUMBERS_GATHER_RADIUS));
		assertEquals(3, config.get(ConfigOptions.NUMBERS_GATHER_GROUP_SIZE));
		assertEquals(4, config.get(ConfigOptions.NUMBERS_GATHER_GROUP_SIZE_HIGH));
		assertEquals(2, config.get(ConfigOptions.NUMBERS_GATHER_LEADER_BONUS));
		assertEquals(80, config.get(ConfigOptions.NUMBERS_GATHER_WAIT_TICKS));
		assertEquals(120, config.get(ConfigOptions.NUMBERS_GATHER_WAIT_TICKS_HIGH));
		assertEquals(6, config.get(ConfigOptions.NUMBERS_HOLD_DISTANCE));
	}

	@Test
	void validGatherValuesAreAccepted() throws Exception {
		Path file = writeNumbers("{\"numbersGatherEnabled\": false, \"numbersGatherLevels\": [1, 3],"
				+ " \"numbersGatherRadius\": 8, \"numbersGatherGroupSize\": 2, \"numbersGatherGroupSizeHigh\": 6,"
				+ " \"numbersGatherLeaderBonus\": 0, \"numbersGatherWaitTicks\": 20,"
				+ " \"numbersGatherWaitTicksHigh\": 400, \"numbersHoldDistance\": 3}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.NUMBERS_GATHER_ENABLED));
		assertEquals(List.of(1, 3), result.config().get(ConfigOptions.NUMBERS_GATHER_LEVELS));
		assertEquals(8, result.config().get(ConfigOptions.NUMBERS_GATHER_RADIUS));
		assertEquals(2, result.config().get(ConfigOptions.NUMBERS_GATHER_GROUP_SIZE));
		assertEquals(6, result.config().get(ConfigOptions.NUMBERS_GATHER_GROUP_SIZE_HIGH));
		assertEquals(0, result.config().get(ConfigOptions.NUMBERS_GATHER_LEADER_BONUS));
		assertEquals(20, result.config().get(ConfigOptions.NUMBERS_GATHER_WAIT_TICKS));
		assertEquals(400, result.config().get(ConfigOptions.NUMBERS_GATHER_WAIT_TICKS_HIGH));
		assertEquals(3, result.config().get(ConfigOptions.NUMBERS_HOLD_DISTANCE));
	}

	@ParameterizedTest(name = "clamps gather value {0} to the nearest limit")
	@ValueSource(strings = {"numbersGatherRadius|0|1", "numbersGatherRadius|65|64",
			"numbersGatherGroupSize|1|2", "numbersGatherGroupSize|13|12",
			"numbersGatherGroupSizeHigh|1|2", "numbersGatherGroupSizeHigh|13|12",
			"numbersGatherLeaderBonus|-1|0", "numbersGatherLeaderBonus|9|8",
			"numbersGatherWaitTicks|19|20", "numbersGatherWaitTicks|401|400",
			"numbersGatherWaitTicksHigh|19|20", "numbersGatherWaitTicksHigh|401|400",
			"numbersHoldDistance|2|3", "numbersHoldDistance|17|16"})
	void outOfRangeGatherValuesAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double expected = Double.parseDouble(parts[2]);
		Path file = writeNumbers("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("numbers." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "numbersGatherRadius" -> result.config().get(ConfigOptions.NUMBERS_GATHER_RADIUS);
			case "numbersGatherGroupSize" -> result.config().get(ConfigOptions.NUMBERS_GATHER_GROUP_SIZE);
			case "numbersGatherGroupSizeHigh" -> result.config().get(ConfigOptions.NUMBERS_GATHER_GROUP_SIZE_HIGH);
			case "numbersGatherLeaderBonus" -> result.config().get(ConfigOptions.NUMBERS_GATHER_LEADER_BONUS);
			case "numbersGatherWaitTicks" -> result.config().get(ConfigOptions.NUMBERS_GATHER_WAIT_TICKS);
			case "numbersGatherWaitTicksHigh" -> result.config().get(ConfigOptions.NUMBERS_GATHER_WAIT_TICKS_HIGH);
			case "numbersHoldDistance" -> result.config().get(ConfigOptions.NUMBERS_HOLD_DISTANCE);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
		assertEquals(expected, Double.parseDouble(correction.usedValue()), 1.0e-9);
	}

	@ParameterizedTest(name = "invalid numbersGatherLevels {0} falls back to [2, 4]")
	@ValueSource(strings = {"[4, 2]", "[2, 2]", "[2]", "[2, 3, 4]", "[]", "[0, 4]", "[2, 5]", "[2, \"4\"]", "2", "null"})
	void invalidGatherLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writeNumbers("{\"numbersGatherLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("numbers.numbersGatherLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(2, 4), result.config().get(ConfigOptions.NUMBERS_GATHER_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeNumbers("{\"numbersGatherEnabled\": \"true\", \"numbersHoldDistance\": \"6\"}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(2, result.config().correctionCount());
		assertTrue(result.config().get(ConfigOptions.NUMBERS_GATHER_ENABLED));
		assertEquals(6, result.config().get(ConfigOptions.NUMBERS_HOLD_DISTANCE));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theGatherTuningReadsTheOptionsAndRevengeSkippedTypes() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		GatherTuning tuning = GatherTuning.from(defaults);

		assertTrue(tuning.enabled());
		assertEquals(List.of(2, 4), tuning.levels());
		assertEquals(2, tuning.baseLevel());
		assertEquals(4, tuning.highLevel());
		assertTrue(tuning.activeAt(2));
		assertFalse(tuning.activeAt(1));
		assertEquals(12, tuning.radius());
		assertEquals(3, tuning.groupSize());
		assertEquals(4, tuning.groupSizeHigh());
		assertEquals(2, tuning.leaderBonus());
		assertEquals(80, tuning.waitTicks());
		assertEquals(120, tuning.waitTicksHigh());
		assertEquals(6, tuning.holdDistance());
		assertTrue(tuning.isSkipped("minecraft:wither"));
		assertTrue(tuning.isSkipped("minecraft:warden"));
		assertTrue(tuning.isSkipped("minecraft:zombified_piglin"));
	}
}
