package dev.zbvirus.smartmobs.mc.special;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class CreeperDemolitionStateTest {
	@Test
	void dwellTimestampsAreIdempotentPerTickAndResetWhenConditionLeaves() {
		long start = CreeperDemolitionState.updateDwellStart(CreeperDemolitionState.NO_TICK, true, 100L);
		assertEquals(100L, start);
		assertEquals(100L, CreeperDemolitionState.updateDwellStart(start, true, 100L));
		assertEquals(100L, CreeperDemolitionState.updateDwellStart(start, true, 105L));
		assertEquals(CreeperDemolitionState.NO_TICK,
				CreeperDemolitionState.updateDwellStart(start, false, 106L));
		long restarted = CreeperDemolitionState.updateDwellStart(CreeperDemolitionState.NO_TICK,
				true, 120L);
		assertEquals(120L, restarted);
	}

	@Test
	void dwellElapsedAndVerifyCadenceUseFrozenTickConstants() {
		assertEquals(10, CreeperDemolitionPolicy.CREEPER_VERIFY_INTERVAL_TICKS);
		assertEquals(10, CreeperDemolitionPolicy.CREEPER_PRIME_DWELL_TICKS);
		assertEquals(10, CreeperDemolitionPolicy.CREEPER_RELEASE_DWELL_TICKS);
		assertEquals(3.0, CreeperDemolitionPolicy.PRIME_HOLD_RANGE, 1e-9);

		long start = 100L;
		assertFalse(CreeperDemolitionState.dwellElapsed(start, 109L, 10));
		assertTrue(CreeperDemolitionState.dwellElapsed(start, 110L, 10));
		assertFalse(CreeperDemolitionState.dwellElapsed(CreeperDemolitionState.NO_TICK, 200L, 10));
		assertFalse(CreeperDemolitionState.dwellElapsed(start, 99L, 10));

		assertTrue(CreeperDemolitionState.verifyDue(CreeperDemolitionState.NO_TICK, 100L));
		assertFalse(CreeperDemolitionState.verifyDue(100L, 109L));
		assertTrue(CreeperDemolitionState.verifyDue(100L, 110L));
		assertTrue(CreeperDemolitionState.verifyDue(100L, 99L));
	}

	@Test
	void primeAndHoldRangesKeepFrozenBoundaries() {
		Vec3 origin = new Vec3(0, 0, 0);
		assertTrue(CreeperDemolitionPolicy.withinPrimeRange(origin, new Vec3(2.6, 0, 0), 2.6));
		assertFalse(CreeperDemolitionPolicy.withinPrimeRange(origin, new Vec3(2.61, 0, 0), 2.6));
		assertTrue(CreeperDemolitionPolicy.withinHoldRange(origin, new Vec3(3.0, 0, 0)));
		assertFalse(CreeperDemolitionPolicy.withinHoldRange(origin, new Vec3(3.01, 0, 0)));
	}
}
