package io.github.zbvirus.smartmobs.ambush;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The pure hide-and-ambush rules: the per-target roll and per-level chance, the level gate,
 * the trigger distance bounds, the watch state machine and its wait limit and cooldown, the
 * end conditions, the behind-the-player geometry and hidden fallback, the reposition hiding
 * choice, the watch cone and option validation. No Minecraft class is involved.
 */
class AmbushRulesTest {
	private static final AmbushTuning TUNING = tuning(true);
	private static final int COUNT = AmbushRules.HIDING_CANDIDATES;

	private static AmbushTuning tuning(boolean enabled) {
		return new AmbushTuning(enabled, 6, 16, 0.25, 0.5, 100, 200, 6, 8, 1.0, List.of(3, 4), 20, 8,
				List.of("minecraft:warden"));
	}

	private static boolean[] flagsAt(int... indices) {
		boolean[] flags = new boolean[COUNT];
		for (int index : indices) {
			flags[index] = true;
		}
		return flags;
	}

	@Test
	void theRollPassesBelowTheChanceForTheLevel() {
		assertTrue(AmbushRules.rollPasses(0.0, 3, TUNING));
		assertTrue(AmbushRules.rollPasses(0.2499, 3, TUNING));
		assertFalse(AmbushRules.rollPasses(0.25, 3, TUNING));
		assertFalse(AmbushRules.rollPasses(0.9, 3, TUNING));

		assertTrue(AmbushRules.rollPasses(0.4999, 4, TUNING));
		assertFalse(AmbushRules.rollPasses(0.5, 4, TUNING));
		assertTrue(AmbushRules.rollPasses(0.25, 4, TUNING), "the high chance is half, not the base quarter");

		AmbushTuning custom = new AmbushTuning(true, 6, 16, 0.0, 1.0, 100, 200, 6, 8, 1.0, List.of(2, 4), 20, 8,
				List.of());
		assertFalse(AmbushRules.rollPasses(0.0, 2, custom), "a zero chance never passes");
		assertTrue(AmbushRules.rollPasses(0.9999, 4, custom), "a chance of one passes every roll");
		assertFalse(AmbushRules.rollPasses(0.5, 3, custom), "level 3 is below the second step of [2, 4]");
		assertThrows(IllegalArgumentException.class, () -> AmbushRules.rollPasses(-0.1, 3, TUNING));
		assertThrows(IllegalArgumentException.class, () -> AmbushRules.rollPasses(1.0, 3, TUNING));
	}

	@Test
	void theChanceAndRepositionRadiusFollowTheKeptLevel() {
		assertEquals(0.25, TUNING.chanceFor(1));
		assertEquals(0.25, TUNING.chanceFor(2));
		assertEquals(0.25, TUNING.chanceFor(3));
		assertEquals(0.5, TUNING.chanceFor(4));
		assertEquals(6, TUNING.repositionRadiusFor(3));
		assertEquals(8, TUNING.repositionRadiusFor(4));

		AmbushTuning custom = new AmbushTuning(true, 6, 16, 0.2, 0.6, 100, 200, 5, 9, 1.0, List.of(3, 4), 20, 8,
				List.of());
		assertEquals(0.2, custom.chanceFor(3));
		assertEquals(0.6, custom.chanceFor(4));
		assertEquals(5, custom.repositionRadiusFor(3));
		assertEquals(9, custom.repositionRadiusFor(4));

		AmbushTuning shifted = new AmbushTuning(true, 6, 16, 0.2, 0.6, 100, 200, 5, 9, 1.0, List.of(2, 4), 20, 8,
				List.of());
		assertEquals(0.2, shifted.chanceFor(3), "level 3 is below the second step of [2, 4]");
		assertEquals(5, shifted.repositionRadiusFor(3));
	}

