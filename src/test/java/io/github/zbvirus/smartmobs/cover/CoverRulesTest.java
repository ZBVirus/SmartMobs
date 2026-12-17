package io.github.zbvirus.smartmobs.cover;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import io.github.zbvirus.smartmobs.cover.CoverRules.Candidate;
import io.github.zbvirus.smartmobs.cover.CoverRules.Point;
import io.github.zbvirus.smartmobs.cover.CoverRules.Progress;

/**
 * The pure advancing-under-cover rules: candidate geometry and order, hidden preference,
 * detour limit, progress and stall detection, unreachable strikes, start and end conditions,
 * per-level values, skipped types and option validation. No Minecraft class is involved.
 */
class CoverRulesTest {
	private static final CoverTuning TUNING = new CoverTuning(true, 8, 12, 4, 12, 1.1, List.of(2, 4), 20, 24, 40,
			100, 16, List.of("minecraft:wither", "minecraft:warden", "minecraft:zombified_piglin"));

	private static Candidate candidate(int x, int z, boolean safe, boolean dangerSpot, double targetDistance,
			boolean hiddenFully, boolean hiddenAtEye) {
		return new Candidate(new Point(x, 0, z), safe, dangerSpot, targetDistance, hiddenFully, hiddenAtEye);
	}

	@Test
	void candidateRingHasEightDirectionsAtHalfAndFullRadiusNearestFirst() {
		List<Point> points = CoverRules.candidatePoints(0, 0, 0, 8);
		assertEquals(CoverRules.MAX_CANDIDATES, points.size());
		Set<Point> unique = new HashSet<>(points);
		assertEquals(points.size(), unique.size(), "candidates must be deduplicated");
		double previous = -1.0;
		for (Point point : points) {
			assertFalse(point.x() == 0 && point.z() == 0, "the monster's own block is not a candidate");
			double distanceSq = (double) point.x() * point.x() + (double) point.z() * point.z();
			assertTrue(distanceSq <= 64.0, "every candidate lies within the search radius: " + point);
			assertTrue(distanceSq >= previous, "candidates are ordered nearest first: " + point);
			previous = distanceSq;
		}
		assertTrue(points.contains(new Point(0, 0, -4)), "half-radius cardinal point");
		assertTrue(points.contains(new Point(0, 0, -8)), "full-radius cardinal point");
		assertTrue(points.contains(new Point(2, 0, 2)), "half-radius diagonal point");
		List<Point> small = CoverRules.candidatePoints(0, 0, 0, 1);
		assertTrue(small.size() <= CoverRules.MAX_CANDIDATES);
		assertEquals(small.size(), new HashSet<>(small).size());
		assertThrows(IllegalArgumentException.class, () -> CoverRules.candidatePoints(0, 0, 0, 0));
	}

	@Test
	void aHiddenCandidateIsPreferredAndAFullyHiddenOneBeatsAnEyeHeightOnlyOne() {
		List<Candidate> facts = List.of(
				candidate(1, 0, true, false, 5.0, false, false),
				candidate(2, 0, true, false, 5.0, false, true),
				candidate(3, 0, true, false, 5.0, true, true));
		assertEquals(Optional.of(new Point(3, 0, 0)), CoverRules.choose(facts, 5.0, 12));

		List<Candidate> eyeOnly = List.of(
				candidate(1, 0, true, false, 5.0, false, false),
				candidate(2, 0, true, false, 5.0, false, true),
				candidate(3, 0, true, false, 5.0, false, true));
		assertEquals(Optional.of(new Point(2, 0, 0)), CoverRules.choose(eyeOnly, 5.0, 12),
				"among eye-height hidden candidates the first in order wins");

		List<Candidate> visibleOnly = List.of(candidate(1, 0, true, false, 5.0, false, false));
		assertTrue(CoverRules.choose(visibleOnly, 5.0, 12).isEmpty(), "a visible candidate is not usable");
	}

