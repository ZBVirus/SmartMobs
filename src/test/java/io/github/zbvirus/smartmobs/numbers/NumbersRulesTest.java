package io.github.zbvirus.smartmobs.numbers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The pure strength-in-numbers rules: the outnumbered boundary, the advantage per level,
 * the ally rule per level, the backoff destination, the start and end conditions, the
 * cooldown, skipped types and option validation. No Minecraft class is involved.
 */
class NumbersRulesTest {
	private static final List<String> SKIPPED = List.of("minecraft:wither", "minecraft:warden",
			"minecraft:zombified_piglin");
	private static final NumbersTuning TUNING = new NumbersTuning(true, 12, 2, 1, List.of(2, 3), 60, 10, 1.1, 100, 20, 16,
			SKIPPED);

	@Test
	void equalCountsAreNotOutnumberedAndStrictlyMorePlayersAre() {
		assertFalse(NumbersRules.isOutnumbered(2, 0, 2, TUNING), "2 players against 0 allies with advantage 2 is equal");
		assertTrue(NumbersRules.isOutnumbered(3, 0, 2, TUNING), "3 players against 0 allies with advantage 2 is outnumbered");
		assertFalse(NumbersRules.isOutnumbered(3, 1, 2, TUNING), "3 > 1 + 2 is false, equal is not outnumbered");
		assertTrue(NumbersRules.isOutnumbered(4, 1, 2, TUNING));
		assertFalse(NumbersRules.isOutnumbered(4, 2, 2, TUNING), "a pack of three (2 allies) stands against four players");
		assertFalse(NumbersRules.isOutnumbered(1, 0, 2, TUNING));
	}

	@Test
	void theAdvantageDropsAtTheSecondStepAndTheLevelStepsAreConfigurable() {
		assertEquals(2, TUNING.advantageFor(1));
		assertEquals(2, TUNING.advantageFor(2));
		assertEquals(1, TUNING.advantageFor(3));
		assertEquals(1, TUNING.advantageFor(4));
		assertFalse(NumbersRules.isOutnumbered(2, 0, 2, TUNING));
		assertTrue(NumbersRules.isOutnumbered(2, 0, 3, TUNING), "at the second step a lone monster backs off from two players");

		NumbersTuning custom = new NumbersTuning(true, 12, 3, 1, List.of(2, 4), 60, 10, 1.1, 100, 20, 16, SKIPPED);
		assertEquals(3, custom.advantageFor(3), "level 3 is still below the second step of [2, 4]");
		assertEquals(1, custom.advantageFor(4));
	}

	@Test
	void levelOneDoesNothingAndTheSwitchedOffMechanicNeverStarts() {
		assertFalse(NumbersRules.canStart(TUNING, 1, "minecraft:zombie", false, false, false, false, false, 100, 0, 5,
				0));
		assertTrue(NumbersRules.canStart(TUNING, 2, "minecraft:zombie", false, false, false, false, false, 100, 0, 3,
				0));

		NumbersTuning off = new NumbersTuning(false, 12, 2, 1, List.of(2, 3), 60, 10, 1.1, 100, 20, 16, SKIPPED);
		assertFalse(NumbersRules.canStart(off, 4, "minecraft:zombie", false, false, false, false, false, 100, 0, 5,
				0));
	}

	@Test
	void theAllyRuleIsSameTypeUntilLevelFourAndAnyMonsterAtLevelFourOrHigher() {
		assertTrue(NumbersRules.countsAsAlly("minecraft:zombie", "minecraft:zombie", 2, TUNING));
		assertTrue(NumbersRules.countsAsAlly("minecraft:zombie", "minecraft:zombie", 3, TUNING));
		assertFalse(NumbersRules.countsAsAlly("minecraft:zombie", "minecraft:skeleton", 2, TUNING));
		assertFalse(NumbersRules.countsAsAlly("minecraft:zombie", "minecraft:skeleton", 3, TUNING));
		assertTrue(NumbersRules.countsAsAlly("minecraft:zombie", "minecraft:skeleton", 4, TUNING));
		assertTrue(NumbersRules.countsAsAlly("minecraft:zombie", "modid:custom/monster", 4, TUNING));

		assertFalse(NumbersRules.countsAsAlly("minecraft:zombie", "minecraft:zombified_piglin", 4, TUNING),
				"a neutral skipped type never counts as an ally");
		assertFalse(NumbersRules.countsAsAlly("minecraft:zombie", "minecraft:wither", 4, TUNING));
		assertFalse(NumbersRules.countsAsAlly("minecraft:zombie", "minecraft:warden", 4, TUNING));
		assertFalse(NumbersRules.countsAsAlly("minecraft:zombie", "minecraft:zombie", 4,
				new NumbersTuning(true, 12, 2, 1, List.of(2, 3), 60, 10, 1.1, 100, 20, 16, List.of("minecraft:zombie"))),
				"a skipped type never counts even against itself");
	}

