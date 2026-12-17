package io.github.zbvirus.smartmobs.numbers;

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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.config.ConfigLoader.LoadResult;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.Correction;
import io.github.zbvirus.smartmobs.config.Correction.Reason;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The numbers options in the config schema: their defaults, ranges and list rule, read
 * through the loader without a server.
 */
class NumbersConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheNumbersGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject numbers = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("numbers");
		assertTrue(numbers != null, "the default file should have a numbers group");
		assertTrue(config.get(ConfigOptions.NUMBERS_ENABLED));
		assertEquals(12, config.get(ConfigOptions.NUMBERS_RADIUS));
		assertEquals(2, config.get(ConfigOptions.NUMBERS_ADVANTAGE));
		assertEquals(1, config.get(ConfigOptions.NUMBERS_ADVANTAGE_HIGH));
		assertEquals(List.of(2, 3), config.get(ConfigOptions.NUMBERS_LEVELS));
		assertEquals(60, config.get(ConfigOptions.NUMBERS_BACKOFF_TICKS));
		assertEquals(10, config.get(ConfigOptions.NUMBERS_BACKOFF_DISTANCE));
		assertEquals(1.1, config.get(ConfigOptions.NUMBERS_BACKOFF_SPEED));
		assertEquals(100, config.get(ConfigOptions.NUMBERS_COOLDOWN_TICKS));
		assertEquals(20, config.get(ConfigOptions.NUMBERS_CHECK_TICKS));
		assertEquals(16, config.get(ConfigOptions.MAX_AFFECTED_MOBS));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writeNumbers(String json) throws Exception {
		String text = "{\"numbers\": " + json + "}";
		Files.writeString(file(), text, StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validNumbersValuesAreAccepted() throws Exception {
		Path file = writeNumbers("{\"enabled\": false, \"numbersRadius\": 5, \"numbersAdvantage\": 0,"
				+ " \"numbersAdvantageHigh\": 3, \"numbersLevels\": [1, 4], \"numbersBackoffTicks\": 10,"
				+ " \"numbersBackoffDistance\": 4, \"numbersBackoffSpeed\": 1.5, \"numbersCooldownTicks\": 0,"
				+ " \"numbersCheckTicks\": 2, \"maxAffectedMobs\": 1}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.NUMBERS_ENABLED));
		assertEquals(5, result.config().get(ConfigOptions.NUMBERS_RADIUS));
		assertEquals(0, result.config().get(ConfigOptions.NUMBERS_ADVANTAGE));
		assertEquals(3, result.config().get(ConfigOptions.NUMBERS_ADVANTAGE_HIGH));
		assertEquals(List.of(1, 4), result.config().get(ConfigOptions.NUMBERS_LEVELS));
		assertEquals(10, result.config().get(ConfigOptions.NUMBERS_BACKOFF_TICKS));
		assertEquals(4, result.config().get(ConfigOptions.NUMBERS_BACKOFF_DISTANCE));
		assertEquals(1.5, result.config().get(ConfigOptions.NUMBERS_BACKOFF_SPEED));
		assertEquals(0, result.config().get(ConfigOptions.NUMBERS_COOLDOWN_TICKS));
		assertEquals(2, result.config().get(ConfigOptions.NUMBERS_CHECK_TICKS));
		assertEquals(1, result.config().get(ConfigOptions.MAX_AFFECTED_MOBS));
	}

	@ParameterizedTest(name = "clamps numbers value {0} to the nearest limit")
	@ValueSource(strings = {"numbersRadius|0|1", "numbersRadius|65|64", "numbersAdvantage|-1|0",
			"numbersAdvantage|17|16", "numbersAdvantageHigh|-1|0", "numbersAdvantageHigh|17|16",
			"numbersBackoffTicks|0|1", "numbersBackoffTicks|1201|1200", "numbersBackoffDistance|0|1",
			"numbersBackoffDistance|65|64", "numbersBackoffSpeed|0.4|0.5", "numbersBackoffSpeed|3.1|3.0",
			"numbersCooldownTicks|-1|0", "numbersCooldownTicks|1201|1200", "numbersCheckTicks|1|2",
			"numbersCheckTicks|201|200", "maxAffectedMobs|0|1", "maxAffectedMobs|129|128"})
	void outOfRangeNumbersValuesAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double written = Double.parseDouble(parts[1]);
		double expected = Double.parseDouble(parts[2]);
		Path file = writeNumbers("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("numbers." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "numbersRadius" -> result.config().get(ConfigOptions.NUMBERS_RADIUS);
			case "numbersAdvantage" -> result.config().get(ConfigOptions.NUMBERS_ADVANTAGE);
			case "numbersAdvantageHigh" -> result.config().get(ConfigOptions.NUMBERS_ADVANTAGE_HIGH);
			case "numbersBackoffTicks" -> result.config().get(ConfigOptions.NUMBERS_BACKOFF_TICKS);
			case "numbersBackoffDistance" -> result.config().get(ConfigOptions.NUMBERS_BACKOFF_DISTANCE);
			case "numbersBackoffSpeed" -> result.config().get(ConfigOptions.NUMBERS_BACKOFF_SPEED);
			case "numbersCooldownTicks" -> result.config().get(ConfigOptions.NUMBERS_COOLDOWN_TICKS);
			case "numbersCheckTicks" -> result.config().get(ConfigOptions.NUMBERS_CHECK_TICKS);
			case "maxAffectedMobs" -> result.config().get(ConfigOptions.MAX_AFFECTED_MOBS);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
		assertEquals(expected, Double.parseDouble(correction.usedValue()), 1.0e-9);
	}

	@ParameterizedTest(name = "invalid numbersLevels {0} falls back to [2, 3]")
	@ValueSource(strings = {"[3, 2]", "[2, 2]", "[2]", "[2, 3, 4]", "[]", "[0, 3]", "[2, 5]", "[2, \"3\"]", "3", "null"})
	void invalidNumbersLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writeNumbers("{\"numbersLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("numbers.numbersLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(2, 3), result.config().get(ConfigOptions.NUMBERS_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeNumbers("{\"enabled\": \"true\", \"numbersRadius\": \"12\", \"numbersBackoffSpeed\": \"fast\","
				+ " \"numbersLevels\": [2, 3]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(3, result.config().correctionCount());
		assertEquals(true, result.config().get(ConfigOptions.NUMBERS_ENABLED));
		assertEquals(12, result.config().get(ConfigOptions.NUMBERS_RADIUS));
		assertEquals(1.1, result.config().get(ConfigOptions.NUMBERS_BACKOFF_SPEED));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptionsAndRevengeSkippedTypes() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		NumbersTuning tuning = NumbersTuning.from(defaults);

		assertTrue(tuning.enabled());
		assertEquals(12, tuning.radius());
		assertEquals(2, tuning.advantageFor(2));
		assertEquals(1, tuning.advantageFor(3));
		assertEquals(1, tuning.advantageFor(4));
		assertEquals(2, tuning.baseLevel());
		assertEquals(3, tuning.highLevel());
		assertEquals(60, tuning.backoffTicks());
		assertEquals(10, tuning.backoffDistance());
		assertEquals(1.1, tuning.backoffSpeed());
		assertEquals(100, tuning.cooldownTicks());
		assertEquals(20, tuning.checkTicks());
		assertEquals(16, tuning.maxAffectedMobs());
		assertTrue(tuning.isSkipped("minecraft:wither"));
		assertTrue(tuning.isSkipped("minecraft:warden"));
		assertTrue(tuning.isSkipped("minecraft:zombified_piglin"));
	}
}
