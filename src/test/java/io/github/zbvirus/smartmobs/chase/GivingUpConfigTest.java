package io.github.zbvirus.smartmobs.chase;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
 * The giving-up options in the config schema: their defaults, the ranges and the list rule,
 * read through the loader without a server.
 */
class GivingUpConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	@Test
	void theDefaultFileHasTheGivingUpGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject giveUp = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("giveUp");
		assertTrue(giveUp != null, "the default file should have a giveUp group");
		assertTrue(config.get(ConfigOptions.GIVE_UP_ENABLED));
		assertEquals(30, config.get(ConfigOptions.GIVE_UP_SECONDS));
		assertEquals(48, config.get(ConfigOptions.GIVE_UP_DISTANCE));
		assertEquals(60, config.get(ConfigOptions.GIVE_UP_SECONDS_HIGH));
		assertEquals(96, config.get(ConfigOptions.GIVE_UP_DISTANCE_HIGH));
		assertEquals(120, config.get(ConfigOptions.GIVE_UP_SECONDS_MAX));
		assertEquals(192, config.get(ConfigOptions.GIVE_UP_DISTANCE_MAX));
		assertEquals(List.of(3, 4), config.get(ConfigOptions.GIVE_UP_LEVELS));
		assertEquals(100, config.get(ConfigOptions.GIVE_UP_COOLDOWN_TICKS));
		assertEquals(20, config.get(ConfigOptions.GIVE_UP_CHECK_TICKS));
		assertEquals(64, config.get(ConfigOptions.GIVE_UP_TRACKING_RADIUS));
		assertEquals(32, config.get(ConfigOptions.MAX_TRACKED_MOBS));
		assertEquals(0, result.config().correctionCount());
	}

	private Path writeGiveUp(String json) throws Exception {
		String text = "{\"giveUp\": " + json + "}";
		Files.writeString(file(), text, StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void validGiveUpValuesAreAccepted() throws Exception {
		Path file = writeGiveUp("{\"enabled\": false, \"giveUpSeconds\": 5, \"giveUpDistance\": 12,"
				+ " \"giveUpSecondsHigh\": 6, \"giveUpDistanceHigh\": 16, \"giveUpSecondsMax\": 7,"
				+ " \"giveUpDistanceMax\": 20, \"giveUpLevels\": [2, 4], \"giveUpCooldownTicks\": 0,"
				+ " \"giveUpCheckTicks\": 2, \"giveUpTrackingRadius\": 1, \"maxTrackedMobs\": 1}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		assertEquals(false, result.config().get(ConfigOptions.GIVE_UP_ENABLED));
		assertEquals(5, result.config().get(ConfigOptions.GIVE_UP_SECONDS));
		assertEquals(List.of(2, 4), result.config().get(ConfigOptions.GIVE_UP_LEVELS));
		assertEquals(0, result.config().get(ConfigOptions.GIVE_UP_COOLDOWN_TICKS));
		assertEquals(2, result.config().get(ConfigOptions.GIVE_UP_CHECK_TICKS));
	}

	@ParameterizedTest(name = "clamps giveUp value {0} to the nearest limit")
	@ValueSource(strings = {"giveUpSeconds|0|1", "giveUpSeconds|301|300", "giveUpDistance|0|1",
			"giveUpDistance|257|256", "giveUpSecondsHigh|0|1", "giveUpDistanceHigh|257|256",
			"giveUpSecondsMax|301|300", "giveUpDistanceMax|257|256", "giveUpCooldownTicks|-1|0",
			"giveUpCooldownTicks|1201|1200", "giveUpCheckTicks|1|2", "giveUpCheckTicks|201|200",
			"giveUpTrackingRadius|0|1", "giveUpTrackingRadius|65|64", "maxTrackedMobs|0|1", "maxTrackedMobs|129|128"})
	void outOfRangeGiveUpNumbersAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		int written = Integer.parseInt(parts[1]);
		int expected = Integer.parseInt(parts[2]);
		Path file = writeGiveUp("{\"" + key + "\": " + written + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("giveUp." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		assertEquals(expected, switch (key) {
			case "giveUpSeconds" -> result.config().get(ConfigOptions.GIVE_UP_SECONDS);
			case "giveUpDistance" -> result.config().get(ConfigOptions.GIVE_UP_DISTANCE);
			case "giveUpSecondsHigh" -> result.config().get(ConfigOptions.GIVE_UP_SECONDS_HIGH);
			case "giveUpDistanceHigh" -> result.config().get(ConfigOptions.GIVE_UP_DISTANCE_HIGH);
			case "giveUpSecondsMax" -> result.config().get(ConfigOptions.GIVE_UP_SECONDS_MAX);
			case "giveUpDistanceMax" -> result.config().get(ConfigOptions.GIVE_UP_DISTANCE_MAX);
			case "giveUpCooldownTicks" -> result.config().get(ConfigOptions.GIVE_UP_COOLDOWN_TICKS);
			case "giveUpCheckTicks" -> result.config().get(ConfigOptions.GIVE_UP_CHECK_TICKS);
			case "giveUpTrackingRadius" -> result.config().get(ConfigOptions.GIVE_UP_TRACKING_RADIUS);
			case "maxTrackedMobs" -> result.config().get(ConfigOptions.MAX_TRACKED_MOBS);
			default -> throw new AssertionError(key);
		});
		// The correction clamps to the nearest limit, not the default.
		assertEquals(String.valueOf(expected), correction.usedValue());
	}

	@ParameterizedTest(name = "invalid giveUpLevels {0} falls back to [3, 4]")
	@ValueSource(strings = {"[4, 3]", "[3, 3]", "[3]", "[3, 4, 5]", "[]", "[0, 4]", "[3, 5]", "[3, \"4\"]", "3", "null"})
	void invalidGiveUpLevelsFallBackToTheDefault(String json) throws Exception {
		Path file = writeGiveUp("{\"giveUpLevels\": " + json + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		assertEquals("giveUp.giveUpLevels", result.config().corrections().getFirst().path());
		assertEquals(Reason.INVALID, result.config().corrections().getFirst().reason());
		assertEquals(List.of(3, 4), result.config().get(ConfigOptions.GIVE_UP_LEVELS));
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeGiveUp("{\"enabled\": \"true\", \"giveUpSeconds\": \"30\", \"giveUpDistance\": 4.5,"
				+ " \"giveUpLevels\": [3, 4]}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(3, result.config().correctionCount());
		assertEquals(true, result.config().get(ConfigOptions.GIVE_UP_ENABLED));
		assertEquals(30, result.config().get(ConfigOptions.GIVE_UP_SECONDS));
		assertEquals(48, result.config().get(ConfigOptions.GIVE_UP_DISTANCE));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theTuningReadsTheOptionsAndRevengeSkippedTypes() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		ChaseTuning tuning = ChaseTuning.from(defaults);

		assertEquals(true, tuning.enabled());
		assertEquals(30, tuning.secondsFor(1));
		assertEquals(48, tuning.distanceFor(2));
		assertEquals(60, tuning.secondsFor(3));
		assertEquals(96, tuning.distanceFor(3));
		assertEquals(120, tuning.secondsFor(4));
		assertEquals(192, tuning.distanceFor(4));
		assertEquals(100, tuning.cooldownTicks());
		assertEquals(20, tuning.checkTicks());
		assertEquals(64, tuning.trackingRadius());
		assertEquals(32, tuning.maxTrackedMobs());
		assertTrue(tuning.isSkipped("minecraft:wither"));
		assertTrue(tuning.isSkipped("minecraft:warden"));
	}
}
