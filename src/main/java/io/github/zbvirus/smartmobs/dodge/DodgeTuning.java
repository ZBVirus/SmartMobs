package io.github.zbvirus.smartmobs.dodge;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The dodging-projectile options in use for one pass or one dodge, with no Minecraft class.
 * The record is built from the loaded config and passed to the pure rules, so unit tests
 * can use any values. Skipped types come from the shared {@code revenge.skippedTypes}.
 *
 * @param enabled           whether the mechanic is on
 * @param chance            chance to dodge at the base step
 * @param chanceHigh        chance to dodge from the second step up
 * @param radius            distance from the predicted path within which a monster is targeted at the base step
 * @param radiusHigh        distance from the predicted path within which a monster is targeted from the second step up
 * @param distance          how far sideways the dodge moves, in blocks
 * @param speed             navigation speed multiplier while dodging
 * @param lookaheadTicks    how many ticks ahead the straight-line prediction looks
 * @param cooldownTicks     per-monster cooldown between dodges
 * @param levels            the lowest pressure level of each active step
 * @param checkTicks        ticks between two passes of the projectile check
 * @param queryRadius       radius around each player in which projectiles are queried
 * @param maxProjectiles    cap on nearest projectiles considered per player per pass
 * @param maxDodgingMobs    cap on nearest monsters evaluated per projectile
 * @param skippedTypes      entity ids that never dodge
 */
public record DodgeTuning(boolean enabled, double chance, double chanceHigh, int radius, int radiusHigh,
		double distance, double speed, int lookaheadTicks, int cooldownTicks, List<Integer> levels, int checkTicks,
		int queryRadius, int maxProjectiles, int maxDodgingMobs, List<String> skippedTypes) {
	public DodgeTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two dodge levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The dodge levels must be from 1 to 4: " + levels);
		}
		if (!(chance >= 0.0 && chance <= 1.0)) {
			throw new IllegalArgumentException("The dodge chance must be from 0.0 to 1.0: " + chance);
		}
		if (!(chanceHigh >= 0.0 && chanceHigh <= 1.0)) {
			throw new IllegalArgumentException("The high dodge chance must be from 0.0 to 1.0: " + chanceHigh);
		}
		if (radius < 1 || radius > 64) {
			throw new IllegalArgumentException("The dodge radius must be from 1 to 64 blocks: " + radius);
		}
		if (radiusHigh < 1 || radiusHigh > 64) {
			throw new IllegalArgumentException("The high dodge radius must be from 1 to 64 blocks: " + radiusHigh);
		}
		if (!(distance >= 0.5 && distance <= 16.0)) {
			throw new IllegalArgumentException("The dodge distance must be from 0.5 to 16.0 blocks: " + distance);
		}
		if (!(speed >= 0.5 && speed <= 3.0)) {
			throw new IllegalArgumentException("The dodge speed must be from 0.5 to 3.0: " + speed);
		}
		if (lookaheadTicks < 1 || lookaheadTicks > 20) {
			throw new IllegalArgumentException("The dodge lookahead must be from 1 to 20 ticks: " + lookaheadTicks);
		}
		if (cooldownTicks < 0 || cooldownTicks > 1200) {
			throw new IllegalArgumentException("The dodge cooldown must be from 0 to 1200 ticks: " + cooldownTicks);
		}
		if (checkTicks < 1 || checkTicks > 20) {
			throw new IllegalArgumentException("The dodge check interval must be from 1 to 20 ticks: " + checkTicks);
		}
		if (queryRadius < 1 || queryRadius > 64) {
			throw new IllegalArgumentException("The dodge query radius must be from 1 to 64 blocks: " + queryRadius);
		}
		if (maxProjectiles < 1 || maxProjectiles > 128) {
			throw new IllegalArgumentException("The projectile cap must be from 1 to 128: " + maxProjectiles);
		}
		if (maxDodgingMobs < 1 || maxDodgingMobs > 128) {
			throw new IllegalArgumentException("The dodging-mob cap must be from 1 to 128: " + maxDodgingMobs);
		}
	}

	/** Reads the dodge options from the loaded config, with revenge's skipped types. */
	public static DodgeTuning from(SmartMobsConfig config) {
		return new DodgeTuning(config.get(ConfigOptions.DODGE_ENABLED), config.get(ConfigOptions.DODGE_CHANCE),
				config.get(ConfigOptions.DODGE_CHANCE_HIGH), config.get(ConfigOptions.DODGE_RADIUS),
				config.get(ConfigOptions.DODGE_RADIUS_HIGH), config.get(ConfigOptions.DODGE_DISTANCE),
				config.get(ConfigOptions.DODGE_SPEED), config.get(ConfigOptions.DODGE_LOOKAHEAD_TICKS),
				config.get(ConfigOptions.DODGE_COOLDOWN_TICKS), config.get(ConfigOptions.DODGE_LEVELS),
				config.get(ConfigOptions.DODGE_CHECK_TICKS), config.get(ConfigOptions.DODGE_QUERY_RADIUS),
				config.get(ConfigOptions.MAX_PROJECTILES), config.get(ConfigOptions.MAX_DODGING_MOBS),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the base behaviour runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the high chance and radius run. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the mechanic runs at the given pressure level. Level 1 never runs. */
	public boolean activeAt(int level) {
		return enabled && level >= DodgeRules.MIN_LEVEL && level >= baseLevel();
	}

	/** The chance to dodge at the given pressure level. */
	public double chanceFor(int level) {
		return level >= highLevel() ? chanceHigh : chance;
	}

	/** The distance from the predicted path within which a monster is targeted at the given level. */
	public int radiusFor(int level) {
		return level >= highLevel() ? radiusHigh : radius;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
