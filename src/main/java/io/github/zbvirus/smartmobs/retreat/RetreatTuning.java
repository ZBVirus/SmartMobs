package io.github.zbvirus.smartmobs.retreat;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The retreat options in use, with no Minecraft class. The record is built from the loaded
 * config and passed to the pure rules, so unit tests can use any values.
 *
 * @param enabled           whether the mechanic is on
 * @param tryToHide         whether the escape point prefers a point the threat cannot see
 * @param healthFraction    the health fraction below which a hurt monster retreats
 * @param durationTicks     how long a retreat lasts, in ticks
 * @param cooldownTicks     the cooldown after a retreat at the base level, in ticks
 * @param cooldownTicksHigh the cooldown after a retreat at the stronger level, in ticks
 * @param levels            the lowest pressure level of each active step
 * @param distance          how far from the threat the escape point lies, in blocks
 * @param speed             navigation speed multiplier while retreating
 * @param giveUpDistance    distance from the threat beyond which the retreat ends, in blocks
 * @param skippedTypes      entity ids that never start a retreat
 */
public record RetreatTuning(boolean enabled, boolean tryToHide, double healthFraction, int durationTicks, int cooldownTicks,
		int cooldownTicksHigh, List<Integer> levels, int distance, double speed, int giveUpDistance,
		List<String> skippedTypes) {
	public RetreatTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two retreat levels must be strictly increasing: " + levels);
		}
		if (healthFraction <= 0.0 || healthFraction > 1.0) {
			throw new IllegalArgumentException("The retreat health fraction must be above 0 and at most 1: " + healthFraction);
		}
		if (durationTicks < 1) {
			throw new IllegalArgumentException("The retreat duration must be at least 1: " + durationTicks);
		}
		if (cooldownTicks < 0 || cooldownTicksHigh < 0) {
			throw new IllegalArgumentException("A retreat cooldown must not be negative");
		}
		if (distance < 1) {
			throw new IllegalArgumentException("The retreat distance must be at least 1: " + distance);
		}
		if (speed <= 0.0) {
			throw new IllegalArgumentException("The retreat speed must be positive: " + speed);
		}
		if (giveUpDistance < 1) {
			throw new IllegalArgumentException("The retreat give-up distance must be at least 1: " + giveUpDistance);
		}
	}

	/** Reads the retreat options from the loaded config. */
	public static RetreatTuning from(SmartMobsConfig config) {
		return new RetreatTuning(config.get(ConfigOptions.RETREAT_ENABLED),
				config.get(ConfigOptions.RETREAT_TRY_TO_HIDE),
				config.get(ConfigOptions.RETREAT_HEALTH_FRACTION),
				config.get(ConfigOptions.RETREAT_DURATION_TICKS),
				config.get(ConfigOptions.RETREAT_COOLDOWN_TICKS),
				config.get(ConfigOptions.RETREAT_COOLDOWN_TICKS_HIGH),
				config.get(ConfigOptions.RETREAT_LEVELS),
				config.get(ConfigOptions.RETREAT_DISTANCE),
				config.get(ConfigOptions.RETREAT_SPEED),
				config.get(ConfigOptions.RETREAT_GIVE_UP_DISTANCE),
				config.get(ConfigOptions.RETREAT_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the base behaviour runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the shorter cooldown runs. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
