package io.github.zbvirus.smartmobs.reinforcements;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;
import io.github.zbvirus.smartmobs.difficulty.Difficulty;

/**
 * The reinforcements options in use for one hit, with no Minecraft class. The record is
 * built from the loaded config and passed to the pure rules, so unit tests can use any
 * values.
 *
 * @param enabled                 whether the mechanic is on
 * @param radius                  radius in blocks around the hit mob
 * @param chance                  chance for each candidate at the base step with a leader
 * @param max                     cap on responders at the base step with a leader
 * @param chanceHigh              chance for each candidate at the stronger step with a leader
 * @param maxHigh                 cap on responders at the stronger step with a leader
 * @param chanceMax               chance the stronger step grows to with age
 * @param maxMax                  cap the stronger step grows to with age
 * @param chanceNoLeader          chance for each same-type candidate without a leader
 * @param maxNoLeader             cap on same-type responders without a leader
 * @param levels                  the lowest pressure level of each active step
 * @param leaderChance            base extra chance for a fresh zombie spawn to become a leader
 * @param leaderChanceMax         cap on the extra leader chance with age
 * @param mixedGroupsFromStage    world stage from which a leader enables alerts across types
 * @param skippedTypes            entity ids that are never alerted and never alert others
 * @param fleeLevels              the flee steps; animals alert from its first entry
 * @param ageStep                 the world's age step taken at the hit
 * @param worldStage              the world's stage taken at the hit
 * @param leaderAlertCooldownTicks how long one leader waits before it may issue another alert
 */
public record ReinforcementsTuning(boolean enabled, int radius, double chance, int max, double chanceHigh, int maxHigh,
		double chanceMax, int maxMax, double chanceNoLeader, int maxNoLeader, List<Integer> levels, double leaderChance,
		double leaderChanceMax, int mixedGroupsFromStage, List<String> skippedTypes,
		List<Integer> fleeLevels, long ageStep, int worldStage, int leaderAlertCooldownTicks) {
	public ReinforcementsTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		fleeLevels = List.copyOf(fleeLevels);
		if (radius < 1) {
			throw new IllegalArgumentException("The reinforcement radius must be at least 1: " + radius);
		}
		if (max < 1 || maxHigh < 1 || maxMax < 1 || maxNoLeader < 1) {
			throw new IllegalArgumentException("A reinforcement cap must be at least 1: " + max + ", " + maxHigh + ", "
					+ maxMax + ", " + maxNoLeader);
		}
		if (!(chance >= 0.0 && chance <= 1.0) || !(chanceHigh >= 0.0 && chanceHigh <= 1.0)
				|| !(chanceMax >= 0.0 && chanceMax <= 1.0) || !(chanceNoLeader >= 0.0 && chanceNoLeader <= 1.0)) {
			throw new IllegalArgumentException("A reinforcement chance must be from 0 to 1");
		}
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two reinforcement levels must be strictly increasing: " + levels);
		}
		if (fleeLevels.size() != 2 || fleeLevels.get(0) >= fleeLevels.get(1)) {
			throw new IllegalArgumentException("The two flee levels must be strictly increasing: " + fleeLevels);
		}
		if (!(leaderChance >= 0.0 && leaderChance <= 1.0) || !(leaderChanceMax >= 0.0 && leaderChanceMax <= 1.0)) {
			throw new IllegalArgumentException("A leader chance must be from 0 to 1: " + leaderChance + ", "
					+ leaderChanceMax);
		}
		if (mixedGroupsFromStage < 1 || mixedGroupsFromStage > 4) {
			throw new IllegalArgumentException("mixedGroupsFromStage is from 1 to 4, not " + mixedGroupsFromStage);
		}
		if (ageStep < 0) {
			throw new IllegalArgumentException("The age step must not be negative: " + ageStep);
		}
		if (worldStage < 1 || worldStage > 4) {
			throw new IllegalArgumentException("The world stage is from 1 to 4, not " + worldStage);
		}
		if (leaderAlertCooldownTicks < 1 || leaderAlertCooldownTicks > 1200) {
			throw new IllegalArgumentException("The leader alert cooldown must be from 1 to 1200 ticks: "
					+ leaderAlertCooldownTicks);
		}
	}

	/** Reads the reinforcements options from the loaded config and the stage and age step taken with the hit. */
	public static ReinforcementsTuning from(SmartMobsConfig config, int worldStage, long ageStep) {
		return new ReinforcementsTuning(config.get(ConfigOptions.REINFORCEMENTS_ENABLED),
				config.get(ConfigOptions.REINFORCEMENT_RADIUS), config.get(ConfigOptions.REINFORCEMENT_CHANCE),
				config.get(ConfigOptions.MAX_REINFORCEMENTS), config.get(ConfigOptions.REINFORCEMENT_CHANCE_HIGH),
				config.get(ConfigOptions.MAX_REINFORCEMENTS_HIGH), config.get(ConfigOptions.REINFORCEMENT_CHANCE_MAX),
				config.get(ConfigOptions.MAX_REINFORCEMENTS_MAX), config.get(ConfigOptions.REINFORCEMENT_CHANCE_NO_LEADER),
				config.get(ConfigOptions.MAX_REINFORCEMENTS_NO_LEADER), config.get(ConfigOptions.REINFORCEMENTS_LEVELS),
				config.get(ConfigOptions.LEADER_CHANCE), config.get(ConfigOptions.LEADER_CHANCE_MAX),
				config.get(ConfigOptions.MIXED_GROUPS_FROM_STAGE),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES), config.get(ConfigOptions.FLEE_LEVELS), ageStep, worldStage,
				config.get(ConfigOptions.LEADER_ALERT_COOLDOWN_TICKS));
	}

	/** The lowest pressure level at which monsters alert others and the base step runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the stronger step runs. */
	public int highLevel() {
		return levels.get(1);
	}

	/** The lowest pressure level at which animals alert others: where flee's base behaviour starts. */
	public int animalBaseLevel() {
		return fleeLevels.get(0);
	}

	/** Whether the mechanic runs at the given pressure level. */
	public boolean activeAt(int level) {
		return enabled && level >= baseLevel();
	}

	/** The chance roll for each candidate at a pressure level when a leader is present. */
	public double chanceFor(int level) {
		return level >= highLevel() ? Difficulty.scaled(chanceHigh, chanceMax, ageStep) : chance;
	}

	/** The cap on responders at a pressure level when a leader is present. */
	public int maxFor(int level) {
		return level >= highLevel() ? Difficulty.scaledInt(maxHigh, maxMax, ageStep) : max;
	}

	/** The chance roll for each same-type candidate when no leader is within the radius. */
	public double noLeaderChance() {
		return chanceNoLeader;
	}

	/** The cap on same-type responders when no leader is within the radius. */
	public int noLeaderMax() {
		return maxNoLeader;
	}

	/** Whether a leader present at this hit alerts monsters of every type. */
	public boolean mixedGroupsActive() {
		return worldStage >= mixedGroupsFromStage;
	}

	/** The extra chance for a fresh zombie spawn to become a leader at this age step. */
	public double extraLeaderChance() {
		return Difficulty.extraLeaderChance(ageStep, leaderChance, leaderChanceMax);
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
