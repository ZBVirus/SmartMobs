package io.github.zbvirus.smartmobs.ambush;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The hide-and-ambush options in use for one pass or one ambush episode, with no Minecraft
 * class. The record is built from the loaded config and passed to the pure rules, so unit
 * tests can use any values.
 *
 * @param enabled                whether the mechanic is on
 * @param minDistance            minimum distance to the target for a stalker to start, in blocks
 * @param maxDistance            maximum distance to the target for a stalker to keep stalking, in blocks
 * @param chance                 per-target roll chance at the base step
 * @param chanceHigh             per-target roll chance from the second step and up
 * @param waitTicks              how long a stalker waits while watched, in ticks
 * @param cooldownTicks          cooldown after a wait timeout before another episode, in ticks
 * @param repositionRadius       radius around the stalker for hiding candidates at the base step, in blocks
 * @param repositionRadiusHigh   radius around the stalker for hiding candidates from the second step, in blocks
 * @param speed                  navigation speed multiplier while stalking
 * @param levels                 the lowest pressure level of each active step
 * @param checkTicks             ticks between two passes of the tracker
 * @param maxAffectedCreepers    cap on creepers evaluated around one player in one pass
 * @param skippedTypes           entity ids that never stalk
 */
public record AmbushTuning(boolean enabled, int minDistance, int maxDistance, double chance, double chanceHigh,
		int waitTicks, int cooldownTicks, int repositionRadius, int repositionRadiusHigh, double speed,
		List<Integer> levels, int checkTicks, int maxAffectedCreepers, List<String> skippedTypes) {
	public AmbushTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two ambush levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The ambush levels must be from 1 to 4: " + levels);
		}
		if (minDistance < 1 || minDistance > 64 || maxDistance < 1 || maxDistance > 64) {
			throw new IllegalArgumentException("The ambush distances must be from 1 to 64 blocks: " + minDistance + ", "
					+ maxDistance);
		}
		if (maxDistance < minDistance) {
			throw new IllegalArgumentException("The maximum ambush distance must not be below the minimum distance: "
					+ minDistance + ", " + maxDistance);
		}
		if (!(chance >= 0.0 && chance <= 1.0) || !(chanceHigh >= 0.0 && chanceHigh <= 1.0)) {
			throw new IllegalArgumentException("The ambush chances must be from 0.0 to 1.0: " + chance + ", " + chanceHigh);
		}
		if (waitTicks < 1 || waitTicks > 1200) {
			throw new IllegalArgumentException("The ambush wait must be from 1 to 1200 ticks: " + waitTicks);
		}
		if (cooldownTicks < 0 || cooldownTicks > 1200) {
			throw new IllegalArgumentException("The ambush cooldown must be from 0 to 1200 ticks: " + cooldownTicks);
		}
		if (repositionRadius < 1 || repositionRadius > 64 || repositionRadiusHigh < 1 || repositionRadiusHigh > 64) {
			throw new IllegalArgumentException("The ambush reposition radius must be from 1 to 64 blocks: "
					+ repositionRadius + ", " + repositionRadiusHigh);
		}
		if (speed < 0.5 || speed > 3.0) {
			throw new IllegalArgumentException("The ambush speed must be from 0.5 to 3.0: " + speed);
		}
		if (checkTicks < 2 || checkTicks > 200) {
			throw new IllegalArgumentException("The ambush check interval must be from 2 to 200 ticks: " + checkTicks);
		}
		if (maxAffectedCreepers < 1 || maxAffectedCreepers > 128) {
			throw new IllegalArgumentException("The affected-creeper cap must be from 1 to 128: " + maxAffectedCreepers);
		}
	}

	/** Reads the ambush options from the loaded config, with revenge's skipped types. */
	public static AmbushTuning from(SmartMobsConfig config) {
		int min = config.get(ConfigOptions.AMBUSH_MIN_DISTANCE);
		int max = Math.max(config.get(ConfigOptions.AMBUSH_MAX_DISTANCE), min);
		return new AmbushTuning(config.get(ConfigOptions.AMBUSH_ENABLED), min, max,
				config.get(ConfigOptions.AMBUSH_CHANCE), config.get(ConfigOptions.AMBUSH_CHANCE_HIGH),
				config.get(ConfigOptions.AMBUSH_WAIT_TICKS), config.get(ConfigOptions.AMBUSH_COOLDOWN_TICKS),
				config.get(ConfigOptions.AMBUSH_REPOSITION_RADIUS),
				config.get(ConfigOptions.AMBUSH_REPOSITION_RADIUS_HIGH), config.get(ConfigOptions.AMBUSH_SPEED),
				config.get(ConfigOptions.AMBUSH_LEVELS), config.get(ConfigOptions.AMBUSH_CHECK_TICKS),
				config.get(ConfigOptions.MAX_AFFECTED_CREEPERS), config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the base behaviour runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the high chance and reposition radius run. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the mechanic is on at the given pressure level. */
	public boolean activeAt(int level) {
		return enabled && level >= baseLevel();
	}

	/** The per-target roll chance at a pressure level. */
	public double chanceFor(int level) {
		return level >= highLevel() ? chanceHigh : chance;
	}

	/** The hiding-candidate radius around the stalker at a pressure level. */
	public int repositionRadiusFor(int level) {
		return level >= highLevel() ? repositionRadiusHigh : repositionRadius;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
