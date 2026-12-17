package io.github.zbvirus.smartmobs.formation;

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
 * The battle line options in the config schema: their defaults, ranges, list rule and the
 * tuning read through the loader without a server.
 */
class BattleLinesConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheBattleLinesGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject battleLines = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson()
				.getAsJsonObject("battleLines");
		assertTrue(battleLines != null, "the default file should have a battleLines group");
		assertTrue(config.get(ConfigOptions.BATTLE_LINES_ENABLED));
		assertEquals(16, config.get(ConfigOptions.LEADER_RADIUS));
		assertEquals(24, config.get(ConfigOptions.LEADER_RADIUS_HIGH));
		assertEquals(8, config.get(ConfigOptions.RANGED_STANDOFF_DISTANCE));
		assertEquals(12, config.get(ConfigOptions.RANGED_STANDOFF_DISTANCE_HIGH));
		assertEquals(4, config.get(ConfigOptions.MAX_LINE_ALLIES));
		assertTrue(config.get(ConfigOptions.MELEE_COHESION_ENABLED));
		assertEquals(6, config.get(ConfigOptions.COHESION_RADIUS));
		assertEquals(24, config.get(ConfigOptions.BATTLE_LINES_RADIUS));
		assertEquals(1.1, config.get(ConfigOptions.BATTLE_LINES_SPEED));
		assertEquals(List.of(2, 3), config.get(ConfigOptions.BATTLE_LINES_LEVELS));
		assertEquals(20, config.get(ConfigOptions.BATTLE_LINES_CHECK_TICKS));
		assertEquals(16, config.get(ConfigOptions.MAX_AFFECTED_MONSTERS));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writeBattleLines(String json) throws Exception {
		String text = "{\"battleLines\": " + json + "}";
		Files.writeString(file(), text, StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validBattleLinesValuesAreAccepted() throws Exception {
		Path file = writeBattleLines("{\"enabled\": false, \"leaderRadius\": 5, \"leaderRadiusHigh\": 30,"
				+ " \"rangedStandoffDistance\": 4, \"rangedStandoffDistanceHigh\": 20, \"maxLineAllies\": 1,"
				+ " \"meleeCohesionEnabled\": false, \"cohesionRadius\": 3, \"battleLinesRadius\": 10,"
				+ " \"battleLinesSpeed\": 1.5, \"battleLinesLevels\": [1, 4], \"battleLinesCheckTicks\": 2,"
				+ " \"maxAffectedMonsters\": 1}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.BATTLE_LINES_ENABLED));
		assertEquals(5, result.config().get(ConfigOptions.LEADER_RADIUS));
		assertEquals(30, result.config().get(ConfigOptions.LEADER_RADIUS_HIGH));
		assertEquals(4, result.config().get(ConfigOptions.RANGED_STANDOFF_DISTANCE));
		assertEquals(20, result.config().get(ConfigOptions.RANGED_STANDOFF_DISTANCE_HIGH));
		assertEquals(1, result.config().get(ConfigOptions.MAX_LINE_ALLIES));
		assertFalse(result.config().get(ConfigOptions.MELEE_COHESION_ENABLED));
		assertEquals(3, result.config().get(ConfigOptions.COHESION_RADIUS));
		assertEquals(10, result.config().get(ConfigOptions.BATTLE_LINES_RADIUS));
		assertEquals(1.5, result.config().get(ConfigOptions.BATTLE_LINES_SPEED));
		assertEquals(List.of(1, 4), result.config().get(ConfigOptions.BATTLE_LINES_LEVELS));
		assertEquals(2, result.config().get(ConfigOptions.BATTLE_LINES_CHECK_TICKS));
		assertEquals(1, result.config().get(ConfigOptions.MAX_AFFECTED_MONSTERS));
	}

	@ParameterizedTest(name = "clamps battleLines value {0} to the nearest limit")
	@ValueSource(strings = {"leaderRadius|0|1", "leaderRadius|65|64", "leaderRadiusHigh|0|1",
			"leaderRadiusHigh|65|64", "rangedStandoffDistance|0|1", "rangedStandoffDistance|65|64",
			"rangedStandoffDistanceHigh|0|1", "rangedStandoffDistanceHigh|65|64", "maxLineAllies|0|1",
			"maxLineAllies|17|16", "cohesionRadius|0|1", "cohesionRadius|65|64", "battleLinesRadius|0|1",
			"battleLinesRadius|65|64", "battleLinesSpeed|0.4|0.5", "battleLinesSpeed|3.1|3.0",
			"battleLinesCheckTicks|1|2", "battleLinesCheckTicks|201|200", "maxAffectedMonsters|0|1",
			"maxAffectedMonsters|129|128"})
	void outOfRangeBattleLinesValuesAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double written = Double.parseDouble(parts[1]);
		double expected = Double.parseDouble(parts[2]);
		Path file = writeBattleLines("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("battleLines." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "leaderRadius" -> result.config().get(ConfigOptions.LEADER_RADIUS);
			case "leaderRadiusHigh" -> result.config().get(ConfigOptions.LEADER_RADIUS_HIGH);
			case "rangedStandoffDistance" -> result.config().get(ConfigOptions.RANGED_STANDOFF_DISTANCE);
			case "rangedStandoffDistanceHigh" -> result.config().get(ConfigOptions.RANGED_STANDOFF_DISTANCE_HIGH);
			case "maxLineAllies" -> result.config().get(ConfigOptions.MAX_LINE_ALLIES);
			case "cohesionRadius" -> result.config().get(ConfigOptions.COHESION_RADIUS);
			case "battleLinesRadius" -> result.config().get(ConfigOptions.BATTLE_LINES_RADIUS);
			case "battleLinesSpeed" -> result.config().get(ConfigOptions.BATTLE_LINES_SPEED);
			case "battleLinesCheckTicks" -> result.config().get(ConfigOptions.BATTLE_LINES_CHECK_TICKS);
			case "maxAffectedMonsters" -> result.config().get(ConfigOptions.MAX_AFFECTED_MONSTERS);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
		assertEquals(expected, Double.parseDouble(correction.usedValue()), 1.0e-9);
	}

	@ParameterizedTest(name = "invalid battleLinesLevels {0} falls back to [2, 3]")
	@ValueSource(strings = {"[3, 2]", "[2, 2]", "[2]", "[2, 3, 4]", "[]", "[0, 3]", "[2, 5]", "[2, \"3\"]", "3", "null"})
	void invalidBattleLinesLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writeBattleLines("{\"battleLinesLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("battleLines.battleLinesLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(2, 3), result.config().get(ConfigOptions.BATTLE_LINES_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeBattleLines("{\"enabled\": \"true\", \"leaderRadius\": \"16\", \"battleLinesSpeed\": \"fast\","
				+ " \"battleLinesLevels\": [2, 3]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(3, result.config().correctionCount());
		assertEquals(true, result.config().get(ConfigOptions.BATTLE_LINES_ENABLED));
		assertEquals(16, result.config().get(ConfigOptions.LEADER_RADIUS));
		assertEquals(1.1, result.config().get(ConfigOptions.BATTLE_LINES_SPEED));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptionsAndRevengeSkippedTypes() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		BattleLinesTuning tuning = BattleLinesTuning.from(defaults);

		assertTrue(tuning.enabled());
		assertEquals(16, tuning.leaderRadiusFor(2));
		assertEquals(24, tuning.leaderRadiusFor(3));
		assertEquals(8, tuning.rangedStandoffDistanceFor(2));
		assertEquals(12, tuning.rangedStandoffDistanceFor(3));
		assertEquals(4, tuning.maxLineAllies());
		assertTrue(tuning.meleeCohesionEnabled());
		assertEquals(6, tuning.cohesionRadius());
		assertEquals(24, tuning.battleLinesRadius());
		assertEquals(1.1, tuning.battleLinesSpeed());
		assertEquals(List.of(2, 3), tuning.levels());
		assertEquals(20, tuning.checkTicks());
		assertEquals(16, tuning.maxAffectedMonsters());
		assertTrue(tuning.isSkipped("minecraft:wither"));
		assertTrue(tuning.isSkipped("minecraft:warden"));
		assertTrue(tuning.isSkipped("minecraft:zombified_piglin"));
	}
}
