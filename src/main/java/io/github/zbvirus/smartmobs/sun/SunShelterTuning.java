package io.github.zbvirus.smartmobs.sun;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The sun shelter options in use for one pass or one shelter run, with no Minecraft class.
 * The record is built from the loaded config and passed to the pure rules, so unit tests
 * can use any values.
 *
 * @param enabled              whether the mechanic is on
 * @param radius               search radius in blocks at the base step
 * @param radiusHigh           search radius in blocks from the second step
 * @param searchTicks          ticks between two passes of the sun shelter check
 * @param speed                navigation speed multiplier while moving to shelter
 * @param levels               the lowest pressure level of each active step
 * @param cooldownTicks        cooldown after a shelter run ends, in ticks
 * @param maxAffectedSunMobs   cap on mobs evaluated around one player in one pass
 * @param skippedTypes         entity ids that never seek shelter
 */
public record SunShelterTuning(boolean enabled, int radius, int radiusHigh, int searchTicks, double speed,
		List<Integer> levels, int cooldownTicks, int maxAffectedSunMobs, List<String> skippedTypes) {
	public SunShelterTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two sun shelter levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The sun shelter levels must be from 1 to 4: " + levels);
		}
		if (radius < 1 || radius > 64) {
			throw new IllegalArgumentException("The sun shelter radius must be from 1 to 64 blocks: " + radius);
		}
		if (radiusHigh < 1 || radiusHigh > 64) {
			throw new IllegalArgumentException(
					"The high sun shelter radius must be from 1 to 64 blocks: " + radiusHigh);
		}
		if (searchTicks < 4 || searchTicks > 400) {
			throw new IllegalArgumentException(
					"The sun shelter search interval must be from 4 to 400 ticks: " + searchTicks);
		}
		if (!(speed >= 0.5 && speed <= 3.0)) {
			throw new IllegalArgumentException("The sun shelter speed must be from 0.5 to 3.0: " + speed);
		}
		if (cooldownTicks < 0 || cooldownTicks > 1200) {
			throw new IllegalArgumentException(
					"The sun shelter cooldown must be from 0 to 1200 ticks: " + cooldownTicks);
		}
		if (maxAffectedSunMobs < 1 || maxAffectedSunMobs > 128) {
			throw new IllegalArgumentException(
					"The affected sun mob cap must be from 1 to 128: " + maxAffectedSunMobs);
		}
	}

	/** Reads the sun shelter options from the loaded config, with revenge's skipped types. */
	public static SunShelterTuning from(SmartMobsConfig config) {
		return new SunShelterTuning(config.get(ConfigOptions.SUN_SHELTER_ENABLED),
				config.get(ConfigOptions.SUN_SHELTER_RADIUS),
				config.get(ConfigOptions.SUN_SHELTER_RADIUS_HIGH),
				config.get(ConfigOptions.SUN_SHELTER_SEARCH_TICKS),
				config.get(ConfigOptions.SUN_SHELTER_SPEED),
				config.get(ConfigOptions.SUN_SHELTER_LEVELS),
				config.get(ConfigOptions.SUN_SHELTER_COOLDOWN_TICKS),
				config.get(ConfigOptions.MAX_AFFECTED_SUN_MOBS),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the base shelter behaviour starts. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the wider search radius applies. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the sun shelter mechanic runs at the given pressure level. */
	public boolean activeAt(int level) {
		return enabled && level >= baseLevel();
	}

	/** The search radius in blocks at a pressure level. */
	public int radiusFor(int level) {
		return level >= highLevel() ? radiusHigh : radius;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
