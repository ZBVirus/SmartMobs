package io.github.zbvirus.smartmobs.revenge;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;
import io.github.zbvirus.smartmobs.difficulty.Difficulty;

/**
 * The revenge options in use for one hit or one pass, with no Minecraft class. The record
 * is built from the loaded config and passed to the pure rules, so unit tests can use any
 * values.
 *
 * @param enabled                  whether the mechanic is on
 * @param grudgeMemorySeconds      lifetime of the grudge at the base step, in seconds
 * @param revengeRadius            radius to re-acquire the attacker at the base step, in blocks
 * @param grudgeMemorySecondsHigh  lifetime of the grudge at the stronger step, in seconds
 * @param revengeRadiusHigh        radius to re-acquire the attacker at the stronger step, in blocks
 * @param grudgeMemorySecondsMax   lifetime the stronger grudge grows to with age, in seconds
 * @param revengeRadiusMax         radius the stronger radius grows to with age, in blocks
 * @param ageStep                  the world's age step taken when the grudge starts
 * @param levels                   the lowest pressure level of each active step
 * @param skippedTypes             entity ids that never take a grudge
 */
public record RevengeTuning(boolean enabled, int grudgeMemorySeconds, int revengeRadius, int grudgeMemorySecondsHigh,
		int revengeRadiusHigh, int grudgeMemorySecondsMax, int revengeRadiusMax, long ageStep, List<Integer> levels,
		List<String> skippedTypes) {
	public static final int TICKS_PER_SECOND = 20;

	public RevengeTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two revenge levels must be strictly increasing: " + levels);
		}
		if (grudgeMemorySeconds < 1 || grudgeMemorySecondsHigh < 1 || grudgeMemorySecondsMax < 1) {
			throw new IllegalArgumentException("A grudge memory time must be at least 1 second");
		}
		if (revengeRadius < 1 || revengeRadiusHigh < 1 || revengeRadiusMax < 1) {
			throw new IllegalArgumentException("A revenge radius must be at least 1 block");
		}
		if (ageStep < 0) {
			throw new IllegalArgumentException("The age step must not be negative: " + ageStep);
		}
	}

	/** Reads the revenge options from the loaded config and the age step taken with the hit. */
	public static RevengeTuning from(SmartMobsConfig config, long ageStep) {
		return new RevengeTuning(config.get(ConfigOptions.REVENGE_ENABLED),
				config.get(ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS),
				config.get(ConfigOptions.REVENGE_RADIUS),
				config.get(ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS_HIGH),
				config.get(ConfigOptions.REVENGE_RADIUS_HIGH),
				config.get(ConfigOptions.REVENGE_GRUDGE_MEMORY_SECONDS_MAX),
				config.get(ConfigOptions.REVENGE_RADIUS_MAX),
				ageStep,
				config.get(ConfigOptions.REVENGE_LEVELS),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the base behaviour runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the stronger step runs. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the mechanic runs at the given pressure level. */
	public boolean activeAt(int level) {
		return enabled && level >= baseLevel();
	}

	/** How long a grudge taken at a pressure level lasts, in ticks. */
	public long memoryTicksFor(int level) {
		int seconds = level >= highLevel()
				? Difficulty.scaledInt(grudgeMemorySecondsHigh, grudgeMemorySecondsMax, ageStep)
				: grudgeMemorySeconds;
		return (long) seconds * TICKS_PER_SECOND;
	}

	/** The radius at which the attacker is re-acquired at a pressure level, in blocks. */
	public int radiusFor(int level) {
		return level >= highLevel()
				? Difficulty.scaledInt(revengeRadiusHigh, revengeRadiusMax, ageStep)
				: revengeRadius;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
