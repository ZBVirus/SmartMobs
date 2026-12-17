package io.github.zbvirus.smartmobs.patrol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.github.zbvirus.smartmobs.search.SearchEnd;
import io.github.zbvirus.smartmobs.search.SearchPoint;
import io.github.zbvirus.smartmobs.search.SearchState;

/**
 * The pure patrol rules: waypoint generation, start conditions and level path, pause and
 * progression, unreachable-waypoint skip, end conditions, cooldown, skipped types and
 * option validation. No server is involved.
 */
class PatrolRulesTest {
	private static final PatrolTuning TUNING = new PatrolTuning(true, 8, 12, 3, 200, 400, 1.0, 20, 200,
			List.of(3, 4), List.of("minecraft:wither", "minecraft:warden", "minecraft:zombified_piglin"));
	private static final SearchPoint LAST_SEEN = new SearchPoint(10, 64, 20);
	private static final UUID TARGET = UUID.fromString("00000000-0000-0000-0000-000000000021");
	private static final List<SearchPoint> RING = List.of(new SearchPoint(18, 64, 20), new SearchPoint(10, 64, 28),
			new SearchPoint(2, 64, 20));

	@Test
	void waypointsAreSpacedEvenlyAroundTheLastSeenPositionStartingInTheGivenDirection() {
		List<SearchPoint> east = PatrolRules.waypointsAround(LAST_SEEN, 8, 4, 1.0, 0.0);
		assertEquals(List.of(new SearchPoint(18, 64, 20), new SearchPoint(10, 64, 28), new SearchPoint(2, 64, 20),
				new SearchPoint(10, 64, 12)), east);

		List<SearchPoint> south = PatrolRules.waypointsAround(LAST_SEEN, 8, 4, 0.0, -3.0);
		assertEquals(new SearchPoint(10, 64, 12), south.get(0), "the first waypoint lies in the given direction");

		List<SearchPoint> three = PatrolRules.waypointsAround(LAST_SEEN, 8, 3, 1.0, 0.0);
		assertEquals(3, three.size());
		for (SearchPoint point : three) {
			double distance = Math.hypot(point.x() - LAST_SEEN.x(), point.z() - LAST_SEEN.z());
			assertTrue(distance >= 8.0 - 0.75 && distance <= 8.0 + 0.75,
					"every waypoint rounds to about the patrol radius: " + point + " at " + distance);
		}
		double expectedSpacing = 2.0 * 8.0 * Math.sin(Math.PI / 3.0);
		for (int i = 0; i < three.size(); i++) {
			SearchPoint a = three.get(i);
			SearchPoint b = three.get((i + 1) % three.size());
			double spacing = Math.hypot(a.x() - b.x(), a.z() - b.z());
			assertEquals(expectedSpacing, spacing, 1.5, "three waypoints should be evenly spaced");
		}
	}

	@Test
	void fewPointsAndAnUnknownDirectionWork() {
		List<SearchPoint> one = PatrolRules.waypointsAround(LAST_SEEN, 8, 1, 1.0, 0.0);
		assertEquals(List.of(new SearchPoint(18, 64, 20)), one);

		List<SearchPoint> two = PatrolRules.waypointsAround(LAST_SEEN, 6, 2, 0.0, 1.0);
		assertEquals(2, two.size());
		assertEquals(new SearchPoint(10, 64, 26), two.get(0));
		assertEquals(new SearchPoint(10, 64, 14), two.get(1), "two points are opposite each other");

		List<SearchPoint> unknown = PatrolRules.waypointsAround(LAST_SEEN, 8, 4, 0.0, 0.0);
		assertEquals(PatrolRules.waypointsAround(LAST_SEEN, 8, 4, 1.0, 0.0), unknown,
				"an unknown direction uses the fixed +X fallback");
		List<SearchPoint> tooShort = PatrolRules.waypointsAround(LAST_SEEN, 8, 4, 0.05, 0.05);
		assertEquals(unknown, tooShort, "a tiny direction vector is treated as unknown");
	}

