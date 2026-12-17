package io.github.zbvirus.smartmobs.dodge;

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
 * The dodging-projectile options in the config schema: defaults, ranges, the level list
 * rule, wrong types and the tuning read through the loader without a server.
 */
class DodgeConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheDodgeGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject group = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("dodge");
		assertNotNull(group, "the default file should have a dodge group");
		assertFalse(config.get(ConfigOptions.DODGE_ENABLED), "dodge is off by default");
		assertEquals(0.35, config.get(ConfigOptions.DODGE_CHANCE));
		assertEquals(0.5, config.get(ConfigOptions.DODGE_CHANCE_HIGH));
		assertEquals(3, config.get(ConfigOptions.DODGE_RADIUS));
		assertEquals(4, config.get(ConfigOptions.DODGE_RADIUS_HIGH));
		assertEquals(2.5, config.get(ConfigOptions.DODGE_DISTANCE));
		assertEquals(1.3, config.get(ConfigOptions.DODGE_SPEED));
		assertEquals(5, config.get(ConfigOptions.DODGE_LOOKAHEAD_TICKS));
		assertEquals(40, config.get(ConfigOptions.DODGE_COOLDOWN_TICKS));
		assertEquals(List.of(2, 3), config.get(ConfigOptions.DODGE_LEVELS));
		assertEquals(5, config.get(ConfigOptions.DODGE_CHECK_TICKS));
		assertEquals(16, config.get(ConfigOptions.DODGE_QUERY_RADIUS));
		assertEquals(32, config.get(ConfigOptions.MAX_PROJECTILES));
		assertEquals(8, config.get(ConfigOptions.MAX_DODGING_MOBS));
		assertEquals(0, config.correctionCount());
	}

	private Path writeDodge(String json) throws Exception {
		Files.writeString(file(), "{\"dodge\": " + json + "}", StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validDodgeValuesAreAccepted() throws Exception {
		Path file = writeDodge("{\"enabled\": true, \"dodgeChance\": 0.5, \"dodgeChanceHigh\": 0.8,"
				+ " \"dodgeRadius\": 2, \"dodgeRadiusHigh\": 6, \"dodgeDistance\": 4.0, \"dodgeSpeed\": 1.5,"
				+ " \"dodgeLookaheadTicks\": 10, \"dodgeCooldownTicks\": 0, \"dodgeLevels\": [3, 4],"
				+ " \"dodgeCheckTicks\": 1, \"dodgeQueryRadius\": 20, \"maxProjectiles\": 10,"
				+ " \"maxDodgingMobs\": 4}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertTrue(result.config().get(ConfigOptions.DODGE_ENABLED));
		assertEquals(0.5, result.config().get(ConfigOptions.DODGE_CHANCE));
		assertEquals(0.8, result.config().get(ConfigOptions.DODGE_CHANCE_HIGH));
		assertEquals(2, result.config().get(ConfigOptions.DODGE_RADIUS));
		assertEquals(6, result.config().get(ConfigOptions.DODGE_RADIUS_HIGH));
		assertEquals(4.0, result.config().get(ConfigOptions.DODGE_DISTANCE));
		assertEquals(1.5, result.config().get(ConfigOptions.DODGE_SPEED));
		assertEquals(10, result.config().get(ConfigOptions.DODGE_LOOKAHEAD_TICKS));
		assertEquals(0, result.config().get(ConfigOptions.DODGE_COOLDOWN_TICKS));
		assertEquals(List.of(3, 4), result.config().get(ConfigOptions.DODGE_LEVELS));
		assertEquals(1, result.config().get(ConfigOptions.DODGE_CHECK_TICKS));
		assertEquals(20, result.config().get(ConfigOptions.DODGE_QUERY_RADIUS));
		assertEquals(10, result.config().get(ConfigOptions.MAX_PROJECTILES));
		assertEquals(4, result.config().get(ConfigOptions.MAX_DODGING_MOBS));
	}

	@ParameterizedTest(name = "clamps dodge value {0} to the nearest limit")
	@ValueSource(strings = {"dodgeChance|-0.1|0.0", "dodgeChance|1.1|1.0", "dodgeChanceHigh|-0.1|0.0",
			"dodgeChanceHigh|1.1|1.0", "dodgeRadius|0|1", "dodgeRadius|65|64", "dodgeRadiusHigh|0|1",
			"dodgeRadiusHigh|65|64", "dodgeDistance|0.4|0.5", "dodgeDistance|16.1|16.0", "dodgeSpeed|0.4|0.5",
			"dodgeSpeed|3.1|3.0", "dodgeLookaheadTicks|0|1", "dodgeLookaheadTicks|21|20",
			"dodgeCooldownTicks|-1|0", "dodgeCooldownTicks|1201|1200", "dodgeCheckTicks|0|1",
			"dodgeCheckTicks|21|20", "dodgeQueryRadius|0|1", "dodgeQueryRadius|65|64", "maxProjectiles|0|1",
			"maxProjectiles|129|128", "maxDodgingMobs|0|1", "maxDodgingMobs|129|128"})
	void outOfRangeDodgeValuesAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double expected = Double.parseDouble(parts[2]);
		Path file = writeDodge("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("dodge." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "dodgeChance" -> result.config().get(ConfigOptions.DODGE_CHANCE);
			case "dodgeChanceHigh" -> result.config().get(ConfigOptions.DODGE_CHANCE_HIGH);
			case "dodgeRadius" -> result.config().get(ConfigOptions.DODGE_RADIUS);
			case "dodgeRadiusHigh" -> result.config().get(ConfigOptions.DODGE_RADIUS_HIGH);
			case "dodgeDistance" -> result.config().get(ConfigOptions.DODGE_DISTANCE);
			case "dodgeSpeed" -> result.config().get(ConfigOptions.DODGE_SPEED);
			case "dodgeLookaheadTicks" -> result.config().get(ConfigOptions.DODGE_LOOKAHEAD_TICKS);
			case "dodgeCooldownTicks" -> result.config().get(ConfigOptions.DODGE_COOLDOWN_TICKS);
			case "dodgeCheckTicks" -> result.config().get(ConfigOptions.DODGE_CHECK_TICKS);
			case "dodgeQueryRadius" -> result.config().get(ConfigOptions.DODGE_QUERY_RADIUS);
			case "maxProjectiles" -> result.config().get(ConfigOptions.MAX_PROJECTILES);
			case "maxDodgingMobs" -> result.config().get(ConfigOptions.MAX_DODGING_MOBS);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
		assertEquals(expected, Double.parseDouble(correction.usedValue()), 1.0e-9);
	}

	@ParameterizedTest(name = "invalid dodgeLevels {0} falls back to [2, 3]")
	@ValueSource(strings = {"[3, 2]", "[2, 2]", "[2]", "[2, 3, 4]", "[]", "[0, 3]", "[2, 5]", "[2, \"3\"]", "3", "null"})
	void invalidDodgeLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writeDodge("{\"dodgeLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("dodge.dodgeLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(2, 3), result.config().get(ConfigOptions.DODGE_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeDodge("{\"enabled\": \"true\", \"dodgeChance\": \"high\", \"dodgeLevels\": [2, 3]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(2, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.DODGE_ENABLED));
		assertEquals(0.35, result.config().get(ConfigOptions.DODGE_CHANCE));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptionsIncludingTheSharedSkippedTypes() throws Exception {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		DodgeTuning tuning = DodgeTuning.from(defaults);

		assertFalse(tuning.enabled());
		assertEquals(0.35, tuning.chance());
		assertEquals(0.5, tuning.chanceHigh());
		assertEquals(3, tuning.radius());
		assertEquals(4, tuning.radiusHigh());
		assertEquals(2.5, tuning.distance());
		assertEquals(1.3, tuning.speed());
		assertEquals(5, tuning.lookaheadTicks());
		assertEquals(40, tuning.cooldownTicks());
		assertEquals(List.of(2, 3), tuning.levels());
		assertEquals(5, tuning.checkTicks());
		assertEquals(16, tuning.queryRadius());
		assertEquals(32, tuning.maxProjectiles());
		assertEquals(8, tuning.maxDodgingMobs());
		assertTrue(tuning.isSkipped("minecraft:wither"));
		assertTrue(tuning.isSkipped("minecraft:warden"));
		assertTrue(tuning.isSkipped("minecraft:zombified_piglin"));
		assertFalse(tuning.isSkipped("minecraft:zombie"));
		assertEquals(2, tuning.baseLevel());
		assertEquals(3, tuning.highLevel());
		assertEquals(0.35, tuning.chanceFor(2));
		assertEquals(0.5, tuning.chanceFor(3));
		assertEquals(3, tuning.radiusFor(2));
		assertEquals(4, tuning.radiusFor(3));
	}
}