	@Test
	void nothingRunsBelowLevelThreeEvenWithLowerConfiguredLevels() {
		AmbushTuning low = new AmbushTuning(true, 6, 16, 0.25, 0.5, 100, 200, 6, 8, 1.0, List.of(1, 3), 20, 8,
				List.of());
		assertFalse(AmbushRules.canStart(low, 1, "minecraft:creeper", false, true, 10, false, false, false, false,
				false, false, false, false, false, false, 0, 0));
		assertFalse(AmbushRules.canStart(low, 2, "minecraft:creeper", false, true, 10, false, false, false, false,
				false, false, false, false, false, false, 0, 0));
		assertTrue(AmbushRules.canStart(low, 3, "minecraft:creeper", false, true, 10, false, false, false, false,
				false, false, false, false, false, false, 0, 0));
		assertTrue(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 10, false, false, false, false,
				false, false, false, false, false, false, 0, 0));
		assertTrue(AmbushRules.canStart(TUNING, 4, "minecraft:creeper", false, true, 10, false, false, false, false,
				false, false, false, false, false, false, 0, 0));
	}

	@Test
	void theTriggerDistanceIsBoundedAtBothEnds() {
		assertFalse(AmbushRules.inTriggerRange(5.99, TUNING));
		assertTrue(AmbushRules.inTriggerRange(6.0, TUNING));
		assertTrue(AmbushRules.inTriggerRange(10.0, TUNING));
		assertTrue(AmbushRules.inTriggerRange(16.0, TUNING));
		assertFalse(AmbushRules.inTriggerRange(16.01, TUNING));

		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 5.99, false, false, false,
				false, false, false, false, false, false, false, 0, 0));
		assertTrue(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 6.0, false, false, false,
				false, false, false, false, false, false, false, 0, 0));
		assertTrue(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 16.0, false, false, false,
				false, false, false, false, false, false, false, 0, 0));
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 16.01, false, false, false,
				false, false, false, false, false, false, false, 0, 0));
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 3.0, false, false, false,
				false, false, false, false, false, false, false, 0, 0),
				"inside the vanilla swell range the ambush breaks off instead of starting");
	}

	@Test
	void theStartConditionsRejectBlockersCooldownAndSkippedTypes() {
		assertFalse(AmbushRules.canStart(tuning(false), 3, "minecraft:creeper", false, true, 10, false, false, false,
				false, false, false, false, false, false, false, 0, 0), "enabled false");
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:warden", false, true, 10, false, false, false, false,
				false, false, false, false, false, false, 0, 0), "skipped type");
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", true, true, 10, false, false, false, false,
				false, false, false, false, false, false, 0, 0), "already stalking");
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, false, 10, false, false, false, false,
				false, false, false, false, false, false, 0, 0), "no player target");
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 10, true, false, false, false,
				false, false, false, false, false, false, 0, 0), "the roll for this target failed");
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 10, false, true, false, false,
				false, false, false, false, false, false, 0, 0), "retreating");
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 10, false, false, true, false,
				false, false, false, false, false, false, 0, 0), "recovering");
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 10, false, false, false, true,
				false, false, false, false, false, false, 0, 0), "searching");
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 10, false, false, false, false,
				true, false, false, false, false, false, 0, 0), "patrolling");
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 10, false, false, false, false,
				false, true, false, false, false, false, 0, 0), "backing off");
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 10, false, false, false, false,
				false, false, true, false, false, false, 0, 0), "hesitating");
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 10, false, false, false, false,
				false, false, false, true, false, false, 0, 0), "under cover");
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 10, false, false, false, false,
				false, false, false, false, true, false, 0, 0), "sheltering");
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 10, false, false, false, false,
				false, false, false, false, false, true, 0, 0), "a vanilla goal is moving it");
		assertFalse(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 10, false, false, false, false,
				false, false, false, false, false, false, 99, 100), "cooldown");
		assertTrue(AmbushRules.canStart(TUNING, 3, "minecraft:creeper", false, true, 10, false, false, false, false,
				false, false, false, false, false, false, 100, 100), "cooldown passed");
	}

	@Test
	void theWatchMachineTransitionsBetweenWatchingAndApproaching() {
		AmbushWatchState state = new AmbushWatchState();

		AmbushWatchState.Step approach = state.update(false, 20, TUNING);
		assertEquals(AmbushWatchState.Mode.APPROACH, approach.mode());
		assertFalse(approach.newWatchEpisode());
		assertEquals(0, approach.watchedTicks());
		assertFalse(state.isWatching());

		AmbushWatchState.Step first = state.update(true, 0, TUNING);
		assertEquals(AmbushWatchState.Mode.REPOSITION, first.mode());
		assertTrue(first.newWatchEpisode());
		assertTrue(state.isWatching());

		AmbushWatchState.Step hold = state.update(true, 20, TUNING);
		assertEquals(AmbushWatchState.Mode.HOLD_STILL, hold.mode());
		assertFalse(hold.newWatchEpisode());
		assertEquals(20, hold.watchedTicks());

		AmbushWatchState.Step lookedAway = state.update(false, 20, TUNING);
		assertEquals(AmbushWatchState.Mode.APPROACH, lookedAway.mode());
		assertFalse(state.isWatching());
		assertEquals(20, lookedAway.watchedTicks(), "watched time is kept for the whole episode");

		AmbushWatchState.Step secondWatch = state.update(true, 20, TUNING);
		assertEquals(AmbushWatchState.Mode.REPOSITION, secondWatch.mode(),
				"a new watch episode may hide once more");
		assertTrue(secondWatch.newWatchEpisode());
		assertEquals(40, secondWatch.watchedTicks());
		assertThrows(IllegalArgumentException.class, () -> state.update(true, -1, TUNING));
	}

	@Test
	void theWaitLimitEndsTheWatchAndAccumulatesAcrossWatchEpisodes() {
		AmbushWatchState state = new AmbushWatchState();
		assertEquals(AmbushWatchState.Mode.REPOSITION, state.update(true, 0, TUNING).mode());
		assertEquals(AmbushWatchState.Mode.HOLD_STILL, state.update(true, 30, TUNING).mode());
		assertEquals(AmbushWatchState.Mode.HOLD_STILL, state.update(true, 30, TUNING).mode());
		AmbushWatchState.Step approach = state.update(false, 50, TUNING);
		assertEquals(AmbushWatchState.Mode.APPROACH, approach.mode());
		assertEquals(60, approach.watchedTicks());
		AmbushWatchState.Step repositionAgain = state.update(true, 20, TUNING);
		assertEquals(AmbushWatchState.Mode.REPOSITION, repositionAgain.mode());
		assertEquals(80, repositionAgain.watchedTicks());
		AmbushWatchState.Step expired = state.update(true, 20, TUNING);
		assertEquals(AmbushWatchState.Mode.WAIT_EXPIRED, expired.mode());
		assertEquals(100, expired.watchedTicks());
	}

	@Test
	void onlyAWaitTimeoutStartsTheCooldown() {
		assertTrue(AmbushRules.startsCooldown(AmbushEnd.WAIT_TIMEOUT));
		for (AmbushEnd end : AmbushEnd.values()) {
			if (end != AmbushEnd.WAIT_TIMEOUT) {
				assertFalse(AmbushRules.startsCooldown(end), end.name());
			}
		}
		assertEquals(1250L, AmbushRules.cooldownEnd(1050L, TUNING));
	}

	@Test
	void aHitAndABreakOffUseUpThePerTargetRoll() {
		assertTrue(AmbushRules.consumesRoll(AmbushEnd.HIT));
		assertTrue(AmbushRules.consumesRoll(AmbushEnd.BREAK_OFF));
		for (AmbushEnd end : AmbushEnd.values()) {
			if (end != AmbushEnd.HIT && end != AmbushEnd.BREAK_OFF) {
				assertFalse(AmbushRules.consumesRoll(end), end.name());
			}
		}
	}

	@Test
	void theEndReasonsFollowThePriorityOrder() {
		assertEquals(AmbushEnd.DISABLED, end(false, true, true, false, true, 8.0, false, false, false, false, false,
				false, false, false, false, false));
		assertEquals(AmbushEnd.LEFT_LEVEL, end(true, true, false, false, true, 8.0, false, false, false, false, false,
				false, false, false, false, false));
		assertEquals(AmbushEnd.DIED, end(true, false, true, false, true, 8.0, false, false, false, false, false, false,
				false, false, false, false));
		assertEquals(AmbushEnd.HIT, end(true, true, true, true, true, 8.0, false, false, false, false, false, false,
				false, false, false, false));
		assertEquals(AmbushEnd.NO_TARGET, end(true, true, true, false, false, 8.0, false, false, false, false, false,
				false, false, false, false, false));
		assertEquals(AmbushEnd.RETREATING, end(true, true, true, false, true, 8.0, true, false, false, false, false,
				false, false, false, false, false));
		assertEquals(AmbushEnd.RECOVERING, end(true, true, true, false, true, 8.0, false, true, false, false, false,
				false, false, false, false, false));
		assertEquals(AmbushEnd.SEARCHING, end(true, true, true, false, true, 8.0, false, false, true, false, false, false,
				false, false, false, false));
		assertEquals(AmbushEnd.PATROLLING, end(true, true, true, false, true, 8.0, false, false, false, true, false, false,
				false, false, false, false));
		assertEquals(AmbushEnd.BACKING_OFF, end(true, true, true, false, true, 8.0, false, false, false, false, true,
				false, false, false, false, false));
		assertEquals(AmbushEnd.HESITATING, end(true, true, true, false, true, 8.0, false, false, false, false, false, true,
				false, false, false, false));
		assertEquals(AmbushEnd.UNDER_COVER, end(true, true, true, false, true, 8.0, false, false, false, false, false,
				false, true, false, false, false));
		assertEquals(AmbushEnd.SHELTERING, end(true, true, true, false, true, 8.0, false, false, false, false, false,
				false, false, true, false, false));
		assertEquals(AmbushEnd.VANILLA_BUSY, end(true, true, true, false, true, 8.0, false, false, false, false, false,
				false, false, false, true, false));
		assertEquals(AmbushEnd.BREAK_OFF, end(true, true, true, false, true, 3.0, false, false, false, false, false,
				false, false, false, false, false));
		assertEquals(AmbushEnd.TOO_FAR, end(true, true, true, false, true, 16.1, false, false, false, false, false,
				false, false, false, false, false));
		assertEquals(AmbushEnd.WAIT_TIMEOUT, end(true, true, true, false, true, 8.0, false, false, false, false, false,
				false, false, false, false, true));
		assertNull(end(true, true, true, false, true, 8.0, false, false, false, false, false, false, false, false, false,
				false));
		assertNull(end(true, true, true, false, true, 3.01, false, false, false, false, false, false, false, false,
				false, false), "just outside the swell range");
		assertNull(end(true, true, true, false, true, 16.0, false, false, false, false, false, false, false, false,
				false, false), "at the maximum distance the episode continues");
	}

	private static AmbushEnd end(boolean enabled, boolean alive, boolean inLevel, boolean hit, boolean hasTarget,
			double distance, boolean retreating, boolean recovering, boolean searching, boolean patrolling,
			boolean backingOff, boolean hesitating, boolean underCover, boolean sheltering, boolean vanillaBusy,
			boolean waitExpired) {
		return AmbushRules.endReason(tuning(enabled), alive, inLevel, hit, hasTarget, distance, retreating, recovering,
				searching, patrolling, backingOff, hesitating, underCover, sheltering, vanillaBusy, waitExpired);
	}

	@Test
	void onlyTheEndsOwnedByTheAmbushStopNavigation() {
		for (AmbushEnd end : List.of(AmbushEnd.DISABLED, AmbushEnd.HIT, AmbushEnd.NO_TARGET, AmbushEnd.TOO_FAR,
				AmbushEnd.BREAK_OFF, AmbushEnd.WAIT_TIMEOUT)) {
			assertTrue(AmbushRules.stopsNavigation(end), end.name());
		}
		for (AmbushEnd end : List.of(AmbushEnd.LEFT_LEVEL, AmbushEnd.DIED, AmbushEnd.RETREATING, AmbushEnd.RECOVERING,
				AmbushEnd.SEARCHING, AmbushEnd.PATROLLING, AmbushEnd.BACKING_OFF, AmbushEnd.HESITATING,
				AmbushEnd.UNDER_COVER, AmbushEnd.SHELTERING, AmbushEnd.VANILLA_BUSY)) {
			assertFalse(AmbushRules.stopsNavigation(end), end.name());
		}
	}

	@Test
	void theBehindPointLiesTwoBlocksBehindThePlayer() {
		AmbushRules.Point east = AmbushRules.behindPoint(0, 0, 1, 0, AmbushRules.BEHIND_DISTANCE);
		assertEquals(-2.0, east.x(), 1.0e-9);
		assertEquals(0.0, east.z(), 1.0e-9);

		AmbushRules.Point south = AmbushRules.behindPoint(0, 0, 0, 1, AmbushRules.BEHIND_DISTANCE);
		assertEquals(0.0, south.x(), 1.0e-9);
		assertEquals(-2.0, south.z(), 1.0e-9);

		AmbushRules.Point diagonal = AmbushRules.behindPoint(4, 5, 1, 1, AmbushRules.BEHIND_DISTANCE);
		double step = 2.0 / Math.sqrt(2.0);
		assertEquals(4.0 - step, diagonal.x(), 1.0e-9);
		assertEquals(5.0 - step, diagonal.z(), 1.0e-9);

		AmbushRules.Point vertical = AmbushRules.behindPoint(1, 1, 0, 0, AmbushRules.BEHIND_DISTANCE);
		assertEquals(-1.0, vertical.x(), 1.0e-9, "no horizontal view falls back to behind -X");
		assertEquals(1.0, vertical.z(), 1.0e-9);
	}

	@Test
	void theApproachCandidatesFormSevenPointsAroundThePlayerWithBehindFirst() {
		List<AmbushRules.Point> candidates = AmbushRules.approachCandidates(0, 0, 1, 0, AmbushRules.BEHIND_DISTANCE);
		assertEquals(7, candidates.size());
		for (AmbushRules.Point point : candidates) {
			assertEquals(2.0, Math.hypot(point.x(), point.z()), 1.0e-9);
		}
		assertEquals(-2.0, candidates.get(0).x(), 1.0e-9);
		assertEquals(0.0, candidates.get(0).z(), 1.0e-9);
		double[] offsets = {0, 30, -30, 60, -60, 90, -90};
		for (int i = 0; i < offsets.length; i++) {
			double angle = Math.PI + Math.toRadians(offsets[i]);
			assertEquals(2.0 * Math.cos(angle), candidates.get(i).x(), 1.0e-9, "offset " + offsets[i]);
			assertEquals(2.0 * Math.sin(angle), candidates.get(i).z(), 1.0e-9, "offset " + offsets[i]);
		}
		assertThrows(IllegalArgumentException.class, () -> AmbushRules.approachCandidates(0, 0, 1, 0, 0.0));
	}

	@Test
	void theRepositionCandidatesFormSevenPointsAroundTheStalker() {
		List<AmbushRules.Point> candidates = AmbushRules.repositionCandidates(10, 0, 0, 0, 6.0);
		assertEquals(7, candidates.size());
		for (AmbushRules.Point point : candidates) {
			assertEquals(6.0, Math.hypot(point.x() - 10.0, point.z()), 1.0e-9);
		}
		assertEquals(16.0, candidates.get(0).x(), 1.0e-9);
		assertEquals(0.0, candidates.get(0).z(), 1.0e-9);
		assertEquals(10.0 + 6.0 * Math.cos(Math.toRadians(30)), candidates.get(1).x(), 1.0e-9);
		assertEquals(6.0 * Math.sin(Math.toRadians(30)), candidates.get(1).z(), 1.0e-9);

		List<AmbushRules.Point> coincident = AmbushRules.repositionCandidates(0, 0, 0, 0, 6.0);
		assertEquals(6.0, coincident.get(0).x(), 1.0e-9, "coincident falls back to +X");
		assertEquals(0.0, coincident.get(0).z(), 1.0e-9);
		assertThrows(IllegalArgumentException.class, () -> AmbushRules.repositionCandidates(10, 0, 0, 0, 0.0));
	}

	@Test
	void theBehindPointIsUsedWhenSafeAndHiddenCandidatesOnlyWhenItIsDangerous() {
		List<AmbushRules.Point> candidates = AmbushRules.approachCandidates(0, 0, 1, 0, AmbushRules.BEHIND_DISTANCE);

		assertEquals(candidates.get(0),
				AmbushRules.choosePlayerDestination(candidates, null, true, new boolean[COUNT]));
		assertEquals(candidates.get(0),
				AmbushRules.choosePlayerDestination(candidates, flagsAt(3), true, new boolean[COUNT]),
				"the behind point is used even when it is not hidden from the player");

		boolean[] allDangerous = new boolean[COUNT];
		Arrays.fill(allDangerous, true);
		assertEquals(candidates.get(0), AmbushRules.choosePlayerDestination(candidates, null, false, allDangerous),
				"with safe pathing off the behind point is used");

		boolean[] behindDangerous = flagsAt(0);
		assertEquals(candidates.get(2),
				AmbushRules.choosePlayerDestination(candidates, flagsAt(2), true, behindDangerous),
				"a hidden candidate near the player is the fallback");
		assertEquals(candidates.get(3),
				AmbushRules.choosePlayerDestination(candidates, flagsAt(1, 3), true, flagsAt(0, 1)),
				"a dangerous hidden candidate is skipped");
		assertNull(AmbushRules.choosePlayerDestination(candidates, new boolean[COUNT], true, behindDangerous),
				"no hidden safe candidate means holding still");
		assertNull(AmbushRules.choosePlayerDestination(candidates, new boolean[COUNT], true, allDangerous),
				"when every candidate is dangerous the stalker holds still");
	}

	@Test
	void theRepositionChoiceNeedsBothSafeAndHidden() {
		List<AmbushRules.Point> candidates = AmbushRules.repositionCandidates(10, 0, 0, 0, 6.0);
		assertEquals(candidates.get(2), AmbushRules.chooseHidden(candidates, flagsAt(2), true, new boolean[COUNT]));
		assertEquals(candidates.get(3),
				AmbushRules.chooseHidden(candidates, flagsAt(1, 3), true, flagsAt(1)),
				"a dangerous hidden candidate is skipped");
		assertNull(AmbushRules.chooseHidden(candidates, flagsAt(1), true, flagsAt(1)),
				"a hidden but dangerous candidate is not used");
		assertNull(AmbushRules.chooseHidden(candidates, new boolean[COUNT], true, new boolean[COUNT]));
		boolean[] allDangerous = new boolean[COUNT];
		Arrays.fill(allDangerous, true);
		assertEquals(candidates.get(4), AmbushRules.chooseHidden(candidates, flagsAt(4), false, allDangerous),
				"with safe pathing off danger is ignored");
	}

	@Test
	void theWatchConeUsesAFixedDotProductThreshold() {
		assertTrue(AmbushRules.isWithinWatchCone(0, 0, 1, 0, 0, 1));
		assertTrue(AmbushRules.isWithinWatchCone(0, 0, 1, 0.6, 0, 0.8));
		assertFalse(AmbushRules.isWithinWatchCone(0, 0, 1, Math.sqrt(1.0 - 0.75 * 0.75), 0, 0.75));
		assertFalse(AmbushRules.isWithinWatchCone(0, 0, 1, Math.sqrt(1.0 - 0.74 * 0.74), 0, 0.74));
		assertFalse(AmbushRules.isWithinWatchCone(0, 0, 1, 0, 1, 0));
		assertFalse(AmbushRules.isWithinWatchCone(0, 0, 1, 1, 0, 0), "outside the cone to the side");
		assertFalse(AmbushRules.isWithinWatchCone(0, 0, 0, 0, 0, 1), "a zero view vector watches nothing");
		assertFalse(AmbushRules.isWithinWatchCone(0, 0, 1, 0, 0, 0), "a zero direction is not within the cone");
	}

	@Test
	void theTuningValidatesItsOptions() {
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 100, 200, 6, 8, 1.0, List.of(4, 3), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 100, 200, 6, 8, 1.0, List.of(3), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 100, 200, 6, 8, 1.0, List.of(0, 4), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 100, 200, 6, 8, 1.0, List.of(3, 5), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 0, 16, 0.25, 0.5, 100, 200, 6, 8, 1.0, List.of(3, 4), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 65, 0.25, 0.5, 100, 200, 6, 8, 1.0, List.of(3, 4), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 8, 6, 0.25, 0.5, 100, 200, 6, 8, 1.0, List.of(3, 4), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, -0.1, 0.5, 100, 200, 6, 8, 1.0, List.of(3, 4), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 1.1, 100, 200, 6, 8, 1.0, List.of(3, 4), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 0, 200, 6, 8, 1.0, List.of(3, 4), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 1201, 200, 6, 8, 1.0, List.of(3, 4), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 100, -1, 6, 8, 1.0, List.of(3, 4), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 100, 1201, 6, 8, 1.0, List.of(3, 4), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 100, 200, 0, 8, 1.0, List.of(3, 4), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 100, 200, 6, 65, 1.0, List.of(3, 4), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 100, 200, 6, 8, 0.4, List.of(3, 4), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 100, 200, 6, 8, 3.1, List.of(3, 4), 20, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 100, 200, 6, 8, 1.0, List.of(3, 4), 1, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 100, 200, 6, 8, 1.0, List.of(3, 4), 201, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 100, 200, 6, 8, 1.0, List.of(3, 4), 20, 0, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new AmbushTuning(true, 6, 16, 0.25, 0.5, 100, 200, 6, 8, 1.0, List.of(3, 4), 20, 129, List.of()));
	}
}
