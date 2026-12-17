package io.github.zbvirus.smartmobs.dodge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The pure straight-line prediction and heading test: direct hit, near miss, moving away,
 * vertical shot and the stationary guard. No Minecraft class is involved.
 */
class DodgeGeometryTest {
	private static final DodgeGeometry.Box BOX = new DodgeGeometry.Box(-0.3, -0.9, -0.3, 0.3, 0.9, 0.3);

	@Test
	void thePredictedEndpointFollowsTheCurrentVelocity() {
		DodgeGeometry.Vec3 end = DodgeGeometry.endpoint(new DodgeGeometry.Vec3(1, 2, 3),
				new DodgeGeometry.Vec3(0.5, -0.25, 2.0), 4);
		assertEquals(3.0, end.x(), 1.0e-9);
		assertEquals(1.0, end.y(), 1.0e-9);
		assertEquals(11.0, end.z(), 1.0e-9);
		assertThrows(IllegalArgumentException.class,
				() -> DodgeGeometry.endpoint(new DodgeGeometry.Vec3(0, 0, 0), new DodgeGeometry.Vec3(1, 0, 0), 0));
	}

	@Test
	void aDirectHitIsHeadingAtTheBoxWithinTheLookahead() {
		assertTrue(DodgeGeometry.isHeadingAt(new DodgeGeometry.Vec3(-4, 0, 0), new DodgeGeometry.Vec3(2, 0, 0), 5,
				BOX, 3.0));
		assertEquals(0.0, DodgeGeometry.pathDistance(new DodgeGeometry.Vec3(-4, 0, 0),
				new DodgeGeometry.Vec3(2, 0, 0), 5, BOX), 1.0e-9);
	}

	@Test
	void aNearMissInsideTheRadiusIsDetectedAndOneOutsideIsNot() {
		assertTrue(DodgeGeometry.isHeadingAt(new DodgeGeometry.Vec3(-4, 0, 2.5), new DodgeGeometry.Vec3(2, 0, 0), 5,
				BOX, 3.0), "2.2 blocks from the box is inside the radius of 3");
		assertFalse(DodgeGeometry.isHeadingAt(new DodgeGeometry.Vec3(-4, 0, 3.5), new DodgeGeometry.Vec3(2, 0, 0), 5,
				BOX, 3.0), "3.2 blocks from the box is outside the radius of 3");
		assertEquals(2.2, DodgeGeometry.pathDistance(new DodgeGeometry.Vec3(-4, 0, 2.5),
				new DodgeGeometry.Vec3(2, 0, 0), 5, BOX), 1.0e-9);
	}

	@Test
	void aProjectileMovingAwayOrStandingStillIsNotHeadingAtTheBox() {
		assertFalse(DodgeGeometry.isHeadingAt(new DodgeGeometry.Vec3(1, 0, 0), new DodgeGeometry.Vec3(2, 0, 0), 5,
				BOX, 3.0), "already past the box and moving away");
		assertFalse(DodgeGeometry.isHeadingAt(new DodgeGeometry.Vec3(-4, 0, 0), new DodgeGeometry.Vec3(-2, 0, 0), 5,
				BOX, 3.0), "moving away from the box");
		assertFalse(DodgeGeometry.isHeadingAt(new DodgeGeometry.Vec3(-1, 0, 2.0), new DodgeGeometry.Vec3(-2, 0, 0), 5,
				BOX, 3.0), "close but moving away");
		assertFalse(DodgeGeometry.isHeadingAt(new DodgeGeometry.Vec3(0, 0, 0), new DodgeGeometry.Vec3(0, 0, 0), 5,
				BOX, 3.0), "a stationary projectile is not moving at anything");
	}

	@Test
	void aVerticalShotHeadingDownAtTheBoxIsDetected() {
		assertTrue(DodgeGeometry.isHeadingAt(new DodgeGeometry.Vec3(0, 8, 0), new DodgeGeometry.Vec3(0, -2, 0), 5,
				BOX, 3.0));
		assertTrue(DodgeGeometry.pathDistance(new DodgeGeometry.Vec3(0, 8, 0), new DodgeGeometry.Vec3(0, -2, 0), 5,
				BOX) <= 1.0e-9);
		assertFalse(DodgeGeometry.isHeadingAt(new DodgeGeometry.Vec3(0, -8, 0), new DodgeGeometry.Vec3(0, -2, 0), 5,
				BOX, 3.0), "below the box and moving further down");
	}

	@Test
	void theApproachParameterShowsWhenTheClosestPointIsAtTheStart() {
		DodgeGeometry.Approach toward = DodgeGeometry.closestApproach(new DodgeGeometry.Vec3(-4, 0, 0),
				new DodgeGeometry.Vec3(2, 0, 0), 5, BOX);
		assertTrue(toward.parameter() > 0.0);
		assertEquals(0.0, toward.distance(), 1.0e-9);

		DodgeGeometry.Approach away = DodgeGeometry.closestApproach(new DodgeGeometry.Vec3(1, 0, 0),
				new DodgeGeometry.Vec3(2, 0, 0), 5, BOX);
		assertEquals(0.0, away.parameter(), 1.0e-12);
		assertEquals(0.7, away.distance(), 1.0e-9);
	}

	@Test
	void theGeometryValidatesItsInputs() {
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeGeometry.Box(1, 0, 0, 0, 1, 1));
		assertThrows(IllegalArgumentException.class,
				() -> DodgeGeometry.closestApproach(new DodgeGeometry.Vec3(0, 0, 0), new DodgeGeometry.Vec3(1, 0, 0), 0,
						BOX));
		assertThrows(IllegalArgumentException.class,
				() -> DodgeGeometry.isHeadingAt(new DodgeGeometry.Vec3(0, 0, 0), new DodgeGeometry.Vec3(1, 0, 0), 5,
						BOX, -1.0));
	}
}
