package io.github.zbvirus.smartmobs.retreat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * The pure retreat rules: start conditions, nothing at levels 1 and 2, the escape point
 * geometry, the end conditions, the cooldown per level and the level kept for the whole
 * retreat. No Minecraft class is involved.
 */
class RetreatRulesTest {
	private static final List<String> SKIPPED = List.of("minecraft:wither", "minecraft:warden");
	private static final RetreatTuning TUNING = new RetreatTuning(true, true, 0.35, 50, 220, 140, List.of(3, 4), 14, 1.3,
			28, SKIPPED);
	private static final UUID THREAT = UUID.fromString("00000000-0000-0000-0000-000000000020");

	@Test
	void aRetreatStartsStrictlyBelowTheHealthFractionAtLevelThreeOrHigher() {
		assertTrue(RetreatRules.canStart(TUNING, false, true, "minecraft:zombie", 0.34, 3, 100, 0));
		assertFalse(RetreatRules.canStart(TUNING, false, true, "minecraft:zombie", 0.35, 3, 100, 0),
				"the health fraction must be strictly below the threshold");
		assertFalse(RetreatRules.canStart(TUNING, false, true, "minecraft:zombie", 0.36, 3, 100, 0));
		assertTrue(RetreatRules.canStart(TUNING, false, true, "minecraft:zombie", 0.1, 4, 100, 0), "level 4 also starts");
	}

	@Test
	void nothingHappensAtLevelsOneAndTwo() {
		assertFalse(RetreatRules.canStart(TUNING, false, true, "minecraft:zombie", 0.1, 1, 100, 0));
		assertFalse(RetreatRules.canStart(TUNING, false, true, "minecraft:zombie", 0.1, 2, 100, 0));
	}

	@Test
	void aRetreatNeedsALivingAttackerAndMustNotAlreadyBeRunning() {
		assertFalse(RetreatRules.canStart(TUNING, false, false, "minecraft:zombie", 0.1, 3, 100, 0));
		assertFalse(RetreatRules.canStart(TUNING, true, true, "minecraft:zombie", 0.1, 3, 100, 0));
	}

	@Test
	void skippedTypesNeverStartARetreat() {
		assertFalse(RetreatRules.canStart(TUNING, false, true, "minecraft:wither", 0.1, 4, 100, 0));
		assertFalse(RetreatRules.canStart(TUNING, false, true, "minecraft:warden", 0.1, 4, 100, 0));
		assertTrue(RetreatRules.canStart(TUNING, false, true, "minecraft:zombie", 0.1, 4, 100, 0));

		RetreatTuning custom = new RetreatTuning(true, true, 0.35, 50, 220, 140, List.of(3, 4), 14, 1.3, 28,
				List.of("minecraft:zombie"));
		assertFalse(RetreatRules.canStart(custom, false, true, "minecraft:zombie", 0.1, 4, 100, 0));
		assertTrue(RetreatRules.canStart(custom, false, true, "minecraft:skeleton", 0.1, 4, 100, 0));
	}

	@Test
	void aRetreatWaitsForItsCooldown() {
		assertFalse(RetreatRules.canStart(TUNING, false, true, "minecraft:zombie", 0.1, 3, 99, 100));
		assertTrue(RetreatRules.canStart(TUNING, false, true, "minecraft:zombie", 0.1, 3, 100, 100),
				"the cooldown has passed at its start time");
	}

	@Test
	void theMechanicSwitchedOffNeverStartsARetreat() {
		RetreatTuning off = new RetreatTuning(false, true, 0.35, 50, 220, 140, List.of(3, 4), 14, 1.3, 28, SKIPPED);

		assertFalse(RetreatRules.canStart(off, false, true, "minecraft:zombie", 0.1, 4, 100, 0));
	}

	@Test
	void theEscapePointLiesOnTheRayAwayFromTheThreatAtTheDistance() {
		RetreatRules.Destination destination = RetreatRules.destination(10, 5, 7, 9, 14);

		// Direction away from (7, 9) at (10, 5) is the unit vector (3, -4) / 5.
		assertEquals(15.4, destination.x(), 1.0e-9);
		assertEquals(-2.2, destination.z(), 1.0e-9);
		assertEquals(14.0, Math.hypot(destination.x() - 7, destination.z() - 9), 1.0e-9,
				"the escape point is retreatDistance from the threat");
		assertTrue(destination.x() > 10 && destination.z() < 5, "the escape point is on the ray away from the threat");
	}