	@Test
	void aPatrolStartsOnlyFromACleanSearchEndAndOnlyAtTheBaseLevelOrHigher() {
		assertTrue(PatrolRules.canStart(TUNING, SearchEnd.FINISHED_NOT_FOUND, 3, "minecraft:zombie", false, false,
				false, false, 1000, 0));
		assertTrue(PatrolRules.canStart(TUNING, SearchEnd.FINISHED_NOT_FOUND, 4, "minecraft:zombie", false, false,
				false, false, 1000, 0));
		assertFalse(PatrolRules.canStart(TUNING, SearchEnd.FINISHED_NOT_FOUND, 2, "minecraft:zombie", false, false,
				false, false, 1000, 0), "level 2 does not patrol");
		assertFalse(PatrolRules.canStart(TUNING, SearchEnd.FINISHED_NOT_FOUND, 1, "minecraft:zombie", false, false,
				false, false, 1000, 0), "level 1 does not patrol");
		for (SearchEnd end : SearchEnd.values()) {
			if (end != SearchEnd.FINISHED_NOT_FOUND) {
				assertFalse(PatrolRules.canStart(TUNING, end, 4, "minecraft:zombie", false, false, false, false, 1000,
						0), "only a clean not-found end starts a patrol, not " + end);
			}
		}

		assertFalse(PatrolRules.canStart(TUNING, SearchEnd.FINISHED_NOT_FOUND, 4, "minecraft:zombie", true, false,
				false, false, 1000, 0), "a mob with a target does not patrol");
		assertFalse(PatrolRules.canStart(TUNING, SearchEnd.FINISHED_NOT_FOUND, 4, "minecraft:zombie", false, true,
				false, false, 1000, 0), "a retreating mob does not start a patrol");
		assertFalse(PatrolRules.canStart(TUNING, SearchEnd.FINISHED_NOT_FOUND, 4, "minecraft:zombie", false, false,
				true, false, 1000, 0), "a backing-off mob does not start a patrol");
		assertFalse(PatrolRules.canStart(TUNING, SearchEnd.FINISHED_NOT_FOUND, 4, "minecraft:zombie", false, false,
				false, true, 1000, 0), "a mob in a giving-up cooldown does not start a patrol");
		assertFalse(PatrolRules.canStart(TUNING, SearchEnd.FINISHED_NOT_FOUND, 4, "minecraft:warden", false, false,
				false, false, 1000, 0), "a skipped type does not patrol");
	}

	@Test
	void theLevelPathAndTheSearchLevelAreKeptForThePatrol() {
		assertEquals(200, TUNING.durationTicksFor(3));
		assertEquals(200, TUNING.durationTicksFor(3));
		assertEquals(400, TUNING.durationTicksFor(4));
		assertEquals(8, TUNING.radiusFor(3));
		assertEquals(12, TUNING.radiusFor(4));
		assertTrue(TUNING.activeAt(3));
		assertTrue(TUNING.activeAt(4));
		assertFalse(TUNING.activeAt(2));

		SearchState searchThree = new SearchState(900, 1100, 3, LAST_SEEN, LAST_SEEN, TARGET);
		PatrolState three = PatrolRules.startState(searchThree, 850, 1000, LAST_SEEN.x() + 8.5, LAST_SEEN.z() + 0.5,
				TUNING);
		assertEquals(3, three.level(), "the patrol keeps the level the search ran at");
		assertEquals(1000, three.startTime());
		assertEquals(1200, three.endTime(), "level 3 uses the base duration");
		assertEquals(LAST_SEEN, three.lastSeen());
		assertEquals(850, three.lastSeenTime(), "the last-seen time comes from the search memory");
		assertEquals(TARGET, three.lostTargetId());
		assertEquals(3, three.waypoints().size());
		assertEquals(new SearchPoint(18, 64, 20), three.currentWaypoint(),
				"the first waypoint is on the side the monster came from");

		SearchState searchFour = new SearchState(900, 1100, 4, LAST_SEEN, LAST_SEEN, TARGET);
		PatrolState four = PatrolRules.startState(searchFour, 850, 1000, LAST_SEEN.x() + 8.5, LAST_SEEN.z() + 0.5,
				TUNING);
		assertEquals(4, four.level());
		assertEquals(1400, four.endTime(), "level 4 uses the high duration");
		for (SearchPoint point : four.waypoints()) {
			double distance = Math.hypot(point.x() - LAST_SEEN.x(), point.z() - LAST_SEEN.z());
			assertTrue(distance >= 12.0 - 0.75 && distance <= 12.0 + 0.75, "level 4 uses the high radius");
		}

		PatrolTuning custom = new PatrolTuning(true, 8, 12, 3, 200, 400, 1.0, 20, 200, List.of(2, 3), List.of());
		assertTrue(PatrolRules.canStart(custom, SearchEnd.FINISHED_NOT_FOUND, 2, "minecraft:zombie", false, false,
				false, false, 1000, 0));
		assertEquals(200, custom.durationTicksFor(2));
		assertEquals(400, custom.durationTicksFor(3));
		assertEquals(12, custom.radiusFor(3));
	}

