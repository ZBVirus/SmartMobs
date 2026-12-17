package io.github.zbvirus.smartmobs.reinforcements;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The reinforcements options in use for one hit, with no Minecraft class. The record is
 * built from the loaded config and passed to the pure rules, so unit tests can use any
 * values.
 *
 * @param enabled                 whether the mechanic is on
 * @param radius                  radius in blocks around the hit mob
 * @param chance                  chance for each candidate at the base step
 * @param max                     cap on responders at the base step
 * @param chanceHigh              chance for each candidate at the stronger step
 * @param maxHigh                 cap on responders at the stronger step
 * @param levels                  the lowest pressure level of each active step
 * @param leaderChance            share of monsters spawned at an active level that are leaders
 * @param alertSoundCooldownTicks minimum ticks between two alert sounds of one leader
 * @param skippedTypes            entity ids that are never alerted and never alert others
 * @param fleeLevels              the flee steps; animals alert from its first entry
 */
public record ReinforcementsTuning(boolean enabled, int radius, double chance, int max, double chanceHigh, int maxHigh,
		List<Integer> levels, double leaderChance, int alertSoundCooldownTicks, List<String> skippedTypes,
		List<Integer> fleeLevels) {
	public ReinforcementsTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		fleeLevels = List.copyOf(fleeLevels);
		if (radius < 1) {
			throw new IllegalArgumentException("The reinforcement radius must be at least 1: " + radius);
		}
		if (max < 1 || maxHigh < 1) {
			throw new IllegalArgumentException("A reinforcement cap must be at least 1: " + max + ", " + maxHigh);
		}
		if (!(chance >= 0.0 && chance <= 1.0) || !(chanceHigh >= 0.0 && chanceHigh <= 1.0)) {
			throw new IllegalArgumentException("A reinforcement chance must be from 0 to 1: " + chance + ", " + chanceHigh);
		}
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two reinforcement levels must be strictly increasing: " + levels);
		}
		if (fleeLevels.size() != 2 || fleeLevels.get(0) >= fleeLevels.get(1)) {
			throw new IllegalArgumentException("The two flee levels must be strictly increasing: " + fleeLevels);
		}
		if (!(leaderChance >= 0.0 && leaderChance <= 1.0)) {
			throw new IllegalArgumentException("The leader chance must be from 0 to 1: " + leaderChance);
		}
		if (alertSoundCooldownTicks < 0) {
			throw new IllegalArgumentException(
					"The alert sound cooldown must not be negative: " + alertSoundCooldownTicks);
		}
	}

	/** Reads the reinforcements options from the loaded config. */
	public static ReinforcementsTuning from(SmartMobsConfig config) {
		return new ReinforcementsTuning(config.get(ConfigOptions.REINFORCEMENTS_ENABLED),
				config.get(ConfigOptions.REINFORCEMENT_RADIUS), config.get(ConfigOptions.REINFORCEMENT_CHANCE),
				config.get(ConfigOptions.MAX_REINFORCEMENTS), config.get(ConfigOptions.REINFORCEMENT_CHANCE_HIGH),
				config.get(ConfigOptions.MAX_REINFORCEMENTS_HIGH), config.get(ConfigOptions.REINFORCEMENTS_LEVELS),
				config.get(ConfigOptions.LEADER_CHANCE), config.get(ConfigOptions.REINFORCEMENT_ALERT_SOUND_COOLDOWN_TICKS),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES), config.get(ConfigOptions.FLEE_LEVELS));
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

	/** The chance roll for each candidate at a pressure level. */
	public double chanceFor(int level) {
		return level >= highLevel() ? chanceHigh : chance;
	}

	/** The cap on responders at a pressure level. */
	public int maxFor(int level) {
		return level >= highLevel() ? maxHigh : max;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
