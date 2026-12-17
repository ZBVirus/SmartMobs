package io.github.zbvirus.smartmobs.breach;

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
 * The breaching options in the config schema: their defaults, ranges, list rule and the
 * tuning read through the loader without a server.
 */
class BreachConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheBreachGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject group = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("breach");
		assertNotNull(group, "the default file should have a breach group");
		assertTrue(config.get(ConfigOptions.BREACH_ENABLED), "breaching is on by default");
		assertEquals(16, config.get(ConfigOptions.BREACH_LEADER_RADIUS));
		assertEquals(24, config.get(ConfigOptions.BREACH_LEADER_RADIUS_HIGH));
		assertEquals(3, config.get(ConfigOptions.BREACH_MIN_GROUP));
		assertEquals(8, config.get(ConfigOptions.BREACH_GROUP_RADIUS));
		assertEquals(6, config.get(ConfigOptions.BREACH_RADIUS));
		assertEquals(8, config.get(ConfigOptions.BREACH_RADIUS_HIGH));
		assertEquals(3.0, config.get(ConfigOptions.BREACH_MAX_BLAST_RESISTANCE));
		assertEquals(6.0, config.get(ConfigOptions.BREACH_MAX_BLAST_RESISTANCE_HIGH));
		assertEquals(1.1, config.get(ConfigOptions.BREACH_SPEED));
		assertEquals(List.of(2, 3), config.get(ConfigOptions.BREACH_LEVELS));
		assertEquals(20, config.get(ConfigOptions.BREACH_CHECK_TICKS));
		assertEquals(24, config.get(ConfigOptions.BREACH_QUERY_RADIUS));
		assertEquals(8, config.get(ConfigOptions.BREACH_MAX_AFFECTED_CREEPERS));
		assertEquals(30, config.get(ConfigOptions.BREACH_LAST_SEEN_SECONDS));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writeBreach(String json) throws Exception {
		Files.writeString(file(), "{\"breach\": " + json + "}", StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validBreachValuesAreAccepted() throws Exception {
		Path file = writeBreach("{\"enabled\": false, \"breachLeaderRadius\": 5, \"breachLeaderRadiusHigh\": 30,"
				+ " \"breachMinGroup\": 2, \"breachGroupRadius\": 4, \"breachRadius\": 3, \"breachRadiusHigh\": 9,"
				+ " \"breachMaxBlastResistance\": 1.5, \"breachMaxBlastResistanceHigh\": 7.5, \"breachSpeed\": 1.5,"
				+ " \"breachLevels\": [1, 4], \"breachCheckTicks\": 2, \"breachQueryRadius\": 10,"
				+ " \"maxAffectedCreepers\": 1, \"breachLastSeenSeconds\": 12}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.BREACH_ENABLED));
		assertEquals(5, result.config().get(ConfigOptions.BREACH_LEADER_RADIUS));
		assertEquals(30, result.config().get(ConfigOptions.BREACH_LEADER_RADIUS_HIGH));
		assertEquals(2, result.config().get(ConfigOptions.BREACH_MIN_GROUP));
		assertEquals(4, result.config().get(ConfigOptions.BREACH_GROUP_RADIUS));
		assertEquals(3, result.config().get(ConfigOptions.BREACH_RADIUS));
		assertEquals(9, result.config().get(ConfigOptions.BREACH_RADIUS_HIGH));
		assertEquals(1.5, result.config().get(ConfigOptions.BREACH_MAX_BLAST_RESISTANCE));
		assertEquals(7.5, result.config().get(ConfigOptions.BREACH_MAX_BLAST_RESISTANCE_HIGH));
		assertEquals(1.5, result.config().get(ConfigOptions.BREACH_SPEED));
		assertEquals(List.of(1, 4), result.config().get(ConfigOptions.BREACH_LEVELS));
		assertEquals(2, result.config().get(ConfigOptions.BREACH_CHECK_TICKS));
		assertEquals(10, result.config().get(ConfigOptions.BREACH_QUERY_RADIUS));
		assertEquals(1, result.config().get(ConfigOptions.BREACH_MAX_AFFECTED_CREEPERS));
		assertEquals(12, result.config().get(ConfigOptions.BREACH_LAST_SEEN_SECONDS));
	}

	@ParameterizedTest(name = "clamps breach value {0} to the nearest limit")
	@ValueSource(strings = {"breachLeaderRadius|0|1", "breachLeaderRadius|65|64", "breachLeaderRadiusHigh|0|1",
			"breachLeaderRadiusHigh|65|64", "breachMinGroup|0|1", "breachMinGroup|13|12", "breachGroupRadius|0|1",
			"breachGroupRadius|65|64", "breachRadius|0|1", "breachRadius|65|64", "breachRadiusHigh|0|1",
			"breachRadiusHigh|65|64", "breachMaxBlastResistance|-0.1|0.0", "breachMaxBlastResistance|1201|1200.0",
			"breachMaxBlastResistanceHigh|-0.1|0.0", "breachMaxBlastResistanceHigh|1201|1200.0", "breachSpeed|0.4|0.5",
			"breachSpeed|3.1|3.0", "breachCheckTicks|1|2", "breachCheckTicks|201|200", "breachQueryRadius|0|1",
			"breachQueryRadius|65|64", "maxAffectedCreepers|0|1", "maxAffectedCreepers|129|128",
			"breachLastSeenSeconds|0|1", "breachLastSeenSeconds|301|300"})
	void outOfRangeBreachValuesAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double expected = Double.parseDouble(parts[2]);
		Path file = writeBreach("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("breach." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "breachLeaderRadius" -> result.config().get(ConfigOptions.BREACH_LEADER_RADIUS);
			case "breachLeaderRadiusHigh" -> result.config().get(ConfigOptions.BREACH_LEADER_RADIUS_HIGH);
			case "breachMinGroup" -> result.config().get(ConfigOptions.BREACH_MIN_GROUP);
			case "breachGroupRadius" -> result.config().get(ConfigOptions.BREACH_GROUP_RADIUS);
			case "breachRadius" -> result.config().get(ConfigOptions.BREACH_RADIUS);
			case "breachRadiusHigh" -> result.config().get(ConfigOptions.BREACH_RADIUS_HIGH);
			case "breachMaxBlastResistance" -> result.config().get(ConfigOptions.BREACH_MAX_BLAST_RESISTANCE);
			case "breachMaxBlastResistanceHigh" -> result.config().get(ConfigOptions.BREACH_MAX_BLAST_RESISTANCE_HIGH);
			case "breachSpeed" -> result.config().get(ConfigOptions.BREACH_SPEED);
			case "breachCheckTicks" -> result.config().get(ConfigOptions.BREACH_CHECK_TICKS);
			case "breachQueryRadius" -> result.config().get(ConfigOptions.BREACH_QUERY_RADIUS);
			case "maxAffectedCreepers" -> result.config().get(ConfigOptions.BREACH_MAX_AFFECTED_CREEPERS);
			case "breachLastSeenSeconds" -> result.config().get(ConfigOptions.BREACH_LAST_SEEN_SECONDS);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
		assertEquals(expected, Double.parseDouble(correction.usedValue()), 1.0e-9);
	}

	@ParameterizedTest(name = "invalid breachLevels {0} falls back to [2, 3]")
	@ValueSource(strings = {"[3, 2]", "[2, 2]", "[2]", "[2, 3, 4]", "[]", "[0, 3]", "[2, 5]", "[2, \"3\"]", "3", "null"})
	void invalidBreachLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writeBreach("{\"breachLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("breach.breachLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(2, 3), result.config().get(ConfigOptions.BREACH_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeBreach("{\"enabled\": \"true\", \"breachMinGroup\": \"3\", \"breachSpeed\": \"fast\","
				+ " \"breachLevels\": [2, 3]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(3, result.config().correctionCount());
		assertTrue(result.config().get(ConfigOptions.BREACH_ENABLED));
		assertEquals(3, result.config().get(ConfigOptions.BREACH_MIN_GROUP));
		assertEquals(1.1, result.config().get(ConfigOptions.BREACH_SPEED));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptionsAndRevengeSkippedTypes() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		BreachTuning tuning = BreachTuning.from(defaults);

		assertTrue(tuning.enabled());
		assertEquals(16, tuning.leaderRadius());
		assertEquals(24, tuning.leaderRadiusHigh());
		assertEquals(3, tuning.minGroup());
		assertEquals(8, tuning.groupRadius());
		assertEquals(6, tuning.radius());
		assertEquals(8, tuning.radiusHigh());
		assertEquals(3.0, tuning.maxBlastResistance());
		assertEquals(6.0, tuning.maxBlastResistanceHigh());
		assertEquals(1.1, tuning.speed());
		assertEquals(List.of(2, 3), tuning.levels());
		assertEquals(20, tuning.checkTicks());
		assertEquals(24, tuning.queryRadius());
		assertEquals(8, tuning.maxAffectedCreepers());
		assertEquals(30, tuning.lastSeenSeconds());
		assertTrue(tuning.isSkipped("minecraft:wither"));
		assertTrue(tuning.isSkipped("minecraft:warden"));
		assertTrue(tuning.isSkipped("minecraft:zombified_piglin"));
	}
}