	@Test
	void theMobPausesAndTurnsOnArrivalThenMovesToTheNextWaypoint() {
		PatrolState state = state(RING, 0, 1000, 1000, 10.5, 20.5, 0);

		PatrolRules.Step arriving = PatrolRules.progress(TUNING, state, 1020, 18.5, 64.0, 20.5, false);
		assertNull(arriving.end());
		assertEquals(PatrolAction.PAUSE_AND_LOOK, arriving.action());
		assertTrue(arriving.forceMove());
		assertEquals(1, arriving.state().waypointIndex(), "arrival advances to the next waypoint");
		assertEquals(1040, arriving.state().pauseUntil());
		assertEquals(1040, arriving.state().lastProgressTime(), "the stuck timer starts when the pause ends");
		assertEquals(0, arriving.state().unreachableSkips());

		PatrolRules.Step pausing = PatrolRules.progress(TUNING, arriving.state(), 1030, 18.5, 64.0, 20.5, true);
		assertEquals(PatrolAction.PAUSE_AND_LOOK, pausing.action());
		assertFalse(pausing.forceMove());
		assertEquals(arriving.state(), pausing.state(), "the state does not change during the pause");

		PatrolRules.Step afterPause = PatrolRules.progress(TUNING, arriving.state(), 1040, 18.5, 64.0, 20.5, true);
		assertNull(afterPause.end());
		assertEquals(PatrolAction.MOVE_TO_WAYPOINT, afterPause.action());
		assertEquals(1, afterPause.state().waypointIndex(), "after the pause the mob heads for the next waypoint");

		PatrolTuning noPause = new PatrolTuning(true, 8, 12, 3, 200, 400, 1.0, 0, 200, List.of(3, 4), List.of());
		PatrolRules.Step straightOn = PatrolRules.progress(noPause, state, 1020, 18.5, 64.0, 20.5, false);
		assertEquals(PatrolAction.MOVE_TO_WAYPOINT, straightOn.action());
		assertTrue(straightOn.forceMove());
		assertEquals(1020, straightOn.state().pauseUntil());
		assertEquals(1, straightOn.state().waypointIndex());
	}

