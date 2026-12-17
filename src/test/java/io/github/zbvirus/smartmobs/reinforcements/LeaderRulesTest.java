package io.github.zbvirus.smartmobs.reinforcements;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The pure leader rules: recognition by the vanilla display name, the single chance roll on
 * a fresh spawn, and the no-roll-on-load rule.
 */
class LeaderRulesTest {
	@Test
	void aLeaderIsAMonsterWhoseCustomNameIsItsOwnDisplayName() {
		assertTrue(LeaderRules.isLeaderName("Zombie", "Zombie"));
		assertFalse(LeaderRules.isLeaderName("Zombie", "zombie"), "the name is exact");
		assertFalse(LeaderRules.isLeaderName("Zombie", "Bob"));
		assertFalse(LeaderRules.isLeaderName("Zombie", null), "an unnamed mob is not a leader");
		assertFalse(LeaderRules.isLeaderName(null, "Zombie"));
	}

	@Test
	void aFreshMonsterBecomesALeaderOnlyAtAnActiveLevelAndInsideTheChance() {
		assertTrue(LeaderRules.rollsLeader(2, true, false, false, 0.05, 0.1, 2));
		assertFalse(LeaderRules.rollsLeader(2, true, false, false, 0.1, 0.1, 2), "exactly at the chance fails");
		assertFalse(LeaderRules.rollsLeader(1, true, false, false, 0.05, 0.1, 2), "level 1 makes no leaders");
		assertFalse(LeaderRules.rollsLeader(2, false, false, false, 0.05, 0.1, 2), "animals never have leaders");
		assertFalse(LeaderRules.rollsLeader(2, true, true, false, 0.05, 0.1, 2), "a skipped type is left alone");
		assertFalse(LeaderRules.rollsLeader(2, true, false, false, 0.05, 0.0, 2), "a zero chance makes none");
		assertFalse(LeaderRules.rollsLeader(2, true, false, true, 0.05, 0.1, 2),
				"a mob loaded from disk is never rolled again");
	}

	@Test
	void aLoadedMobIsALeaderOnlyByItsSavedName() {
		assertTrue(LeaderRules.leaderOnLoad(true, "Zombie", "Zombie"));
		assertFalse(LeaderRules.leaderOnLoad(true, "Zombie", "Skeleton"));
		assertFalse(LeaderRules.leaderOnLoad(true, "Zombie", null));
		assertFalse(LeaderRules.leaderOnLoad(false, "Cow", "Cow"), "an animal is never a leader");
	}
}
