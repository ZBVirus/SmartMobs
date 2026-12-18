package io.github.zbvirus.smartmobs.leader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The pure leader command rules: the distance band decision and hold case, the seven
 * candidate positions and the danger-aware fallback that holds when none is safe.
 */
class LeaderCommandRulesTest {
	@Test
	void theBandDecidesRetreatFollowAndHoldWithInclusiveEdges() {
		assertEquals(LeaderCommandRules.BandMove.RETREAT,
				LeaderCommandRules.bandMove(5.0, 10.0, 4.0), "closer than keepDistance moves away");
		assertEquals(LeaderCommandRules.BandMove.RETREAT,
				LeaderCommandRules.bandMove(9.99, 10.0, 4.0));
		assertEquals(LeaderCommandRules.BandMove.HOLD,
				LeaderCommandRules.bandMove(10.0, 10.0, 4.0), "the near edge is inside the band");
		assertEquals(LeaderCommandRules.BandMove.HOLD,
				LeaderCommandRules.bandMove(12.0, 10.0, 4.0), "inside the band holds");
		assertEquals(LeaderCommandRules.BandMove.HOLD,
				LeaderCommandRules.bandMove(14.0, 10.0, 4.0), "the far edge is inside the band");
		assertEquals(LeaderCommandRules.BandMove.FOLLOW,
				LeaderCommandRules.bandMove(14.01, 10.0, 4.0), "farther than the band follows");
		assertEquals(LeaderCommandRules.BandMove.FOLLOW,
				LeaderCommandRules.bandMove(20.0, 10.0, 4.0));
	}

	@Test
	void theBandMovesAwayWhenTooCloseAndTowardWhenTooFar() {
		assertEquals(LeaderCommandRules.BandMove.RETREAT,
				LeaderCommandRules.bandMove(5.0, 10.0, 4.0));
		LeaderCommandRules.Point away = LeaderCommandRules.destination(5.0, 0.0, 0.0, 0.0, 10.0, false, null);
		assertNotNull(away);
		assertEquals(10.0, away.x(), 1.0e-9, "the retreat point is keepDistance away from the player");
		assertEquals(0.0, away.z(), 1.0e-9);
		assertTrue(away.x() > 5.0, "the move if too close is away from the player");

		assertEquals(LeaderCommandRules.BandMove.FOLLOW,
				LeaderCommandRules.bandMove(20.0, 10.0, 4.0));
		LeaderCommandRules.Point toward = LeaderCommandRules.destination(20.0, 0.0, 0.0, 0.0, 10.0, false, null);
		assertNotNull(toward);
		assertEquals(10.0, toward.x(), 1.0e-9, "the follow point is keepDistance away from the player");
		assertEquals(0.0, toward.z(), 1.0e-9);
		assertTrue(toward.x() < 20.0, "the move if too far is toward the player");
	}

	@Test
	void theSevenCandidatesLieAtTheKeepDistanceInAngleOrder() {
		List<LeaderCommandRules.Point> candidates = LeaderCommandRules.candidates(5.0, 0.0, 0.0, 0.0, 10.0);
		assertEquals(LeaderCommandRules.CANDIDATE_COUNT, candidates.size());
		assertEquals(0.0, candidates.get(0).z(), 1.0e-9);
		for (LeaderCommandRules.Point point : candidates) {
			double distance = Math.hypot(point.x(), point.z());
			assertEquals(10.0, distance, 1.0e-6, "every candidate is keepDistance from the player: " + point);
		}
		assertTrue(candidates.get(1).z() > 0.0, "the first side candidate is +30 degrees");
		assertTrue(candidates.get(2).z() < 0.0, "the second side candidate is -30 degrees");
	}

	@Test
	void dangerousCandidatesAreSkippedAndAllDangerousHolds() {
		boolean[] dangerous = {true, true, false, false, false, false, false};
		LeaderCommandRules.Point chosen = LeaderCommandRules.destination(5.0, 0.0, 0.0, 0.0, 10.0, true, dangerous);
		List<LeaderCommandRules.Point> candidates = LeaderCommandRules.candidates(5.0, 0.0, 0.0, 0.0, 10.0);
		assertEquals(candidates.get(2), chosen, "the next safe candidate in angle order is chosen");
		assertEquals(candidates.get(0), LeaderCommandRules.destination(5.0, 0.0, 0.0, 0.0, 10.0, false, dangerous),
				"with safe pathing off the straight point is used");

		boolean[] allDangerous = {true, true, true, true, true, true, true};
		assertNull(LeaderCommandRules.destination(5.0, 0.0, 0.0, 0.0, 10.0, true, allDangerous),
				"when no candidate is safe the leader holds");
	}

	@Test
	void aLeaderOnThePlayerFallsBackToPositiveXForTheStraightPoint() {
		LeaderCommandRules.Point point = LeaderCommandRules.destination(0.0, 0.0, 0.0, 0.0, 10.0, false, null);
		assertNotNull(point);
		assertEquals(10.0, point.x(), 1.0e-9);
		assertEquals(0.0, point.z(), 1.0e-9);
	}

	@Test
	void invalidBandValuesAreRejected() {
		assertThrows(IllegalArgumentException.class, () -> LeaderCommandRules.bandMove(5.0, 0.0, 4.0));
		assertThrows(IllegalArgumentException.class, () -> LeaderCommandRules.bandMove(5.0, 10.0, -1.0));
		assertThrows(IllegalArgumentException.class, () -> LeaderCommandRules.candidates(1.0, 1.0, 0.0, 0.0, 0.0));
	}
}
