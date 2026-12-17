package io.github.zbvirus.smartmobs.breach;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The breaching options in use for one pass or one breaching order, with no Minecraft
 * class. The record is built from the loaded config and passed to the pure rules, so unit
 * tests can use any values.
 *
 * @param enabled                     whether the mechanic is on
 * @param leaderRadius                radius in blocks for the leader check at the base step
 * @param leaderRadiusHigh            radius in blocks for the leader check from the second step
 * @param minGroup                    minimum monsters sharing the target, counting the creeper
 * @param groupRadius                 radius in blocks around the creeper for the group count
 * @param radius                      obstacle raycast length at the base step, in blocks
 * @param radiusHigh                  obstacle raycast length from the second step, in blocks
 * @param maxBlastResistance          highest blast resistance the creeper may breach at the base step
 * @param maxBlastResistanceHigh      highest blast resistance it may breach from the second step
 * @param speed                       navigation speed multiplier while approaching
 * @param levels                      the lowest pressure level of each active step
 * @param checkTicks                  ticks between two passes of the breaching check
 * @param queryRadius                 radius in blocks around a player for the per-player query
 * @param maxAffectedCreepers         cap on the nearest creepers evaluated around one player
 * @param lastSeenSeconds             how long a last known player position stays fresh, in seconds
 * @param skippedTypes                entity ids that never breach and never count in a group
 */
public record BreachTuning(boolean enabled, int leaderRadius, int leaderRadiusHigh, int minGroup, int groupRadius,
		int radius, int radiusHigh, double maxBlastResistance, double maxBlastResistanceHigh, double speed,
		List<Integer> levels, int checkTicks, int queryRadius, int maxAffectedCreepers, int lastSeenSeconds,
		List<String> skippedTypes) {
	public BreachTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two breach levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The breach levels must be from 1 to 4: " + levels);
		}
		if (leaderRadius < 1 || leaderRadius > 64 || leaderRadiusHigh < 1 || leaderRadiusHigh > 64) {
			throw new IllegalArgumentException("The breach leader radii must be from 1 to 64 blocks: " + leaderRadius
					+ ", " + leaderRadiusHigh);
		}
		if (minGroup < 1 || minGroup > 12) {
			throw new IllegalArgumentException("The breach minimum group must be from 1 to 12: " + minGroup);
		}
		if (groupRadius < 1 || groupRadius > 64) {
			throw new IllegalArgumentException("The breach group radius must be from 1 to 64 blocks: " + groupRadius);
		}
		if (radius < 1 || radius > 64 || radiusHigh < 1 || radiusHigh > 64) {
			throw new IllegalArgumentException("The breach radii must be from 1 to 64 blocks: " + radius + ", "
					+ radiusHigh);
		}
		if (!(maxBlastResistance >= 0.0 && maxBlastResistance <= 1200.0)
				|| !(maxBlastResistanceHigh >= 0.0 && maxBlastResistanceHigh <= 1200.0)) {
			throw new IllegalArgumentException("The breach blast resistance limits must be from 0.0 to 1200.0: "
					+ maxBlastResistance + ", " + maxBlastResistanceHigh);
		}
		if (!(speed >= 0.5 && speed <= 3.0)) {
			throw new IllegalArgumentException("The breach speed must be from 0.5 to 3.0: " + speed);
		}
		if (checkTicks < 2 || checkTicks > 200) {
			throw new IllegalArgumentException("The breach check interval must be from 2 to 200 ticks: " + checkTicks);
		}
		if (queryRadius < 1 || queryRadius > 64) {
			throw new IllegalArgumentException("The breach query radius must be from 1 to 64 blocks: " + queryRadius);
		}
		if (maxAffectedCreepers < 1 || maxAffectedCreepers > 128) {
			throw new IllegalArgumentException("The affected-creeper cap must be from 1 to 128: "
					+ maxAffectedCreepers);
		}
		if (lastSeenSeconds < 1 || lastSeenSeconds > 300) {
			throw new IllegalArgumentException("The breach last-seen time must be from 1 to 300 seconds: "
					+ lastSeenSeconds);
		}
	}

	/** Reads the breaching options from the loaded config, with revenge's skipped types. */
	public static BreachTuning from(SmartMobsConfig config) {
		return new BreachTuning(config.get(ConfigOptions.BREACH_ENABLED),
				config.get(ConfigOptions.BREACH_LEADER_RADIUS),
				config.get(ConfigOptions.BREACH_LEADER_RADIUS_HIGH),
				config.get(ConfigOptions.BREACH_MIN_GROUP),
				config.get(ConfigOptions.BREACH_GROUP_RADIUS),
				config.get(ConfigOptions.BREACH_RADIUS),
				config.get(ConfigOptions.BREACH_RADIUS_HIGH),
				config.get(ConfigOptions.BREACH_MAX_BLAST_RESISTANCE),
				config.get(ConfigOptions.BREACH_MAX_BLAST_RESISTANCE_HIGH),
				config.get(ConfigOptions.BREACH_SPEED),
				config.get(ConfigOptions.BREACH_LEVELS),
				config.get(ConfigOptions.BREACH_CHECK_TICKS),
				config.get(ConfigOptions.BREACH_QUERY_RADIUS),
				config.get(ConfigOptions.BREACH_MAX_AFFECTED_CREEPERS),
				config.get(ConfigOptions.BREACH_LAST_SEEN_SECONDS),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the base behaviour runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the high values apply. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the mechanic is on at the given pressure level. */
	public boolean activeAt(int level) {
		return enabled && level >= baseLevel();
	}

	/** The leader radius in blocks at a pressure level. */
	public int leaderRadiusFor(int level) {
		return level >= highLevel() ? leaderRadiusHigh : leaderRadius;
	}

	/** The obstacle raycast length in blocks at a pressure level. */
	public int radiusFor(int level) {
		return level >= highLevel() ? radiusHigh : radius;
	}

	/** The highest blast resistance the creeper may breach at a pressure level. */
	public double maxBlastResistanceFor(int level) {
		return level >= highLevel() ? maxBlastResistanceHigh : maxBlastResistance;
	}

	/** The last-seen freshness in ticks. */
	public long lastSeenTicks() {
		return (long) lastSeenSeconds * 20L;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