	@Test
	void aMonsterAlreadyBeyondTheDistanceMovesOneBlockFurtherAway() {
		RetreatRules.Destination destination = RetreatRules.destination(10, 5, 7, 9, 5);

		assertEquals(10.6, destination.x(), 1.0e-9);
		assertEquals(4.2, destination.z(), 1.0e-9);
		assertEquals(1.0, Math.hypot(destination.x() - 10, destination.z() - 5), 1.0e-9);
	}

	@Test
	void theEscapePointHasAFallbackDirectionWhenPositionsCoincide() {
		RetreatRules.Destination destination = RetreatRules.destination(4, 4, 4, 4, 14);

		assertEquals(18.0, destination.x(), 1.0e-9);
		assertEquals(4.0, destination.z(), 1.0e-9);
	}

	@Test
	void theRetreatEndsAfterTheDurationWhenTheThreatIsTooFarOrEitherEntityIsGone() {
		long end = 150;
		assertFalse(RetreatRules.ends(TUNING, end, 149, true, true, 5));
		assertTrue(RetreatRules.ends(TUNING, end, 150, true, true, 5), "at the end time");
		assertTrue(RetreatRules.ends(TUNING, end, 160, true, true, 6), "after the end time");
		assertFalse(RetreatRules.ends(TUNING, end, 100, true, true, 28), "at the give-up distance");
		assertTrue(RetreatRules.ends(TUNING, end, 100, true, true, 28.1), "farther than the give-up distance");
		assertTrue(RetreatRules.ends(TUNING, end, 100, false, true, 5), "the monster is dead");
		assertTrue(RetreatRules.ends(TUNING, end, 100, true, false, 5), "the threat is gone");
	}

	@Test
	void turningTheMechanicOffEndsARunningRetreat() {
		RetreatTuning off = new RetreatTuning(false, true, 0.35, 50, 220, 140, List.of(3, 4), 14, 1.3, 28, SKIPPED);

		assertTrue(RetreatRules.ends(off, 150, 100, true, true, 5));
	}

	@Test
	void theCooldownFollowsTheLevelOfTheRetreat() {
		assertEquals(220, RetreatRules.cooldownTicks(3, TUNING));
		assertEquals(140, RetreatRules.cooldownTicks(4, TUNING));

		RetreatTuning moved = new RetreatTuning(true, true, 0.35, 50, 300, 100, List.of(2, 4), 14, 1.3, 28, SKIPPED);
		assertEquals(300, RetreatRules.cooldownTicks(2, moved));
		assertEquals(300, RetreatRules.cooldownTicks(3, moved));
		assertEquals(100, RetreatRules.cooldownTicks(4, moved));
	}

	@Test
	void theLevelAtStartIsKeptForTheWholeRetreatAndItsCooldown() {
		RetreatState state = new RetreatState(THREAT, 3, 150);

		assertEquals(3, state.level());
		assertEquals(150 + 220, RetreatRules.nextRetreatStart(state, 150, TUNING));
		assertEquals(150 + 140, RetreatRules.nextRetreatStart(new RetreatState(THREAT, 4, 150), 150, TUNING));
	}

	@Test
	void theEscapePointPrefersAHiddenCandidateAndFallsBackToStraightWhenOff() {
		// Mobs at (10,5) and threat at (7,9): straight away is (15.4, -2.2). The 30 degree
		// candidate on the +90 side is (threat + 14 * rotate((3,-4)/5, +30)).
		boolean[] hidden = {false, true, false, false, false, false, false};
		RetreatRules.Destination hiddenPoint = RetreatRules.destination(10, 5, 7, 9, 14, true, hidden);
		double baseAngle = Math.atan2(-4.0, 3.0);
		double angle = baseAngle + Math.toRadians(30);
		assertEquals(7 + 14 * Math.cos(angle), hiddenPoint.x(), 1.0e-9);
		assertEquals(9 + 14 * Math.sin(angle), hiddenPoint.z(), 1.0e-9);

		RetreatRules.Destination straight = RetreatRules.destination(10, 5, 7, 9, 14, false, hidden);
		assertEquals(15.4, straight.x(), 1.0e-9);
		assertEquals(-2.2, straight.z(), 1.0e-9);
	}
}