	@Test
	void aWaypointThatNavigationFinishedOrThatMakesNoProgressIsSkippedUntilNoneIsReachable() {
		PatrolState state = state(RING, 0, 1000, 1000, 5.0, 20.5, 0);

		// Navigation finished early after a tick of trying: skip the current waypoint.
		PatrolRules.Step firstSkip = PatrolRules.progress(TUNING, state, 1010, 5.0, 64.0, 20.5, true);
		assertNull(firstSkip.end());
		assertEquals(PatrolAction.MOVE_TO_WAYPOINT, firstSkip.action());
		assertTrue(firstSkip.forceMove());
		assertEquals(1, firstSkip.state().waypointIndex());
		assertEquals(1, firstSkip.state().unreachableSkips());
		assertEquals(1010, firstSkip.state().lastProgressTime());

		PatrolRules.Step secondSkip = PatrolRules.progress(TUNING, firstSkip.state(), 1020, 5.0, 64.0, 20.5, true);
		assertEquals(2, secondSkip.state().waypointIndex());
		assertEquals(2, secondSkip.state().unreachableSkips());
		PatrolRules.Step beforeEnd = PatrolRules.progress(TUNING, secondSkip.state(), 1030, 5.0, 64.0, 20.5, false);
		assertNull(beforeEnd.end());
		assertEquals(2, beforeEnd.state().waypointIndex());
		PatrolRules.Step none = PatrolRules.progress(TUNING, secondSkip.state(), 1030, 5.0, 64.0, 20.5, true);
		assertEquals(PatrolEnd.NO_WAYPOINT, none.end(), "a full ring of unreachable waypoints ends the patrol");

		// Not progressing for STUCK_TICKS without moving a block also skips the waypoint.
		PatrolState idle = state(RING, 0, 1000, 1000, 5.0, 20.5, 0);
		PatrolRules.Step stillMoving = PatrolRules.progress(TUNING, idle, 1000 + PatrolRules.STUCK_TICKS - 1, 5.2, 64.0,
				20.5, false);
		assertNull(stillMoving.end());
		assertEquals(0, stillMoving.state().waypointIndex());
		PatrolRules.Step reachedStuck = PatrolRules.progress(TUNING, stillMoving.state(), 1000 + PatrolRules.STUCK_TICKS,
				5.2, 64.0, 20.5, false);
		assertEquals(1, reachedStuck.state().waypointIndex());
		assertEquals(1, reachedStuck.state().unreachableSkips());
		assertTrue(reachedStuck.forceMove());

		// Movement of a block or more counts as progress and resets the stuck timer.
		PatrolRules.Step progressed = PatrolRules.progress(TUNING, idle, 1000 + PatrolRules.STUCK_TICKS - 1, 6.5, 64.0,
				20.5, false);
		assertEquals(0, progressed.state().waypointIndex());
		assertEquals(0, progressed.state().unreachableSkips());
		assertEquals(1000 + PatrolRules.STUCK_TICKS - 1, progressed.state().lastProgressTime());
		assertEquals(6.5, progressed.state().lastX());
		PatrolRules.Step notStuckYet = PatrolRules.progress(TUNING, progressed.state(), 1000 + PatrolRules.STUCK_TICKS + 10,
				6.7, 64.0, 20.5, false);
		assertEquals(0, notStuckYet.state().waypointIndex());
	}

