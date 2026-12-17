package io.github.zbvirus.smartmobs.formation;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The front and back line options in use for one pass or one formation member, with no
 * Minecraft class. The record is built from the loaded config and passed to the pure rules,
 * so unit tests can use any values.
 *
 * @param enabled                  whether the mechanic is on
 * @param leaderRadius             radius in blocks for the leader check at the base step
 * @param leaderRadiusHigh         radius in blocks for the leader check from the second step
 * @param rangedStandoffDistance   standoff from the target at the base step, in blocks
 * @param rangedStandoffDistanceHigh standoff from the target from the second step, in blocks
 * @param maxLineAllies            cap on members of each kind nearest the target
 * @param meleeCohesionEnabled     whether melee monsters group toward their centre
 * @param cohesionRadius           radius in blocks for finding melee allies to group with
 * @param battleLinesRadius        radius in blocks around a player in which monsters are considered
 * @param battleLinesSpeed         navigation speed multiplier while moving in formation
 * @param levels                   the lowest pressure level of each active step
 * @param checkTicks               ticks between two passes of the formation check
 * @param maxAffectedMonsters      cap on monsters evaluated around one player in one pass
 * @param skippedTypes             entity ids that never take part in a formation
 */
public record BattleLinesTuning(boolean enabled, int leaderRadius, int leaderRadiusHigh, int rangedStandoffDistance,
		int rangedStandoffDistanceHigh, int maxLineAllies, boolean meleeCohesionEnabled, int cohesionRadius,
		int battleLinesRadius, double battleLinesSpeed, List<Integer> levels, int checkTicks, int maxAffectedMonsters,
		List<String> skippedTypes) {
	public BattleLinesTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two battle line levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The battle line levels must be from 1 to 4: " + levels);
		}
		if (leaderRadius < 1 || leaderRadius > 64) {
			throw new IllegalArgumentException("The leader radius must be from 1 to 64 blocks: " + leaderRadius);
		}
		if (leaderRadiusHigh < 1 || leaderRadiusHigh > 64) {
			throw new IllegalArgumentException(
					"The high leader radius must be from 1 to 64 blocks: " + leaderRadiusHigh);
		}
		if (rangedStandoffDistance < 1 || rangedStandoffDistance > 64) {
			throw new IllegalArgumentException(
					"The ranged standoff distance must be from 1 to 64 blocks: " + rangedStandoffDistance);
		}
		if (rangedStandoffDistanceHigh < 1 || rangedStandoffDistanceHigh > 64) {
			throw new IllegalArgumentException("The high ranged standoff distance must be from 1 to 64 blocks: "
					+ rangedStandoffDistanceHigh);
		}
		if (maxLineAllies < 1 || maxLineAllies > 16) {
			throw new IllegalArgumentException("The line ally cap must be from 1 to 16: " + maxLineAllies);
		}
		if (cohesionRadius < 1 || cohesionRadius > 64) {
			throw new IllegalArgumentException("The cohesion radius must be from 1 to 64 blocks: " + cohesionRadius);
		}
		if (battleLinesRadius < 1 || battleLinesRadius > 64) {
			throw new IllegalArgumentException(
					"The battle lines radius must be from 1 to 64 blocks: " + battleLinesRadius);
		}
		if (!(battleLinesSpeed >= 0.5 && battleLinesSpeed <= 3.0)) {
			throw new IllegalArgumentException("The battle line speed must be from 0.5 to 3.0: " + battleLinesSpeed);
		}
		if (checkTicks < 2 || checkTicks > 200) {
			throw new IllegalArgumentException(
					"The battle lines check interval must be from 2 to 200 ticks: " + checkTicks);
		}
		if (maxAffectedMonsters < 1 || maxAffectedMonsters > 128) {
			throw new IllegalArgumentException(
					"The affected-monster cap must be from 1 to 128: " + maxAffectedMonsters);
		}
	}

	/** Reads the battle line options from the loaded config, with revenge's skipped types. */
	public static BattleLinesTuning from(SmartMobsConfig config) {
		return new BattleLinesTuning(config.get(ConfigOptions.BATTLE_LINES_ENABLED),
				config.get(ConfigOptions.LEADER_RADIUS),
				config.get(ConfigOptions.LEADER_RADIUS_HIGH),
				config.get(ConfigOptions.RANGED_STANDOFF_DISTANCE),
				config.get(ConfigOptions.RANGED_STANDOFF_DISTANCE_HIGH),
				config.get(ConfigOptions.MAX_LINE_ALLIES),
				config.get(ConfigOptions.MELEE_COHESION_ENABLED),
				config.get(ConfigOptions.COHESION_RADIUS),
				config.get(ConfigOptions.BATTLE_LINES_RADIUS),
				config.get(ConfigOptions.BATTLE_LINES_SPEED),
				config.get(ConfigOptions.BATTLE_LINES_LEVELS),
				config.get(ConfigOptions.BATTLE_LINES_CHECK_TICKS),
				config.get(ConfigOptions.MAX_AFFECTED_MONSTERS),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the formation runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the high standoff and leader radius apply. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the mechanic runs at the given pressure level. */
	public boolean activeAt(int level) {
		return enabled && level >= baseLevel();
	}

	/** The ranged standoff distance in blocks at a pressure level. */
	public int rangedStandoffDistanceFor(int level) {
		return level >= highLevel() ? rangedStandoffDistanceHigh : rangedStandoffDistance;
	}

	/** The leader radius in blocks at a pressure level. */
	public int leaderRadiusFor(int level) {
		return level >= highLevel() ? leaderRadiusHigh : leaderRadius;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
