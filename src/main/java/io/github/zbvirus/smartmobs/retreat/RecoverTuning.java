package io.github.zbvirus.smartmobs.retreat;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The recovery options in use, with no Minecraft class. The record is built from the loaded
 * config and passed to the pure rules, so unit tests can use any values.
 *
 * @param enabled        whether the recovery mechanic is on
 * @param healthFraction the health fraction below which a finished retreat enters recovery
 * @param maxTicks       how long a recovery lasts at most, in ticks
 * @param safeDistance   distance from the threat beyond which the recovery ends, in blocks
 * @param speed          navigation speed multiplier for the one hiding move
 * @param levels         the lowest pressure level of each active step
 */
public record RecoverTuning(boolean enabled, double healthFraction, int maxTicks, int safeDistance, double speed,
		List<Integer> levels) {
	public RecoverTuning {
		levels = List.copyOf(levels);
		if (levels.isEmpty()) {
			throw new IllegalArgumentException("At least one recover level is required");
		}
		for (int i = 0; i < levels.size(); i++) {
			int level = levels.get(i);
			if (level < 1 || level > 4) {
				throw new IllegalArgumentException("A recover level must be from 1 to 4: " + level);
			}
			if (i > 0 && level <= levels.get(i - 1)) {
				throw new IllegalArgumentException("The recover levels must be strictly increasing: " + levels);
			}
		}
		if (healthFraction <= 0.0 || healthFraction > 1.0) {
			throw new IllegalArgumentException(
					"The recover health fraction must be above 0 and at most 1: " + healthFraction);
		}
		if (maxTicks < 1) {
			throw new IllegalArgumentException("The recover duration must be at least 1: " + maxTicks);
		}
		if (safeDistance < 1) {
			throw new IllegalArgumentException("The recover safe distance must be at least 1: " + safeDistance);
		}
		if (speed <= 0.0) {
			throw new IllegalArgumentException("The recover speed must be positive: " + speed);
		}
	}

	/** Reads the recover options from the loaded config. */
	public static RecoverTuning from(SmartMobsConfig config) {
		return new RecoverTuning(config.get(ConfigOptions.RECOVER_ENABLED),
				config.get(ConfigOptions.RECOVER_HEALTH_FRACTION),
				config.get(ConfigOptions.RECOVER_MAX_TICKS),
				config.get(ConfigOptions.RECOVER_SAFE_DISTANCE),
				config.get(ConfigOptions.RECOVER_SPEED),
				config.get(ConfigOptions.RECOVER_LEVELS));
	}

	/** The lowest pressure level at which the recovery runs. */
	public int baseLevel() {
		return levels.get(0);
	}
}
