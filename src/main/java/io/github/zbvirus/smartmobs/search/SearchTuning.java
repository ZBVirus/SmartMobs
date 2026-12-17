package io.github.zbvirus.smartmobs.search;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The search options in use, with no Minecraft class. The record is built from the loaded
 * config and passed to the pure rules, so unit tests can use any values.
 *
 * @param enabled                whether the mechanic is on
 * @param memorySeconds          how long a last-seen position stays fresh, in seconds
 * @param durationTicks          how long a search lasts at the base step, in ticks
 * @param durationTicksHigh      how long a search lasts at the stronger step, in ticks
 * @param radius                 radius of the outer attack-position ring at the base step, in blocks
 * @param radiusHigh             radius of the outer attack-position ring at the stronger step, in blocks
 * @param speed                  navigation speed multiplier while searching
 * @param levels                 the lowest pressure level of each active step
 * @param requiresLineOfSight    whether recording and checking sight need line of sight
 * @param attackPosition         whether the mob prefers a nearby standing point with line of sight to the last-seen position
 * @param skippedTypes           entity ids that never search
 */
public record SearchTuning(boolean enabled, int memorySeconds, int durationTicks, int durationTicksHigh, int radius,
		int radiusHigh, double speed, List<Integer> levels, boolean requiresLineOfSight, boolean attackPosition,
		List<String> skippedTypes) {
	public static final int TICKS_PER_SECOND = 20;

	public SearchTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two search levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The search levels must be from 1 to 4: " + levels);
		}
		if (memorySeconds < 1) {
			throw new IllegalArgumentException("The search memory time must be at least 1 second: " + memorySeconds);
		}
		if (durationTicks < 1 || durationTicksHigh < 1) {
			throw new IllegalArgumentException("A search duration must be at least 1 tick");
		}
		if (radius < 1 || radiusHigh < 1) {
			throw new IllegalArgumentException("A search radius must be at least 1 block");
		}
		if (speed <= 0.0) {
			throw new IllegalArgumentException("The search speed must be positive: " + speed);
		}
	}

	/** Reads the search options from the loaded config, with revenge's skipped types. */
	public static SearchTuning from(SmartMobsConfig config) {
		return new SearchTuning(config.get(ConfigOptions.SEARCH_ENABLED),
				config.get(ConfigOptions.SEARCH_MEMORY_SECONDS),
				config.get(ConfigOptions.SEARCH_DURATION_TICKS),
				config.get(ConfigOptions.SEARCH_DURATION_TICKS_HIGH),
				config.get(ConfigOptions.SEARCH_RADIUS),
				config.get(ConfigOptions.SEARCH_RADIUS_HIGH),
				config.get(ConfigOptions.SEARCH_SPEED),
				config.get(ConfigOptions.SEARCH_LEVELS),
				config.get(ConfigOptions.SEARCH_REQUIRES_LINE_OF_SIGHT),
				config.get(ConfigOptions.SEARCH_ATTACK_POSITION),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the base search runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the stronger duration and radius run. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the search runs at the given pressure level. */
	public boolean activeAt(int level) {
		return enabled && level >= baseLevel();
	}

	/** How long a last-seen position stays fresh, in ticks. */
	public long memoryTicks() {
		return (long) memorySeconds * TICKS_PER_SECOND;
	}

	/** How long a search lasts at a pressure level, in ticks. */
	public int durationTicksFor(int level) {
		return level >= highLevel() ? durationTicksHigh : durationTicks;
	}

	/** Radius of the outer attack-position ring at a pressure level, in blocks. */
	public int radiusFor(int level) {
		return level >= highLevel() ? radiusHigh : radius;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
