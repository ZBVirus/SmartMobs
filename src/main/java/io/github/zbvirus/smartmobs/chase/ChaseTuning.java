package io.github.zbvirus.smartmobs.chase;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The giving-up options in use for one pass or one hit, with no Minecraft class. The record
 * is built from the loaded config and passed to the pure rules, so unit tests can use any
 * values.
 *
 * @param enabled              whether the mechanic is on
 * @param giveUpSeconds        chase time limit at the base step, in seconds
 * @param giveUpDistance       chase distance limit at the base step, in blocks
 * @param giveUpSecondsHigh    chase time limit at the stronger step, in seconds
 * @param giveUpDistanceHigh   chase distance limit at the stronger step, in blocks
 * @param giveUpSecondsMax     chase time limit at the strongest step, in seconds
 * @param giveUpDistanceMax    chase distance limit at the strongest step, in blocks
 * @param levels               the lowest pressure level of each active step above base
 * @param cooldownTicks        how long revenge must wait before re-acquiring the target
 * @param checkTicks           ticks between two passes of the tracker
 * @param trackingRadius       radius around each player in which chases are found
 * @param maxTrackedMobs       cap on monsters evaluated around one player in one pass
 * @param skippedTypes         entity ids that are never tracked for giving up
 */
public record ChaseTuning(boolean enabled, int giveUpSeconds, int giveUpDistance, int giveUpSecondsHigh,
		int giveUpDistanceHigh, int giveUpSecondsMax, int giveUpDistanceMax, List<Integer> levels, int cooldownTicks,
		int checkTicks, int trackingRadius, int maxTrackedMobs, List<String> skippedTypes) {
	public static final int TICKS_PER_SECOND = 20;

	public ChaseTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two giving-up levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The giving-up levels must be from 1 to 4: " + levels);
		}
		if (giveUpSeconds < 1 || giveUpSecondsHigh < 1 || giveUpSecondsMax < 1) {
			throw new IllegalArgumentException("A giving-up time limit must be at least 1 second");
		}
		if (giveUpDistance < 1 || giveUpDistanceHigh < 1 || giveUpDistanceMax < 1) {
			throw new IllegalArgumentException("A giving-up distance limit must be at least 1 block");
		}
		if (cooldownTicks < 0 || cooldownTicks > 1200) {
			throw new IllegalArgumentException("The giving-up cooldown must be from 0 to 1200 ticks: " + cooldownTicks);
		}
		if (checkTicks < 2 || checkTicks > 200) {
			throw new IllegalArgumentException("The giving-up check interval must be from 2 to 200 ticks: " + checkTicks);
		}
		if (trackingRadius < 1) {
			throw new IllegalArgumentException("The giving-up tracking radius must be at least 1 block: " + trackingRadius);
		}
		if (maxTrackedMobs < 1) {
			throw new IllegalArgumentException("The tracked-mob cap must be at least 1: " + maxTrackedMobs);
		}
	}

	/** Reads the giving-up options from the loaded config, with revenge's skipped types. */
	public static ChaseTuning from(SmartMobsConfig config) {
		return new ChaseTuning(config.get(ConfigOptions.GIVE_UP_ENABLED),
				config.get(ConfigOptions.GIVE_UP_SECONDS),
				config.get(ConfigOptions.GIVE_UP_DISTANCE),
				config.get(ConfigOptions.GIVE_UP_SECONDS_HIGH),
				config.get(ConfigOptions.GIVE_UP_DISTANCE_HIGH),
				config.get(ConfigOptions.GIVE_UP_SECONDS_MAX),
				config.get(ConfigOptions.GIVE_UP_DISTANCE_MAX),
				config.get(ConfigOptions.GIVE_UP_LEVELS),
				config.get(ConfigOptions.GIVE_UP_COOLDOWN_TICKS),
				config.get(ConfigOptions.GIVE_UP_CHECK_TICKS),
				config.get(ConfigOptions.GIVE_UP_TRACKING_RADIUS),
				config.get(ConfigOptions.MAX_TRACKED_MOBS),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the high limits run. */
	public int highLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the maximum limits run. */
	public int maxLevel() {
		return levels.get(1);
	}

	/** The time limit in seconds at a pressure level. */
	public int secondsFor(int level) {
		if (level >= maxLevel()) {
			return giveUpSecondsMax;
		}

		return level >= highLevel() ? giveUpSecondsHigh : giveUpSeconds;
	}

	/** The distance limit in blocks at a pressure level. */
	public int distanceFor(int level) {
		if (level >= maxLevel()) {
			return giveUpDistanceMax;
		}

		return level >= highLevel() ? giveUpDistanceHigh : giveUpDistance;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
