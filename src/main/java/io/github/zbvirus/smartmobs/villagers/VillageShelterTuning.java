package io.github.zbvirus.smartmobs.villagers;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The village shelter options in use for one pass or one shelter run, with no Minecraft
 * class. The record is built from the loaded config and passed to the pure rules, so unit
 * tests can use any values.
 *
 * @param enabled                 whether the mechanic is on
 * @param golemSearchRadius       radius in blocks for finding an iron golem at the base step
 * @param golemSearchRadiusHigh   radius in blocks for finding an iron golem from the second step
 * @param shelterDurationTicks    how long a shelter run lasts, in ticks
 * @param cooldownTicks           cooldown after a shelter run that timed out, in ticks
 * @param runSpeed                brain walk speed multiplier while running to the golem
 * @param levels                  the lowest pressure level of each active step
 * @param checkTicks              ticks between two passes of the village shelter check
 * @param maxAffectedVillagers    cap on villagers evaluated around one player in one pass
 */
public record VillageShelterTuning(boolean enabled, int golemSearchRadius, int golemSearchRadiusHigh,
		int shelterDurationTicks, int cooldownTicks, double runSpeed, List<Integer> levels, int checkTicks,
		int maxAffectedVillagers) {
	public VillageShelterTuning {
		levels = List.copyOf(levels);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two village shelter levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The village shelter levels must be from 1 to 4: " + levels);
		}
		if (golemSearchRadius < 1 || golemSearchRadius > 64) {
			throw new IllegalArgumentException("The golem search radius must be from 1 to 64 blocks: " + golemSearchRadius);
		}
		if (golemSearchRadiusHigh < 1 || golemSearchRadiusHigh > 64) {
			throw new IllegalArgumentException(
					"The high golem search radius must be from 1 to 64 blocks: " + golemSearchRadiusHigh);
		}
		if (shelterDurationTicks < 1 || shelterDurationTicks > 1200) {
			throw new IllegalArgumentException(
					"The village shelter duration must be from 1 to 1200 ticks: " + shelterDurationTicks);
		}
		if (cooldownTicks < 0 || cooldownTicks > 1200) {
			throw new IllegalArgumentException(
					"The village shelter cooldown must be from 0 to 1200 ticks: " + cooldownTicks);
		}
		if (!(runSpeed >= 0.5 && runSpeed <= 3.0)) {
			throw new IllegalArgumentException("The villager run speed must be from 0.5 to 3.0: " + runSpeed);
		}
		if (checkTicks < 2 || checkTicks > 200) {
			throw new IllegalArgumentException(
					"The village shelter check interval must be from 2 to 200 ticks: " + checkTicks);
		}
		if (maxAffectedVillagers < 1 || maxAffectedVillagers > 128) {
			throw new IllegalArgumentException(
					"The affected-villager cap must be from 1 to 128: " + maxAffectedVillagers);
		}
	}

	/** Reads the village shelter options from the loaded config. */
	public static VillageShelterTuning from(SmartMobsConfig config) {
		return new VillageShelterTuning(config.get(ConfigOptions.VILLAGE_SHELTER_ENABLED),
				config.get(ConfigOptions.GOLEM_SEARCH_RADIUS),
				config.get(ConfigOptions.GOLEM_SEARCH_RADIUS_HIGH),
				config.get(ConfigOptions.VILLAGER_SHELTER_DURATION),
				config.get(ConfigOptions.VILLAGER_SHELTER_COOLDOWN_TICKS),
				config.get(ConfigOptions.VILLAGER_RUN_SPEED),
				config.get(ConfigOptions.VILLAGE_SHELTER_LEVELS),
				config.get(ConfigOptions.VILLAGE_SHELTER_CHECK_TICKS),
				config.get(ConfigOptions.MAX_AFFECTED_VILLAGERS));
	}

	/** The lowest pressure level at which the base shelter run starts. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the wider golem search radius applies. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the village shelter mechanic runs at the given pressure level. */
	public boolean activeAt(int level) {
		return enabled && level >= baseLevel();
	}

	/** The radius in blocks for finding a golem at a pressure level. */
	public int radiusFor(int level) {
		return level >= highLevel() ? golemSearchRadiusHigh : golemSearchRadius;
	}
}
