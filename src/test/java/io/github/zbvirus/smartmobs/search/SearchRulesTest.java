package io.github.zbvirus.smartmobs.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * The pure search rules: start conditions, per-level values with the level kept, the
 * candidate attack-point choice, the look-around cycle, the end conditions and skipped
 * types. No server is involved.
 */
class SearchRulesTest {
	private static final SearchTuning TUNING = new SearchTuning(true, 30, 100, 200, 8, 12, 1.0, List.of(2, 4), true,
			true, List.of("minecraft:wither", "minecraft:warden", "minecraft:zombified_piglin"));
	private static final SearchPoint LAST_SEEN = new SearchPoint(10, 64, 20);
	private static final UUID TARGET = UUID.fromString("00000000-0000-0000-0000-000000000010");

	@Test
	void aSearchStartsAtLevelTwoOrHigherOnlyWithAFreshLastSeenPosition() {
		assertTrue(SearchRules.canStart(TUNING, 2, "minecraft:zombie", false, true, false, false, false));
		assertTrue(SearchRules.canStart(TUNING, 3, "minecraft:zombie", false, true, false, false, false));
		assertTrue(SearchRules.canStart(TUNING, 4, "minecraft:zombie", false, true, false, false, false));
		assertFalse(SearchRules.canStart(TUNING, 1, "minecraft:zombie", false, true, false, false, false),
				"level 1 does nothing");
		assertFalse(SearchRules.canStart(TUNING, 2, "minecraft:zombie", false, false, false, false, false),
				"the last-seen position must be fresh");
		assertFalse(SearchRules.canStart(TUNING, 2, "minecraft:zombie", true, true, false, false, false),
				"a mob with a target does not search");
		assertFalse(SearchRules.canStart(TUNING, 2, "minecraft:zombie", false, true, true, false, false),
				"a retreating mob does not search");
		assertFalse(SearchRules.canStart(TUNING, 2, "minecraft:zombie", false, true, false, true, false),
				"a monster backing off under strength in numbers does not search");
		assertFalse(SearchRules.canStart(TUNING, 2, "minecraft:zombie", false, true, false, false, true),
				"a hesitating or backing-off monster under threat assessment does not search");
	}

	@Test
	void theMechanicSwitchedOffAndSkippedTypesNeverSearch() {
		SearchTuning off = new SearchTuning(false, 30, 100, 200, 8, 12, 1.0, List.of(2, 4), true, true,
				List.of("minecraft:wither"));
		assertFalse(SearchRules.canStart(off, 4, "minecraft:zombie", false, true, false, false, false));
		assertFalse(SearchRules.canStart(TUNING, 4, "minecraft:wither", false, true, false, false, false));
		assertFalse(SearchRules.canStart(TUNING, 4, "minecraft:warden", false, true, false, false, false));
		assertFalse(SearchRules.canStart(TUNING, 4, "minecraft:zombified_piglin", false, true, false, false, false));

		SearchTuning custom = new SearchTuning(true, 30, 100, 200, 8, 12, 1.0, List.of(2, 4), true, true,
				List.of("minecraft:zombie"));
		assertFalse(SearchRules.canStart(custom, 4, "minecraft:zombie", false, true, false, false, false));
		assertTrue(SearchRules.canStart(custom, 4, "minecraft:skeleton", false, true, false, false, false));
	}

	@Test
	void theLevelsFollowTheConfiguredStepsAndTheLevelIsKeptForTheWholeSearch() {
		assertEquals(100, TUNING.durationTicksFor(2));
		assertEquals(100, TUNING.durationTicksFor(3));
		assertEquals(200, TUNING.durationTicksFor(4));
		assertEquals(8, TUNING.radiusFor(2));
		assertEquals(8, TUNING.radiusFor(3));
		assertEquals(12, TUNING.radiusFor(4));

		SearchState base = SearchRules.startState(LAST_SEEN, LAST_SEEN, TARGET, 2, 1000, TUNING);
		assertEquals(1100, base.endTime(), "level 2 keeps the 100 tick duration");
		assertEquals(2, base.level());
		SearchState high = SearchRules.startState(LAST_SEEN, LAST_SEEN, TARGET, 4, 1000, TUNING);
		assertEquals(1200, high.endTime(), "level 4 uses the 200 tick high duration");
		assertEquals(4, high.level());

		SearchTuning later = new SearchTuning(true, 30, 100, 200, 8, 12, 1.0, List.of(3, 4), true, true, List.of());
		assertFalse(SearchRules.canStart(later, 2, "minecraft:zombie", false, true, false, false, false));
		assertTrue(SearchRules.canStart(later, 3, "minecraft:zombie", false, true, false, false, false));
		assertEquals(100, later.durationTicksFor(3));
		assertEquals(200, later.durationTicksFor(4));

		// The state started at level 2 keeps its own end time even when the level is higher now.
		assertEquals(1100, base.endTime());
		assertNull(SearchRules.endReason(TUNING, base, 1099, true, true, false, false, false, false));
		assertEquals(SearchEnd.FINISHED_NOT_FOUND,
				SearchRules.endReason(TUNING, base, 1100, true, true, false, false, false, false));
	}

