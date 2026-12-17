package io.github.zbvirus.smartmobs.villagers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.github.zbvirus.smartmobs.villagers.VillageShelterRules.GolemCandidate;
import io.github.zbvirus.smartmobs.villagers.VillageShelterRules.StandingPoint;

/**
 * The pure village shelter rules: start conditions, nearest golem choice, the standing
 * point geometry and fallback, per-level values, end conditions, cooldown and option
 * validation. No Minecraft class is involved.
 */
class VillageShelterRulesTest {
	private static final VillageShelterTuning TUNING = new VillageShelterTuning(true, 24, 32, 200, 100, 1.2,
			List.of(2, 3), 20, 16);

	@Test
	void aRunStartsOnlyAtLevelTwoAndUpWhilePanickingWithAGolemInRangeAndPastCooldown() {
		assertTrue(VillageShelterRules.canStart(TUNING, 2, true, false, 100, 0, true));
		assertTrue(VillageShelterRules.canStart(TUNING, 4, true, false, 100, 0, true));
		assertFalse(VillageShelterRules.canStart(TUNING, 1, true, false, 100, 0, true),
				"level 1 must do nothing");
		assertFalse(VillageShelterRules.canStart(TUNING, 2, false, false, 100, 0, true),
				"a villager that is not panicking must not start");
		assertFalse(VillageShelterRules.canStart(TUNING, 2, true, true, 100, 0, true),
				"an already sheltering villager must not start again");
		assertFalse(VillageShelterRules.canStart(TUNING, 2, true, false, 100, 0, false),
				"no golem in range means no start");
		assertFalse(VillageShelterRules.canStart(TUNING, 2, true, false, 99, 100, true),
				"inside the cooldown");
		assertTrue(VillageShelterRules.canStart(TUNING, 2, true, false, 100, 100, true),
				"at the cooldown end");

		VillageShelterTuning off = new VillageShelterTuning(false, 24, 32, 200, 100, 1.2, List.of(2, 3), 20, 16);
		assertFalse(VillageShelterRules.canStart(off, 4, true, false, 100, 0, true),
				"the switched off mechanic never starts");
	}

	@Test
	void theLevelTakenAtTheStartIsKeptForTheRunAndTheLevelStepsAreConfigurable() {
		VillageShelterState state = VillageShelterRules.startState(2, 1000, TUNING);
		assertEquals(2, state.level(), "the run keeps the level it started with");
		assertEquals(1000, state.startTime());
		assertEquals(1200, state.endTime(), "the base duration is 200 ticks");

		VillageShelterTuning custom = new VillageShelterTuning(true, 10, 20, 150, 50, 1.5, List.of(2, 4), 10, 8);
		assertEquals(2, custom.baseLevel());
		assertEquals(4, custom.highLevel());
		assertTrue(custom.activeAt(1 + 1));
		assertFalse(custom.activeAt(1));
		assertEquals(1150, VillageShelterRules.startState(3, 1000, custom).endTime(),
				"the duration is the one the run started with");
	}

	@Test
	void theGolemSearchRadiusWidensAtTheSecondStep() {
		assertEquals(24, TUNING.radiusFor(1));
		assertEquals(24, TUNING.radiusFor(2), "level 2 is below the second step of [2, 3]");
		assertEquals(32, TUNING.radiusFor(3));
		assertEquals(32, TUNING.radiusFor(4));

		VillageShelterTuning custom = new VillageShelterTuning(true, 10, 20, 200, 100, 1.2, List.of(2, 4), 20, 16);
		assertEquals(10, custom.radiusFor(3), "level 3 is still below the second step of [2, 4]");
		assertEquals(20, custom.radiusFor(4));
	}

	@Test
	void theNearestLivingGolemWithinRangeIsChosen() {
		UUID near = UUID.randomUUID();
		UUID far = UUID.randomUUID();
		List<GolemCandidate> candidates = List.of(
				new GolemCandidate(far, 10, 64, 0, 100.0, true),
				new GolemCandidate(near, 4, 64, 0, 16.0, true),
				new GolemCandidate(UUID.randomUUID(), 2, 64, 0, 4.0, false),
				new GolemCandidate(UUID.randomUUID(), 30, 64, 0, 900.0, true));

		Optional<GolemCandidate> chosen = VillageShelterRules.nearestGolem(candidates, 24);
		assertTrue(chosen.isPresent());
		assertEquals(near, chosen.get().id(), "a dead or out-of-range golem must not be chosen");

		assertTrue(VillageShelterRules.nearestGolem(List.of(), 24).isEmpty());
		assertTrue(VillageShelterRules.nearestGolem(
				List.of(new GolemCandidate(far, 25, 64, 0, 625.0, true)), 24).isEmpty(),
				"a golem outside the radius is ignored");
		assertTrue(VillageShelterRules.nearestGolem(
				List.of(new GolemCandidate(far, 24, 64, 0, 576.0, true)), 24).isPresent(),
				"a golem exactly at the radius counts");
		assertTrue(VillageShelterRules.nearestGolem(
				List.of(new GolemCandidate(far, 3, 64, 0, 9.0, false)), 24).isEmpty(),
				"a dead golem is never chosen");
	}

