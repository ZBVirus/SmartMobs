package io.github.zbvirus.smartmobs.reinforcements;

/**
 * The pure leader rules: how a leader is recognised by its name tag, and which freshly
 * spawned monsters become leaders. No Minecraft class is involved; the display name, the
 * custom name, the roll and the loaded flag are fed as facts.
 */
public final class LeaderRules {
	private LeaderRules() {
	}

	/**
	 * Whether a monster with this custom name is a leader: its custom name is exactly the
	 * vanilla display name of its own entity type. A mob without a custom name is not a
	 * leader.
	 */
	public static boolean isLeaderName(String displayName, String customName) {
		return displayName != null && customName != null && displayName.equals(customName);
	}

	/**
	 * Whether a monster that has just appeared is made a leader. Only a monster, at the
	 * base pressure level and above, of a type that is not skipped, and only on a fresh
	 * spawn: a mob loaded from disk keeps the decision that was saved with it and is never
	 * rolled again. The roll is a number from 0 (inclusive) to 1 (exclusive).
	 */
	public static boolean rollsLeader(int mobLevel, boolean monster, boolean skipped, boolean loadedFromDisk, double roll,
			double leaderChance, int baseLevel) {
		if (!monster || skipped || loadedFromDisk || mobLevel < baseLevel) {
			return false;
		}

		return roll < leaderChance;
	}

	/**
	 * Whether a mob that is loaded into the world counts as a leader: only a monster whose
	 * custom name is its own type's display name does. A loaded mob is never rolled again.
	 */
	public static boolean leaderOnLoad(boolean monster, String displayName, String customName) {
		return monster && isLeaderName(displayName, customName);
	}
}