	@Test
	void candidatesStartWithTheAdjacentCardsThenDiagonalsAndRespectTheRadius() {
		List<SearchPoint> near = SearchRules.candidates(LAST_SEEN, 1);
		assertEquals(4, near.size(), "a radius of 1 admits only the four cardinal neighbours");
		assertTrue(near.contains(new SearchPoint(11, 64, 20)));
		assertTrue(near.contains(new SearchPoint(9, 64, 20)));
		assertTrue(near.contains(new SearchPoint(10, 64, 21)));
		assertTrue(near.contains(new SearchPoint(10, 64, 19)));
		assertFalse(near.contains(new SearchPoint(11, 64, 21)), "a diagonal is beyond a radius of 1");

		List<SearchPoint> inner = SearchRules.candidates(LAST_SEEN, 8);
		assertEquals(new SearchPoint(11, 64, 20), inner.get(0), "a cardinal neighbour at distance 1 comes first");
		assertTrue(inner.contains(new SearchPoint(11, 64, 21)), "the diagonals are included");
		assertTrue(inner.contains(new SearchPoint(18, 64, 20)), "the outer cardinal ring is at the radius");
		for (SearchPoint point : inner) {
			double distance = Math.sqrt(Math.pow(point.x() - LAST_SEEN.x(), 2)
					+ Math.pow(point.y() - LAST_SEEN.y(), 2) + Math.pow(point.z() - LAST_SEEN.z(), 2));
			assertTrue(distance <= 8.0 + 1.0e-9, "every candidate is within the search radius: " + point);
		}

		List<SearchPoint> wide = SearchRules.candidates(LAST_SEEN, 12);
		assertTrue(wide.contains(new SearchPoint(22, 64, 20)), "the high radius widens the outer ring");
		assertTrue(wide.size() <= 16, "the candidate set stays small and bounded");
	}

	@Test
	void theMoveTargetPrefersTheFirstUsableCandidateAndFallsBackToTheLastSeenPosition() {
		SearchPoint chosen = SearchRules.chooseMoveTarget(LAST_SEEN, 8, true,
				candidate -> candidate.x() == LAST_SEEN.x() && candidate.z() == LAST_SEEN.z() + 1);
		assertEquals(new SearchPoint(10, 64, 21), chosen);

		SearchPoint fallback = SearchRules.chooseMoveTarget(LAST_SEEN, 8, true, candidate -> false);
		assertEquals(LAST_SEEN, fallback, "when every candidate is blocked the last-seen position is used");

		SearchPoint straight = SearchRules.chooseMoveTarget(LAST_SEEN, 8, false, candidate -> true);
		assertEquals(LAST_SEEN, straight, "with attackPosition off the last-seen position is always used");

		// Line-of-sight facts: the first candidate the server cannot stand at or see from is skipped.
		SearchPoint second = SearchRules.candidates(LAST_SEEN, 8).get(1);
		SearchPoint picked = SearchRules.chooseMoveTarget(LAST_SEEN, 8, true, candidate -> candidate.equals(second));
		assertEquals(second, picked);
	}

