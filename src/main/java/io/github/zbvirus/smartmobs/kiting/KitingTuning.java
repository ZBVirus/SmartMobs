package io.github.zbvirus.smartmobs.kiting;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The keeping-distance options in use for one pass or one kiting move, with no Minecraft
 * class. The record is built from the loaded config and passed to the pure rules, so unit
 * tests can use any values.
 *
 * @param enabled               whether the mechanic is on
 * @param minDistance           distance below which a close target starts a kiting move
 * @param maxDistance           distance from the target at which the base kiting move ends
 * @param maxDistanceHigh       distance from the target at which the stronger step ends
 * @param speed                 navigation speed multiplier while kiting
 * @param levels                the lowest pressure level of each active step
 * @param checkTicks            ticks between two passes of the tracker
 * @param maxAffectedArchers    cap on ranged monsters evaluated around one player in one pass
 */
public record KitingTuning(boolean enabled, int minDistance, int maxDistance, int maxDistanceHigh, double speed,
		List<Integer> levels, int checkTicks, int maxAffectedArchers) {
	public KitingTuning {
		levels = List.copyOf(levels);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two kiting levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The kiting levels must be from 1 to 4: " + levels);
		}
		if (minDistance < 1 || minDistance > 64) {
			throw new IllegalArgumentException("The ranged minimum distance must be from 1 to 64 blocks: " + minDistance);
		}
		if (maxDistance < 1 || maxDistance > 64) {
			throw new IllegalArgumentException("The ranged maximum distance must be from 1 to 64 blocks: " + maxDistance);
		}
		if (maxDistanceHigh < 1 || maxDistanceHigh > 64) {
			throw new IllegalArgumentException("The ranged high maximum distance must be from 1 to 64 blocks: "
					+ maxDistanceHigh);
		}
		if (maxDistance < minDistance || maxDistanceHigh < minDistance) {
			throw new IllegalArgumentException("A kiting maximum distance must not be below the minimum distance: "
					+ minDistance + ", " + maxDistance + ", " + maxDistanceHigh);
		}
		if (speed < 0.5 || speed > 3.0) {
			throw new IllegalArgumentException("The kiting speed must be from 0.5 to 3.0: " + speed);
		}
		if (checkTicks < 2 || checkTicks > 200) {
			throw new IllegalArgumentException("The kiting check interval must be from 2 to 200 ticks: " + checkTicks);
		}
		if (maxAffectedArchers < 1 || maxAffectedArchers > 128) {
			throw new IllegalArgumentException("The affected-archer cap must be from 1 to 128: " + maxAffectedArchers);
		}
	}

	/** Reads the kiting options from the loaded config, keeping each maximum at or above the minimum. */
	public static KitingTuning from(SmartMobsConfig config) {
		int min = config.get(ConfigOptions.RANGED_MIN_DISTANCE);
		int max = Math.max(config.get(ConfigOptions.RANGED_MAX_DISTANCE), min);
		int maxHigh = Math.max(config.get(ConfigOptions.RANGED_MAX_DISTANCE_HIGH), min);
		return new KitingTuning(config.get(ConfigOptions.KITING_ENABLED), min, max, maxHigh,
				config.get(ConfigOptions.RANGED_KITE_SPEED), config.get(ConfigOptions.KITING_LEVELS),
				config.get(ConfigOptions.KITING_CHECK_TICKS), config.get(ConfigOptions.MAX_AFFECTED_ARCHERS));
	}

	/** The lowest pressure level at which the base behaviour runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the high maximum distance runs. */
	public int highLevel() {
		return levels.get(1);
	}

	/** The maximum distance from the target at the given pressure level. */
	public int maxDistanceFor(int level) {
		return level >= highLevel() ? maxDistanceHigh : maxDistance;
	}
}
