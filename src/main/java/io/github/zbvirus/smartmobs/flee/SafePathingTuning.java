package io.github.zbvirus.smartmobs.flee;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The danger-aware pathing options in use, with no Minecraft class. The record is built from
 * the loaded config and passed to the pure rules and the block helper, so unit tests can use
 * any values.
 *
 * @param enabled whether candidate destinations are checked for hazards
 * @param maxDrop the deepest drop below a destination that is still considered safe
 */
public record SafePathingTuning(boolean enabled, int maxDrop) {
	public SafePathingTuning {
		if (maxDrop < 0 || maxDrop > 16) {
			throw new IllegalArgumentException("The maximum safe drop must be from 0 to 16 blocks: " + maxDrop);
		}
	}

	/** Reads the danger-aware pathing options from the loaded config. */
	public static SafePathingTuning from(SmartMobsConfig config) {
		return new SafePathingTuning(config.get(ConfigOptions.SAFE_PATHING_ENABLED),
				config.get(ConfigOptions.SAFE_PATH_MAX_DROP));
	}
}