	@Test
	void aPatrolEndsByDurationBySeeingTheTargetByANewTargetByRetreatByBackoffBySkipByDeathByLeavingOrWhenOff() {
		PatrolState state = state(RING, 0, 1000, 1000, 10.5, 20.5, 0);

		assertNull(PatrolRules.endReason(TUNING, state, 1199, true, true, false, false, false, false, false, false),
				"a patrol continues while nothing has changed");
		assertEquals(PatrolEnd.FINISHED,
				PatrolRules.endReason(TUNING, state, 1200, true, true, false, false, false, false, false, false));
		assertEquals(PatrolEnd.FOUND_TARGET,
				PatrolRules.endReason(TUNING, state, 1100, true, true, false, false, false, false, true, true));
		assertNull(PatrolRules.endReason(TUNING, state, 1100, true, true, false, false, false, false, true, false),
				"a valid target that is not visible does not end the patrol");
		assertEquals(PatrolEnd.NEW_TARGET,
				PatrolRules.endReason(TUNING, state, 1100, true, true, true, false, false, false, false, false));
		assertEquals(PatrolEnd.RETREATED,
				PatrolRules.endReason(TUNING, state, 1100, true, true, false, true, false, false, false, false));
		assertEquals(PatrolEnd.BACKED_OFF,
				PatrolRules.endReason(TUNING, state, 1100, true, true, false, false, true, false, false, false));
		assertEquals(PatrolEnd.SKIPPED,
				PatrolRules.endReason(TUNING, state, 1100, true, true, false, false, false, true, false, false));
		assertEquals(PatrolEnd.DIED,
				PatrolRules.endReason(TUNING, state, 1100, false, true, false, false, false, false, false, false));
		assertEquals(PatrolEnd.LEFT_LEVEL,
				PatrolRules.endReason(TUNING, state, 1100, true, false, false, false, false, false, false, false));

		PatrolTuning off = new PatrolTuning(false, 8, 12, 3, 200, 400, 1.0, 20, 200, List.of(3, 4), List.of());
		assertEquals(PatrolEnd.DISABLED,
				PatrolRules.endReason(off, state, 1100, true, true, false, false, false, false, false, false));

		assertTrue(PatrolRules.stopsNavigation(PatrolEnd.FINISHED));
		assertTrue(PatrolRules.stopsNavigation(PatrolEnd.FOUND_TARGET));
		assertTrue(PatrolRules.stopsNavigation(PatrolEnd.NEW_TARGET));
		assertTrue(PatrolRules.stopsNavigation(PatrolEnd.SKIPPED));
		assertTrue(PatrolRules.stopsNavigation(PatrolEnd.DISABLED));
		assertTrue(PatrolRules.stopsNavigation(PatrolEnd.NO_WAYPOINT));
		assertFalse(PatrolRules.stopsNavigation(PatrolEnd.RETREATED), "the retreat owns the navigation");
		assertFalse(PatrolRules.stopsNavigation(PatrolEnd.BACKED_OFF), "the backoff owns the navigation");
		assertFalse(PatrolRules.stopsNavigation(PatrolEnd.DIED));
		assertFalse(PatrolRules.stopsNavigation(PatrolEnd.LEFT_LEVEL));
	}

	@Test
	void theCooldownBlocksAnotherPatrolUntilItExpires() {
		assertEquals(1200, PatrolRules.cooldownEnd(1000, TUNING));
		assertFalse(PatrolRules.canStart(TUNING, SearchEnd.FINISHED_NOT_FOUND, 4, "minecraft:zombie", false, false,
				false, false, 1199, 1200), "a patrol cannot start during the cooldown");
		assertTrue(PatrolRules.canStart(TUNING, SearchEnd.FINISHED_NOT_FOUND, 4, "minecraft:zombie", false, false,
				false, false, 1200, 1200), "a patrol may start exactly when the cooldown ends");

		PatrolTuning noCooldown = new PatrolTuning(true, 8, 12, 3, 200, 400, 1.0, 20, 0, List.of(3, 4), List.of());
		assertEquals(1000, PatrolRules.cooldownEnd(1000, noCooldown));
		assertTrue(PatrolRules.canStart(noCooldown, SearchEnd.FINISHED_NOT_FOUND, 4, "minecraft:zombie", false, false,
				false, false, 1000, 1000));
	}

	@Test
	void skippedTypesAndSwitchedOffNeverStartAPatrol() {
		PatrolTuning off = new PatrolTuning(false, 8, 12, 3, 200, 400, 1.0, 20, 200, List.of(3, 4),
				List.of("minecraft:wither"));
		assertFalse(PatrolRules.canStart(off, SearchEnd.FINISHED_NOT_FOUND, 4, "minecraft:zombie", false, false, false,
				false, 1000, 0));
		assertTrue(TUNING.isSkipped("minecraft:wither"));
		assertTrue(TUNING.isSkipped("minecraft:warden"));
		assertTrue(TUNING.isSkipped("minecraft:zombified_piglin"));
		assertFalse(TUNING.isSkipped("minecraft:zombie"));

		PatrolTuning custom = new PatrolTuning(true, 8, 12, 3, 200, 400, 1.0, 20, 200, List.of(3, 4),
				List.of("minecraft:zombie"));
		assertFalse(PatrolRules.canStart(custom, SearchEnd.FINISHED_NOT_FOUND, 4, "minecraft:zombie", false, false,
				false, false, 1000, 0));
		assertTrue(PatrolRules.canStart(custom, SearchEnd.FINISHED_NOT_FOUND, 4, "minecraft:skeleton", false, false,
				false, false, 1000, 0));
	}