	@Test
	void unsafeAndDangerSpotCandidatesAreSkipped() {
		List<Candidate> facts = List.of(
				candidate(1, 0, false, false, 5.0, true, true),
				candidate(2, 0, true, true, 5.0, true, true),
				candidate(3, 0, true, false, 5.0, true, true));
		assertEquals(Optional.of(new Point(3, 0, 0)), CoverRules.choose(facts, 5.0, 12));
	}

	@Test
	void theDetourLimitAllowsNoFartherThanTheExtraDistanceOverTheCurrentDistance() {
		List<Candidate> within = List.of(candidate(1, 0, true, false, 22.0, true, true));
		assertEquals(Optional.of(new Point(1, 0, 0)), CoverRules.choose(within, 10.0, 12),
				"exactly the detour limit is allowed");
		List<Candidate> beyond = List.of(candidate(1, 0, true, false, 22.01, true, true));
		assertTrue(CoverRules.choose(beyond, 10.0, 12).isEmpty(), "farther than the detour limit is skipped");
		List<Candidate> closer = List.of(candidate(1, 0, true, false, 6.0, true, true));
		assertTrue(CoverRules.choose(closer, 10.0, 0).isPresent(), "a closer candidate needs no detour");
		List<Candidate> equal = List.of(candidate(1, 0, true, false, 10.0, true, true));
		assertTrue(CoverRules.choose(equal, 10.0, 0).isPresent());
		assertThrows(IllegalArgumentException.class, () -> CoverRules.choose(within, 10.0, -1.0));
	}

	@Test
	void progressNeedsOneBlockTowardsTheWaypointAndStallsAfterTheStallTime() {
		Progress start = CoverRules.startProgress(5.0, 0);
		Progress small = CoverRules.advanceProgress(start, 4.5, 10, 40);
		assertFalse(small.progressed());
		assertFalse(small.stalled());
		assertEquals(5.0, small.anchorDistance());

		Progress moved = CoverRules.advanceProgress(small, 4.0, 15, 40);
		assertTrue(moved.progressed());
		assertReducedProgress(moved);
		assertEquals(15, moved.lastProgressTime());

		Progress waiting = CoverRules.advanceProgress(moved, 4.2, 54, 40);
		assertFalse(waiting.stalled(), "39 ticks after progress is still inside the stall time");
		Progress stalled = CoverRules.advanceProgress(waiting, 4.2, 55, 40);
		assertTrue(stalled.stalled(), "40 ticks without one block of progress stalls");

		assertTrue(CoverRules.hasReached(1.5));
		assertFalse(CoverRules.hasReached(1.51));
	}

	private static void assertReducedProgress(Progress progress) {
		assertEquals(4.0, progress.anchorDistance());
	}

	@Test
	void twoUnreachableWaypointsInARowStartTheCooldown() {
		int strikes = CoverRules.strikesAfter(0, false, true);
		assertEquals(1, strikes);
		assertFalse(CoverRules.cooldownAfterUnreachable(strikes));
		strikes = CoverRules.strikesAfter(strikes, false, true);
		assertEquals(2, strikes);
		assertTrue(CoverRules.cooldownAfterUnreachable(strikes));
		assertEquals(0, CoverRules.strikesAfter(strikes, true, false), "reaching a waypoint resets the strikes");
		assertEquals(1, CoverRules.strikesAfter(1, false, false));
		assertThrows(IllegalArgumentException.class, () -> CoverRules.strikesAfter(-1, false, true));
	}

