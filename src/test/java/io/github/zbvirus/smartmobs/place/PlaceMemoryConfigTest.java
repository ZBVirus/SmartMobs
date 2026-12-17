package io.github.zbvirus.smartmobs.place;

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
 * The place memory options in the config schema: their defaults, ranges and list rule, read
 * through the loader without a server.
 */
class PlaceMemoryConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasThePlaceMemoryGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject placeMemory = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson()
				.getAsJsonObject("placeMemory");
		assertTrue(placeMemory != null, "the default file should have a placeMemory group");
		assertTrue(config.get(ConfigOptions.PLACE_MEMORY_ENABLED));
		assertEquals(8, config.get(ConfigOptions.PLACE_MEMORY_RADIUS));
		assertEquals(12, config.get(ConfigOptions.PLACE_MEMORY_RADIUS_HIGH));
		assertEquals(300, config.get(ConfigOptions.PLACE_MEMORY_DECAY_SECONDS));
		assertEquals(600, config.get(ConfigOptions.PLACE_MEMORY_DECAY_SECONDS_HIGH));
		assertEquals(3, config.get(ConfigOptions.PLACE_MEMORY_THRESHOLD));
		assertEquals(20, config.get(ConfigOptions.PLACE_MEMORY_CHECK_TICKS));
		assertEquals(16, config.get(ConfigOptions.PLACE_MEMORY_CHECK_RADIUS));
		assertEquals(1.0, config.get(ConfigOptions.PLACE_MEMORY_SPEED));
		assertEquals(100, config.get(ConfigOptions.PLACE_MEMORY_DETOUR_TICKS));
		assertEquals(List.of(2, 4), config.get(ConfigOptions.PLACE_MEMORY_LEVELS));
		assertEquals(256, config.get(ConfigOptions.MAX_REMEMBERED_SPOTS));
		assertEquals(16, config.get(ConfigOptions.PLACE_MEMORY_MAX_AFFECTED_MONSTERS));
		assertEquals(0, result.config().correctionCount());

		PlaceMemoryTuning tuning = PlaceMemoryTuning.from(config);
		assertTrue(tuning.enabled());
		assertEquals(8, tuning.radius());
		assertEquals(12, tuning.radiusHigh());
		assertEquals(300, tuning.decaySeconds());
		assertEquals(600, tuning.decaySecondsHigh());
		assertEquals(3, tuning.threshold());
		assertEquals(20, tuning.checkTicks());
		assertEquals(16, tuning.checkRadius());
		assertEquals(1.0, tuning.speed());
		assertEquals(100, tuning.detourTicks());
		assertEquals(List.of(2, 4), tuning.levels());
		assertEquals(256, tuning.maxRememberedSpots());
		assertEquals(16, tuning.maxAffectedMonsters());
		assertEquals(config.get(ConfigOptions.REVENGE_SKIPPED_TYPES), tuning.skippedTypes());
	}

	private Path writePlaceMemory(String json) throws Exception {
		String text = "{\"placeMemory\": " + json + "}";
		Files.writeString(file(), text, StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validPlaceMemoryValuesAreAccepted() throws Exception {
		Path file = writePlaceMemory("{\"enabled\": false, \"placeMemoryRadius\": 5, \"placeMemoryRadiusHigh\": 9,"
				+ " \"placeMemoryDecaySeconds\": 60, \"placeMemoryDecaySecondsHigh\": 120,"
				+ " \"placeMemoryThreshold\": 1, \"placeMemoryCheckTicks\": 2, \"placeMemoryCheckRadius\": 4,"
				+ " \"placeMemorySpeed\": 1.5, \"placeMemoryDetourTicks\": 10, \"placeMemoryLevels\": [1, 4],"
				+ " \"maxRememberedSpots\": 10, \"maxAffectedMonsters\": 1}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.PLACE_MEMORY_ENABLED));
		assertEquals(5, result.config().get(ConfigOptions.PLACE_MEMORY_RADIUS));
		assertEquals(9, result.config().get(ConfigOptions.PLACE_MEMORY_RADIUS_HIGH));
		assertEquals(60, result.config().get(ConfigOptions.PLACE_MEMORY_DECAY_SECONDS));
		assertEquals(120, result.config().get(ConfigOptions.PLACE_MEMORY_DECAY_SECONDS_HIGH));
		assertEquals(1, result.config().get(ConfigOptions.PLACE_MEMORY_THRESHOLD));
		assertEquals(2, result.config().get(ConfigOptions.PLACE_MEMORY_CHECK_TICKS));
		assertEquals(4, result.config().get(ConfigOptions.PLACE_MEMORY_CHECK_RADIUS));
		assertEquals(1.5, result.config().get(ConfigOptions.PLACE_MEMORY_SPEED));
		assertEquals(10, result.config().get(ConfigOptions.PLACE_MEMORY_DETOUR_TICKS));
		assertEquals(List.of(1, 4), result.config().get(ConfigOptions.PLACE_MEMORY_LEVELS));
		assertEquals(10, result.config().get(ConfigOptions.MAX_REMEMBERED_SPOTS));
		assertEquals(1, result.config().get(ConfigOptions.PLACE_MEMORY_MAX_AFFECTED_MONSTERS));
	}

	@ParameterizedTest(name = "clamps placeMemory value {0} to the nearest limit")
	@ValueSource(strings = {"placeMemoryRadius|0|1", "placeMemoryRadius|65|64", "placeMemoryRadiusHigh|0|1",
			"placeMemoryRadiusHigh|65|64", "placeMemoryDecaySeconds|0|1", "placeMemoryDecaySeconds|3601|3600",
			"placeMemoryDecaySecondsHigh|0|1", "placeMemoryDecaySecondsHigh|3601|3600", "placeMemoryThreshold|0|1",
			"placeMemoryThreshold|17|16", "placeMemoryCheckTicks|1|2", "placeMemoryCheckTicks|201|200",
			"placeMemoryCheckRadius|0|1", "placeMemoryCheckRadius|65|64", "placeMemorySpeed|0.4|0.5",
			"placeMemorySpeed|3.1|3.0", "placeMemoryDetourTicks|0|1", "placeMemoryDetourTicks|1201|1200",
			"maxRememberedSpots|0|1", "maxRememberedSpots|4097|4096", "maxAffectedMonsters|0|1",
			"maxAffectedMonsters|129|128"})
	void outOfRangePlaceMemoryValuesAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double written = Double.parseDouble(parts[1]);
		double expected = Double.parseDouble(parts[2]);
		Path file = writePlaceMemory("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount(), "written " + written + " for " + key);
		Correction correction = result.config().corrections().getFirst();
		assertEquals("placeMemory." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "placeMemoryRadius" -> result.config().get(ConfigOptions.PLACE_MEMORY_RADIUS);
			case "placeMemoryRadiusHigh" -> result.config().get(ConfigOptions.PLACE_MEMORY_RADIUS_HIGH);
			case "placeMemoryDecaySeconds" -> result.config().get(ConfigOptions.PLACE_MEMORY_DECAY_SECONDS);
			case "placeMemoryDecaySecondsHigh" -> result.config().get(ConfigOptions.PLACE_MEMORY_DECAY_SECONDS_HIGH);
			case "placeMemoryThreshold" -> result.config().get(ConfigOptions.PLACE_MEMORY_THRESHOLD);
			case "placeMemoryCheckTicks" -> result.config().get(ConfigOptions.PLACE_MEMORY_CHECK_TICKS);
			case "placeMemoryCheckRadius" -> result.config().get(ConfigOptions.PLACE_MEMORY_CHECK_RADIUS);
			case "placeMemorySpeed" -> result.config().get(ConfigOptions.PLACE_MEMORY_SPEED);
			case "placeMemoryDetourTicks" -> result.config().get(ConfigOptions.PLACE_MEMORY_DETOUR_TICKS);
			case "maxRememberedSpots" -> result.config().get(ConfigOptions.MAX_REMEMBERED_SPOTS);
			case "maxAffectedMonsters" -> result.config().get(ConfigOptions.PLACE_MEMORY_MAX_AFFECTED_MONSTERS);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
		assertEquals(expected, Double.parseDouble(correction.usedValue()), 1.0e-9);
	}

	@ParameterizedTest(name = "invalid placeMemoryLevels {0} falls back to [2, 4]")
	@ValueSource(strings = {"[4, 2]", "[2, 2]", "[2]", "[2, 4, 5]", "[]", "[0, 4]", "[2, 5]", "[2, \"4\"]", "2", "null"})
	void invalidPlaceMemoryLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writePlaceMemory("{\"placeMemoryLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("placeMemory.placeMemoryLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(2, 4), result.config().get(ConfigOptions.PLACE_MEMORY_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writePlaceMemory("{\"enabled\": \"true\", \"placeMemoryRadius\": \"8\","
				+ " \"placeMemorySpeed\": \"fast\", \"placeMemoryLevels\": [2, 4]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(3, result.config().correctionCount());
		assertTrue(result.config().get(ConfigOptions.PLACE_MEMORY_ENABLED));
		assertEquals(8, result.config().get(ConfigOptions.PLACE_MEMORY_RADIUS));
		assertEquals(1.0, result.config().get(ConfigOptions.PLACE_MEMORY_SPEED));
		assertEquals(List.of(2, 4), result.config().get(ConfigOptions.PLACE_MEMORY_LEVELS));
	}
}
