package io.github.zbvirus.smartmobs.flee;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The pure hiding-point selection: the seven candidate angles in order, the first hidden
 * point, the 90 degree ends, the fallback when every point is visible and the option
 * switched off. No Minecraft class is involved.
 */
class HidePointTest {
	private static final double MOB_X = 10.0;
	private static final double MOB_Z = 5.0;
	private static final double THREAT_X = 7.0;
	private static final double THREAT_Z = 9.0;
	private static final double DISTANCE = 14.0;

	private static boolean[] hiddenAt(int index) {
		boolean[] hidden = new boolean[HidePoint.CANDIDATE_COUNT];
		hidden[index] = true;
		return hidden;
	}

	@Test
	void theSevenCandidatesAreAtTheSameDistanceFromTheThreat() {
		List<HidePoint.Point> candidates = HidePoint.candidates(MOB_X, MOB_Z, THREAT_X, THREAT_Z, DISTANCE);

		assertEquals(7, candidates.size());
		for (HidePoint.Point point : candidates) {
			assertEquals(DISTANCE, Math.hypot(point.x() - THREAT_X, point.z() - THREAT_Z), 1.0e-9);
		}
		// Straight away is the old escape point on the ray from (7,9) through (10,5).
		assertEquals(15.4, candidates.get(0).x(), 1.0e-9);
		assertEquals(-2.2, candidates.get(0).z(), 1.0e-9);
	}

	@Test
	void straightAwayWinsWhenItIsHiddenEvenIfAnotherAngleIsAlsoHidden() {
		boolean[] hidden = {true, true, false, true, false, false, false};
		HidePoint.Point chosen = HidePoint.choose(MOB_X, MOB_Z, THREAT_X, THREAT_Z, DISTANCE, true, hidden);

		assertEquals(15.4, chosen.x(), 1.0e-9);
		assertEquals(-2.2, chosen.z(), 1.0e-9);
	}

	@Test
	void theFirstHiddenAngleInOrderWins() {
		List<HidePoint.Point> candidates = HidePoint.candidates(MOB_X, MOB_Z, THREAT_X, THREAT_Z, DISTANCE);

		for (int index = 1; index < HidePoint.CANDIDATE_COUNT; index++) {
			boolean[] hidden = new boolean[HidePoint.CANDIDATE_COUNT];
			// Every angle earlier than index is visible, index is hidden, later ones are hidden too.
			for (int later = index; later < hidden.length; later++) {
				hidden[later] = true;
			}
			HidePoint.Point chosen = HidePoint.choose(MOB_X, MOB_Z, THREAT_X, THREAT_Z, DISTANCE, true, hidden);
			assertEquals(candidates.get(index).x(), chosen.x(), 1.0e-9, "angle index " + index);
			assertEquals(candidates.get(index).z(), chosen.z(), 1.0e-9, "angle index " + index);
		}
	}

	@Test
	void theCandidateAnglesRunStraightThenThirtySixtyAndNinetyToEitherSide() {
		List<HidePoint.Point> candidates = HidePoint.candidates(MOB_X, MOB_Z, THREAT_X, THREAT_Z, DISTANCE);
		double baseAngle = Math.atan2(MOB_Z - THREAT_Z, MOB_X - THREAT_X);
		double[] offsets = {0, 30, -30, 60, -60, 90, -90};

		for (int i = 0; i < offsets.length; i++) {
			double angle = baseAngle + Math.toRadians(offsets[i]);
			assertEquals(THREAT_X + DISTANCE * Math.cos(angle), candidates.get(i).x(), 1.0e-9, "offset " + offsets[i]);
			assertEquals(THREAT_Z + DISTANCE * Math.sin(angle), candidates.get(i).z(), 1.0e-9, "offset " + offsets[i]);
		}
	}

	@Test
	void theNinetyDegreeEndsAreDirectlyToEitherSideOfTheThreat() {
		List<HidePoint.Point> candidates = HidePoint.candidates(MOB_X, MOB_Z, THREAT_X, THREAT_Z, DISTANCE);
		HidePoint.Point plus90 = candidates.get(5);
		HidePoint.Point minus90 = candidates.get(6);

		// The radial vectors of the two 90 degree ends are opposite each other and
		// perpendicular to the straight-away radial vector.
		double straightX = candidates.get(0).x() - THREAT_X;
		double straightZ = candidates.get(0).z() - THREAT_Z;
		double plusX = plus90.x() - THREAT_X;
		double plusZ = plus90.z() - THREAT_Z;
		double minusX = minus90.x() - THREAT_X;
		double minusZ = minus90.z() - THREAT_Z;

		assertEquals(0.0, straightX * plusX + straightZ * plusZ, 1.0e-9);
		assertEquals(0.0, straightX * minusX + straightZ * minusZ, 1.0e-9);
		assertEquals(-plusX, minusX, 1.0e-9);
		assertEquals(-plusZ, minusZ, 1.0e-9);
		assertEquals(DISTANCE, Math.hypot(plusX, plusZ), 1.0e-9);
		assertEquals(DISTANCE, Math.hypot(minusX, minusZ), 1.0e-9);

		assertEquals(plus90.x(), HidePoint.choose(MOB_X, MOB_Z, THREAT_X, THREAT_Z, DISTANCE, true, hiddenAt(5)).x(),
				1.0e-9);
		assertEquals(minus90.z(), HidePoint.choose(MOB_X, MOB_Z, THREAT_X, THREAT_Z, DISTANCE, true, hiddenAt(6)).z(),
				1.0e-9);
	}

	@Test
	void whenTheThreatSeesEveryPointTheStraightAwayPointIsUsed() {
		HidePoint.Point chosen = HidePoint.choose(MOB_X, MOB_Z, THREAT_X, THREAT_Z, DISTANCE, true,
				new boolean[HidePoint.CANDIDATE_COUNT]);

		assertEquals(15.4, chosen.x(), 1.0e-9);
		assertEquals(-2.2, chosen.z(), 1.0e-9);
	}

	@Test
	void hidingSwitchedOffAlwaysUsesTheStraightAwayPoint() {
		boolean[] hidden = {false, true, true, true, true, true, true};
		HidePoint.Point chosen = HidePoint.choose(MOB_X, MOB_Z, THREAT_X, THREAT_Z, DISTANCE, false, hidden);

		assertEquals(15.4, chosen.x(), 1.0e-9);
		assertEquals(-2.2, chosen.z(), 1.0e-9);
	}

	@Test
	void theCandidatesKeepTheOldRuleWhenTheMobIsAlreadyFartherThanTheDistance() {
		List<HidePoint.Point> candidates = HidePoint.candidates(30, 0, 0, 0, 10);

		// The straight-away point is one block further than the mob, at 31 blocks from the threat.
		assertEquals(31.0, candidates.get(0).x(), 1.0e-9);
		assertEquals(0.0, candidates.get(0).z(), 1.0e-9);
		for (HidePoint.Point point : candidates) {
			assertEquals(31.0, Math.hypot(point.x(), point.z()), 1.0e-9);
		}
	}

	@Test
	void coincidentMobAndThreatFallBackToPositiveX() {
		List<HidePoint.Point> candidates = HidePoint.candidates(4, 4, 4, 4, 10);

		assertEquals(14.0, candidates.get(0).x(), 1.0e-9);
		assertEquals(4.0, candidates.get(0).z(), 1.0e-9);
		assertTrue(HidePoint.choose(4, 4, 4, 4, 10, true, new boolean[HidePoint.CANDIDATE_COUNT]).x() == 14.0);
	}
}
