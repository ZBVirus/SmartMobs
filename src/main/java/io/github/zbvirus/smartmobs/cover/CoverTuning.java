package io.github.zbvirus.smartmobs.cover;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The advancing-under-cover options in use for one pass or one steering run, with no
 * Minecraft class. The record is built from the loaded config and passed to the pure rules,
 * so unit tests can use any values.
 *
 * @param enabled              whether the mechanic is on
 * @param searchRadius         candidate ring radius at the base step, in blocks
 * @param searchRadiusHigh     candidate ring radius at the second step and up, in blocks
 * @param minDistance          distance below which cover steering stops and attack takes over
 * @param maxDetour            allowed extra distance to the target over the current distance, in blocks
 * @param speed                navigation speed multiplier while steering
 * @param levels               the lowest pressure level of each active step
 * @param checkTicks           ticks between two passes of the cover search
 * @param queryRadius          radius around each player in which monsters are queried
 * @param stallTicks           ticks allowed without one block of progress toward a waypoint
 * @param cooldownTicks        cooldown after a stall, two unreachable waypoints or no candidate
 * @param maxAffectedMonsters  cap on monsters evaluated around one player in one pass
 * @param skippedTypes         entity ids that never use cover steering
 */
public record CoverTuning(boolean enabled, int searchRadius, int searchRadiusHigh, int minDistance, int maxDetour,
		double speed, List<Integer> levels, int checkTicks, int queryRadius, int stallTicks, int cooldownTicks,
		int maxAffectedMonsters, List<String> skippedTypes) {
	public CoverTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two cover levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The cover levels must be from 1 to 4: " + levels);
		}
		if (searchRadius < 1 || searchRadius > 64) {
			throw new IllegalArgumentException("The cover search radius must be from 1 to 64 blocks: " + searchRadius);
		}
		if (searchRadiusHigh < 1 || searchRadiusHigh > 64) {
			throw new IllegalArgumentException("The high cover search radius must be from 1 to 64 blocks: "
					+ searchRadiusHigh);
		}
		if (minDistance < 1 || minDistance > 64) {
			throw new IllegalArgumentException("The cover minimum distance must be from 1 to 64 blocks: " + minDistance);
		}
		if (maxDetour < 0 || maxDetour > 64) {
			throw new IllegalArgumentException("The cover detour limit must be from 0 to 64 blocks: " + maxDetour);
		}
		if (!(speed >= 0.5 && speed <= 3.0)) {
			throw new IllegalArgumentException("The cover speed must be from 0.5 to 3.0: " + speed);
		}
		if (checkTicks < 2 || checkTicks > 200) {
			throw new IllegalArgumentException("The cover check interval must be from 2 to 200 ticks: " + checkTicks);
		}
		if (queryRadius < 1 || queryRadius > 64) {
			throw new IllegalArgumentException("The cover query radius must be from 1 to 64 blocks: " + queryRadius);
		}
		if (stallTicks < 1 || stallTicks > 1200) {
			throw new IllegalArgumentException("The cover stall time must be from 1 to 1200 ticks: " + stallTicks);
		}
		if (cooldownTicks < 0 || cooldownTicks > 1200) {
			throw new IllegalArgumentException("The cover cooldown must be from 0 to 1200 ticks: " + cooldownTicks);
		}
		if (maxAffectedMonsters < 1 || maxAffectedMonsters > 128) {
			throw new IllegalArgumentException("The affected-monster cap must be from 1 to 128: "
					+ maxAffectedMonsters);
		}
	}

	/** Reads the cover options from the loaded config, with revenge's skipped types. */
	public static CoverTuning from(SmartMobsConfig config) {
		return new CoverTuning(config.get(ConfigOptions.COVER_APPROACH_ENABLED),
				config.get(ConfigOptions.COVER_SEARCH_RADIUS),
				config.get(ConfigOptions.COVER_SEARCH_RADIUS_HIGH),
				config.get(ConfigOptions.COVER_MIN_DISTANCE),
				config.get(ConfigOptions.COVER_MAX_DETOUR),
				config.get(ConfigOptions.COVER_SPEED),
				config.get(ConfigOptions.COVER_LEVELS),
				config.get(ConfigOptions.COVER_CHECK_TICKS),
				config.get(ConfigOptions.COVER_QUERY_RADIUS),
				config.get(ConfigOptions.COVER_STALL_TICKS),
				config.get(ConfigOptions.COVER_COOLDOWN_TICKS),
				config.get(ConfigOptions.MAX_AFFECTED_MONSTERS),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the base behaviour runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the wider search radius runs. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the mechanic runs at the given pressure level. Level 1 never runs. */
	public boolean activeAt(int level) {
		return enabled && level >= CoverRules.MIN_LEVEL && level >= baseLevel();
	}

	/** The search radius in blocks at the given pressure level. */
	public int radiusFor(int level) {
		return level >= highLevel() ? searchRadiusHigh : searchRadius;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
