package dev.zbvirus.smartmobs.mc.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class FinalB2RangedDefectRegressionTest {
	@Test
	void nearDestinationCandidatesWithinForcedMoveRadiusAreRejected() {
		Vec3 current = new Vec3(0, 64, 0);
		assertFalse(RangedStandoffPolicy.candidateSatisfiesForcedMove(new Vec3(1.0, 64, 0),
				current, RangedStandoffPolicy.FORCED_MOVE_RADIUS));
		assertFalse(RangedStandoffPolicy.candidateSatisfiesForcedMove(new Vec3(2.5, 64, 0),
				current, RangedStandoffPolicy.FORCED_MOVE_RADIUS));
		assertTrue(RangedStandoffPolicy.candidateSatisfiesForcedMove(new Vec3(2.6, 64, 0),
				current, RangedStandoffPolicy.FORCED_MOVE_RADIUS));
		assertTrue(RangedStandoffPolicy.candidateSatisfiesForcedMove(new Vec3(5.0, 64, 0),
				current, RangedStandoffPolicy.FORCED_MOVE_RADIUS));
		// Nulls are rejected; a non-positive radius imposes no forced-move constraint.
		assertFalse(RangedStandoffPolicy.candidateSatisfiesForcedMove(null, current,
				RangedStandoffPolicy.FORCED_MOVE_RADIUS));
		assertFalse(RangedStandoffPolicy.candidateSatisfiesForcedMove(new Vec3(1, 64, 0), null,
				RangedStandoffPolicy.FORCED_MOVE_RADIUS));
		assertTrue(RangedStandoffPolicy.candidateSatisfiesForcedMove(new Vec3(0.1, 64, 0), current,
				0.0));
	}

	@Test
	void nearDestinationNonReleaseStreakIsBoundedAndResets() {
		long start = RangedStandoffPolicy.updateNearDestinationStreak(
				RangedStandoffPolicy.NO_TICK, true, 100L);
		assertEquals(100L, start);
		assertEquals(100L, RangedStandoffPolicy.updateNearDestinationStreak(start, true, 110L));
		assertFalse(RangedStandoffPolicy.nearDestinationAbortElapsed(start, 119L,
				RangedStandoffPolicy.NEAR_DESTINATION_ABORT_TICKS));
		assertTrue(RangedStandoffPolicy.nearDestinationAbortElapsed(start, 120L,
				RangedStandoffPolicy.NEAR_DESTINATION_ABORT_TICKS));

		long reset = RangedStandoffPolicy.updateNearDestinationStreak(start, false, 121L);
		assertEquals(RangedStandoffPolicy.NO_TICK, reset);
		assertFalse(RangedStandoffPolicy.nearDestinationAbortElapsed(reset, 500L,
				RangedStandoffPolicy.NEAR_DESTINATION_ABORT_TICKS));
		assertTrue(RangedStandoffPolicy.NEAR_DESTINATION_ABORT_TICKS > 0);
		assertTrue(RangedStandoffPolicy.FORCED_MOVE_RADIUS
				>= RangedStandoffPolicy.NEAR_DESTINATION_DISTANCE);
	}
}
