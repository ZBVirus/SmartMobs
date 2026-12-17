package io.github.zbvirus.smartmobs.sun;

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
 * The sun shelter options in the config schema: their defaults, ranges and list rule, read
 * through the loader without a server.
 */
class SunShelterConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheSunShelterGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject group = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("sunShelter");
		assertTrue(group != null, "the default file should have a sunShelter group");
		assertTrue(config.get(ConfigOptions.SUN_SHELTER_ENABLED));
		assertEquals(8, config.get(ConfigOptions.SUN_SHELTER_RADIUS));
		assertEquals(12, config.get(ConfigOptions.SUN_SHELTER_RADIUS_HIGH));
		assertEquals(40, config.get(ConfigOptions.SUN_SHELTER_SEARCH_TICKS));
		assertEquals(1.1, config.get(ConfigOptions.SUN_SHELTER_SPEED));
		assertEquals(List.of(2, 3), config.get(ConfigOptions.SUN_SHELTER_LEVELS));
		assertEquals(60, config.get(ConfigOptions.SUN_SHELTER_COOLDOWN_TICKS));
		assertEquals(16, config.get(ConfigOptions.MAX_AFFECTED_SUN_MOBS));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writeSunShelter(String json) throws Exception {
		String text = "{\"sunShelter\": " + json + "}";
		Files.writeString(file(), text, StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validSunShelterValuesAreAccepted() throws Exception {
		Path file = writeSunShelter("{\"enabled\": false, \"sunShelterRadius\": 5, \"sunShelterRadiusHigh\": 9,"
				+ " \"sunShelterSearchTicks\": 4, \"sunShelterSpeed\": 1.5, \"sunShelterLevels\": [1, 4],"
				+ " \"sunShelterCooldownTicks\": 0, \"maxAffectedSunMobs\": 1}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.SUN_SHELTER_ENABLED));
		assertEquals(5, result.config().get(ConfigOptions.SUN_SHELTER_RADIUS));
		assertEquals(9, result.config().get(ConfigOptions.SUN_SHELTER_RADIUS_HIGH));
		assertEquals(4, result.config().get(ConfigOptions.SUN_SHELTER_SEARCH_TICKS));
		assertEquals(1.5, result.config().get(ConfigOptions.SUN_SHELTER_SPEED));
		assertEquals(List.of(1, 4), result.config().get(ConfigOptions.SUN_SHELTER_LEVELS));
		assertEquals(0, result.config().get(ConfigOptions.SUN_SHELTER_COOLDOWN_TICKS));
		assertEquals(1, result.config().get(ConfigOptions.MAX_AFFECTED_SUN_MOBS));
	}

	@ParameterizedTest(name = "clamps sunShelter value {0} to the nearest limit")
	@ValueSource(strings = {"sunShelterRadius|0|1", "sunShelterRadius|65|64", "sunShelterRadiusHigh|0|1",
			"sunShelterRadiusHigh|65|64", "sunShelterSearchTicks|3|4", "sunShelterSearchTicks|401|400",
			"sunShelterSpeed|0.4|0.5", "sunShelterSpeed|3.1|3.0", "sunShelterCooldownTicks|-1|0",
			"sunShelterCooldownTicks|1201|1200", "maxAffectedSunMobs|0|1", "maxAffectedSunMobs|129|128"})
	void outOfRangeSunShelterValuesAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double expected = Double.parseDouble(parts[2]);
		Path file = writeSunShelter("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("sunShelter." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "sunShelterRadius" -> result.config().get(ConfigOptions.SUN_SHELTER_RADIUS);
			case "sunShelterRadiusHigh" -> result.config().get(ConfigOptions.SUN_SHELTER_RADIUS_HIGH);
			case "sunShelterSearchTicks" -> result.config().get(ConfigOptions.SUN_SHELTER_SEARCH_TICKS);
			case "sunShelterSpeed" -> result.config().get(ConfigOptions.SUN_SHELTER_SPEED);
			case "sunShelterCooldownTicks" -> result.config().get(ConfigOptions.SUN_SHELTER_COOLDOWN_TICKS);
			case "maxAffectedSunMobs" -> result.config().get(ConfigOptions.MAX_AFFECTED_SUN_MOBS);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
		assertEquals(expected, Double.parseDouble(correction.usedValue()), 1.0e-9);
	}

	@ParameterizedTest(name = "invalid sunShelterLevels {0} falls back to [2, 3]")
	@ValueSource(strings = {"[3, 2]", "[2, 2]", "[2]", "[2, 3, 4]", "[]", "[0, 3]", "[2, 5]", "[2, \"3\"]", "3", "null"})
	void invalidSunShelterLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writeSunShelter("{\"sunShelterLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("sunShelter.sunShelterLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(2, 3), result.config().get(ConfigOptions.SUN_SHELTER_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeSunShelter("{\"enabled\": \"true\", \"sunShelterRadius\": \"8\","
				+ " \"sunShelterSpeed\": \"fast\", \"sunShelterLevels\": [2, 3]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(3, result.config().correctionCount());
		assertEquals(true, result.config().get(ConfigOptions.SUN_SHELTER_ENABLED));
		assertEquals(8, result.config().get(ConfigOptions.SUN_SHELTER_RADIUS));
		assertEquals(1.1, result.config().get(ConfigOptions.SUN_SHELTER_SPEED));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptionsAndReusesSkippedTypes() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		SunShelterTuning tuning = SunShelterTuning.from(defaults);

		assertTrue(tuning.enabled());
		assertEquals(8, tuning.radius());
		assertEquals(12, tuning.radiusHigh());
		assertEquals(8, tuning.radiusFor(2));
		assertEquals(12, tuning.radiusFor(3));
		assertEquals(12, tuning.radiusFor(4));
		assertEquals(40, tuning.searchTicks());
		assertEquals(1.1, tuning.speed());
		assertEquals(List.of(2, 3), tuning.levels());
		assertEquals(2, tuning.baseLevel());
		assertEquals(3, tuning.highLevel());
		assertEquals(60, tuning.cooldownTicks());
		assertEquals(16, tuning.maxAffectedSunMobs());
		assertEquals(List.of("minecraft:wither", "minecraft:warden", "minecraft:zombified_piglin"), tuning.skippedTypes());
		assertTrue(tuning.isSkipped("minecraft:warden"));
		assertFalse(tuning.isSkipped("minecraft:zombie"));
		assertTrue(tuning.activeAt(2));
		assertFalse(tuning.activeAt(1));
	}
}
