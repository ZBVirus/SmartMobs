package io.github.zbvirus.smartmobs.patrol;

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
 * The patrol options in the config schema: their defaults, ranges and list rule, read
 * through the loader without a server.
 */
class PatrolConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasThePatrolGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject patrol = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("patrol");
		assertTrue(patrol != null, "the default file should have a patrol group");
		assertTrue(config.get(ConfigOptions.PATROL_ENABLED));
		assertEquals(8, config.get(ConfigOptions.PATROL_RADIUS));
		assertEquals(12, config.get(ConfigOptions.PATROL_RADIUS_HIGH));
		assertEquals(3, config.get(ConfigOptions.PATROL_POINTS));
		assertEquals(200, config.get(ConfigOptions.PATROL_DURATION_TICKS));
		assertEquals(400, config.get(ConfigOptions.PATROL_DURATION_TICKS_HIGH));
		assertEquals(1.0, config.get(ConfigOptions.PATROL_SPEED));
		assertEquals(20, config.get(ConfigOptions.PATROL_WAYPOINT_PAUSE_TICKS));
		assertEquals(200, config.get(ConfigOptions.PATROL_COOLDOWN_TICKS));
		assertEquals(List.of(3, 4), config.get(ConfigOptions.PATROL_LEVELS));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writePatrol(String json) throws Exception {
		String text = "{\"patrol\": " + json + "}";
		Files.writeString(file(), text, StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validPatrolValuesAreAccepted() throws Exception {
		Path file = writePatrol("{\"enabled\": false, \"patrolRadius\": 5, \"patrolRadiusHigh\": 10,"
				+ " \"patrolPoints\": 4, \"patrolDurationTicks\": 30, \"patrolDurationTicksHigh\": 60,"
				+ " \"patrolSpeed\": 1.5, \"patrolWaypointPauseTicks\": 5, \"patrolCooldownTicks\": 0,"
				+ " \"patrolLevels\": [1, 4]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.PATROL_ENABLED));
		assertEquals(5, result.config().get(ConfigOptions.PATROL_RADIUS));
		assertEquals(10, result.config().get(ConfigOptions.PATROL_RADIUS_HIGH));
		assertEquals(4, result.config().get(ConfigOptions.PATROL_POINTS));
		assertEquals(30, result.config().get(ConfigOptions.PATROL_DURATION_TICKS));
		assertEquals(60, result.config().get(ConfigOptions.PATROL_DURATION_TICKS_HIGH));
		assertEquals(1.5, result.config().get(ConfigOptions.PATROL_SPEED));
		assertEquals(5, result.config().get(ConfigOptions.PATROL_WAYPOINT_PAUSE_TICKS));
		assertEquals(0, result.config().get(ConfigOptions.PATROL_COOLDOWN_TICKS));
		assertEquals(List.of(1, 4), result.config().get(ConfigOptions.PATROL_LEVELS));
	}

	@ParameterizedTest(name = "clamps patrol value {0} to the nearest limit")
	@ValueSource(strings = {"patrolRadius|0|1", "patrolRadius|65|64", "patrolRadiusHigh|0|1", "patrolRadiusHigh|65|64",
			"patrolPoints|0|1", "patrolPoints|5|4", "patrolDurationTicks|0|1", "patrolDurationTicks|1201|1200",
			"patrolDurationTicksHigh|0|1", "patrolDurationTicksHigh|1201|1200", "patrolSpeed|0.4|0.5",
			"patrolSpeed|3.1|3.0", "patrolWaypointPauseTicks|-1|0", "patrolWaypointPauseTicks|201|200",
			"patrolCooldownTicks|-1|0", "patrolCooldownTicks|1201|1200"})
	void outOfRangePatrolNumbersAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		double written = Double.parseDouble(parts[1]);
		double expected = Double.parseDouble(parts[2]);
		Path file = writePatrol("{\"" + key + "\": " + parts[1] + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("patrol." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		double used = switch (key) {
			case "patrolRadius" -> result.config().get(ConfigOptions.PATROL_RADIUS);
			case "patrolRadiusHigh" -> result.config().get(ConfigOptions.PATROL_RADIUS_HIGH);
			case "patrolPoints" -> result.config().get(ConfigOptions.PATROL_POINTS);
			case "patrolDurationTicks" -> result.config().get(ConfigOptions.PATROL_DURATION_TICKS);
			case "patrolDurationTicksHigh" -> result.config().get(ConfigOptions.PATROL_DURATION_TICKS_HIGH);
			case "patrolSpeed" -> result.config().get(ConfigOptions.PATROL_SPEED);
			case "patrolWaypointPauseTicks" -> result.config().get(ConfigOptions.PATROL_WAYPOINT_PAUSE_TICKS);
			case "patrolCooldownTicks" -> result.config().get(ConfigOptions.PATROL_COOLDOWN_TICKS);
			default -> throw new AssertionError(key);
		};
		assertEquals(expected, used, 1.0e-9);
		assertEquals(expected, Double.parseDouble(correction.usedValue()), 1.0e-9);
	}

	@ParameterizedTest(name = "invalid patrolLevels {0} falls back to [3, 4]")
	@ValueSource(strings = {"[4, 3]", "[3, 3]", "[3]", "[3, 4, 4]", "[]", "[0, 4]", "[3, 5]", "[3, \"4\"]", "3", "null"})
	void invalidPatrolLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writePatrol("{\"patrolLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("patrol.patrolLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(3, 4), result.config().get(ConfigOptions.PATROL_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writePatrol("{\"enabled\": \"true\", \"patrolRadius\": \"8\", \"patrolPoints\": 3.5,"
				+ " \"patrolSpeed\": \"fast\", \"patrolLevels\": [3, 4]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(4, result.config().correctionCount());
		assertEquals(true, result.config().get(ConfigOptions.PATROL_ENABLED));
		assertEquals(8, result.config().get(ConfigOptions.PATROL_RADIUS));
		assertEquals(3, result.config().get(ConfigOptions.PATROL_POINTS));
		assertEquals(1.0, result.config().get(ConfigOptions.PATROL_SPEED));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptionsAndRevengeSkippedTypes() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		PatrolTuning tuning = PatrolTuning.from(defaults);

		assertTrue(tuning.enabled());
		assertEquals(8, tuning.radius());
		assertEquals(12, tuning.radiusHigh());
		assertEquals(3, tuning.points());
		assertEquals(200, tuning.durationTicks());
		assertEquals(400, tuning.durationTicksHigh());
		assertEquals(1.0, tuning.speed());
		assertEquals(20, tuning.waypointPauseTicks());
		assertEquals(200, tuning.cooldownTicks());
		assertEquals(List.of(3, 4), tuning.levels());
		assertEquals(3, tuning.baseLevel());
		assertEquals(4, tuning.highLevel());
		assertEquals(200, tuning.durationTicksFor(3));
		assertEquals(400, tuning.durationTicksFor(4));
		assertEquals(8, tuning.radiusFor(3));
		assertEquals(12, tuning.radiusFor(4));
		assertTrue(tuning.isSkipped("minecraft:wither"));
		assertTrue(tuning.isSkipped("minecraft:warden"));
		assertTrue(tuning.isSkipped("minecraft:zombified_piglin"));
		assertFalse(tuning.isSkipped("minecraft:zombie"));
	}
}