	@Test
	void aBackoffStartsOnlyWhenOutnumberedAndNotBlockedByAnotherBehaviour() {
		assertFalse(NumbersRules.canStart(TUNING, 2, "minecraft:zombie", false, false, false, false, false, 100, 0, 2,
				0), "not outnumbered");
		assertTrue(NumbersRules.canStart(TUNING, 2, "minecraft:zombie", false, false, false, false, false, 100, 0, 3,
				0));
		assertFalse(NumbersRules.canStart(TUNING, 2, "minecraft:zombie", true, false, false, false, false, 100, 0, 3,
				0), "already backing off");
		assertFalse(NumbersRules.canStart(TUNING, 2, "minecraft:zombie", false, true, false, false, false, 100, 0, 3,
				0), "retreating");
		assertFalse(NumbersRules.canStart(TUNING, 2, "minecraft:zombie", false, false, true, false, false, 100, 0, 3,
				0), "searching");
		assertFalse(NumbersRules.canStart(TUNING, 2, "minecraft:zombie", false, false, false, true, false, 100, 0, 3,
				0), "in a giving-up cooldown");
		assertFalse(NumbersRules.canStart(TUNING, 2, "minecraft:zombie", false, false, false, false, true, 100, 0, 3,
				0), "moved by a vanilla escape goal");
	}

	@Test
	void skippedTypesNeverBackOff() {
		assertFalse(NumbersRules.canStart(TUNING, 4, "minecraft:wither", false, false, false, false, false, 100, 0, 5,
				0));
		assertFalse(NumbersRules.canStart(TUNING, 4, "minecraft:warden", false, false, false, false, false, 100, 0, 5,
				0));
		assertFalse(NumbersRules.canStart(TUNING, 4, "minecraft:zombified_piglin", false, false, false, false, false, 100,
				0, 5, 0));
		assertTrue(NumbersRules.canStart(TUNING, 4, "minecraft:zombie", false, false, false, false, false, 100, 0, 5,
				0));

		NumbersTuning custom = new NumbersTuning(true, 12, 2, 1, List.of(2, 3), 60, 10, 1.1, 100, 20, 16,
				List.of("minecraft:zombie"));
		assertFalse(NumbersRules.canStart(custom, 4, "minecraft:zombie", false, false, false, false, false, 100, 0, 5,
				0));
		assertTrue(NumbersRules.canStart(custom, 4, "minecraft:skeleton", false, false, false, false, false, 100, 0, 5,
				0));
	}

	@Test
	void theBackoffPointLiesOnTheRayAwayFromTheNearestPlayerAtTheDistance() {
		NumbersRules.Destination destination = NumbersRules.destination(10, 5, 7, 9, 10);

		// Direction away from (7, 9) at (10, 5) is the unit vector (3, -4) / 5.
		assertEquals(13.0, destination.x(), 1.0e-9);
		assertEquals(1.0, destination.z(), 1.0e-9);
		double distance = Math.hypot(destination.x() - 7, destination.z() - 9);
		assertEquals(10.0, distance, 1.0e-9);
	}

	@Test
	void aMonsterAlreadyAtTheDistanceBacksOneBlockFurtherAndCoincidentFallsBackToPositiveX() {
		NumbersRules.Destination further = NumbersRules.destination(15, 0, 0, 0, 10);
		assertEquals(16.0, further.x(), 1.0e-9);
		assertEquals(0.0, further.z(), 1.0e-9);

		NumbersRules.Destination atDistance = NumbersRules.destination(10, 0, 0, 0, 10);
		assertEquals(11.0, atDistance.x(), 1.0e-9, "at the distance the point is one block further away");

		NumbersRules.Destination coincident = NumbersRules.destination(4, 4, 4, 4, 10);
		assertEquals(14.0, coincident.x(), 1.0e-9, "a coincident player falls back to +X");
		assertEquals(4.0, coincident.z(), 1.0e-9);
	}

	@Test
	void theCooldownStartsOnlyAfterATimedOutBackoffAndBlocksAnotherStartUntilItEnds() {
		long end = NumbersRules.cooldownEnd(1000, TUNING);
		assertEquals(1100, end);
		assertFalse(NumbersRules.canStart(TUNING, 2, "minecraft:zombie", false, false, false, false, false, 1099, end, 3,
				0), "inside the cooldown");
		assertTrue(NumbersRules.canStart(TUNING, 2, "minecraft:zombie", false, false, false, false, false, 1100, end, 3,
				0), "at the cooldown end");

		assertTrue(NumbersRules.startsCooldown(NumbersEnd.TIMED_OUT));
		assertFalse(NumbersRules.startsCooldown(NumbersEnd.NOT_OUTNUMBERED));
		assertFalse(NumbersRules.startsCooldown(NumbersEnd.DIED));

		NumbersTuning noCooldown = new NumbersTuning(true, 12, 2, 1, List.of(2, 3), 60, 10, 1.1, 0, 20, 16, SKIPPED);
		assertEquals(1000, NumbersRules.cooldownEnd(1000, noCooldown));
	}

