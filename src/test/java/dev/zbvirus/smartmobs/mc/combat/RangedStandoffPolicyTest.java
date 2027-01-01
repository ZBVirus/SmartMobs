package dev.zbvirus.smartmobs.mc.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class RangedStandoffPolicyTest {
	private static final UUID TARGET_A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
	private static final UUID TARGET_B = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
	@Test
	void keepsFrozenStandoffConstantsAndGeometryUnchanged() {
		assertEquals(5.0, RangedPositionDriver.MIN_STANDOFF, 1e-9);
		assertEquals(14.0, RangedPositionDriver.MAX_STANDOFF, 1e-9);
		assertEquals(28.0, RangedPositionDriver.FAR_LIMIT, 1e-9);
		assertEquals(30, RangedStandoffPolicy.RANGED_RELEASE_DWELL_TICKS);
		assertEquals(10, RangedStandoffPolicy.EVALUATION_INTERVAL_TICKS);
		assertEquals(20, RangedStandoffPolicy.DESTINATION_VALIDATION_INTERVAL_TICKS);
	}

	@Test
	void enterRepositionUsesEnterBandFarLimitAndImmediateBlockingChecks() {
		assertTrue(RangedStandoffPolicy.enterReposition(4.49, false, false, 28.0));
		assertFalse(RangedStandoffPolicy.enterReposition(4.5, false, false, 28.0));
		assertFalse(RangedStandoffPolicy.enterReposition(15.0, false, false, 28.0));
		assertTrue(RangedStandoffPolicy.enterReposition(15.01, false, false, 28.0));
		assertTrue(RangedStandoffPolicy.enterReposition(28.0, false, false, 28.0));
		assertFalse(RangedStandoffPolicy.enterReposition(28.01, false, false, 28.0));
		// Immediate line-of-fire or melee ally failure enters regardless of distance band.
		assertTrue(RangedStandoffPolicy.enterReposition(9.0, true, false, 28.0));
		assertTrue(RangedStandoffPolicy.enterReposition(9.0, false, true, 28.0));
	}

	@Test
	void releaseRequiresNarrowBandAndClearLineAndAlly() {
		assertTrue(RangedStandoffPolicy.releasesReposition(5.5, false, false));
		assertTrue(RangedStandoffPolicy.releasesReposition(13.5, false, false));
		assertFalse(RangedStandoffPolicy.releasesReposition(5.49, false, false));
		assertFalse(RangedStandoffPolicy.releasesReposition(13.51, false, false));
		assertFalse(RangedStandoffPolicy.releasesReposition(9.0, true, false));
		assertFalse(RangedStandoffPolicy.releasesReposition(9.0, false, true));
	}

	@Test
	void releaseDwellPersistsThirtyTicksAndResetsWhenConditionBreaks() {
		long start = RangedStandoffPolicy.updateReleaseDwell(RangedStandoffPolicy.NO_TICK, true, 100L);
		assertEquals(100L, start);
		assertEquals(100L, RangedStandoffPolicy.updateReleaseDwell(start, true, 110L));
		assertFalse(RangedStandoffPolicy.releaseDwellElapsed(start, 129L, 30));
		assertTrue(RangedStandoffPolicy.releaseDwellElapsed(start, 130L, 30));

		// A single evaluation outside the narrow band resets the dwell, without releasing.
		long reset = RangedStandoffPolicy.updateReleaseDwell(start, false, 115L);
		assertEquals(RangedStandoffPolicy.NO_TICK, reset);
		assertFalse(RangedStandoffPolicy.releaseDwellElapsed(reset, 130L, 30));
		long restarted = RangedStandoffPolicy.updateReleaseDwell(reset, true, 120L);
		assertEquals(120L, restarted);
		assertFalse(RangedStandoffPolicy.releaseDwellElapsed(restarted, 149L, 30));
		assertTrue(RangedStandoffPolicy.releaseDwellElapsed(restarted, 150L, 30));
	}

	@Test
	void suppressVanillaChaseRequiresEngagedMatchingTargetAndValidDistanceOrReleaseDwell() {
		// Engaged smart ranged monster targeting the intended target: suppress within far limit.
		assertTrue(RangedStandoffPolicy.shouldSuppressVanillaChase(true, true, false, 28.0, 28.0));
		assertTrue(RangedStandoffPolicy.shouldSuppressVanillaChase(true, true, false, 13.5, 28.0));
		assertTrue(RangedStandoffPolicy.shouldSuppressVanillaChase(true, true, false, 9.0, 28.0));
		assertTrue(RangedStandoffPolicy.shouldSuppressVanillaChase(true, true, false, 0.0, 28.0));
		assertFalse(RangedStandoffPolicy.shouldSuppressVanillaChase(true, true, false, 28.01, 28.0));

		// Active release dwell suppresses regardless of distance band or far limit.
		assertTrue(RangedStandoffPolicy.shouldSuppressVanillaChase(true, true, true, 4.32, 28.0));
		assertTrue(RangedStandoffPolicy.shouldSuppressVanillaChase(true, true, true, 28.01, 28.0));
		assertTrue(RangedStandoffPolicy.shouldSuppressVanillaChase(true, true, true, 100.0, 28.0));

		// Non-engaged or mismatched target never suppresses, even during release dwell.
		assertFalse(RangedStandoffPolicy.shouldSuppressVanillaChase(false, true, true, 9.0, 28.0));
		assertFalse(RangedStandoffPolicy.shouldSuppressVanillaChase(true, false, true, 9.0, 28.0));
		assertFalse(RangedStandoffPolicy.shouldSuppressVanillaChase(false, false, false, 9.0, 28.0));

		// Invalid distance/far-limit inputs never suppress when release dwell is not active.
		assertFalse(RangedStandoffPolicy.shouldSuppressVanillaChase(true, true, false, Double.NaN, 28.0));
		assertFalse(RangedStandoffPolicy.shouldSuppressVanillaChase(true, true, false, Double.POSITIVE_INFINITY, 28.0));
		assertFalse(RangedStandoffPolicy.shouldSuppressVanillaChase(true, true, false, -1.0, 28.0));
		assertFalse(RangedStandoffPolicy.shouldSuppressVanillaChase(true, true, false, 9.0, Double.NaN));
		assertFalse(RangedStandoffPolicy.shouldSuppressVanillaChase(true, true, false, 9.0,
				Double.POSITIVE_INFINITY));
		assertFalse(RangedStandoffPolicy.shouldSuppressVanillaChase(true, true, false, 9.0, -1.0));
	}

	@Test
	void allyBlockingMatchesBlockedShotAndInFrontOfAllyCases() {
		Vec3 target = new Vec3(0, 1, 0);
		Vec3 shooter = new Vec3(10, 1, 0);
		assertTrue(RangedStandoffPolicy.alliesBlock(shooter, target,
				List.of(new Vec3(5, 1, 0)), 14.0));
		assertTrue(RangedStandoffPolicy.alliesBlock(new Vec3(6, 1, 0), target,
				List.of(new Vec3(10, 1, 0)), 14.0));
		assertFalse(RangedStandoffPolicy.alliesBlock(shooter, target,
				List.of(new Vec3(5, 5, 0)), 14.0));
	}

	@Test
	void evaluationCacheThrottlesExpensiveEvaluationPerTargetIntervalAndResets() {
		RangedStandoffPolicy.EvaluationCache cache = new RangedStandoffPolicy.EvaluationCache();
		AtomicInteger evaluations = new AtomicInteger();
		RangedStandoffPolicy.Evaluation first = new RangedStandoffPolicy.Evaluation(9.0, false, false);

		RangedStandoffPolicy.Evaluation got = cache.get(TARGET_A, 100L,
				RangedStandoffPolicy.EVALUATION_INTERVAL_TICKS, () -> {
					evaluations.incrementAndGet();
					return first;
				});
		assertEquals(first, got);
		assertEquals(1, evaluations.get());

		// No per-tick re-evaluation inside the interval for the same target.
		for (long tick = 101L; tick < 110L; tick++) {
			assertEquals(first, cache.get(TARGET_A, tick,
					RangedStandoffPolicy.EVALUATION_INTERVAL_TICKS, () -> {
						evaluations.incrementAndGet();
						return new RangedStandoffPolicy.Evaluation(10.0, false, false);
					}));
		}
		assertEquals(1, evaluations.get());

		RangedStandoffPolicy.Evaluation refreshed = new RangedStandoffPolicy.Evaluation(10.0, true, false);
		assertEquals(refreshed, cache.get(TARGET_A, 110L,
				RangedStandoffPolicy.EVALUATION_INTERVAL_TICKS, () -> {
					evaluations.incrementAndGet();
					return refreshed;
				}));
		assertEquals(2, evaluations.get());

		// A target change reevaluates immediately even within the interval.
		RangedStandoffPolicy.Evaluation other = new RangedStandoffPolicy.Evaluation(6.0, false, false);
		assertEquals(other, cache.get(TARGET_B, 111L,
				RangedStandoffPolicy.EVALUATION_INTERVAL_TICKS, () -> {
					evaluations.incrementAndGet();
					return other;
				}));
		assertEquals(3, evaluations.get());

		cache.reset();
		assertTrue(cache.isDue(TARGET_B, 111L, RangedStandoffPolicy.EVALUATION_INTERVAL_TICKS));
		assertTrue(RangedStandoffPolicy.evaluationIntervalElapsed(RangedStandoffPolicy.NO_TICK, 100L, 10));
		assertFalse(RangedStandoffPolicy.evaluationIntervalElapsed(100L, 109L, 10));
		assertTrue(RangedStandoffPolicy.evaluationIntervalElapsed(100L, 110L, 10));
	}

	@Test
	void nullDestinationAbortRetryIsBoundedByCooldown() {
		long failure = 100L;
		int cooldown = RangedStandoffPolicy.NULL_DESTINATION_RETRY_COOLDOWN_TICKS;
		assertTrue(cooldown > 0);
		assertFalse(RangedStandoffPolicy.destinationRetryAllowed(failure, 100L, cooldown));
		assertFalse(RangedStandoffPolicy.destinationRetryAllowed(failure,
				100L + cooldown - 1L, cooldown));
		assertTrue(RangedStandoffPolicy.destinationRetryAllowed(failure, 100L + cooldown, cooldown));
		assertTrue(RangedStandoffPolicy.destinationRetryAllowed(RangedStandoffPolicy.NO_TICK, 100L,
				cooldown));
		assertTrue(RangedStandoffPolicy.destinationRetryAllowed(failure, 99L, cooldown));
	}
}
