package io.github.zbvirus.smartmobs.flee;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The herd alarm options in use for one pass, with no Minecraft class.
 *
 * @param enabled        whether the herd alarm is on
 * @param radius         how far from the fleeing animal herd-mates are alarmed, in blocks
 * @param max            how many herd-mates one alarm may affect
 * @param cooldownTicks  how long an alarmed animal must wait before it can be alarmed again
 */
public record HerdAlarmTuning(boolean enabled, int radius, int max, int cooldownTicks) {
	public HerdAlarmTuning {
		if (radius < 1) {
			throw new IllegalArgumentException("The herd alarm radius must be at least 1: " + radius);
		}
		if (max < 1) {
			throw new IllegalArgumentException("The herd alarm cap must be at least 1: " + max);
		}
		if (cooldownTicks < 0) {
			throw new IllegalArgumentException("The herd alarm cooldown must not be negative: " + cooldownTicks);
		}
	}

	/** Reads the herd alarm options from the loaded config. */
	public static HerdAlarmTuning from(SmartMobsConfig config) {
		return new HerdAlarmTuning(config.get(ConfigOptions.HERD_ALARM_ENABLED),
				config.get(ConfigOptions.HERD_ALARM_RADIUS), config.get(ConfigOptions.HERD_ALARM_MAX),
				config.get(ConfigOptions.HERD_ALARM_COOLDOWN_TICKS));
	}
}
