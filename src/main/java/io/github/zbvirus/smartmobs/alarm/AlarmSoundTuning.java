package io.github.zbvirus.smartmobs.alarm;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The alarm sound options in use for one sound attempt, with no Minecraft class.
 *
 * @param enabled       whether alarm sounds play at all
 * @param volume        the volume passed to the mob's own ambient sound, from 0 to 4
 * @param cooldownTicks the shared per-server minimum time between two alarm sounds, in ticks
 */
public record AlarmSoundTuning(boolean enabled, double volume, int cooldownTicks) {
	public AlarmSoundTuning {
		if (!(volume >= 0.0 && volume <= 4.0)) {
			throw new IllegalArgumentException("The alarm sound volume must be from 0 to 4: " + volume);
		}
		if (cooldownTicks < 1 || cooldownTicks > 400) {
			throw new IllegalArgumentException("The alarm sound cooldown must be from 1 to 400 ticks: " + cooldownTicks);
		}
	}

	/** Reads the alarm sound options from the loaded config. */
	public static AlarmSoundTuning from(SmartMobsConfig config) {
		return new AlarmSoundTuning(config.get(ConfigOptions.ALARM_SOUNDS_ENABLED),
				config.get(ConfigOptions.ALARM_SOUND_VOLUME), config.get(ConfigOptions.ALARM_SOUND_COOLDOWN_TICKS));
	}
}
