package dev.zbvirus.smartmobs.mc.special;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ExplanationText;
import org.junit.jupiter.api.Test;

class TaskB2CreeperRegressionTest {
	private static final Vec3 OBSTACLE = new Vec3(10.5, 64.5, 0.5);

	@Test
	void approachSafetyIsAnchoredToObstacleAndNotEmptyObstacleCenterFallback() {
		// A locked approach ~1.8 blocks from the obstacle stays valid regardless of creeper distance.
		Vec3 approach = new Vec3(8.7, 64.0, 0.5);
		assertTrue(CreeperDemolitionPolicy.isApproachAnchored(approach, OBSTACLE));
		assertTrue(CreeperDemolitionPolicy.isUsableApproachCandidate(approach, OBSTACLE));
		// No safe standable candidate must be refused rather than storing the obstacle center.
		assertFalse(CreeperDemolitionPolicy.isUsableApproachCandidate(null, OBSTACLE));
		// A drifting point far from the locked obstacle is rejected.
		assertFalse(CreeperDemolitionPolicy.isApproachAnchored(new Vec3(15.0, 64.0, 0.5), OBSTACLE));
	}

	@Test
	void approachCannotStopOutsidePrimeRangeAtArrivalTolerance() {
		// Defect regression: driver APPROACH_DISTANCE=1.0 snaps to an adjacent safe block
		// center (~1.12 3D from obstacle center); a diagonal stop is ~1.5. Both must be usable.
		assertTrue(CreeperDemolitionPolicy.isUsableApproachCandidate(new Vec3(11.5, 64.0, 0.5), OBSTACLE));
		assertTrue(CreeperDemolitionPolicy.isUsableApproachCandidate(new Vec3(11.5, 64.0, 1.5), OBSTACLE));
		// A candidate anchored within 4.0 but beyond 2.1 is rejected, so a later stop within
		// APPROACH_ARRIVAL_TOLERANCE (0.5) of it cannot land outside PRIME_RANGE (2.6).
		Vec3 anchoredFar = new Vec3(OBSTACLE.x() + 3.0, OBSTACLE.y(), OBSTACLE.z());
		assertTrue(CreeperDemolitionPolicy.isApproachAnchored(anchoredFar, OBSTACLE));
		assertFalse(CreeperDemolitionPolicy.isUsableApproachCandidate(anchoredFar, OBSTACLE));
		// The old deadlock stop (~3.28 from obstacle) is impossible for any accepted candidate.
		Vec3 boundary = new Vec3(OBSTACLE.x() - 2.1, OBSTACLE.y(), OBSTACLE.z());
		assertTrue(CreeperDemolitionPolicy.isUsableApproachCandidate(boundary, OBSTACLE));
		Vec3 worstArrival = new Vec3(
				boundary.x() - CreeperDemolitionPolicy.APPROACH_ARRIVAL_TOLERANCE,
				OBSTACLE.y(), OBSTACLE.z());
		assertTrue(CreeperDemolitionPolicy.withinPrimeRange(worstArrival, OBSTACLE,
				CreeperDemolitionPolicy.PRIME_RANGE));
	}

	@Test
	void directiveKeyStaysStableWhenTargetMovesButRealGroupDirectiveStillChanges() {
		Vec3 decisionSnapshot = new Vec3(10, 64, 0);
		Vec3 movedTarget = new Vec3(12, 64, 0);
		// No group directive: behavior fills destination with decision-time target snapshot.
		assertNull(CreeperDemolitionPolicy.directiveDestination(decisionSnapshot, decisionSnapshot, movedTarget));
		// Real group directive differs from decision-time snapshot and is preserved.
		Vec3 directive = new Vec3(30, 64, 5);
		assertEquals(directive,
				CreeperDemolitionPolicy.directiveDestination(directive, decisionSnapshot, movedTarget));
		assertNull(CreeperDemolitionPolicy.directiveDestination(null, decisionSnapshot, movedTarget));
		// Missing snapshot falls back to live target position.
		assertNull(CreeperDemolitionPolicy.directiveDestination(movedTarget, null, movedTarget));
	}

	@Test
	void obstacleAnchorUsesBlockEqualityNotDistanceTolerance() {
		Vec3 center = new Vec3(10.5, 64.5, 0.5);
		assertTrue(CreeperDemolitionPolicy.sameObstacleBlock(center, new Vec3(10.9, 64.1, 0.9)));
		// Adjacent cardinal and diagonal blocks are different obstacles even within 1.5 blocks.
		assertFalse(CreeperDemolitionPolicy.sameObstacleBlock(center, new Vec3(11.5, 64.5, 0.5)));
		assertFalse(CreeperDemolitionPolicy.sameObstacleBlock(center, new Vec3(11.5, 64.5, 1.5)));
		assertFalse(CreeperDemolitionPolicy.sameObstacleBlock(center, new Vec3(10.5, 65.5, 0.5)));
	}

	@Test
	void obstacleLostLabelIsDistinct() {
		assertEquals("creeper obstacle lost",
				ExplanationText.label(ChangeCause.CREEPER_OBSTACLE_LOST));
	}

	@Test
	void enabledSwellDefuseSkipsIgnitedRemovedAndHonorsMarker() {
		assertTrue(CreeperDemolitionPolicy.shouldDefuseOwnedSwell(false, false, true, false));
		assertTrue(CreeperDemolitionPolicy.shouldDefuseOwnedSwell(false, false, false, true));
		assertFalse(CreeperDemolitionPolicy.shouldDefuseOwnedSwell(true, false, true, true));
		assertFalse(CreeperDemolitionPolicy.shouldDefuseOwnedSwell(false, true, true, true));
		assertFalse(CreeperDemolitionPolicy.shouldDefuseOwnedSwell(false, false, false, false));
	}

	@Test
	void lateFuseSafetyDefusesOutsideHoldWhenHeadroomIsUnknown() {
		// Unknown remaining fuse (-1) can never safely span release dwell outside the hold band.
		assertFalse(CreeperDemolitionPolicy.canContinueSwellDuringReleaseDwell(false, -1, 10));
		assertFalse(CreeperDemolitionPolicy.canContinueSwellDuringReleaseDwell(false, 5, 10));
		assertFalse(CreeperDemolitionPolicy.canContinueSwellDuringReleaseDwell(false, 10, 10));
		assertTrue(CreeperDemolitionPolicy.canContinueSwellDuringReleaseDwell(false, 11, 10));
		// Inside the hold band swell is allowed to continue.
		assertTrue(CreeperDemolitionPolicy.canContinueSwellDuringReleaseDwell(true, -1, 10));
	}
}
