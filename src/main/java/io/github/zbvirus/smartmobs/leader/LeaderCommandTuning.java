package io.github.zbvirus.smartmobs.leader;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The leader command options in use for one pass, with no Minecraft class. The record is
 * built from the loaded config and passed to the pure rules, so unit tests can use any
 * values.
 *
 * @param enabled              whether the leader command pass runs
 * @param keepDistance         distance in blocks the leader keeps from the nearest visible player
 * @param followBand           width in blocks of the hold band above keepDistance
 * @param speed                navigation speed multiplier
 * @param checkTicks           ticks between two passes
 * @param queryRadius          radius in blocks around a player for the leader query
 * @param maxAffectedLeaders   cap on the nearest leaders evaluated around one player
 * @param skippedTypes         entity ids that are never commanded (reuses revenge.skippedTypes)
 */
public record LeaderCommandTuning(boolean enabled, int keepDistance, int followBand, double speed, int checkTicks,
		int queryRadius, int maxAffectedLeaders, List<String> skippedTypes) {
	public LeaderCommandTuning {
		skippedTypes = List.copyOf(skippedTypes);
		if (keepDistance < 3 || keepDistance > 32) {
			throw new IllegalArgumentException("The leader keep distance must be from 3 to 32 blocks: " + keepDistance);
		}
		if (followBand < 1 || followBand > 16) {
			throw new IllegalArgumentException("The leader follow band must be from 1 to 16 blocks: " + followBand);
		}
		if (!(speed >= 0.5 && speed <= 3.0)) {
			throw new IllegalArgumentException("The leader speed must be from 0.5 to 3.0: " + speed);
		}
		if (checkTicks < 2 || checkTicks > 200) {
			throw new IllegalArgumentException("The leader check interval must be from 2 to 200 ticks: " + checkTicks);
		}
		if (queryRadius < 1 || queryRadius > 64) {
			throw new IllegalArgumentException("The leader query radius must be from 1 to 64 blocks: " + queryRadius);
		}
		if (maxAffectedLeaders < 1 || maxAffectedLeaders > 128) {
			throw new IllegalArgumentException("The affected-leader cap must be from 1 to 128: "
					+ maxAffectedLeaders);
		}
	}

	/** Reads the leader command options from the loaded config, with revenge's skipped types. */
	public static LeaderCommandTuning from(SmartMobsConfig config) {
		return new LeaderCommandTuning(config.get(ConfigOptions.LEADER_ENABLED),
				config.get(ConfigOptions.LEADER_KEEP_DISTANCE), config.get(ConfigOptions.LEADER_FOLLOW_BAND),
				config.get(ConfigOptions.LEADER_SPEED), config.get(ConfigOptions.LEADER_CHECK_TICKS),
				config.get(ConfigOptions.LEADER_QUERY_RADIUS), config.get(ConfigOptions.MAX_AFFECTED_LEADERS),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The outer edge of the hold band, in blocks from the player. */
	public double bandEnd() {
		return keepDistance + followBand;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
