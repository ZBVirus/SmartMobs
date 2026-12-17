package io.github.zbvirus.smartmobs.ambush;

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
 * The hide-and-ambush options in the config schema: their defaults, ranges and list rule,
 * read through the loader without a server.
 */
class AmbushConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheAmbushGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject group = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("ambush");
		assertNotNull(group, "the default file should have an ambush group");
		assertFalse(config.get(ConfigOptions.AMBUSH_ENABLED), "hide and ambush is off by default");
		assertEquals(6, config.get(ConfigOptions.AMBUSH_MIN_DISTANCE));
		assertEquals(16, config.get(ConfigOptions.AMBUSH_MAX_DISTANCE));
		assertEquals(0.25, config.get(ConfigOptions.AMBUSH_CHANCE));
		assertEquals(0.5, config.get(ConfigOptions.AMBUSH_CHANCE_HIGH));
		assertEquals(100, config.get(ConfigOptions.AMBUSH_WAIT_TICKS));
		assertEquals(200, config.get(ConfigOptions.AMBUSH_COOLDOWN_TICKS));
		assertEquals(6, config.get(ConfigOptions.AMBUSH_REPOSITION_RADIUS));
		assertEquals(8, config.get(ConfigOptions.AMBUSH_REPOSITION_RADIUS_HIGH));
		assertEquals(1.0, config.get(ConfigOptions.AMBUSH_SPEED));
		assertEquals(List.of(3, 4), config.get(ConfigOptions.AMBUSH_LEVELS));
		assertEquals(20, config.get(ConfigOptions.AMBUSH_CHECK_TICKS));
		assertEquals(8, config.get(ConfigOptions.MAX_AFFECTED_CREEPERS));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writeAmbush(String json) throws Exception {
		Files.writeString(file(), "{\"ambush\": " + json + "}", StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validAmbushValuesAreAccepted() throws Exception {
		Path file = writeAmbush("{\"enabled\": true, \"ambushMinDistance\": 4, \"ambushMaxDistance\": 12,"
				+ " \"ambushChance\": 0.4, \"ambushChanceHigh\": 0.7, \"ambushWaitTicks\": 60,"
				+ " \"ambushCooldownTicks\": 80, \"ambushRepositionRadius\": 5, \"ambushRepositionRadiusHigh\": 9,"
				+ " \"ambushSpeed\": 1.4, \"ambushLevels\": [2, 4], \"ambushCheckTicks\": 5,"
				+ " \"maxAffectedCreepers\": 4}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertTrue(result.config().get(ConfigOptions.AMBUSH_ENABLED));
		assertEquals(4, result.config().get(ConfigOptions.AMBUSH_MIN_DISTANCE));
		assertEquals(12, result.config().get(ConfigOptions.AMBUSH_MAX_DISTANCE));
		assertEquals(0.4, result.config().get(ConfigOptions.AMBUSH_CHANCE));
		assertEquals(0.7, result.config().get(ConfigOptions.AMBUSH_CHANCE_HIGH));
		assertEquals(60, result.config().get(ConfigOptions.AMBUSH_WAIT_TICKS));
		assertEquals(80, result.config().get(ConfigOptions.AMBUSH_COOLDOWN_TICKS));
		assertEquals(5, result.config().get(ConfigOptions.AMBUSH_REPOSITION_RADIUS));
		assertEquals(9, result.config().get(ConfigOptions.AMBUSH_REPOSITION_RADIUS_HIGH));
		assertEquals(1.4, result.config().get(ConfigOptions.AMBUSH_SPEED));
		assertEquals(List.of(2, 4), result.config().get(ConfigOptions.AMBUSH_LEVELS));
		assertEquals(5, result.config().get(ConfigOptions.AMBUSH_CHECK_TICKS));
		assertEquals(4, result.config().get(ConfigOptions.MAX_AFFECTED_CREEPERS));
	}

	@ParameterizedTest(name = "clamps ambush value {0} to the nearest limit")
	@ValueSource(strings = {"ambushMinDistance|0|1", "ambushMinDistance|65|64", "ambushMaxDistance|0|1",
			"ambushMaxDistance|65|64", "ambushChance|-0.1|0.0", "ambushChance|1.1|1.0",
			"ambushChanceHigh|-0.1|0.0", "ambushChanceHigh|1.1|1.0", "ambushWaitTicks|0|1",
			"ambushWaitTicks|1201|1200", "ambushCooldownTicks|-1|0", "ambushCooldownTicks|1201|1200",
			"ambushRepositionRadius|0|1", "ambushRepositionRadius|65|64", "ambushRepositionRadiusHigh|0|1",
			"ambushRepositionRadiusHigh|65|64", "ambushSpeed|0.4|0.5", "ambushSpeed|3.1|3.0",
			"ambushCheckTicks|1|2", "ambushCheckTicks|201|200", "maxAffectedCreepers|0|1",
			"maxAffectedCreepers|129|128"})
	void outOfRangeAmbushValuesAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double expected = Double.parseDouble(parts[2]);
		Path file = writeAmbush("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("ambush." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "ambushMinDistance" -> result.config().get(ConfigOptions.AMBUSH_MIN_DISTANCE);
			case "ambushMaxDistance" -> result.config().get(ConfigOptions.AMBUSH_MAX_DISTANCE);
			case "ambushChance" -> result.config().get(ConfigOptions.AMBUSH_CHANCE);
			case "ambushChanceHigh" -> result.config().get(ConfigOptions.AMBUSH_CHANCE_HIGH);
			case "ambushWaitTicks" -> result.config().get(ConfigOptions.AMBUSH_WAIT_TICKS);
			case "ambushCooldownTicks" -> result.config().get(ConfigOptions.AMBUSH_COOLDOWN_TICKS);
			case "ambushRepositionRadius" -> result.config().get(ConfigOptions.AMBUSH_REPOSITION_RADIUS);
			case "ambushRepositionRadiusHigh" -> result.config().get(ConfigOptions.AMBUSH_REPOSITION_RADIUS_HIGH);
			case "ambushSpeed" -> result.config().get(ConfigOptions.AMBUSH_SPEED);
			case "ambushCheckTicks" -> result.config().get(ConfigOptions.AMBUSH_CHECK_TICKS);
			case "maxAffectedCreepers" -> result.config().get(ConfigOptions.MAX_AFFECTED_CREEPERS);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
		assertEquals(expected, Double.parseDouble(correction.usedValue()), 1.0e-9);
	}

	@ParameterizedTest(name = "invalid ambushLevels {0} falls back to [3, 4]")
	@ValueSource(strings = {"[4, 3]", "[3, 3]", "[3]", "[3, 4, 5]", "[]", "[0, 3]", "[3, 5]", "[3, \"4\"]", "3", "null"})
	void invalidAmbushLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writeAmbush("{\"ambushLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("ambush.ambushLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(3, 4), result.config().get(ConfigOptions.AMBUSH_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeAmbush("{\"enabled\": \"true\", \"ambushMinDistance\": \"6\", \"ambushSpeed\": \"fast\","
				+ " \"ambushLevels\": [3, 4]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(3, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.AMBUSH_ENABLED));
		assertEquals(6, result.config().get(ConfigOptions.AMBUSH_MIN_DISTANCE));
		assertEquals(1.0, result.config().get(ConfigOptions.AMBUSH_SPEED));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptionsAndKeepsTheMaximumAtOrAboveTheMinimum() throws Exception {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		AmbushTuning tuning = AmbushTuning.from(defaults);

		assertFalse(tuning.enabled());
		assertEquals(6, tuning.minDistance());
		assertEquals(16, tuning.maxDistance());
		assertEquals(0.25, tuning.chance());
		assertEquals(0.5, tuning.chanceHigh());
		assertEquals(100, tuning.waitTicks());
		assertEquals(200, tuning.cooldownTicks());
		assertEquals(6, tuning.repositionRadius());
		assertEquals(8, tuning.repositionRadiusHigh());
		assertEquals(1.0, tuning.speed());
		assertEquals(3, tuning.baseLevel());
		assertEquals(4, tuning.highLevel());
		assertEquals(20, tuning.checkTicks());
		assertEquals(8, tuning.maxAffectedCreepers());
		assertTrue(tuning.isSkipped("minecraft:wither"));

		Path file = writeAmbush("{\"ambushMinDistance\": 20, \"ambushMaxDistance\": 4}");
		LoadResult loaded = ConfigLoader.load(file, ConfigOptions.SCHEMA);
		assertEquals(0, loaded.config().correctionCount(), "each value is inside its own option range");
		AmbushTuning safe = AmbushTuning.from(loaded.config());
		assertEquals(20, safe.minDistance());
		assertEquals(20, safe.maxDistance(), "a maximum below the minimum is raised to the minimum");
	}
}
