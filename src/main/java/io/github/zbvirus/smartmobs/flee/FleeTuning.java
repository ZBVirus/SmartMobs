package io.github.zbvirus.smartmobs.flee;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The flee options in use for one pass, with no Minecraft class. The record is built from
 * the loaded config and passed to the pure rules, so unit tests can use any values.
 *
 * @param enabled              whether the mechanic is on
 * @param tryToHide            whether the escape point prefers a point the threat cannot see
 * @param passiveFleeRadius    radius for a remembered attacker and a monster
 * @param waryPlayerRadius     radius for a threatening player at the base step
 * @param waryPlayerRadiusHigh radius for a threatening player at the stronger step
 * @param waryOfArmedPlayers   whether holding a sword or axe makes a player threatening
 * @param fleeDistance         how far from the threat the escape point lies
 * @param fleeSpeed            navigation speed multiplier while fleeing
 * @param minFleeTicks         minimum time a flee lasts, in ticks
 * @param fleeStopDistance     distance beyond which a threat no longer keeps the flee going
 * @param fleeMemoryTicks      lifetime of the remembered attacker for flee
 * @param checkTicks           ticks between two passes of the mechanic
 * @param maxAffectedAnimals   cap on new animals evaluated around one player in one pass
 * @param levels               the lowest pressure level of each active step
 */
public record FleeTuning(boolean enabled, boolean tryToHide, int passiveFleeRadius, int waryPlayerRadius, int waryPlayerRadiusHigh,
		boolean waryOfArmedPlayers, int fleeDistance, double fleeSpeed, int minFleeTicks, int fleeStopDistance,
		int fleeMemoryTicks, int checkTicks, int maxAffectedAnimals, List<Integer> levels) {
	public FleeTuning {
		levels = List.copyOf(levels);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two flee levels must be strictly increasing: " + levels);
		}
	}

	/** Reads the flee options from the loaded config. */
	public static FleeTuning from(SmartMobsConfig config) {
		return new FleeTuning(config.get(ConfigOptions.FLEE_ENABLED),
				config.get(ConfigOptions.FLEE_TRY_TO_HIDE),
				config.get(ConfigOptions.PASSIVE_FLEE_RADIUS),
				config.get(ConfigOptions.WARY_PLAYER_RADIUS),
				config.get(ConfigOptions.WARY_PLAYER_RADIUS_HIGH),
				config.get(ConfigOptions.WARY_OF_ARMED_PLAYERS),
				config.get(ConfigOptions.FLEE_DISTANCE),
				config.get(ConfigOptions.FLEE_SPEED),
				config.get(ConfigOptions.FLEE_MIN_TICKS),
				config.get(ConfigOptions.FLEE_STOP_DISTANCE),
				config.get(ConfigOptions.FLEE_MEMORY_TICKS),
				config.get(ConfigOptions.FLEE_CHECK_TICKS),
				config.get(ConfigOptions.MAX_AFFECTED_ANIMALS),
				config.get(ConfigOptions.FLEE_LEVELS));
	}

	/** The lowest pressure level at which the base behaviour runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the stronger wary-player radius runs. */
	public int highLevel() {
		return levels.get(1);
	}

	/** The wary-player radius at a pressure level. */
	public int waryPlayerRadiusFor(int level) {
		return level >= highLevel() ? waryPlayerRadiusHigh : waryPlayerRadius;
	}

	/** The largest trigger radius, used for the box queried around each player. */
	public int queryRadius() {
		return Math.max(passiveFleeRadius, Math.max(waryPlayerRadius, waryPlayerRadiusHigh));
	}
}
