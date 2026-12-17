package io.github.zbvirus.smartmobs.villagers;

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
 * The village shelter options in the config schema: their defaults, ranges and list rule,
 * read through the loader without a server.
 */
class VillageShelterConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheVillageShelterGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject group = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("villageShelter");
		assertTrue(group != null, "the default file should have a villageShelter group");
		assertTrue(config.get(ConfigOptions.VILLAGE_SHELTER_ENABLED));
		assertEquals(24, config.get(ConfigOptions.GOLEM_SEARCH_RADIUS));
		assertEquals(32, config.get(ConfigOptions.GOLEM_SEARCH_RADIUS_HIGH));
		assertEquals(200, config.get(ConfigOptions.VILLAGER_SHELTER_DURATION));
		assertEquals(100, config.get(ConfigOptions.VILLAGER_SHELTER_COOLDOWN_TICKS));
		assertEquals(1.2, config.get(ConfigOptions.VILLAGER_RUN_SPEED));
		assertEquals(List.of(2, 3), config.get(ConfigOptions.VILLAGE_SHELTER_LEVELS));
		assertEquals(20, config.get(ConfigOptions.VILLAGE_SHELTER_CHECK_TICKS));
		assertEquals(16, config.get(ConfigOptions.MAX_AFFECTED_VILLAGERS));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writeVillageShelter(String json) throws Exception {
		String text = "{\"villageShelter\": " + json + "}";
		Files.writeString(file(), text, StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validVillageShelterValuesAreAccepted() throws Exception {
		Path file = writeVillageShelter("{\"enabled\": false, \"golemSearchRadius\": 5, \"golemSearchRadiusHigh\": 9,"
				+ " \"villagerShelterDuration\": 10, \"villagerShelterCooldownTicks\": 0, \"villagerRunSpeed\": 1.5,"
				+ " \"villageShelterLevels\": [1, 4], \"villageShelterCheckTicks\": 2, \"maxAffectedVillagers\": 1}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.VILLAGE_SHELTER_ENABLED));
		assertEquals(5, result.config().get(ConfigOptions.GOLEM_SEARCH_RADIUS));
		assertEquals(9, result.config().get(ConfigOptions.GOLEM_SEARCH_RADIUS_HIGH));
		assertEquals(10, result.config().get(ConfigOptions.VILLAGER_SHELTER_DURATION));
		assertEquals(0, result.config().get(ConfigOptions.VILLAGER_SHELTER_COOLDOWN_TICKS));
		assertEquals(1.5, result.config().get(ConfigOptions.VILLAGER_RUN_SPEED));
		assertEquals(List.of(1, 4), result.config().get(ConfigOptions.VILLAGE_SHELTER_LEVELS));
		assertEquals(2, result.config().get(ConfigOptions.VILLAGE_SHELTER_CHECK_TICKS));
		assertEquals(1, result.config().get(ConfigOptions.MAX_AFFECTED_VILLAGERS));
	}

	@ParameterizedTest(name = "clamps villageShelter value {0} to the nearest limit")
	@ValueSource(strings = {"golemSearchRadius|0|1", "golemSearchRadius|65|64", "golemSearchRadiusHigh|0|1",
			"golemSearchRadiusHigh|65|64", "villagerShelterDuration|0|1", "villagerShelterDuration|1201|1200",
			"villagerShelterCooldownTicks|-1|0", "villagerShelterCooldownTicks|1201|1200",
			"villagerRunSpeed|0.4|0.5", "villagerRunSpeed|3.1|3.0", "villageShelterCheckTicks|1|2",
			"villageShelterCheckTicks|201|200", "maxAffectedVillagers|0|1", "maxAffectedVillagers|129|128"})
	void outOfRangeVillageShelterValuesAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double expected = Double.parseDouble(parts[2]);
		Path file = writeVillageShelter("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("villageShelter." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "golemSearchRadius" -> result.config().get(ConfigOptions.GOLEM_SEARCH_RADIUS);
			case "golemSearchRadiusHigh" -> result.config().get(ConfigOptions.GOLEM_SEARCH_RADIUS_HIGH);
			case "villagerShelterDuration" -> result.config().get(ConfigOptions.VILLAGER_SHELTER_DURATION);
			case "villagerShelterCooldownTicks" -> result.config().get(ConfigOptions.VILLAGER_SHELTER_COOLDOWN_TICKS);
			case "villagerRunSpeed" -> result.config().get(ConfigOptions.VILLAGER_RUN_SPEED);
			case "villageShelterCheckTicks" -> result.config().get(ConfigOptions.VILLAGE_SHELTER_CHECK_TICKS);
			case "maxAffectedVillagers" -> result.config().get(ConfigOptions.MAX_AFFECTED_VILLAGERS);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
		assertEquals(expected, Double.parseDouble(correction.usedValue()), 1.0e-9);
	}

	@ParameterizedTest(name = "invalid villageShelterLevels {0} falls back to [2, 3]")
	@ValueSource(strings = {"[3, 2]", "[2, 2]", "[2]", "[2, 3, 4]", "[]", "[0, 3]", "[2, 5]", "[2, \"3\"]", "3", "null"})
	void invalidVillageShelterLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writeVillageShelter("{\"villageShelterLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("villageShelter.villageShelterLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(2, 3), result.config().get(ConfigOptions.VILLAGE_SHELTER_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeVillageShelter("{\"enabled\": \"true\", \"golemSearchRadius\": \"24\","
				+ " \"villagerRunSpeed\": \"fast\", \"villageShelterLevels\": [2, 3]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(3, result.config().correctionCount());
		assertEquals(true, result.config().get(ConfigOptions.VILLAGE_SHELTER_ENABLED));
		assertEquals(24, result.config().get(ConfigOptions.GOLEM_SEARCH_RADIUS));
		assertEquals(1.2, result.config().get(ConfigOptions.VILLAGER_RUN_SPEED));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptions() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		VillageShelterTuning tuning = VillageShelterTuning.from(defaults);

		assertTrue(tuning.enabled());
		assertEquals(24, tuning.golemSearchRadius());
		assertEquals(32, tuning.golemSearchRadiusHigh());
		assertEquals(24, tuning.radiusFor(2));
		assertEquals(32, tuning.radiusFor(3));
		assertEquals(32, tuning.radiusFor(4));
		assertEquals(200, tuning.shelterDurationTicks());
		assertEquals(100, tuning.cooldownTicks());
		assertEquals(1.2, tuning.runSpeed());
		assertEquals(List.of(2, 3), tuning.levels());
		assertEquals(2, tuning.baseLevel());
		assertEquals(3, tuning.highLevel());
		assertEquals(20, tuning.checkTicks());
		assertEquals(16, tuning.maxAffectedVillagers());
		assertTrue(tuning.activeAt(2));
		assertFalse(tuning.activeAt(1));
	}
}
