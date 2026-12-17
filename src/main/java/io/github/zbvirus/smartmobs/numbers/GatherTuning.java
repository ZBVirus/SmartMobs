package io.github.zbvirus.smartmobs.numbers;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The gathering options of the "strength in numbers" mechanic in use for one pass or one
 * wait, with no Minecraft class. The record is built from the loaded config and passed to
 * the pure rules, so unit tests can use any values.
 *
 * @param enabled        whether the gathering behaviour is on
 * @param levels         the lowest pressure level of each active step, base then high
 * @param radius         radius in blocks around the player for the group of allies
 * @param groupSize      waiting group size target at the base step, counting the waiter
 * @param groupSizeHigh  waiting group size target at the second step and up
 * @param leaderBonus    extra group size when a living leader zombie is near the player
 * @param waitTicks      how long a wait lasts at the base step, in ticks
 * @param waitTicksHigh  how long a wait lasts at the second step and up, in ticks
 * @param holdDistance   distance in blocks from the player at which a waiter holds
 * @param skippedTypes   entity ids that never wait
 */
public record GatherTuning(boolean enabled, List<Integer> levels, int radius, int groupSize, int groupSizeHigh,
		int leaderBonus, int waitTicks, int waitTicksHigh, int holdDistance, List<String> skippedTypes) {
	public GatherTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two gather levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The gather levels must be from 1 to 4: " + levels);
		}
		if (radius < 1 || radius > 64) {
			throw new IllegalArgumentException("The gather radius must be from 1 to 64 blocks: " + radius);
		}
		if (groupSize < 2 || groupSize > 12 || groupSizeHigh < 2 || groupSizeHigh > 12) {
			throw new IllegalArgumentException("A gather group size must be from 2 to 12: " + groupSize + ", "
					+ groupSizeHigh);
		}
		if (leaderBonus < 0 || leaderBonus > 8) {
			throw new IllegalArgumentException("The gather leader bonus must be from 0 to 8: " + leaderBonus);
		}
		if (waitTicks < 20 || waitTicks > 400 || waitTicksHigh < 20 || waitTicksHigh > 400) {
			throw new IllegalArgumentException("A gather wait time must be from 20 to 400 ticks: " + waitTicks + ", "
					+ waitTicksHigh);
		}
		if (holdDistance < 3 || holdDistance > 16) {
			throw new IllegalArgumentException("The hold distance must be from 3 to 16 blocks: " + holdDistance);
		}
	}

	/** Reads the gathering options from the loaded config, with revenge's skipped types. */
	public static GatherTuning from(SmartMobsConfig config) {
		return new GatherTuning(config.get(ConfigOptions.NUMBERS_GATHER_ENABLED),
				config.get(ConfigOptions.NUMBERS_GATHER_LEVELS),
				config.get(ConfigOptions.NUMBERS_GATHER_RADIUS),
				config.get(ConfigOptions.NUMBERS_GATHER_GROUP_SIZE),
				config.get(ConfigOptions.NUMBERS_GATHER_GROUP_SIZE_HIGH),
				config.get(ConfigOptions.NUMBERS_GATHER_LEADER_BONUS),
				config.get(ConfigOptions.NUMBERS_GATHER_WAIT_TICKS),
				config.get(ConfigOptions.NUMBERS_GATHER_WAIT_TICKS_HIGH),
				config.get(ConfigOptions.NUMBERS_HOLD_DISTANCE),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the gathering behaviour runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the higher group size and wait time run. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether gathering runs at the given pressure level. */
	public boolean activeAt(int level) {
		return enabled && level >= baseLevel();
	}

	/** The waiting group size target at a pressure level before any leader bonus. */
	public int groupSizeFor(int level) {
		return level >= highLevel() ? groupSizeHigh : groupSize;
	}

	/** How long a wait lasts at a pressure level, in ticks. */
	public long waitTicksFor(int level) {
		return level >= highLevel() ? waitTicksHigh : waitTicks;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
