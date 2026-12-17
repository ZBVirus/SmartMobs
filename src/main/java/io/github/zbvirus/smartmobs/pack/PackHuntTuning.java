package io.github.zbvirus.smartmobs.pack;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The pack hunting options in use for one pass or one hunter, with no Minecraft class.
 * The record is built from the loaded config and passed to the pure rules, so unit tests
 * can use any values.
 *
 * @param enabled             whether the mechanic is on
 * @param radius              radius in blocks around the prey in which same-type hunters form a pack at the base step
 * @param radiusHigh          radius in blocks around the prey from the second step
 * @param maxHunters          cap on pack hunters nearest the prey at the base step
 * @param maxHuntersHigh      cap on pack hunters nearest the prey from the second step
 * @param preyTypes           entity ids that count as prey when their entity is an {@code Animal}
 * @param speed               navigation speed multiplier while cutting off
 * @param interceptDistance   distance in blocks from the prey of the cut-off point
 * @param levels              the lowest pressure level of each active step
 * @param checkTicks          ticks between two passes of the pack check
 * @param queryRadius         radius in blocks around a player in which hunters are queried
 * @param maxAffectedHunters  cap on hunters evaluated around one player in one pass
 * @param skippedTypes        entity ids that never hunt in a pack
 */
public record PackHuntTuning(boolean enabled, int radius, int radiusHigh, int maxHunters, int maxHuntersHigh,
		List<String> preyTypes, double speed, int interceptDistance, List<Integer> levels, int checkTicks, int queryRadius,
		int maxAffectedHunters, List<String> skippedTypes) {
	public PackHuntTuning {
		levels = List.copyOf(levels);
		preyTypes = List.copyOf(preyTypes);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two pack hunt levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The pack hunt levels must be from 1 to 4: " + levels);
		}
		if (radius < 1 || radius > 64) {
			throw new IllegalArgumentException("The pack hunt radius must be from 1 to 64 blocks: " + radius);
		}
		if (radiusHigh < 1 || radiusHigh > 64) {
			throw new IllegalArgumentException("The high pack hunt radius must be from 1 to 64 blocks: " + radiusHigh);
		}
		if (maxHunters < 1 || maxHunters > 16) {
			throw new IllegalArgumentException("The pack hunter cap must be from 1 to 16: " + maxHunters);
		}
		if (maxHuntersHigh < 1 || maxHuntersHigh > 16) {
			throw new IllegalArgumentException("The high pack hunter cap must be from 1 to 16: " + maxHuntersHigh);
		}
		if (!(speed >= 0.5 && speed <= 3.0)) {
			throw new IllegalArgumentException("The pack hunt speed must be from 0.5 to 3.0: " + speed);
		}
		if (interceptDistance < 1 || interceptDistance > 64) {
			throw new IllegalArgumentException("The pack hunt intercept distance must be from 1 to 64 blocks: "
					+ interceptDistance);
		}
		if (checkTicks < 2 || checkTicks > 200) {
			throw new IllegalArgumentException("The pack hunt check interval must be from 2 to 200 ticks: " + checkTicks);
		}
		if (queryRadius < 1 || queryRadius > 64) {
			throw new IllegalArgumentException("The pack hunt query radius must be from 1 to 64 blocks: " + queryRadius);
		}
		if (maxAffectedHunters < 1 || maxAffectedHunters > 128) {
			throw new IllegalArgumentException("The affected-hunter cap must be from 1 to 128: " + maxAffectedHunters);
		}
	}

	/** Reads the pack hunt options from the loaded config, with revenge's skipped types. */
	public static PackHuntTuning from(SmartMobsConfig config) {
		return new PackHuntTuning(config.get(ConfigOptions.PACK_HUNT_ENABLED),
				config.get(ConfigOptions.PACK_HUNT_RADIUS),
				config.get(ConfigOptions.PACK_HUNT_RADIUS_HIGH),
				config.get(ConfigOptions.PACK_HUNT_MAX),
				config.get(ConfigOptions.PACK_HUNT_MAX_HIGH),
				config.get(ConfigOptions.PACK_HUNT_PREY_TYPES),
				config.get(ConfigOptions.PACK_HUNT_SPEED),
				config.get(ConfigOptions.PACK_HUNT_INTERCEPT_DISTANCE),
				config.get(ConfigOptions.PACK_HUNT_LEVELS),
				config.get(ConfigOptions.PACK_HUNT_CHECK_TICKS),
				config.get(ConfigOptions.PACK_HUNT_QUERY_RADIUS),
				config.get(ConfigOptions.MAX_AFFECTED_HUNTERS),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the base behaviour runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the high radius and hunter cap run. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the mechanic runs at the given pressure level. Level 1 never runs. */
	public boolean activeAt(int level) {
		return enabled && level >= PackHuntRules.MIN_LEVEL && level >= baseLevel();
	}

	/** The pack radius in blocks around the prey at a pressure level. */
	public int radiusFor(int level) {
		return level >= highLevel() ? radiusHigh : radius;
	}

	/** The pack hunter cap at a pressure level. */
	public int maxHuntersFor(int level) {
		return level >= highLevel() ? maxHuntersHigh : maxHunters;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}

	/** Whether the entity id is listed in {@code preyTypes}. */
	public boolean isPrey(String entityId) {
		return preyTypes.contains(entityId);
	}
}
