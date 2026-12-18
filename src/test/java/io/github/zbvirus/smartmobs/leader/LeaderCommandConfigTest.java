package io.github.zbvirus.smartmobs.leader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.config.ConfigLoader.LoadResult;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The leader command options in the config schema: defaults, ranges, skipped types and the
 * tuning values read through the loader without a server.
 */
class LeaderCommandConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheLeaderGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject group = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("leader");
		assertNotNull(group, "the default file should have a leader group");
		assertTrue(config.get(ConfigOptions.LEADER_ENABLED));
		assertEquals(10, config.get(ConfigOptions.LEADER_KEEP_DISTANCE));
		assertEquals(4, config.get(ConfigOptions.LEADER_FOLLOW_BAND));
		assertEquals(1.0, config.get(ConfigOptions.LEADER_SPEED));
		assertEquals(20, config.get(ConfigOptions.LEADER_CHECK_TICKS));
		assertEquals(32, config.get(ConfigOptions.LEADER_QUERY_RADIUS));
		assertEquals(8, config.get(ConfigOptions.MAX_AFFECTED_LEADERS));
		assertEquals(0, result.config().correctionCount());
	}

	@Test
	void theTuningReadsTheOptionsAndRevengeSkippedTypes() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		LeaderCommandTuning tuning = LeaderCommandTuning.from(defaults);

		assertTrue(tuning.enabled());
		assertEquals(10, tuning.keepDistance());
		assertEquals(4, tuning.followBand());
		assertEquals(14.0, tuning.bandEnd());
		assertEquals(1.0, tuning.speed());
		assertEquals(20, tuning.checkTicks());
		assertEquals(32, tuning.queryRadius());
		assertEquals(8, tuning.maxAffectedLeaders());
		assertTrue(tuning.isSkipped("minecraft:wither"));
		assertTrue(tuning.isSkipped("minecraft:zombified_piglin"));
	}

	@Test
	void outOfRangeLeaderValuesAreClamped() throws Exception {
		Path file = file();
		Files.writeString(file, "{\"leader\": {\"enabled\": false, \"leaderKeepDistance\": 2,"
				+ " \"leaderFollowBand\": 17, \"leaderSpeed\": 3.1, \"leaderCheckTicks\": 1,"
				+ " \"leaderQueryRadius\": 65, \"maxAffectedLeaders\": 129}}", StandardCharsets.UTF_8);

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(6, result.config().correctionCount());
		assertFalse(result.config().get(ConfigOptions.LEADER_ENABLED));
		assertEquals(3, result.config().get(ConfigOptions.LEADER_KEEP_DISTANCE));
		assertEquals(16, result.config().get(ConfigOptions.LEADER_FOLLOW_BAND));
		assertEquals(3.0, result.config().get(ConfigOptions.LEADER_SPEED));
		assertEquals(2, result.config().get(ConfigOptions.LEADER_CHECK_TICKS));
		assertEquals(64, result.config().get(ConfigOptions.LEADER_QUERY_RADIUS));
		assertEquals(128, result.config().get(ConfigOptions.MAX_AFFECTED_LEADERS));
	}

	@Test
	void tuningValidationRejectsValuesOutsideTheirRange() {
		List<String> skipped = List.of();
		assertThrows(IllegalArgumentException.class,
				() -> new LeaderCommandTuning(true, 2, 4, 1.0, 20, 32, 8, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new LeaderCommandTuning(true, 33, 4, 1.0, 20, 32, 8, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new LeaderCommandTuning(true, 10, 0, 1.0, 20, 32, 8, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new LeaderCommandTuning(true, 10, 17, 1.0, 20, 32, 8, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new LeaderCommandTuning(true, 10, 4, 0.4, 20, 32, 8, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new LeaderCommandTuning(true, 10, 4, 1.0, 1, 32, 8, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new LeaderCommandTuning(true, 10, 4, 1.0, 20, 0, 8, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new LeaderCommandTuning(true, 10, 4, 1.0, 20, 32, 0, skipped));
	}
}
