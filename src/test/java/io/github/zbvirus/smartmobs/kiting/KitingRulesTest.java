package io.github.zbvirus.smartmobs.kiting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.github.zbvirus.smartmobs.flee.HidePoint;

/**
 * The pure keeping-distance rules: the start condition, the per-level maximum distance,
 * the stop at the maximum, the candidate order with danger skipping and cornered stay,
 * the end conditions and option validation. No Minecraft class is involved.
 */
class KitingRulesTest {
	private static final KitingTuning TUNING = new KitingTuning(true, 4, 12, 16, 1.1, List.of(2, 3), 20, 16);
	private static final int COUNT = HidePoint.CANDIDATE_COUNT;

	private static boolean[] dangerousAt(int... indices) {
		boolean[] dangerous = new boolean[COUNT];
		for (int index : indices) {
			dangerous[index] = true;
		}
		return dangerous;
	}

	@Test
	void aMoveStartsOnlyAtLevelTwoOrHigherWithATargetWithinTheMinimumDistance() {
		assertFalse(KitingRules.canStart(TUNING, 1, 2.0, false, false, false, false, false, false, false, false),
				"level 1 never kites");
		assertFalse(KitingRules.canStart(TUNING, 2, 4.0, false, false, false, false, false, false, false, false),
				"at exactly the minimum distance the move does not start");
		assertTrue(KitingRules.canStart(TUNING, 2, 3.9, false, false, false, false, false, false, false, false));
		assertTrue(KitingRules.canStart(TUNING, 3, 3.9, false, false, false, false, false, false, false, false));
		assertTrue(KitingRules.canStart(TUNING, 4, 0.5, false, false, false, false, false, false, false, false));

		KitingTuning low = new KitingTuning(true, 4, 12, 16, 1.1, List.of(1, 3), 20, 16);
		assertFalse(KitingRules.canStart(low, 1, 2.0, false, false, false, false, false, false, false, false),
				"level 1 stays off even when the configured step is lowered");

		KitingTuning off = new KitingTuning(false, 4, 12, 16, 1.1, List.of(2, 3), 20, 16);
		assertFalse(KitingRules.canStart(off, 4, 1.0, false, false, false, false, false, false, false, false));
	}

	@Test
	void otherBehavioursAndAttacksBlockTheStart() {
		assertFalse(KitingRules.canStart(TUNING, 2, 2.0, true, false, false, false, false, false, false, false),
				"already kiting");
		assertFalse(KitingRules.canStart(TUNING, 2, 2.0, false, true, false, false, false, false, false, false),
				"retreating");
		assertFalse(KitingRules.canStart(TUNING, 2, 2.0, false, false, true, false, false, false, false, false),
				"backing off");
		assertFalse(KitingRules.canStart(TUNING, 2, 2.0, false, false, false, true, false, false, false, false),
				"searching");
		assertFalse(KitingRules.canStart(TUNING, 2, 2.0, false, false, false, false, true, false, false, false),
				"patrolling");
		assertFalse(KitingRules.canStart(TUNING, 2, 2.0, false, false, false, false, false, true, false, false),
				"sheltering from the sun");
		assertFalse(KitingRules.canStart(TUNING, 2, 2.0, false, false, false, false, false, false, true, false),
				"giving-up cooldown");
		assertFalse(KitingRules.canStart(TUNING, 2, 2.0, false, false, false, false, false, false, false, true),
				"ranged attack in progress");
	}

	@Test
	void theMaximumDistanceDependsOnTheKeptLevel() {
		assertEquals(12, TUNING.maxDistanceFor(1));
		assertEquals(12, TUNING.maxDistanceFor(2));
		assertEquals(16, TUNING.maxDistanceFor(3));
		assertEquals(16, TUNING.maxDistanceFor(4));

		KitingTuning custom = new KitingTuning(true, 4, 12, 16, 1.1, List.of(2, 4), 20, 16);
		assertEquals(12, custom.maxDistanceFor(2));
		assertEquals(12, custom.maxDistanceFor(3), "level 3 is below the second step of [2, 4]");
		assertEquals(16, custom.maxDistanceFor(4));
	}

