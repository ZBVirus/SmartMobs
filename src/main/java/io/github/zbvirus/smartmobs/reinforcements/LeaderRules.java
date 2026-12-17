package io.github.zbvirus.smartmobs.reinforcements;

/**
 * The pure leader rules: how a vanilla leader is recognised from facts, and when a fresh
 * zombie spawn gets the mod's extra leader roll. No Minecraft class is involved; the
 * entity type, the saved modifier, the pressure level, the difficulty and the roll are fed
 * as facts.
 */
public final class LeaderRules {
	private LeaderRules() {
	}

	/**
	 * Whether a mob is a vanilla leader: a {@code Zombie} that is not a
	 * {@code ZombifiedPiglin} and whose {@code SPAWN_REINFORCEMENTS_CHANCE} attribute has
	 * the {@code leader_zombie_bonus} modifier. A custom name has nothing to do with it.
	 */
	public static boolean isLeader(boolean zombie, boolean zombifiedPiglin, boolean hasLeaderBonusModifier) {
		return zombie && !zombifiedPiglin && hasLeaderBonusModifier;
	}

	/**
	 * Whether a freshly spawned zombie gets the mod's extra leader chance. It applies only
	 * to a zombie (not a zombified piglin), of a type that is not skipped, on a fresh spawn
	 * (never on a mob loaded from disk), when the game did not already make it a leader, on
	 * Normal or Hard difficulty (never on Easy or Peaceful), at the base pressure level or
	 * above, and when the roll, from 0 inclusive to 1 exclusive, is below the extra chance.
	 */
	public static boolean rollsExtraLeader(int mobLevel, boolean zombie, boolean skipped, boolean loadedFromDisk,
			boolean alreadyLeader, boolean normalOrHard, double roll, double extraChance, int baseLevel) {
		if (!zombie || skipped || loadedFromDisk || alreadyLeader || !normalOrHard || mobLevel < baseLevel) {
			return false;
		}

		return roll < extraChance;
	}
}
