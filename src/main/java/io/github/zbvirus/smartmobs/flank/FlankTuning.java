package io.github.zbvirus.smartmobs.flank;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The flanking options in use for one pass or one flanker, with no Minecraft class. The
 * record is built from the loaded config and passed to the pure rules, so unit tests can
 * use any values.
 *
 * @param enabled               whether the mechanic is on
 * @param leaderRadius          radius in blocks around the target for the leader check at the base step
 * @param leaderRadiusHigh      radius in blocks around the target for the leader check from the second step
 * @param flankRadius           radius in blocks around the target in which monsters sharing its target form the group
 * @param angleSpread           angular spread in degrees used for the flank slot angles
 * @param maxFlankers           cap on flankers nearest the target at the base step
 * @param maxFlankersHigh       cap on flankers nearest the target from the second step
 * @param speed                 navigation speed multiplier while flanking
 * @param levels                the lowest pressure level of each active step
 * @param checkTicks            ticks between two passes of the flank check
 * @param queryRadius           radius in blocks around a player in which monsters are considered
 * @param maxAffectedMonsters   cap on monsters evaluated around one player in one pass
 * @param skippedTypes          entity ids that never flank
 */
public record FlankTuning(boolean enabled, int leaderRadius, int leaderRadiusHigh, int flankRadius, double angleSpread,
		int maxFlankers, int maxFlankersHigh, double speed, List<Integer> levels, int checkTicks, int queryRadius,
		int maxAffectedMonsters, List<String> skippedTypes) {
	public FlankTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two flank levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The flank levels must be from 1 to 4: " + levels);
		}
		if (leaderRadius < 1 || leaderRadius > 64) {
			throw new IllegalArgumentException("The flank leader radius must be from 1 to 64 blocks: " + leaderRadius);
		}
		if (leaderRadiusHigh < 1 || leaderRadiusHigh > 64) {
			throw new IllegalArgumentException("The high flank leader radius must be from 1 to 64 blocks: "
					+ leaderRadiusHigh);
		}
		if (flankRadius < 1 || flankRadius > 64) {
			throw new IllegalArgumentException("The flank radius must be from 1 to 64 blocks: " + flankRadius);
		}
		if (!(angleSpread >= 0.0 && angleSpread <= 360.0)) {
			throw new IllegalArgumentException("The flank angle spread must be from 0 to 360 degrees: " + angleSpread);
		}
		if (maxFlankers < 1 || maxFlankers > 16) {
			throw new IllegalArgumentException("The flanker cap must be from 1 to 16: " + maxFlankers);
		}
		if (maxFlankersHigh < 1 || maxFlankersHigh > 16) {
			throw new IllegalArgumentException("The high flanker cap must be from 1 to 16: " + maxFlankersHigh);
		}
		if (!(speed >= 0.5 && speed <= 3.0)) {
			throw new IllegalArgumentException("The flank speed must be from 0.5 to 3.0: " + speed);
		}
		if (checkTicks < 2 || checkTicks > 200) {
			throw new IllegalArgumentException("The flank check interval must be from 2 to 200 ticks: " + checkTicks);
		}
		if (queryRadius < 1 || queryRadius > 64) {
			throw new IllegalArgumentException("The flank query radius must be from 1 to 64 blocks: " + queryRadius);
		}
		if (maxAffectedMonsters < 1 || maxAffectedMonsters > 128) {
			throw new IllegalArgumentException("The affected-monster cap must be from 1 to 128: "
					+ maxAffectedMonsters);
		}
	}

	/** Reads the flank options from the loaded config, with revenge's skipped types. */
	public static FlankTuning from(SmartMobsConfig config) {
		return new FlankTuning(config.get(ConfigOptions.FLANK_ENABLED),
				config.get(ConfigOptions.FLANK_LEADER_RADIUS),
				config.get(ConfigOptions.FLANK_LEADER_RADIUS_HIGH),
				config.get(ConfigOptions.FLANK_RADIUS),
				config.get(ConfigOptions.FLANK_ANGLE_SPREAD),
				config.get(ConfigOptions.FLANK_MAX_FLANKERS),
				config.get(ConfigOptions.FLANK_MAX_FLANKERS_HIGH),
				config.get(ConfigOptions.FLANK_SPEED),
				config.get(ConfigOptions.FLANK_LEVELS),
				config.get(ConfigOptions.FLANK_CHECK_TICKS),
				config.get(ConfigOptions.FLANK_QUERY_RADIUS),
				config.get(ConfigOptions.FLANK_MAX_AFFECTED_MONSTERS),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the base behaviour runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the high leader radius and flanker cap run. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the mechanic runs at the given pressure level. Level 1 never runs. */
	public boolean activeAt(int level) {
		return enabled && level >= FlankRules.MIN_LEVEL && level >= baseLevel();
	}

	/** The leader radius in blocks around the target at a pressure level. */
	public int leaderRadiusFor(int level) {
		return level >= highLevel() ? leaderRadiusHigh : leaderRadius;
	}

	/** The flanker cap at a pressure level. */
	public int maxFlankersFor(int level) {
		return level >= highLevel() ? maxFlankersHigh : maxFlankers;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