	@Test
	void anActiveMoveStopsAtTheMaximumDistanceForItsKeptLevel() {
		assertNull(KitingRules.endReason(TUNING, 2, true, true, true, false, false, false, false, false, false, 11.9));
		assertEquals(KitingEnd.REACHED_MAX,
				KitingRules.endReason(TUNING, 2, true, true, true, false, false, false, false, false, false, 12.0));
		assertNull(KitingRules.endReason(TUNING, 3, true, true, true, false, false, false, false, false, false, 15.9));
		assertEquals(KitingEnd.REACHED_MAX,
				KitingRules.endReason(TUNING, 3, true, true, true, false, false, false, false, false, false, 16.0));
		assertEquals(KitingEnd.REACHED_MAX,
				KitingRules.endReason(TUNING, 2, true, true, true, false, false, false, false, false, false, 13.0),
				"a level 2 move stops at 12 even if the high maximum is 16");
	}

	@Test
	void theEndReasonsFollowThePriorityOrder() {
		assertEquals(KitingEnd.DISABLED, end(false, true, true, true, false, false, false, false, false, false, 1.0));
		assertEquals(KitingEnd.LEFT_LEVEL, end(true, true, false, true, false, false, false, false, false, false, 1.0));
		assertEquals(KitingEnd.DIED, end(true, false, true, true, false, false, false, false, false, false, 1.0));
		assertEquals(KitingEnd.RETREATING, end(true, true, true, false, true, false, false, false, false, false, 1.0));
		assertEquals(KitingEnd.BACKING_OFF, end(true, true, true, true, false, true, false, false, false, false, 1.0));
		assertEquals(KitingEnd.SEARCHING, end(true, true, true, true, false, false, true, false, false, false, 1.0));
		assertEquals(KitingEnd.PATROLLING, end(true, true, true, true, false, false, false, true, false, false, 1.0));
		assertEquals(KitingEnd.SHELTERING, end(true, true, true, true, false, false, false, false, true, false, 1.0));
		assertEquals(KitingEnd.GIVING_UP, end(true, true, true, true, false, false, false, false, false, true, 1.0));
		assertEquals(KitingEnd.NO_TARGET, end(true, true, true, false, false, false, false, false, false, false, 1.0));
		assertEquals(KitingEnd.REACHED_MAX, end(true, true, true, true, false, false, false, false, false, false, 12.0));
		assertNull(end(true, true, true, true, false, false, false, false, false, false, 5.0));
	}

	private static KitingEnd end(boolean enabled, boolean alive, boolean inLevel, boolean hasTarget, boolean retreating,
			boolean backingOff, boolean searching, boolean patrolling, boolean sheltering, boolean givingUp,
			double distance) {
		KitingTuning tuning = new KitingTuning(enabled, 4, 12, 16, 1.1, List.of(2, 3), 20, 16);
		return KitingRules.endReason(tuning, 2, alive, inLevel, hasTarget, retreating, backingOff, searching, patrolling,
				sheltering, givingUp, distance);
	}

	@Test
	void givingUpCooldownEndsTheMoveAndOnlyKitingOwnedEndsStopNavigation() {
		assertEquals(KitingEnd.GIVING_UP,
				KitingRules.endReason(TUNING, 2, true, true, true, false, false, false, false, false, true, 2.0));

		assertTrue(KitingRules.stopsNavigation(KitingEnd.DISABLED));
		assertTrue(KitingRules.stopsNavigation(KitingEnd.REACHED_MAX));
		assertTrue(KitingRules.stopsNavigation(KitingEnd.NO_TARGET));
		for (KitingEnd end : List.of(KitingEnd.LEFT_LEVEL, KitingEnd.DIED, KitingEnd.RETREATING, KitingEnd.BACKING_OFF,
				KitingEnd.SEARCHING, KitingEnd.PATROLLING, KitingEnd.SHELTERING, KitingEnd.GIVING_UP)) {
			assertFalse(KitingRules.stopsNavigation(end), end + " belongs to another behaviour or an unloaded mob");
		}
	}

