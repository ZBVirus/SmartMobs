package io.github.zbvirus.smartmobs.patrol;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The patrol options in use, with no Minecraft class. The record is built from the loaded
 * config and passed to the pure rules, so unit tests can use any values.
 *
 * @param enabled            whether the mechanic is on
 * @param radius             patrol radius around the last-seen position at the base step, in blocks
 * @param radiusHigh         patrol radius at the stronger step, in blocks
 * @param points             how many waypoints are spaced around the last-seen position
 * @param durationTicks      how long a patrol lasts at the base step, in ticks
 * @param durationTicksHigh  how long a patrol lasts at the stronger step, in ticks
 * @param speed              navigation speed multiplier while patrolling
 * @param waypointPauseTicks how long the mob pauses and looks around on reaching a waypoint, in ticks
 * @param cooldownTicks      how long after a patrol ends the same mob must wait before patrolling again, in ticks
 * @param levels             the lowest pressure level of each active step
 * @param skippedTypes       entity ids that never patrol
 */
public record PatrolTuning(boolean enabled, int radius, int radiusHigh, int points, int durationTicks,
		int durationTicksHigh, double speed, int waypointPauseTicks, int cooldownTicks, List<Integer> levels,
		List<String> skippedTypes) {
	public PatrolTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two patrol levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The patrol levels must be from 1 to 4: " + levels);
		}
		if (radius < 1 || radiusHigh < 1) {
			throw new IllegalArgumentException("A patrol radius must be at least 1 block");
		}
		if (points < 1 || points > PatrolRules.MAX_POINTS) {
			throw new IllegalArgumentException("The patrol point count must be from 1 to " + PatrolRules.MAX_POINTS
					+ ", not " + points);
		}
		if (durationTicks < 1 || durationTicksHigh < 1) {
			throw new IllegalArgumentException("A patrol duration must be at least 1 tick");
		}
		if (speed <= 0.0) {
			throw new IllegalArgumentException("The patrol speed must be positive: " + speed);
		}
		if (waypointPauseTicks < 0) {
			throw new IllegalArgumentException("The waypoint pause must not be negative: " + waypointPauseTicks);
		}
		if (cooldownTicks < 0) {
			throw new IllegalArgumentException("The patrol cooldown must not be negative: " + cooldownTicks);
		}
	}

	/** Reads the patrol options from the loaded config, with revenge's skipped types. */
	public static PatrolTuning from(SmartMobsConfig config) {
		return new PatrolTuning(config.get(ConfigOptions.PATROL_ENABLED),
				config.get(ConfigOptions.PATROL_RADIUS),
				config.get(ConfigOptions.PATROL_RADIUS_HIGH),
				config.get(ConfigOptions.PATROL_POINTS),
				config.get(ConfigOptions.PATROL_DURATION_TICKS),
				config.get(ConfigOptions.PATROL_DURATION_TICKS_HIGH),
				config.get(ConfigOptions.PATROL_SPEED),
				config.get(ConfigOptions.PATROL_WAYPOINT_PAUSE_TICKS),
				config.get(ConfigOptions.PATROL_COOLDOWN_TICKS),
				config.get(ConfigOptions.PATROL_LEVELS),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which a patrol runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the longer duration and wider radius run. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the patrol runs at the given pressure level. */
	public boolean activeAt(int level) {
		return enabled && level >= baseLevel();
	}

	/** How long a patrol lasts at a pressure level, in ticks. */
	public int durationTicksFor(int level) {
		return level >= highLevel() ? durationTicksHigh : durationTicks;
	}

	/** Patrol radius at a pressure level, in blocks. */
	public int radiusFor(int level) {
		return level >= highLevel() ? radiusHigh : radius;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
