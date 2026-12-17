package io.github.zbvirus.smartmobs.pack;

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
 * The pack hunting options in the config schema: their defaults, ranges, prey list rule
 * and the tuning read through the loader without a server.
 */
class PackHuntConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasThePackHuntGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject packHunt = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("packHunt");
		assertNotNull(packHunt, "the default file should have a packHunt group");
		assertTrue(config.get(ConfigOptions.PACK_HUNT_ENABLED));
		assertEquals(16, config.get(ConfigOptions.PACK_HUNT_RADIUS));
		assertEquals(20, config.get(ConfigOptions.PACK_HUNT_RADIUS_HIGH));
		assertEquals(4, config.get(ConfigOptions.PACK_HUNT_MAX));
		assertEquals(6, config.get(ConfigOptions.PACK_HUNT_MAX_HIGH));
		assertEquals(List.of("minecraft:sheep", "minecraft:rabbit", "minecraft:chicken"),
				config.get(ConfigOptions.PACK_HUNT_PREY_TYPES));
		assertEquals(1.1, config.get(ConfigOptions.PACK_HUNT_SPEED));
		assertEquals(4, config.get(ConfigOptions.PACK_HUNT_INTERCEPT_DISTANCE));
		assertEquals(List.of(2, 3), config.get(ConfigOptions.PACK_HUNT_LEVELS));
		assertEquals(20, config.get(ConfigOptions.PACK_HUNT_CHECK_TICKS));
		assertEquals(24, config.get(ConfigOptions.PACK_HUNT_QUERY_RADIUS));
		assertEquals(16, config.get(ConfigOptions.MAX_AFFECTED_HUNTERS));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writePackHunt(String json) throws Exception {
		Files.writeString(file(), "{\"packHunt\": " + json + "}", StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validPackHuntValuesAreAccepted() throws Exception {
		Path file = writePackHunt("{\"enabled\": false, \"packHuntRadius\": 5, \"packHuntRadiusHigh\": 30,"
				+ " \"packHuntMax\": 2, \"packHuntMaxHigh\": 8,"
				+ " \"packHuntPreyTypes\": [\"minecraft:cow\", \"minecraft:pig\"],"
				+ " \"packHuntSpeed\": 1.5, \"packHuntInterceptDistance\": 6, \"packHuntLevels\": [1, 4],"
				+ " \"packHuntCheckTicks\": 2, \"packHuntQueryRadius\": 10, \"maxAffectedHunters\": 1}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.PACK_HUNT_ENABLED));
		assertEquals(5, result.config().get(ConfigOptions.PACK_HUNT_RADIUS));
		assertEquals(30, result.config().get(ConfigOptions.PACK_HUNT_RADIUS_HIGH));
		assertEquals(2, result.config().get(ConfigOptions.PACK_HUNT_MAX));
		assertEquals(8, result.config().get(ConfigOptions.PACK_HUNT_MAX_HIGH));
		assertEquals(List.of("minecraft:cow", "minecraft:pig"),
				result.config().get(ConfigOptions.PACK_HUNT_PREY_TYPES));
		assertEquals(1.5, result.config().get(ConfigOptions.PACK_HUNT_SPEED));
		assertEquals(6, result.config().get(ConfigOptions.PACK_HUNT_INTERCEPT_DISTANCE));
		assertEquals(List.of(1, 4), result.config().get(ConfigOptions.PACK_HUNT_LEVELS));
		assertEquals(2, result.config().get(ConfigOptions.PACK_HUNT_CHECK_TICKS));
		assertEquals(10, result.config().get(ConfigOptions.PACK_HUNT_QUERY_RADIUS));
		assertEquals(1, result.config().get(ConfigOptions.MAX_AFFECTED_HUNTERS));
	}

	@Test
	void anEmptyPreyTypeListIsValid() throws Exception {
		Path file = writePackHunt("{\"packHuntPreyTypes\": []}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertTrue(result.config().get(ConfigOptions.PACK_HUNT_PREY_TYPES).isEmpty());
	}

	@ParameterizedTest(name = "clamps packHunt value {0} to the nearest limit")
	@ValueSource(strings = {"packHuntRadius|0|1", "packHuntRadius|65|64", "packHuntRadiusHigh|0|1",
			"packHuntRadiusHigh|65|64", "packHuntMax|0|1", "packHuntMax|17|16", "packHuntMaxHigh|0|1",
			"packHuntMaxHigh|17|16", "packHuntSpeed|0.4|0.5", "packHuntSpeed|3.1|3.0",
			"packHuntInterceptDistance|0|1", "packHuntInterceptDistance|65|64", "packHuntCheckTicks|1|2",
			"packHuntCheckTicks|201|200", "packHuntQueryRadius|0|1", "packHuntQueryRadius|65|64",
			"maxAffectedHunters|0|1", "maxAffectedHunters|129|128"})
	void outOfRangePackHuntValuesAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double expected = Double.parseDouble(parts[2]);
		Path file = writePackHunt("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("packHunt." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "packHuntRadius" -> result.config().get(ConfigOptions.PACK_HUNT_RADIUS);
			case "packHuntRadiusHigh" -> result.config().get(ConfigOptions.PACK_HUNT_RADIUS_HIGH);
			case "packHuntMax" -> result.config().get(ConfigOptions.PACK_HUNT_MAX);
			case "packHuntMaxHigh" -> result.config().get(ConfigOptions.PACK_HUNT_MAX_HIGH);
			case "packHuntSpeed" -> result.config().get(ConfigOptions.PACK_HUNT_SPEED);
			case "packHuntInterceptDistance" -> result.config().get(ConfigOptions.PACK_HUNT_INTERCEPT_DISTANCE);
			case "packHuntCheckTicks" -> result.config().get(ConfigOptions.PACK_HUNT_CHECK_TICKS);
			case "packHuntQueryRadius" -> result.config().get(ConfigOptions.PACK_HUNT_QUERY_RADIUS);
			case "maxAffectedHunters" -> result.config().get(ConfigOptions.MAX_AFFECTED_HUNTERS);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
		assertEquals(expected, Double.parseDouble(correction.usedValue()), 1.0e-9);
	}

	@ParameterizedTest(name = "invalid packHuntLevels {0} falls back to [2, 3]")
	@ValueSource(strings = {"[3, 2]", "[2, 2]", "[2]", "[2, 3, 4]", "[]", "[0, 3]", "[2, 5]", "[2, \"3\"]", "3", "null"})
	void invalidPackHuntLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writePackHunt("{\"packHuntLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("packHunt.packHuntLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(2, 3), result.config().get(ConfigOptions.PACK_HUNT_LEVELS));
	}

	@ParameterizedTest(name = "invalid packHuntPreyTypes {0} falls back to the default list")
	@ValueSource(strings = {"[\"sheep\"]", "[\"minecraft:Sheep\"]", "[\"minecraft:sheep\", 5]", "[true]",
			"\"minecraft:sheep\"", "{}", "null", "[\"minecraft:sheep\", \"\"]"})
	void invalidPreyTypesFallBackToTheDefaultList(String json) throws Exception {
		Path file = writePackHunt("{\"packHuntPreyTypes\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("packHunt.packHuntPreyTypes", correction.path());
		assertEquals(Reason.INVALID, correction.reason());
		assertEquals(List.of("minecraft:sheep", "minecraft:rabbit", "minecraft:chicken"),
				result.config().get(ConfigOptions.PACK_HUNT_PREY_TYPES));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writePackHunt("{\"enabled\": \"true\", \"packHuntRadius\": \"16\", \"packHuntSpeed\": \"fast\","
				+ " \"packHuntLevels\": [2, 3]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(3, result.config().correctionCount());
		assertTrue(result.config().get(ConfigOptions.PACK_HUNT_ENABLED));
		assertEquals(16, result.config().get(ConfigOptions.PACK_HUNT_RADIUS));
		assertEquals(1.1, result.config().get(ConfigOptions.PACK_HUNT_SPEED));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptionsAndRevengeSkippedTypes() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		PackHuntTuning tuning = PackHuntTuning.from(defaults);

		assertTrue(tuning.enabled());
		assertEquals(16, tuning.radiusFor(2));
		assertEquals(20, tuning.radiusFor(3));
		assertEquals(4, tuning.maxHuntersFor(2));
		assertEquals(6, tuning.maxHuntersFor(3));
		assertEquals(List.of("minecraft:sheep", "minecraft:rabbit", "minecraft:chicken"), tuning.preyTypes());
		assertEquals(1.1, tuning.speed());
		assertEquals(4, tuning.interceptDistance());
		assertEquals(List.of(2, 3), tuning.levels());
		assertEquals(20, tuning.checkTicks());
		assertEquals(24, tuning.queryRadius());
		assertEquals(16, tuning.maxAffectedHunters());
		assertTrue(tuning.isPrey("minecraft:sheep"));
		assertFalse(tuning.isPrey("minecraft:cow"));
		assertTrue(tuning.isSkipped("minecraft:wither"));
		assertTrue(tuning.isSkipped("minecraft:warden"));
		assertTrue(tuning.isSkipped("minecraft:zombified_piglin"));
	}
}
