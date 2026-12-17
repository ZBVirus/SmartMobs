package io.github.zbvirus.smartmobs.threat;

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
 * The threat options in the config schema: their defaults, ranges and list rule, read
 * through the loader without a server.
 */
class ThreatConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheThreatGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject threat = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("threat");
		assertTrue(threat != null, "the default file should have a threat group");
		assertFalse(config.get(ConfigOptions.THREAT_ENABLED));
		assertEquals(0.5, config.get(ConfigOptions.THREAT_ARMOUR_WEIGHT));
		assertEquals(0.5, config.get(ConfigOptions.THREAT_ALLY_WEIGHT));
		assertEquals(1.0, config.get(ConfigOptions.THREAT_BACK_OFF_MARGIN));
		assertEquals(40, config.get(ConfigOptions.THREAT_HESITATION_TICKS));
		assertEquals(60, config.get(ConfigOptions.THREAT_BACK_OFF_TICKS));
		assertEquals(10, config.get(ConfigOptions.THREAT_BACK_OFF_DISTANCE));
		assertEquals(100, config.get(ConfigOptions.THREAT_COOLDOWN_TICKS));
		assertEquals(12, config.get(ConfigOptions.THREAT_ALLY_RADIUS));
		assertEquals(12, config.get(ConfigOptions.THREAT_ASSESS_RADIUS));
		assertEquals(16, config.get(ConfigOptions.THREAT_ASSESS_RADIUS_HIGH));
		assertEquals(List.of(3, 4), config.get(ConfigOptions.THREAT_LEVELS));
		assertEquals(20, config.get(ConfigOptions.THREAT_CHECK_TICKS));
		assertEquals(16, config.get(ConfigOptions.MAX_ASSESSED_MONSTERS));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writeThreat(String json) throws Exception {
		String text = "{\"threat\": " + json + "}";
		Files.writeString(file(), text, StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validThreatValuesAreAccepted() throws Exception {
		Path file = writeThreat("{\"enabled\": true, \"threatArmourWeight\": 1.0, \"threatAllyWeight\": 0.25,"
				+ " \"threatBackOffMargin\": 2.0, \"threatHesitationTicks\": 10, \"threatBackOffTicks\": 20,"
				+ " \"threatBackOffDistance\": 4, \"threatCooldownTicks\": 0, \"threatAllyRadius\": 8,"
				+ " \"threatAssessRadius\": 6, \"threatAssessRadiusHigh\": 10, \"threatLevels\": [2, 4],"
				+ " \"threatCheckTicks\": 2, \"maxAssessedMonsters\": 1}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertTrue(result.config().get(ConfigOptions.THREAT_ENABLED));
		assertEquals(1.0, result.config().get(ConfigOptions.THREAT_ARMOUR_WEIGHT));
		assertEquals(0.25, result.config().get(ConfigOptions.THREAT_ALLY_WEIGHT));
		assertEquals(2.0, result.config().get(ConfigOptions.THREAT_BACK_OFF_MARGIN));
		assertEquals(10, result.config().get(ConfigOptions.THREAT_HESITATION_TICKS));
		assertEquals(20, result.config().get(ConfigOptions.THREAT_BACK_OFF_TICKS));
		assertEquals(4, result.config().get(ConfigOptions.THREAT_BACK_OFF_DISTANCE));
		assertEquals(0, result.config().get(ConfigOptions.THREAT_COOLDOWN_TICKS));
		assertEquals(8, result.config().get(ConfigOptions.THREAT_ALLY_RADIUS));
		assertEquals(6, result.config().get(ConfigOptions.THREAT_ASSESS_RADIUS));
		assertEquals(10, result.config().get(ConfigOptions.THREAT_ASSESS_RADIUS_HIGH));
		assertEquals(List.of(2, 4), result.config().get(ConfigOptions.THREAT_LEVELS));
		assertEquals(2, result.config().get(ConfigOptions.THREAT_CHECK_TICKS));
		assertEquals(1, result.config().get(ConfigOptions.MAX_ASSESSED_MONSTERS));
	}

	@ParameterizedTest(name = "clamps threat value {0} to the nearest limit")
	@ValueSource(strings = {"threatArmourWeight|-0.1|0.0", "threatArmourWeight|2.1|2.0",
			"threatAllyWeight|-0.1|0.0", "threatAllyWeight|2.1|2.0", "threatBackOffMargin|-0.1|0.0",
			"threatBackOffMargin|10.1|10.0", "threatHesitationTicks|0|1", "threatHesitationTicks|1201|1200",
			"threatBackOffTicks|0|1", "threatBackOffTicks|1201|1200", "threatBackOffDistance|0|1",
			"threatBackOffDistance|65|64", "threatCooldownTicks|-1|0", "threatCooldownTicks|1201|1200",
			"threatAllyRadius|0|1", "threatAllyRadius|65|64", "threatAssessRadius|0|1", "threatAssessRadius|65|64",
			"threatAssessRadiusHigh|0|1", "threatAssessRadiusHigh|65|64", "threatCheckTicks|1|2",
			"threatCheckTicks|201|200", "maxAssessedMonsters|0|1", "maxAssessedMonsters|129|128"})
	void outOfRangeThreatValuesAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double expected = Double.parseDouble(parts[2]);
		Path file = writeThreat("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("threat." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "threatArmourWeight" -> result.config().get(ConfigOptions.THREAT_ARMOUR_WEIGHT);
			case "threatAllyWeight" -> result.config().get(ConfigOptions.THREAT_ALLY_WEIGHT);
			case "threatBackOffMargin" -> result.config().get(ConfigOptions.THREAT_BACK_OFF_MARGIN);
			case "threatHesitationTicks" -> result.config().get(ConfigOptions.THREAT_HESITATION_TICKS);
			case "threatBackOffTicks" -> result.config().get(ConfigOptions.THREAT_BACK_OFF_TICKS);
			case "threatBackOffDistance" -> result.config().get(ConfigOptions.THREAT_BACK_OFF_DISTANCE);
			case "threatCooldownTicks" -> result.config().get(ConfigOptions.THREAT_COOLDOWN_TICKS);
			case "threatAllyRadius" -> result.config().get(ConfigOptions.THREAT_ALLY_RADIUS);
			case "threatAssessRadius" -> result.config().get(ConfigOptions.THREAT_ASSESS_RADIUS);
			case "threatAssessRadiusHigh" -> result.config().get(ConfigOptions.THREAT_ASSESS_RADIUS_HIGH);
			case "threatCheckTicks" -> result.config().get(ConfigOptions.THREAT_CHECK_TICKS);
			case "maxAssessedMonsters" -> result.config().get(ConfigOptions.MAX_ASSESSED_MONSTERS);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
		assertEquals(expected, Double.parseDouble(correction.usedValue()), 1.0e-9);
	}

	@ParameterizedTest(name = "invalid threatLevels {0} falls back to [3, 4]")
	@ValueSource(strings = {"[4, 3]", "[3, 3]", "[3]", "[3, 4, 5]", "[]", "[0, 4]", "[3, 5]", "[3, \"4\"]", "3",
			"null"})
	void invalidThreatLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writeThreat("{\"threatLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("threat.threatLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(3, 4), result.config().get(ConfigOptions.THREAT_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeThreat("{\"enabled\": \"true\", \"threatHesitationTicks\": \"40\","
				+ " \"threatArmourWeight\": \"heavy\", \"threatLevels\": [3, 4]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(3, result.config().correctionCount());
		assertEquals(false, result.config().get(ConfigOptions.THREAT_ENABLED));
		assertEquals(40, result.config().get(ConfigOptions.THREAT_HESITATION_TICKS));
		assertEquals(0.5, result.config().get(ConfigOptions.THREAT_ARMOUR_WEIGHT));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptionsAndRevengeSkippedTypes() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		ThreatTuning tuning = ThreatTuning.from(defaults);

		assertFalse(tuning.enabled());
		assertEquals(0.5, tuning.armourWeight());
		assertEquals(0.5, tuning.allyWeight());
		assertEquals(1.0, tuning.backOffMargin());
		assertEquals(40, tuning.hesitationTicks());
		assertEquals(60, tuning.backOffTicks());
		assertEquals(10, tuning.backOffDistance());
		assertEquals(100, tuning.cooldownTicks());
		assertEquals(12, tuning.allyRadius());
		assertEquals(12, tuning.assessRadius());
		assertEquals(16, tuning.assessRadiusHigh());
		assertEquals(List.of(3, 4), tuning.levels());
		assertEquals(3, tuning.baseLevel());
		assertEquals(4, tuning.highLevel());
		assertEquals(20, tuning.checkTicks());
		assertEquals(16, tuning.maxAssessedMonsters());
		assertTrue(tuning.isSkipped("minecraft:wither"));
		assertTrue(tuning.isSkipped("minecraft:warden"));
		assertTrue(tuning.isSkipped("minecraft:zombified_piglin"));
	}
}