	@Test
	void startNeedsLevelTwoATargetBeyondTheMinimumAndNoOtherOwner() {
		assertTrue(start(2, 5.0, false, false, false, false, false, false, false, false, false, false, false, 0, 0));
		assertFalse(start(1, 5.0, false, false, false, false, false, false, false, false, false, false, false, 0, 0),
				"level 1 never starts even with the default levels");
		assertFalse(start(2, 4.0, false, false, false, false, false, false, false, false, false, false, false, 0, 0),
				"at exactly the minimum distance steering does not start");
		assertFalse(start(2, 5.0, true, false, false, false, false, false, false, false, false, false, false, 0, 0),
				"melee range breaks cover to attack");
		assertFalse(start(2, 5.0, false, true, false, false, false, false, false, false, false, false, false, 0, 0),
				"retreating");
		assertFalse(start(2, 5.0, false, false, true, false, false, false, false, false, false, false, false, 0, 0),
				"recovering");
		assertFalse(start(2, 5.0, false, false, false, true, false, false, false, false, false, false, false, 0, 0),
				"searching");
		assertFalse(start(2, 5.0, false, false, false, false, true, false, false, false, false, false, false, 0, 0),
				"patrolling");
		assertFalse(start(2, 5.0, false, false, false, false, false, true, false, false, false, false, false, 0, 0),
				"backing off");
		assertFalse(start(2, 5.0, false, false, false, false, false, false, true, false, false, false, false, 0, 0),
				"hesitating");
		assertFalse(start(2, 5.0, false, false, false, false, false, false, false, true, false, false, false, 0, 0),
				"sheltering");
		assertFalse(start(2, 5.0, false, false, false, false, false, false, false, false, true, false, false, 0, 0),
				"kiting");
		assertFalse(start(2, 5.0, false, false, false, false, false, false, false, false, false, true, false, 0, 0),
				"giving-up cooldown");
		assertFalse(start(2, 5.0, false, false, false, false, false, false, false, false, false, false, true, 0, 0),
				"vanilla attack or panic goal");
		assertFalse(start(2, 5.0, false, false, false, false, false, false, false, false, false, false, false, 99, 100),
				"cooldown still running");
		CoverTuning off = new CoverTuning(false, 8, 12, 4, 12, 1.1, List.of(2, 4), 20, 24, 40, 100, 16, List.of());
		assertFalse(CoverRules.canStart(off, 2, "minecraft:zombie", false, true, 5.0, false, false, false, false, false,
				false, false, false, false, false, false, 0, 0));
		assertFalse(CoverRules.canStart(TUNING, 2, "minecraft:wither", false, true, 5.0, false, false, false, false,
				false, false, false, false, false, false, false, 0, 0), "skipped type");
		assertFalse(CoverRules.canStart(TUNING, 2, "minecraft:zombie", true, true, 5.0, false, false, false, false, false,
				false, false, false, false, false, false, 0, 0), "already steering");
		assertFalse(CoverRules.canStart(TUNING, 2, "minecraft:zombie", false, false, 5.0, false, false, false, false,
				false, false, false, false, false, false, false, 0, 0), "no target");
	}

	private static boolean start(int level, double distance, boolean melee, boolean retreating, boolean recovering,
			boolean searching, boolean patrolling, boolean backingOff, boolean hesitating, boolean sheltering,
			boolean kiting, boolean givingUp, boolean vanillaBusy, long now, long allowed) {
		return CoverRules.canStart(TUNING, level, "minecraft:zombie", false, true, distance, melee, retreating,
				recovering, searching, patrolling, backingOff, hesitating, sheltering, kiting, givingUp, vanillaBusy,
				now, allowed);
	}

