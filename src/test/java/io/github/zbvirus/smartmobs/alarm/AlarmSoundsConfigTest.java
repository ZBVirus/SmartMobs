package io.github.zbvirus.smartmobs.alarm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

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
 * The alarm sound options in the config schema: defaults, ranges, validation, the tuning
 * reader and the removed reinforcement sound option as an unknown key. No server is
 * involved.
 */
class AlarmSoundsConfigTest {
	@TempDir
	Path directory;

	private Path file() {
		return directory.resolve("smartmobs.json");
	}

	private Path writeAlarmSounds(String json) throws Exception {
		Files.writeString(file(), "{\"alarmSounds\": " + json + "}", StandardCharsets.UTF_8);
		return file();
	}

	@Test
	void theDefaultFileHasTheAlarmSoundsGroupWithItsDefaults() throws Exception {
		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		SmartMobsConfig config = result.config();
		JsonObject alarmSounds = SmartMobsConfig.defaults(ConfigOptions.SCHEMA).toJson().getAsJsonObject("alarmSounds");
		assertTrue(alarmSounds != null, "the default file should have an alarmSounds group");
		assertTrue(config.get(ConfigOptions.ALARM_SOUNDS_ENABLED));
		assertEquals(1.0, config.get(ConfigOptions.ALARM_SOUND_VOLUME));
		assertEquals(40, config.get(ConfigOptions.ALARM_SOUND_COOLDOWN_TICKS));
		assertEquals(0, result.config().correctionCount());

		assertEquals("alarmSounds", ConfigOptions.ALARM_SOUNDS_ENABLED.group());
		assertEquals("enabled", ConfigOptions.ALARM_SOUNDS_ENABLED.key());
		assertEquals("alarmSounds", ConfigOptions.ALARM_SOUND_VOLUME.group());
		assertEquals("alarmSoundVolume", ConfigOptions.ALARM_SOUND_VOLUME.key());
		assertEquals(0.0, ConfigOptions.ALARM_SOUND_VOLUME.min());
		assertEquals(4.0, ConfigOptions.ALARM_SOUND_VOLUME.max());
		assertEquals("alarmSoundCooldownTicks", ConfigOptions.ALARM_SOUND_COOLDOWN_TICKS.key());
		assertEquals(1, ConfigOptions.ALARM_SOUND_COOLDOWN_TICKS.min());
		assertEquals(400, ConfigOptions.ALARM_SOUND_COOLDOWN_TICKS.max());
	}

	@Test
	void validAlarmValuesAreAccepted() throws Exception {
		Path file = writeAlarmSounds("{\"enabled\": false, \"alarmSoundVolume\": 2.5, \"alarmSoundCooldownTicks\": 200}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(0, result.config().correctionCount());
		SmartMobsConfig config = result.config();
		assertFalse(config.get(ConfigOptions.ALARM_SOUNDS_ENABLED));
		assertEquals(2.5, config.get(ConfigOptions.ALARM_SOUND_VOLUME));
		assertEquals(200, config.get(ConfigOptions.ALARM_SOUND_COOLDOWN_TICKS));
	}

	@ParameterizedTest(name = "clamps alarmSounds.{0} = {1} to {2}")
	@ValueSource(strings = {"alarmSoundVolume|-0.5|0.0", "alarmSoundVolume|4.5|4.0", "alarmSoundCooldownTicks|0|1",
			"alarmSoundCooldownTicks|401|400"})
	void outOfRangeAlarmNumbersAreClamped(String spec) throws Exception {
		String[] parts = spec.split("\\|");
		String key = parts[0];
		String written = parts[1];
		double expected = Double.parseDouble(parts[2]);
		Path file = writeAlarmSounds("{\"" + key + "\": " + written + "}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(1, result.config().correctionCount());
		Correction correction = result.config().corrections().getFirst();
		assertEquals("alarmSounds." + key, correction.path());
		assertEquals(Reason.OUT_OF_RANGE, correction.reason());
		if (key.equals("alarmSoundVolume")) {
			assertEquals(expected, result.config().get(ConfigOptions.ALARM_SOUND_VOLUME));
		} else {
			assertEquals((int) expected, result.config().get(ConfigOptions.ALARM_SOUND_COOLDOWN_TICKS));
		}
		assertEquals(parts[2], correction.usedValue());
	}

	@Test
	void wrongTypesUseTheDefaultsWithWarnings() throws Exception {
		Path file = writeAlarmSounds(
				"{\"enabled\": \"true\", \"alarmSoundVolume\": \"1.0\", \"alarmSoundCooldownTicks\": \"40\"}");

		LoadResult result = ConfigLoader.load(file, ConfigOptions.SCHEMA);

		assertEquals(3, result.config().correctionCount());
		assertTrue(result.config().get(ConfigOptions.ALARM_SOUNDS_ENABLED));
		assertEquals(1.0, result.config().get(ConfigOptions.ALARM_SOUND_VOLUME));
		assertEquals(40, result.config().get(ConfigOptions.ALARM_SOUND_COOLDOWN_TICKS));
		assertEquals(Reason.WRONG_TYPE, result.config().corrections().getFirst().reason());
	}

	@Test
	void theRemovedReinforcementSoundOptionIsAnUnknownKeyWithAWarning() throws Exception {
		Files.writeString(file(), "{\"reinforcements\": {\"reinforcementAlertSoundCooldownTicks\": 40}}",
				StandardCharsets.UTF_8);

		LoadResult result = ConfigLoader.load(file(), ConfigOptions.SCHEMA);

		Correction correction = result.config().corrections().getFirst();
		assertEquals(1, result.config().correctionCount());
		assertEquals("reinforcements.reinforcementAlertSoundCooldownTicks", correction.path());
		assertEquals(Reason.UNKNOWN_KEY, correction.reason());
		assertEquals("40", correction.badValue());
		assertEquals(40, result.config().get(ConfigOptions.ALARM_SOUND_COOLDOWN_TICKS),
				"the shared alarm cooldown still has its default");
	}

	@Test
	void theTuningReadsTheAlarmSoundOptions() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(ConfigOptions.SCHEMA);
		AlarmSoundTuning tuning = AlarmSoundTuning.from(defaults);

		assertTrue(tuning.enabled());
		assertEquals(1.0, tuning.volume());
		assertEquals(40, tuning.cooldownTicks());
	}
}
