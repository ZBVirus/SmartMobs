package io.github.zbvirus.smartmobs.reinforcements;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.zbvirus.smartmobs.difficulty.Difficulty;

/**
 * The pure leader rules: recognition by the vanilla {@code leader_zombie_bonus} modifier,
 * the extra chance by age step and its cap, and the conditions of the extra spawn roll.
 */
class LeaderRulesTest {
	@Test
	void aLeaderIsAZombieThatIsNotAZombifiedPiglinWithTheLeaderBonusModifier() {
		assertTrue(LeaderRules.isLeader(true, false, true));
		assertFalse(LeaderRules.isLeader(true, false, false), "a zombie without the modifier is not a leader");
		assertFalse(LeaderRules.isLeader(false, false, true), "only a zombie can be a leader");
		assertFalse(LeaderRules.isLeader(true, true, true), "a zombified piglin never counts as a leader");
	}

	@ParameterizedTest(name = "age step {0} gives chance {1}")
	@CsvSource({
			"0, 0.0",
			"1, 0.05",
			"2, 0.10",
			"3, 0.15",
			"4, 0.20",
			"5, 0.25",
			"6, 0.30",
			"7, 0.30",
			"11, 0.30",
			"100, 0.30"
	})
	void theExtraLeaderChanceRisesWithTheAgeStepAndIsCapped(long ageStep, double expected) {
		assertEquals(expected, Difficulty.extraLeaderChance(ageStep, 0.05, 0.30), 1.0e-9);
	}

	@Test
	void theExtraLeaderChanceUsesTheConfiguredValues() {
		assertEquals(0.20, Difficulty.extraLeaderChance(2, 0.10, 0.25), 1.0e-9);
		assertEquals(0.25, Difficulty.extraLeaderChance(3, 0.10, 0.25), 1.0e-9);
		assertEquals(0.0, Difficulty.extraLeaderChance(0, 0.05, 0.30), 1.0e-9, "a new world gets only vanilla leaders");
	}

	@Test
	void aFreshZombieGetsTheExtraRollOnlyInsideTheChanceAtLevelTwoOrHigherOnNormalOrHard() {
		assertTrue(LeaderRules.rollsExtraLeader(2, true, false, false, false, true, 0.04, 0.05, 2));
		assertFalse(LeaderRules.rollsExtraLeader(2, true, false, false, false, true, 0.05, 0.05, 2),
				"exactly at the chance fails");
		assertFalse(LeaderRules.rollsExtraLeader(1, true, false, false, false, true, 0.0, 0.05, 2),
				"level 1 makes no extra leaders");
		assertFalse(LeaderRules.rollsExtraLeader(2, true, false, false, false, false, 0.0, 0.05, 2),
				"no extra leaders on Easy or Peaceful");
		assertFalse(LeaderRules.rollsExtraLeader(2, false, false, false, false, true, 0.0, 0.05, 2),
				"not a zombie");
		assertFalse(LeaderRules.rollsExtraLeader(2, true, true, false, false, true, 0.0, 0.05, 2),
				"a skipped type is left alone");
		assertFalse(LeaderRules.rollsExtraLeader(2, true, false, true, false, true, 0.0, 0.05, 2),
				"a mob loaded from disk is never rolled again");
		assertFalse(LeaderRules.rollsExtraLeader(2, true, false, false, true, true, 0.0, 0.05, 2),
				"the game already made it a leader");
		assertFalse(LeaderRules.rollsExtraLeader(2, true, false, false, false, true, 0.0, 0.0, 2),
				"a zero chance makes none");
	}
}