	@Test
	void theStandingPointLiesTwoBlocksFromTheGolemTowardTheVillagerAndFallsBackToPositiveX() {
		StandingPoint point = VillageShelterRules.standingPoint(10, 5, 4, 9);
		double length = Math.sqrt(6 * 6 + 4 * 4);
		assertEquals(4 + 6 / length * 2, point.x(), 1.0e-9);
		assertEquals(9 - 4 / length * 2, point.z(), 1.0e-9);
		assertEquals(2.0, Math.hypot(point.x() - 4, point.z() - 9), 1.0e-9,
				"the standing point is two blocks from the golem");
		assertEquals(length - 2.0, Math.hypot(point.x() - 10, point.z() - 5), 1.0e-9,
				"it lies on the ray from the golem toward the villager");

		StandingPoint alreadyNear = VillageShelterRules.standingPoint(6, 9, 4, 9);
		assertEquals(6.0, alreadyNear.x(), 1.0e-9);
		assertEquals(9.0, alreadyNear.z(), 1.0e-9);

		StandingPoint coincident = VillageShelterRules.standingPoint(4, 9, 4, 9);
		assertEquals(6.0, coincident.x(), 1.0e-9, "coincident positions fall back to +X");
		assertEquals(9.0, coincident.z(), 1.0e-9);
	}

	@Test
	void theEndConditionsGivePriorityToOffAndLeavingAndCheckTheDurationLast() {
		VillageShelterTuning off = new VillageShelterTuning(false, 24, 32, 200, 100, 1.2, List.of(2, 3), 20, 16);
		assertEquals(VillageShelterEnd.DISABLED,
				VillageShelterRules.endReason(off, 300, 10, true, true, true, true, true, true));
		assertEquals(VillageShelterEnd.LEFT_LEVEL,
				VillageShelterRules.endReason(TUNING, 300, 10, true, false, true, true, true, true));
		assertEquals(VillageShelterEnd.DIED,
				VillageShelterRules.endReason(TUNING, 300, 10, false, true, true, true, true, true));
		assertEquals(VillageShelterEnd.GOLEM_GONE,
				VillageShelterRules.endReason(TUNING, 300, 10, true, true, false, false, true, true));
		assertEquals(VillageShelterEnd.GOLEM_DIED,
				VillageShelterRules.endReason(TUNING, 300, 10, true, true, true, false, true, true));
		assertEquals(VillageShelterEnd.PANIC_ENDED,
				VillageShelterRules.endReason(TUNING, 300, 10, true, true, true, true, false, false));
		assertEquals(VillageShelterEnd.NOT_PANICKING,
				VillageShelterRules.endReason(TUNING, 300, 10, true, true, true, true, true, false));
		assertEquals(VillageShelterEnd.TIMED_OUT,
				VillageShelterRules.endReason(TUNING, 300, 300, true, true, true, true, true, true));
		assertNull(VillageShelterRules.endReason(TUNING, 300, 299, true, true, true, true, true, true));

		assertTrue(VillageShelterRules.stopsNavigation(VillageShelterEnd.TIMED_OUT));
		assertTrue(VillageShelterRules.stopsNavigation(VillageShelterEnd.PANIC_ENDED));
		assertTrue(VillageShelterRules.stopsNavigation(VillageShelterEnd.GOLEM_GONE));
		assertTrue(VillageShelterRules.stopsNavigation(VillageShelterEnd.DISABLED));
		assertFalse(VillageShelterRules.stopsNavigation(VillageShelterEnd.DIED));
		assertFalse(VillageShelterRules.stopsNavigation(VillageShelterEnd.LEFT_LEVEL));
	}

	@Test
	void theCooldownStartsOnlyAfterATimedOutRunAndBlocksAnotherStartUntilItEnds() {
		long end = VillageShelterRules.cooldownEnd(1000, TUNING);
		assertEquals(1100, end);
		assertFalse(VillageShelterRules.canStart(TUNING, 2, true, false, 1099, end, true),
				"inside the cooldown");
		assertTrue(VillageShelterRules.canStart(TUNING, 2, true, false, 1100, end, true),
				"at the cooldown end");

		assertTrue(VillageShelterRules.startsCooldown(VillageShelterEnd.TIMED_OUT));
		assertFalse(VillageShelterRules.startsCooldown(VillageShelterEnd.PANIC_ENDED));
		assertFalse(VillageShelterRules.startsCooldown(VillageShelterEnd.GOLEM_DIED));
		assertFalse(VillageShelterRules.startsCooldown(VillageShelterEnd.DIED));

		VillageShelterTuning noCooldown = new VillageShelterTuning(true, 24, 32, 200, 0, 1.2, List.of(2, 3), 20, 16);
		assertEquals(1000, VillageShelterRules.cooldownEnd(1000, noCooldown));
	}

	@Test
	void theTuningRejectsInvalidOptions() {
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 200, 100, 1.2, List.of(3, 2), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 200, 100, 1.2, List.of(2, 2), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 200, 100, 1.2, List.of(2), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 200, 100, 1.2, List.of(0, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 200, 100, 1.2, List.of(2, 5), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 0, 32, 200, 100, 1.2, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 65, 32, 200, 100, 1.2, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 0, 200, 100, 1.2, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 65, 200, 100, 1.2, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 0, 100, 1.2, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 1201, 100, 1.2, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 200, -1, 1.2, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 200, 1201, 1.2, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 200, 100, 0.4, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 200, 100, 3.1, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 200, 100, Double.NaN, List.of(2, 3), 20, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 200, 100, 1.2, List.of(2, 3), 1, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 200, 100, 1.2, List.of(2, 3), 201, 16));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 200, 100, 1.2, List.of(2, 3), 20, 0));
		assertThrows(IllegalArgumentException.class,
				() -> new VillageShelterTuning(true, 24, 32, 200, 100, 1.2, List.of(2, 3), 20, 129));
	}
}
