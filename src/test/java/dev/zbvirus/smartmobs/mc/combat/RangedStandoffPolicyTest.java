package dev.zbvirus.smartmobs.mc.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class RangedStandoffPolicyTest {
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
}