	@Test
	void theLookAroundCycleTurnsThroughFourDirectionsAndRepeats() {
		List<SearchPoint> cycle = List.of(
				SearchRules.lookTarget(LAST_SEEN, 0),
				SearchRules.lookTarget(LAST_SEEN, 1),
				SearchRules.lookTarget(LAST_SEEN, 2),
				SearchRules.lookTarget(LAST_SEEN, 3));

		assertEquals(new SearchPoint(10, 65, 22), cycle.get(0));
		assertEquals(new SearchPoint(12, 65, 20), cycle.get(1));
		assertEquals(new SearchPoint(10, 65, 18), cycle.get(2));
		assertEquals(new SearchPoint(8, 65, 20), cycle.get(3));
		assertEquals(4, cycle.stream().distinct().count(), "the four directions differ");
		assertEquals(cycle.get(0), SearchRules.lookTarget(LAST_SEEN, 4), "the cycle repeats");
		assertEquals(cycle.get(1), SearchRules.lookTarget(LAST_SEEN, 5));
		assertEquals(cycle.get(3), SearchRules.lookTarget(LAST_SEEN, -1), "negative steps wrap around");
	}

	@Test
	void aSearchEndsByDurationWhenTheTargetIsSeenByANewTargetByRetreatOrWhenOff() {
		SearchState state = SearchRules.startState(LAST_SEEN, LAST_SEEN, TARGET, 2, 100, TUNING);

		assertNull(SearchRules.endReason(TUNING, state, 150, true, true, false, false, false, false),
				"a search continues while nothing has changed");
		assertEquals(SearchEnd.FINISHED_NOT_FOUND,
				SearchRules.endReason(TUNING, state, 200, true, true, false, false, false, false),
				"the search ends at its duration");
		assertEquals(SearchEnd.FOUND_TARGET,
				SearchRules.endReason(TUNING, state, 150, true, true, false, false, true, true),
				"seeing the lost target again ends the search early");
		assertNull(SearchRules.endReason(TUNING, state, 150, true, true, false, false, true, false),
				"a valid target that is not visible does not end the search");
		assertEquals(SearchEnd.NEW_TARGET,
				SearchRules.endReason(TUNING, state, 150, true, true, true, false, false, false),
				"a target set by any means ends the search early");
		assertEquals(SearchEnd.RETREATED,
				SearchRules.endReason(TUNING, state, 150, true, true, false, true, false, false),
				"a retreat abandons the search");
		assertEquals(SearchEnd.DIED,
				SearchRules.endReason(TUNING, state, 150, false, true, false, false, false, false));
		assertEquals(SearchEnd.LEFT_LEVEL,
				SearchRules.endReason(TUNING, state, 150, true, false, false, false, false, false));

		SearchTuning off = new SearchTuning(false, 30, 100, 200, 8, 12, 1.0, List.of(2, 4), true, true,
				List.of("minecraft:wither"));
		assertEquals(SearchEnd.DISABLED, SearchRules.endReason(off, state, 150, true, true, false, false, false, false));
	}

	@Test
	void theLineOfSightOptionControlsTheVisibilityFact() {
		assertTrue(SearchRules.visible(TUNING, true));
		assertFalse(SearchRules.visible(TUNING, false), "by default a wall blocks the view");

		SearchTuning throughWalls = new SearchTuning(true, 30, 100, 200, 8, 12, 1.0, List.of(2, 4), false, true,
				List.of());
		assertTrue(SearchRules.visible(throughWalls, false), "with the option off the target counts as visible");
	}

	@Test
	void arrivalUsesAToleranceAndTheNavigationStopRuleFollowsTheEndReason() {
		assertTrue(SearchRules.arrived(10.5, 64.0, 20.5, LAST_SEEN));
		assertTrue(SearchRules.arrived(11.8, 64.0, 20.5, LAST_SEEN), "within the arrival tolerance");
		assertFalse(SearchRules.arrived(12.2, 64.0, 20.5, LAST_SEEN));

		assertTrue(SearchRules.stopsNavigation(SearchEnd.FINISHED_NOT_FOUND));
		assertTrue(SearchRules.stopsNavigation(SearchEnd.FOUND_TARGET));
		assertTrue(SearchRules.stopsNavigation(SearchEnd.NEW_TARGET));
		assertFalse(SearchRules.stopsNavigation(SearchEnd.RETREATED), "the retreat owns the navigation");
		assertFalse(SearchRules.stopsNavigation(SearchEnd.DIED));
		assertFalse(SearchRules.stopsNavigation(SearchEnd.LEFT_LEVEL));
	}
}
