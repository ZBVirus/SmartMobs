package io.github.zbvirus.smartmobs.place;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The place memory options in use for one death, one pass or one detour, with no Minecraft
 * class. The record is built from the loaded config and passed to the pure rules, so unit
 * tests can use any values.
 *
 * @param enabled                whether the mechanic runs at all
 * @param radius                 radius in blocks for forming a spot and for the detour at the base step
 * @param radiusHigh             radius in blocks for forming a spot and for the detour at the high step
 * @param decaySeconds           how long a spot lasts after its newest death at the base step
 * @param decaySecondsHigh       how long a spot lasts after its newest death at the high step
 * @param threshold              deaths of the same type needed to form a danger spot
 * @param checkTicks             ticks between two passes of the steering check
 * @param checkRadius            radius in blocks around a player for finding monsters and spots to check
 * @param speed                  navigation speed multiplier while detouring
 * @param detourTicks            maximum time one detour lasts, in ticks
 * @param levels                 the lowest pressure level of each step
 * @param maxRememberedSpots     cap on remembered spots, oldest first eviction
 * @param maxAffectedMonsters    cap on monsters evaluated around one player in one pass
 * @param skippedTypes           entity ids that never form a spot and never detour
 */
public record PlaceMemoryTuning(boolean enabled, int radius, int radiusHigh, int decaySeconds, int decaySecondsHigh,
		int threshold, int checkTicks, int checkRadius, double speed, int detourTicks, List<Integer> levels,
		int maxRememberedSpots, int maxAffectedMonsters, List<String> skippedTypes) {
	public PlaceMemoryTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two place memory levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The place memory levels must be from 1 to 4: " + levels);
		}
		if (radius < 1 || radius > 64 || radiusHigh < 1 || radiusHigh > 64) {
			throw new IllegalArgumentException("The place memory radius must be from 1 to 64 blocks: " + radius + ", "
					+ radiusHigh);
		}
		if (decaySeconds < 1 || decaySeconds > 3600 || decaySecondsHigh < 1 || decaySecondsHigh > 3600) {
			throw new IllegalArgumentException("The place memory decay must be from 1 to 3600 seconds: " + decaySeconds
					+ ", " + decaySecondsHigh);
		}
		if (threshold < 1 || threshold > 16) {
			throw new IllegalArgumentException("The place memory threshold must be from 1 to 16 deaths: " + threshold);
		}
		if (checkTicks < 2 || checkTicks > 200) {
			throw new IllegalArgumentException("The place memory check interval must be from 2 to 200 ticks: " + checkTicks);
		}
		if (checkRadius < 1 || checkRadius > 64) {
			throw new IllegalArgumentException("The place memory check radius must be from 1 to 64 blocks: " + checkRadius);
		}
		if (speed < 0.5 || speed > 3.0) {
			throw new IllegalArgumentException("The place memory speed must be from 0.5 to 3.0: " + speed);
		}
		if (detourTicks < 1 || detourTicks > 1200) {
			throw new IllegalArgumentException("The place memory detour duration must be from 1 to 1200 ticks: " + detourTicks);
		}
		if (maxRememberedSpots < 1 || maxRememberedSpots > 4096) {
			throw new IllegalArgumentException("The remembered spot cap must be from 1 to 4096: " + maxRememberedSpots);
		}
		if (maxAffectedMonsters < 1 || maxAffectedMonsters > 128) {
			throw new IllegalArgumentException("The affected monster cap must be from 1 to 128: " + maxAffectedMonsters);
		}
	}

	/** Reads the place memory options from the loaded config, with revenge's skipped types. */
	public static PlaceMemoryTuning from(SmartMobsConfig config) {
		return new PlaceMemoryTuning(config.get(ConfigOptions.PLACE_MEMORY_ENABLED),
				config.get(ConfigOptions.PLACE_MEMORY_RADIUS),
				config.get(ConfigOptions.PLACE_MEMORY_RADIUS_HIGH),
				config.get(ConfigOptions.PLACE_MEMORY_DECAY_SECONDS),
				config.get(ConfigOptions.PLACE_MEMORY_DECAY_SECONDS_HIGH),
				config.get(ConfigOptions.PLACE_MEMORY_THRESHOLD),
				config.get(ConfigOptions.PLACE_MEMORY_CHECK_TICKS),
				config.get(ConfigOptions.PLACE_MEMORY_CHECK_RADIUS),
				config.get(ConfigOptions.PLACE_MEMORY_SPEED),
				config.get(ConfigOptions.PLACE_MEMORY_DETOUR_TICKS),
				config.get(ConfigOptions.PLACE_MEMORY_LEVELS),
				config.get(ConfigOptions.MAX_REMEMBERED_SPOTS),
				config.get(ConfigOptions.PLACE_MEMORY_MAX_AFFECTED_MONSTERS),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the base behaviour runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the high radius and decay apply. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the mechanic runs at the given pressure level. */
	public boolean activeAt(int level) {
		return enabled && level >= baseLevel();
	}

	/** The formation and avoidance radius in blocks at a pressure level. */
	public int radiusFor(int level) {
		return level >= highLevel() ? radiusHigh : radius;
	}

	/** The decay time of a spot in seconds at a pressure level. */
	public int decaySecondsFor(int level) {
		return level >= highLevel() ? decaySecondsHigh : decaySeconds;
	}

	/** The decay time of a spot in ticks at a pressure level. */
	public long decayTicksFor(int level) {
		return decaySecondsFor(level) * 20L;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