	@Test
	void theTuningRejectsInvalidOptions() {
		assertThrows(IllegalArgumentException.class, () -> new PatrolTuning(true, 0, 12, 3, 200, 400, 1.0, 20, 200,
				List.of(3, 4), List.of()), "radius must be at least 1");
		assertThrows(IllegalArgumentException.class, () -> new PatrolTuning(true, 8, 0, 3, 200, 400, 1.0, 20, 200,
				List.of(3, 4), List.of()), "high radius must be at least 1");
		assertThrows(IllegalArgumentException.class, () -> new PatrolTuning(true, 8, 12, 0, 200, 400, 1.0, 20, 200,
				List.of(3, 4), List.of()), "points must be from 1 to 4");
		assertThrows(IllegalArgumentException.class, () -> new PatrolTuning(true, 8, 12, 5, 200, 400, 1.0, 20, 200,
				List.of(3, 4), List.of()), "points must be from 1 to 4");
		assertThrows(IllegalArgumentException.class, () -> new PatrolTuning(true, 8, 12, 3, 0, 400, 1.0, 20, 200,
				List.of(3, 4), List.of()), "duration must be at least 1");
		assertThrows(IllegalArgumentException.class, () -> new PatrolTuning(true, 8, 12, 3, 200, 0, 1.0, 20, 200,
				List.of(3, 4), List.of()), "high duration must be at least 1");
		assertThrows(IllegalArgumentException.class, () -> new PatrolTuning(true, 8, 12, 3, 200, 400, 0.0, 20, 200,
				List.of(3, 4), List.of()), "speed must be positive");
		assertThrows(IllegalArgumentException.class, () -> new PatrolTuning(true, 8, 12, 3, 200, 400, 1.0, -1, 200,
				List.of(3, 4), List.of()), "pause must not be negative");
		assertThrows(IllegalArgumentException.class, () -> new PatrolTuning(true, 8, 12, 3, 200, 400, 1.0, 20, -1,
				List.of(3, 4), List.of()), "cooldown must not be negative");
		assertThrows(IllegalArgumentException.class, () -> new PatrolTuning(true, 8, 12, 3, 200, 400, 1.0, 20, 200,
				List.of(3), List.of()), "levels need two entries");
		assertThrows(IllegalArgumentException.class, () -> new PatrolTuning(true, 8, 12, 3, 200, 400, 1.0, 20, 200,
				List.of(4, 3), List.of()), "levels must be strictly increasing");
		assertThrows(IllegalArgumentException.class, () -> new PatrolTuning(true, 8, 12, 3, 200, 400, 1.0, 20, 200,
				List.of(0, 4), List.of()), "levels must be from 1 to 4");
		assertThrows(IllegalArgumentException.class, () -> new PatrolTuning(true, 8, 12, 3, 200, 400, 1.0, 20, 200,
				List.of(3, 5), List.of()), "levels must be from 1 to 4");
	}

	private static PatrolState state(List<SearchPoint> waypoints, int index, long pauseUntil, long lastProgressTime,
			double lastX, double lastZ, int unreachableSkips) {
		return new PatrolState(1000, 1200, 3, LAST_SEEN, 900, TARGET, waypoints, index, pauseUntil, lastProgressTime,
				lastX, lastZ, unreachableSkips);
	}
}