	@Test
	void endReasonsFollowPriorityAndOnlyCoverOwnedEndsStopNavigation() {
		assertEquals(CoverEnd.DISABLED, end(false, true, true, true, 5.0, false));
		assertEquals(CoverEnd.LEFT_LEVEL, end(true, true, false, true, 5.0, false));
		assertEquals(CoverEnd.DIED, end(true, false, true, true, 5.0, false));
		assertEquals(CoverEnd.NO_TARGET, end(true, true, true, false, 5.0, false));
		assertEquals(CoverEnd.RETREATING, endWith(5.0, false, true, false, false, false, false, false, false, false,
				false, false));
		assertEquals(CoverEnd.RECOVERING, endWith(5.0, false, false, true, false, false, false, false, false, false,
				false, false));
		assertEquals(CoverEnd.SEARCHING, endWith(5.0, false, false, false, true, false, false, false, false, false,
				false, false));
		assertEquals(CoverEnd.PATROLLING, endWith(5.0, false, false, false, false, true, false, false, false, false,
				false, false));
		assertEquals(CoverEnd.BACKING_OFF, endWith(5.0, false, false, false, false, false, true, false, false, false,
				false, false));
		assertEquals(CoverEnd.HESITATING, endWith(5.0, false, false, false, false, false, false, true, false, false,
				false, false));
		assertEquals(CoverEnd.SHELTERING, endWith(5.0, false, false, false, false, false, false, false, true, false,
				false, false));
		assertEquals(CoverEnd.KITING, endWith(5.0, false, false, false, false, false, false, false, false, true, false,
				false));
		assertEquals(CoverEnd.GIVING_UP, endWith(5.0, false, false, false, false, false, false, false, false, false,
				true, false));
		assertEquals(CoverEnd.VANILLA_BUSY, endWith(5.0, false, false, false, false, false, false, false, false, false,
				false, true));
		assertEquals(CoverEnd.TARGET_CLOSE, endWith(4.0, false, false, false, false, false, false, false, false, false,
				false, false));
		assertEquals(CoverEnd.TARGET_CLOSE, endWith(5.0, true, false, false, false, false, false, false, false, false,
				false, false));
		assertEquals(null, endWith(5.0, false, false, false, false, false, false, false, false, false, false, false));

		assertTrue(CoverRules.startsCooldown(CoverEnd.NO_CANDIDATE));
		assertTrue(CoverRules.startsCooldown(CoverEnd.STALLED));
		assertTrue(CoverRules.startsCooldown(CoverEnd.UNREACHABLE));
		for (CoverEnd other : List.of(CoverEnd.DISABLED, CoverEnd.LEFT_LEVEL, CoverEnd.DIED, CoverEnd.NO_TARGET,
				CoverEnd.RETREATING, CoverEnd.RECOVERING, CoverEnd.SEARCHING, CoverEnd.PATROLLING, CoverEnd.BACKING_OFF,
				CoverEnd.HESITATING, CoverEnd.SHELTERING, CoverEnd.KITING, CoverEnd.GIVING_UP, CoverEnd.VANILLA_BUSY,
				CoverEnd.TARGET_CLOSE)) {
			assertFalse(CoverRules.startsCooldown(other), other + " does not start the cooldown");
		}

		for (CoverEnd stop : List.of(CoverEnd.DISABLED, CoverEnd.NO_TARGET, CoverEnd.TARGET_CLOSE,
				CoverEnd.NO_CANDIDATE, CoverEnd.STALLED, CoverEnd.UNREACHABLE)) {
			assertTrue(CoverRules.stopsNavigation(stop), stop + " must stop the navigation we issued");
		}
		for (CoverEnd other : List.of(CoverEnd.LEFT_LEVEL, CoverEnd.DIED, CoverEnd.RETREATING, CoverEnd.RECOVERING,
				CoverEnd.SEARCHING, CoverEnd.PATROLLING, CoverEnd.BACKING_OFF, CoverEnd.HESITATING, CoverEnd.SHELTERING,
				CoverEnd.KITING, CoverEnd.GIVING_UP, CoverEnd.VANILLA_BUSY)) {
			assertFalse(CoverRules.stopsNavigation(other), other + " belongs to another behaviour or an unloaded mob");
		}
	}

	private static CoverEnd end(boolean enabled, boolean alive, boolean inLevel, boolean hasTarget, double distance,
			boolean melee) {
		CoverTuning tuning = new CoverTuning(enabled, 8, 12, 4, 12, 1.1, List.of(2, 4), 20, 24, 40, 100, 16,
				List.of());
		return CoverRules.endReason(tuning, alive, inLevel, hasTarget, false, false, false, false, false, false, false,
				false, false, false, distance, melee);
	}

