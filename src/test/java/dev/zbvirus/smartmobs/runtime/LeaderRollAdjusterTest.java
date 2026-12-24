package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LeaderRollAdjusterTest {
	@Test
	void vanillaChanceMatchesDifficultyTimesLeaderChance() {
		assertEquals(0.05, LeaderRollAdjuster.vanillaLeaderChance(1.0, 0.05), 1.0e-12);
		assertEquals(0.075, LeaderRollAdjuster.vanillaLeaderChance(1.5, 0.05), 1.0e-12);
		assertEquals(0.0, LeaderRollAdjuster.vanillaLeaderChance(0.0, 0.05), 0.0);
		assertEquals(0.0, LeaderRollAdjuster.vanillaLeaderChance(-1.0, 0.05), 0.0);
		assertEquals(0.0, LeaderRollAdjuster.vanillaLeaderChance(Double.NaN, 0.05), 0.0);
	}

	@Test
	void rollScaleBoostsToTargetChance() {
		double vanilla = 0.05;
		double boosted = 0.25;
		double scale = LeaderRollAdjuster.rollScale(vanilla, boosted);
		assertEquals(0.2, scale, 1.0e-12);
		assertTrue(LeaderRollAdjuster.isBoosting(scale));

		// raw * scale < vanilla iff raw < boosted
		assertTrue(LeaderRollAdjuster.adjustRoll(0.0f, scale) < vanilla);
		assertTrue(LeaderRollAdjuster.adjustRoll(0.249f, scale) < vanilla);
		assertFalse(LeaderRollAdjuster.adjustRoll(0.25f, scale) < vanilla);
		assertFalse(LeaderRollAdjuster.adjustRoll(0.9f, scale) < vanilla);
	}

	@Test
	void neverBoostsWhenVanillaNonPositiveOrBoostDoesNotExceed() {
		assertEquals(1.0, LeaderRollAdjuster.rollScale(0.0, 0.25), 0.0);
		assertEquals(1.0, LeaderRollAdjuster.rollScale(-0.1, 0.25), 0.0);
		assertEquals(1.0, LeaderRollAdjuster.rollScale(0.25, 0.25), 0.0);
		assertEquals(1.0, LeaderRollAdjuster.rollScale(0.25, 0.10), 0.0);
		assertEquals(1.0, LeaderRollAdjuster.rollScale(Double.NaN, 0.25), 0.0);
		assertEquals(1.0, LeaderRollAdjuster.rollScale(0.05, Double.POSITIVE_INFINITY), 0.0);
		assertEquals(0.05, LeaderRollAdjuster.rollScale(0.05, 1.0), 1.0e-12);
	}

	@Test
	void scaleOneLeavesRollExactlyUnchanged() {
		float[] samples = {0.0f, 0.01f, 0.05f, 0.25f, 0.5f, 0.999f};
		for (float raw : samples) {
			assertEquals(raw, LeaderRollAdjuster.adjustRoll(raw, 1.0), 0.0f);
		}
		assertFalse(LeaderRollAdjuster.isBoosting(1.0));
	}
}
