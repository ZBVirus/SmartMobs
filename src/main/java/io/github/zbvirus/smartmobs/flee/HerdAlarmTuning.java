package io.github.zbvirus.smartmobs.flee;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The herd alarm options in use for one pass, with no Minecraft class.
 *
 * @param enabled        whether the herd alarm is on
 * @param radius         how far from the fleeing animal herd-mates are alarmed, in blocks
 * @param hopDistance    how far an alarmed animal may pass the alarm on to a visible herd-mate, in blocks
 * @param max            how many herd-mates one alarm may affect
 * @param cooldownTicks  how long an alarmed animal must wait before it can be alarmed again
 * @param levels         the lowest pressure level at which the alarm runs, held as one entry
 */
public record HerdAlarmTuning(boolean enabled, int radius, int hopDistance, int max, int cooldownTicks,
		List<Integer> levels) {
	public HerdAlarmTuning {
		if (radius < 1) {
			throw new IllegalArgumentException("The herd alarm radius must be at least 1: " + radius);
		}
		if (hopDistance < 1) {
			throw new IllegalArgumentException("The herd alarm hop distance must be at least 1: " + hopDistance);
		}
		if (max < 1) {
			throw new IllegalArgumentException("The herd alarm cap must be at least 1: " + max);
		}
		if (cooldownTicks < 0) {
			throw new IllegalArgumentException("The herd alarm cooldown must not be negative: " + cooldownTicks);
		}
		levels = List.copyOf(levels);
		if (levels.size() != 1 || levels.getFirst() < 1 || levels.getFirst() > 4) {
			throw new IllegalArgumentException("The herd alarm level must be a single level from 1 to 4: " + levels);
		}
	}

	/** Reads the herd alarm options from the loaded config. */
	public static HerdAlarmTuning from(SmartMobsConfig config) {
		return new HerdAlarmTuning(config.get(ConfigOptions.HERD_ALARM_ENABLED),
				config.get(ConfigOptions.HERD_ALARM_RADIUS), config.get(ConfigOptions.HERD_ALARM_HOP_DISTANCE),
				config.get(ConfigOptions.HERD_ALARM_MAX),
				config.get(ConfigOptions.HERD_ALARM_COOLDOWN_TICKS), config.get(ConfigOptions.HERD_ALARM_LEVELS));
	}

	/** The lowest pressure level at which the herd alarm runs. */
	public int baseLevel() {
		return levels.getFirst();
	}
}
