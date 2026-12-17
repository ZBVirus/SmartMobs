package io.github.zbvirus.smartmobs.retreat;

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
 * The recover options in the config schema: their defaults, ranges, list rule and the
 * tuning the mechanic reads. No server is involved.
 */
class RecoverConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheRecoverGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject recover = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("recover");
		assertTrue(recover != null, "the default file should have a recover group");
		assertTrue(config.get(ConfigOptions.RECOVER_ENABLED));
		assertEquals(0.6, config.get(ConfigOptions.RECOVER_HEALTH_FRACTION));
		assertEquals(200, config.get(ConfigOptions.RECOVER_MAX_TICKS));
		assertEquals(16, config.get(ConfigOptions.RECOVER_SAFE_DISTANCE));
		assertEquals(1.0, config.get(ConfigOptions.RECOVER_SPEED));
		assertEquals(List.of(4), config.get(ConfigOptions.RECOVER_LEVELS));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writeRecover(String json) throws Exception {
		String text = "{\"recover\": " + json + "}";
		Files.writeString(file(), text, StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validRecoverValuesAreAccepted() throws Exception {
		Path file = writeRecover("{\"enabled\": false, \"recoverHealthFraction\": 0.4, \"recoverMaxTicks\": 20,"
				+ " \"recoverSafeDistance\": 8, \"recoverSpeed\": 1.5, \"recoverLevels\": [3]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertEquals(false, result.config().get(ConfigOptions.RECOVER_ENABLED));
		assertEquals(0.4, result.config().get(ConfigOptions.RECOVER_HEALTH_FRACTION));
		assertEquals(20, result.config().get(ConfigOptions.RECOVER_MAX_TICKS));
		assertEquals(8, result.config().get(ConfigOptions.RECOVER_SAFE_DISTANCE));
		assertEquals(1.5, result.config().get(ConfigOptions.RECOVER_SPEED));
		assertEquals(List.of(3), result.config().get(ConfigOptions.RECOVER_LEVELS));
	}

	@ParameterizedTest(name = "clamps recover value {0} to the nearest limit")
	@ValueSource(strings = {"recoverHealthFraction|0.01|0.05", "recoverHealthFraction|1.5|1.0",
			"recoverMaxTicks|19|20", "recoverMaxTicks|1201|1200",
			"recoverSafeDistance|0|1", "recoverSafeDistance|65|64",
			"recoverSpeed|0.4|0.5", "recoverSpeed|3.1|3.0"})
	void outOfRangeRecoverNumbersAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double written = Double.parseDouble(parts[1]);
		double expected = Double.parseDouble(parts[2]);
		Path file = writeRecover("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("recover." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "recoverHealthFraction" -> result.config().get(ConfigOptions.RECOVER_HEALTH_FRACTION);
			case "recoverMaxTicks" -> result.config().get(ConfigOptions.RECOVER_MAX_TICKS);
			case "recoverSafeDistance" -> result.config().get(ConfigOptions.RECOVER_SAFE_DISTANCE);
			case "recoverSpeed" -> result.config().get(ConfigOptions.RECOVER_SPEED);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
	}

	@ParameterizedTest(name = "invalid recoverLevels {0} falls back to [4]")
	@ValueSource(strings = {"[3, 4]", "[4, 4]", "[4, 3]", "[]", "[0]", "[5]", "[4, \"4\"]", "4", "null"})
	void invalidRecoverLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writeRecover("{\"recoverLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("recover.recoverLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(4), result.config().get(ConfigOptions.RECOVER_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeRecover("{\"enabled\": \"true\", \"recoverHealthFraction\": \"0.6\","
				+ " \"recoverMaxTicks\": 200.5, \"recoverSafeDistance\": true, \"recoverSpeed\": null,"
				+ " \"recoverLevels\": [4]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(5, result.config().correctionCount());
		assertEquals(true, result.config().get(ConfigOptions.RECOVER_ENABLED));
		assertEquals(0.6, result.config().get(ConfigOptions.RECOVER_HEALTH_FRACTION));
		assertEquals(200, result.config().get(ConfigOptions.RECOVER_MAX_TICKS));
		assertEquals(16, result.config().get(ConfigOptions.RECOVER_SAFE_DISTANCE));
		assertEquals(1.0, result.config().get(ConfigOptions.RECOVER_SPEED));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptions() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		RecoverTuning tuning = RecoverTuning.from(defaults);

		assertTrue(tuning.enabled());
		assertEquals(0.6, tuning.healthFraction());
		assertEquals(200, tuning.maxTicks());
		assertEquals(16, tuning.safeDistance());
		assertEquals(1.0, tuning.speed());
		assertEquals(List.of(4), tuning.levels());
		assertEquals(4, tuning.baseLevel());
		assertFalse(tuning.levels().isEmpty());
	}
}
