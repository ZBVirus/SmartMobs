package dev.zbvirus.smartmobs.mc.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class TaskB2MechanicsRegressionTest {
	private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000321");

	@Test
	void rangedDeadZoneIsNeitherEnteringNorReleasableButIsClassified() {
		assertFalse(RangedStandoffPolicy.enterReposition(5.0, false, false, 28.0));
		assertFalse(RangedStandoffPolicy.releasesReposition(5.0, false, false));
		assertFalse(RangedStandoffPolicy.isReleaseBandDistance(5.0));
		assertFalse(RangedStandoffPolicy.isReleaseBandDistance(14.0));
		assertTrue(RangedStandoffPolicy.isReleaseBandDistance(5.5));
		assertTrue(RangedStandoffPolicy.isReleaseBandDistance(13.5));
		assertTrue(RangedStandoffPolicy.inDeadZone(4.5));
		assertTrue(RangedStandoffPolicy.inDeadZone(5.49));
		assertTrue(RangedStandoffPolicy.inDeadZone(13.51));
		assertTrue(RangedStandoffPolicy.inDeadZone(15.0));
		assertFalse(RangedStandoffPolicy.inDeadZone(5.5));
		assertFalse(RangedStandoffPolicy.inDeadZone(13.5));
		assertFalse(RangedStandoffPolicy.inDeadZone(15.01));
	}

	@Test
	void rangedLineOrAllyFailureBeyondFarLimitEntersImmediately() {
		assertTrue(RangedStandoffPolicy.enterReposition(40.0, true, false, 28.0));
		assertTrue(RangedStandoffPolicy.enterReposition(40.0, false, true, 28.0));
		assertFalse(RangedStandoffPolicy.enterReposition(40.0, false, false, 28.0));
		assertTrue(RangedStandoffPolicy.enterReposition(28.01, true, false, 28.0));
		assertTrue(RangedStandoffPolicy.enterReposition(28.0, false, true, 28.0));
	}

	@Test
	void rangedDestinationReplacementOnlyOnHardInvalidationAndUsesReleaseBand() {
		Vec3 origin = new Vec3(0, 64, 0);
		assertTrue(RangedStandoffPolicy.destinationInReleaseBand(new Vec3(5.5, 64, 0), origin));
		assertTrue(RangedStandoffPolicy.destinationInReleaseBand(new Vec3(0, 64, -13.5), origin));
		assertFalse(RangedStandoffPolicy.destinationInReleaseBand(new Vec3(5.0, 64, 0), origin));
		assertFalse(RangedStandoffPolicy.destinationInReleaseBand(new Vec3(14.0, 64, 0), origin));

		// Safe destination in the release band is preserved across transient LOS/ally/score failure.
		assertFalse(RangedStandoffPolicy.destinationNeedsReplacement(true, 9.0));
		// Only unsafe/unstandable or out-of-release-band destinations are hard-replaced.
		assertTrue(RangedStandoffPolicy.destinationNeedsReplacement(false, 9.0));
		assertTrue(RangedStandoffPolicy.destinationNeedsReplacement(true, 14.0));
		assertTrue(RangedStandoffPolicy.destinationNeedsReplacement(true, 5.0));
	}

	@Test
	void rangedReleaseDwellResetsOnSubIntervalBreakAndNeverAdvancesUnobserved() {
		long start = RangedStandoffPolicy.updateReleaseDwell(RangedStandoffPolicy.NO_TICK, true, 100L);
		assertEquals(100L, start);
		// A failure at tick 105 (inside the old 10-tick sampling window) resets the dwell.
		long reset = RangedStandoffPolicy.updateReleaseDwell(start, false, 105L);
		assertEquals(RangedStandoffPolicy.NO_TICK, reset);
		long restarted = RangedStandoffPolicy.updateReleaseDwell(reset, true, 105L);
		assertEquals(105L, restarted);
		assertFalse(RangedStandoffPolicy.releaseDwellElapsed(restarted, 134L, 30));
		assertTrue(RangedStandoffPolicy.releaseDwellElapsed(restarted, 135L, 30));
		// A later single false tick always resets again.
		assertEquals(RangedStandoffPolicy.NO_TICK,
				RangedStandoffPolicy.updateReleaseDwell(restarted, false, 120L));
	}

	@Test
	void dodgeStoredNegativeSideIsPreservedAndNormalized() {
		assertEquals(-1, DodgePolicy.resolveStoredSide(-1, 1));
		assertEquals(-1, DodgePolicy.resolveStoredSide(-5, 1));
		assertEquals(1, DodgePolicy.resolveStoredSide(3, -1));
		assertEquals(-1, DodgePolicy.resolveStoredSide(0, -1));
		assertEquals(-1, DodgePolicy.normalizeSide(-1));
		assertEquals(1, DodgePolicy.normalizeSide(0));

		Vec3 self = new Vec3(0, 64, 0);
		Vec3 threat = new Vec3(0, 64, 10);
		Vec3 sidePoint = DodgePolicy.sidePoint(self, threat, -1, 1.5);
		assertEquals(1.5, sidePoint.x(), 1e-9);
	}

	@Test
	void dodgeUsableSideFallsBackToOppositeAndRejectsBothUnusable() {
		assertEquals(-1, DodgePolicy.chooseUsableSide(1, side -> side == -1));
		assertEquals(1, DodgePolicy.chooseUsableSide(-1, side -> side == 1));
		assertEquals(0, DodgePolicy.chooseUsableSide(1, side -> false));
		assertEquals(1, DodgePolicy.chooseUsableSide(1, null));

		// Owner-change geometry side is rejected when unusable, falling back to the opposite.
		Vec3 self = new Vec3(0, 64, 5);
		Vec3 threat = new Vec3(0, 64, 0);
		Vec3 velocity = new Vec3(1, 0, 0);
		int desired = DodgePolicy.chooseSide(self, threat, velocity, ID);
		int chosen = DodgePolicy.chooseUsableSide(self, threat, velocity, ID,
				side -> side == -desired);
		assertEquals(-desired, chosen);
	}
}