	private static CoverEnd endWith(double distance, boolean melee, boolean retreating, boolean recovering,
			boolean searching, boolean patrolling, boolean backingOff, boolean hesitating, boolean sheltering,
			boolean kiting, boolean givingUp, boolean vanillaBusy) {
		return CoverRules.endReason(TUNING, true, true, true, retreating, recovering, searching, patrolling, backingOff,
				hesitating, sheltering, kiting, givingUp, vanillaBusy, distance, melee);
	}

	@Test
	void levelGateAndRadiusStepsUseTheConfiguredLevelsAndNothingRunsAtLevelOne() {
		assertFalse(TUNING.activeAt(1));
		assertTrue(TUNING.activeAt(2));
		assertTrue(TUNING.activeAt(3));
		assertTrue(TUNING.activeAt(4));
		assertEquals(8, TUNING.radiusFor(2));
		assertEquals(8, TUNING.radiusFor(3), "level 3 is below the second step of [2, 4]");
		assertEquals(12, TUNING.radiusFor(4));

		CoverTuning custom = new CoverTuning(true, 8, 12, 4, 12, 1.1, List.of(3, 4), 20, 24, 40, 100, 16,
				List.of("minecraft:wither"));
		assertFalse(custom.activeAt(2));
		assertTrue(custom.activeAt(3));
		assertEquals(8, custom.radiusFor(3));
		assertEquals(12, custom.radiusFor(4));
		assertTrue(custom.isSkipped("minecraft:wither"));
		assertFalse(custom.isSkipped("minecraft:zombie"));

		CoverTuning low = new CoverTuning(true, 8, 12, 4, 12, 1.1, List.of(1, 3), 20, 24, 40, 100, 16, List.of());
		assertFalse(low.activeAt(1), "level 1 stays off even when the configured first step is lowered");
		assertTrue(low.activeAt(2));
		assertEquals(8, low.radiusFor(2));
		assertEquals(12, low.radiusFor(3));

		CoverTuning off = new CoverTuning(false, 8, 12, 4, 12, 1.1, List.of(2, 4), 20, 24, 40, 100, 16, List.of());
		assertFalse(off.activeAt(4));
	}

	@Test
	void theTuningValidatesItsOptions() {
		List<String> skipped = List.of();
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 12, 4, 12, 1.1, List.of(4, 2), 20, 24, 40, 100, 16, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 12, 4, 12, 1.1, List.of(2), 20, 24, 40, 100, 16, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 12, 4, 12, 1.1, List.of(0, 4), 20, 24, 40, 100, 16, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 0, 12, 4, 12, 1.1, List.of(2, 4), 20, 24, 40, 100, 16, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 65, 4, 12, 1.1, List.of(2, 4), 20, 24, 40, 100, 16, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 12, 0, 12, 1.1, List.of(2, 4), 20, 24, 40, 100, 16, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 12, 4, -1, 1.1, List.of(2, 4), 20, 24, 40, 100, 16, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 12, 4, 65, 1.1, List.of(2, 4), 20, 24, 40, 100, 16, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 12, 4, 12, 0.4, List.of(2, 4), 20, 24, 40, 100, 16, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 12, 4, 12, 1.1, List.of(2, 4), 1, 24, 40, 100, 16, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 12, 4, 12, 1.1, List.of(2, 4), 201, 24, 40, 100, 16, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 12, 4, 12, 1.1, List.of(2, 4), 20, 0, 40, 100, 16, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 12, 4, 12, 1.1, List.of(2, 4), 20, 24, 0, 100, 16, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 12, 4, 12, 1.1, List.of(2, 4), 20, 24, 40, -1, 16, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 12, 4, 12, 1.1, List.of(2, 4), 20, 24, 40, 1201, 16, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 12, 4, 12, 1.1, List.of(2, 4), 20, 24, 40, 100, 0, skipped));
		assertThrows(IllegalArgumentException.class,
				() -> new CoverTuning(true, 8, 12, 4, 12, 1.1, List.of(2, 4), 20, 24, 40, 100, 129, skipped));
	}
}
