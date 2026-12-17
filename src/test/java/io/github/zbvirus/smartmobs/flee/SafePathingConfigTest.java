package io.github.zbvirus.smartmobs.flee;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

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
 * The safe pathing options in the config schema: their defaults, ranges and the tuning
 * record, read through the loader without a server.
 */
class SafePathingConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheSafePathingGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject group = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("safePathing");
		assertNotNull(group, "the default file should have a safePathing group");
		assertTrue(config.get(ConfigOptions.SAFE_PATHING_ENABLED));
		assertEquals(3, config.get(ConfigOptions.SAFE_PATH_MAX_DROP));
		assertEquals(0, ConfigOptions.SAFE_PATH_MAX_DROP.min());
		assertEquals(16, ConfigOptions.SAFE_PATH_MAX_DROP.max());
		assertEquals(0, result.config().correctionCount());
	}

	private Path writeSafePathing(String json) throws Exception {
		Files.writeString(file(), "{\"safePathing\": " + json + "}", StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validSafePathingValuesAreAccepted() throws Exception {
		Path file = writeSafePathing("{\"enabled\": false, \"safePathMaxDrop\": 0}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.SAFE_PATHING_ENABLED));
		assertEquals(0, result.config().get(ConfigOptions.SAFE_PATH_MAX_DROP));

		Path high = writeSafePathing("{\"enabled\": true, \"safePathMaxDrop\": 16}");
		LoadResult highResult = ConfigLoader.load(high, ConfigOptions.SCHEMA);
		assertEquals(0, highResult.config().correctionCount());
		assertEquals(16, highResult.config().get(ConfigOptions.SAFE_PATH_MAX_DROP));
	}

	@ParameterizedTest(name = "clamps safePathMaxDrop {0} to {1}")
	@ValueSource(strings = {"-1|0", "17|16"})
	void outOfRangeSafePathMaxDropIsClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		Path file = writeSafePathing("{\"safePathMaxDrop\": " + parts[0] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("safePathing.safePathMaxDrop", correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		assertEquals(Integer.parseInt(parts[1]), result.config().get(ConfigOptions.SAFE_PATH_MAX_DROP));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeSafePathing("{\"enabled\": \"true\", \"safePathMaxDrop\": \"3\"}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(2, result.config().correctionCount());
		assertTrue(result.config().get(ConfigOptions.SAFE_PATHING_ENABLED));
		assertEquals(3, result.config().get(ConfigOptions.SAFE_PATH_MAX_DROP));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptionsAndValidatesTheDropRange() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		SafePathingTuning tuning = SafePathingTuning.from(defaults);

		assertTrue(tuning.enabled());
		assertEquals(3, tuning.maxDrop());
		org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
				() -> new SafePathingTuning(true, -1));
		org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
				() -> new SafePathingTuning(true, 17));
	}
}