	@Test
	void theEndConditionsGivePriorityToTheMechanicOffAndLeavingAndCheckTheDurationLast() {
		assertEquals(NumbersEnd.DISABLED, NumbersRules.endReason(
				new NumbersTuning(false, 12, 2, 1, List.of(2, 3), 60, 10, 1.1, 100, 20, 16, SKIPPED), 200, 10, true, true,
				false, false, false, false, false, true));
		assertEquals(NumbersEnd.LEFT_LEVEL,
				NumbersRules.endReason(TUNING, 200, 10, true, false, false, false, false, false, false, true));
		assertEquals(NumbersEnd.DIED,
				NumbersRules.endReason(TUNING, 200, 10, false, true, false, false, false, false, false, true));
		assertEquals(NumbersEnd.RETREATING,
				NumbersRules.endReason(TUNING, 200, 10, true, true, true, false, false, false, false, true));
		assertEquals(NumbersEnd.SEARCHING,
				NumbersRules.endReason(TUNING, 200, 10, true, true, false, true, false, false, false, true));
		assertEquals(NumbersEnd.GIVING_UP,
				NumbersRules.endReason(TUNING, 200, 10, true, true, false, false, true, false, false, true));
		assertEquals(NumbersEnd.VANILLA_ESCAPE,
				NumbersRules.endReason(TUNING, 200, 10, true, true, false, false, false, true, false, true));
		assertEquals(NumbersEnd.ATTACKING,
				NumbersRules.endReason(TUNING, 200, 10, true, true, false, false, false, false, true, true));
		assertEquals(NumbersEnd.NOT_OUTNUMBERED,
				NumbersRules.endReason(TUNING, 200, 10, true, true, false, false, false, false, false, false));
		assertEquals(NumbersEnd.TIMED_OUT,
				NumbersRules.endReason(TUNING, 200, 200, true, true, false, false, false, false, false, true));
		assertNull(NumbersRules.endReason(TUNING, 200, 199, true, true, false, false, false, false, false, true));

		assertTrue(NumbersRules.stopsNavigation(NumbersEnd.TIMED_OUT));
		assertTrue(NumbersRules.stopsNavigation(NumbersEnd.NOT_OUTNUMBERED));
		assertTrue(NumbersRules.stopsNavigation(NumbersEnd.ATTACKING));
		assertTrue(NumbersRules.stopsNavigation(NumbersEnd.DISABLED));
		assertFalse(NumbersRules.stopsNavigation(NumbersEnd.RETREATING));
		assertFalse(NumbersRules.stopsNavigation(NumbersEnd.SEARCHING));
		assertFalse(NumbersRules.stopsNavigation(NumbersEnd.DIED));
		assertFalse(NumbersRules.stopsNavigation(NumbersEnd.LEFT_LEVEL));
	}

	@Test
	void theTuningRejectsInvalidOptions() {
		assertThrows(IllegalArgumentException.class,
				() -> new NumbersTuning(true, 12, 2, 1, List.of(3, 2), 60, 10, 1.1, 100, 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new NumbersTuning(true, 12, 2, 1, List.of(2, 2), 60, 10, 1.1, 100, 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new NumbersTuning(true, 12, 2, 1, List.of(2), 60, 10, 1.1, 100, 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new NumbersTuning(true, 0, 2, 1, List.of(2, 3), 60, 10, 1.1, 100, 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new NumbersTuning(true, 12, -1, 1, List.of(2, 3), 60, 10, 1.1, 100, 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new NumbersTuning(true, 12, 2, 1, List.of(2, 3), 0, 10, 1.1, 100, 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new NumbersTuning(true, 12, 2, 1, List.of(2, 3), 60, 0, 1.1, 100, 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new NumbersTuning(true, 12, 2, 1, List.of(2, 3), 60, 10, 0.4, 100, 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new NumbersTuning(true, 12, 2, 1, List.of(2, 3), 60, 10, 1.1, -1, 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new NumbersTuning(true, 12, 2, 1, List.of(2, 3), 60, 10, 1.1, 100, 1, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new NumbersTuning(true, 12, 2, 1, List.of(2, 3), 60, 10, 1.1, 100, 20, 0, SKIPPED));
	}
}