	@Test
	void theDestinationLiesAtTheMaximumDistanceOnTheRayFromTheTarget() {
		KitingRules.Destination destination = KitingRules.destination(5, 0, 0, 0, 12, false, null);

		assertEquals(12.0, destination.x(), 1.0e-9);
		assertEquals(0.0, destination.z(), 1.0e-9);
		assertEquals(12.0, Math.hypot(destination.x(), destination.z()), 1.0e-9);
	}

	@Test
	void aMonsterAtOrBeyondTheMaximumDoesNotMove() {
		assertNull(KitingRules.destination(12, 0, 0, 0, 12, false, null));
		assertNull(KitingRules.destination(15, 0, 0, 0, 12, true, dangerousAt(0)));
	}

	@Test
	void unsafePointsAreSkippedInTheSevenAngleOrder() {
		KitingRules.Destination next = KitingRules.destination(5, 0, 0, 0, 12, true, dangerousAt(0));
		assertEquals(12 * Math.cos(Math.toRadians(30)), next.x(), 1.0e-9);
		assertEquals(12 * Math.sin(Math.toRadians(30)), next.z(), 1.0e-9);

		KitingRules.Destination third = KitingRules.destination(5, 0, 0, 0, 12, true, dangerousAt(0, 1));
		assertEquals(12 * Math.cos(Math.toRadians(-30)), third.x(), 1.0e-9);
		assertEquals(12 * Math.sin(Math.toRadians(-30)), third.z(), 1.0e-9);

		KitingRules.Destination fourth = KitingRules.destination(5, 0, 0, 0, 12, true, dangerousAt(0, 1, 2));
		assertEquals(12 * Math.cos(Math.toRadians(60)), fourth.x(), 1.0e-9);
		assertEquals(12 * Math.sin(Math.toRadians(60)), fourth.z(), 1.0e-9);
	}

	@Test
	void whenEveryCandidateIsDangerousACorneredMonsterStaysPut() {
		boolean[] all = new boolean[COUNT];
		Arrays.fill(all, true);

		assertNull(KitingRules.destination(5, 0, 0, 0, 12, true, all), "cornered means no move");
		KitingRules.Destination off = KitingRules.destination(5, 0, 0, 0, 12, false, all);
		assertEquals(12.0, off.x(), 1.0e-9, "with safe pathing off the straight-away point is used");
		assertEquals(0.0, off.z(), 1.0e-9);
	}

	@Test
	void theTuningValidatesItsOptions() {
		assertThrows(IllegalArgumentException.class,
				() -> new KitingTuning(true, 4, 12, 16, 1.1, List.of(3, 2), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new KitingTuning(true, 4, 12, 16, 1.1, List.of(2), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new KitingTuning(true, 0, 12, 16, 1.1, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new KitingTuning(true, 4, 65, 16, 1.1, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new KitingTuning(true, 4, 12, 0, 1.1, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new KitingTuning(true, 8, 4, 16, 1.1, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new KitingTuning(true, 4, 12, 16, 0.4, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new KitingTuning(true, 4, 12, 16, 1.1, List.of(2, 3), 1, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new KitingTuning(true, 4, 12, 16, 1.1, List.of(2, 3), 201, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new KitingTuning(true, 4, 12, 16, 1.1, List.of(2, 3), 20, 0));
		assertThrows(IllegalArgumentException.class,
				() -> new KitingTuning(true, 4, 12, 16, 1.1, List.of(2, 3), 20, 129));
		assertThrows(IllegalArgumentException.class,
				() -> KitingRules.destination(5, 0, 0, 0, 0, false, null));
	}
}
