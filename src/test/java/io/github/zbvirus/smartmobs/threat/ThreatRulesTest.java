package io.github.zbvirus.smartmobs.threat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The pure threat-assessment rules: the strength scores, the decision boundaries, the
 * ally rule and cap, the level bonus and level gate, skipped types, start and end
 * conditions, cooldown and option validation. No Minecraft class is involved.
 */
class ThreatRulesTest {
	private static final List<String> SKIPPED = List.of("minecraft:wither", "minecraft:warden",
			"minecraft:zombified_piglin");
	private static final ThreatTuning TUNING = new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16,
			List.of(3, 4), 20, 16, SKIPPED);

	@Test
	void armourWeaponAndHealthFeedTheOpponentScore() {
		assertEquals(1.0, ThreatRules.weaponScore(ThreatWeaponKind.MELEE));
		assertEquals(0.6, ThreatRules.weaponScore(ThreatWeaponKind.RANGED));
		assertEquals(0.2, ThreatRules.weaponScore(ThreatWeaponKind.OTHER));

		// Full 20 armour points weigh 20 / 20 * 0.5 = 0.5; a sword adds 1.0; full health adds 0.
		assertEquals(1.5, ThreatRules.opponentStrength(20, ThreatWeaponKind.MELEE, 1.0, TUNING), 1.0e-9);
		// No armour, any other item, full health.
		assertEquals(0.2, ThreatRules.opponentStrength(0, ThreatWeaponKind.OTHER, 1.0, TUNING), 1.0e-9);
		// Half health adds (1 - 0.5) * 0.5 = 0.25.
		assertEquals(0.45, ThreatRules.opponentStrength(0, ThreatWeaponKind.OTHER, 0.5, TUNING), 1.0e-9);
		// A ranged weapon scores 0.6, and 10 armour points add 0.25.
		assertEquals(0.85, ThreatRules.opponentStrength(10, ThreatWeaponKind.RANGED, 1.0, TUNING), 1.0e-9);

		ThreatTuning heavyArmour = new ThreatTuning(true, 1.0, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16,
				List.of(3, 4), 20, 16, SKIPPED);
		assertEquals(2.0, ThreatRules.opponentStrength(20, ThreatWeaponKind.MELEE, 1.0, heavyArmour), 1.0e-9);
	}

	@Test
	void ownHealthAndNearbyAlliesAreCappedAtSix() {
		assertEquals(1.0, ThreatRules.ownStrength(0, 1.0, TUNING), 1.0e-9);
		assertEquals(2.0, ThreatRules.ownStrength(2, 1.0, TUNING), 1.0e-9);
		assertEquals(4.0, ThreatRules.ownStrength(6, 1.0, TUNING), 1.0e-9);
		assertEquals(4.0, ThreatRules.ownStrength(7, 1.0, TUNING), 1.0e-9, "allies past six do not count");
		assertEquals(4.0, ThreatRules.ownStrength(100, 1.0, TUNING), 1.0e-9, "allies past six do not count");
		assertEquals(0.75, ThreatRules.ownStrength(0, 0.5, TUNING), 1.0e-9);
		assertEquals(0.5, ThreatRules.ownStrength(0, 0.0, TUNING), 1.0e-9);

		ThreatTuning heavyAlly = new ThreatTuning(true, 0.5, 1.0, 1.0, 40, 60, 10, 100, 12, 12, 16,
				List.of(3, 4), 20, 16, SKIPPED);
		assertEquals(7.0, ThreatRules.ownStrength(6, 1.0, heavyAlly), 1.0e-9);
	}

	@Test
	void theDecisionBoundariesAreEqualIsAttackTheMarginIsWaitAndAboveItIsBackOff() {
		// Equal strengths give a margin of 0: not a wait.
		assertEquals(ThreatDecision.ATTACK, ThreatRules.decide(1.0, 1.0, 3, TUNING));
		// A negative margin also attacks.
		assertEquals(ThreatDecision.ATTACK, ThreatRules.decide(0.9, 1.0, 3, TUNING));
		// A margin just above zero is a wait.
		assertEquals(ThreatDecision.WAIT, ThreatRules.decide(1.1, 1.0, 3, TUNING));
		// Exactly at the back-off margin is still a wait.
		assertEquals(1.0, ThreatRules.margin(2.0, 1.0, 3, TUNING), 1.0e-9);
		assertEquals(ThreatDecision.WAIT, ThreatRules.decide(2.0, 1.0, 3, TUNING));
		// Strictly above the margin backs off.
		assertEquals(ThreatDecision.BACK_OFF, ThreatRules.decide(2.1, 1.0, 3, TUNING));

		ThreatTuning smallMargin = new ThreatTuning(true, 0.5, 0.5, 0.5, 40, 60, 10, 100, 12, 12, 16,
				List.of(3, 4), 20, 16, SKIPPED);
		assertEquals(ThreatDecision.WAIT, ThreatRules.decide(1.5, 1.0, 3, smallMargin), "margin 0.5 is the boundary");
		assertEquals(ThreatDecision.BACK_OFF, ThreatRules.decide(1.51, 1.0, 3, smallMargin));
	}

	@Test
	void theLevelBonusAppliesFromTheSecondStepAndBelowTheFirstStepNothingHappens() {
		// Opponent 1.5, own 1.0: margin 0.5 at level 3; at level 4 the 0.5 bonus makes it exactly 1.0.
		assertEquals(0.0, ThreatRules.levelBonus(2, TUNING), 1.0e-9);
		assertEquals(0.0, ThreatRules.levelBonus(3, TUNING), 1.0e-9);
		assertEquals(0.5, ThreatRules.levelBonus(4, TUNING), 1.0e-9);
		assertEquals(0.5, ThreatRules.margin(1.5, 1.0, 3, TUNING), 1.0e-9);
		assertEquals(1.0, ThreatRules.margin(1.5, 1.0, 4, TUNING), 1.0e-9);
		assertEquals(ThreatDecision.WAIT, ThreatRules.decide(1.5, 1.0, 4, TUNING),
				"exactly at the back-off margin at level 4 is still a wait");
		assertEquals(ThreatDecision.BACK_OFF, ThreatRules.decide(1.6, 1.0, 4, TUNING));

		// Below the first step the monster always attacks, however strong the opponent.
		assertEquals(ThreatDecision.ATTACK, ThreatRules.decide(10.0, 0.0, 1, TUNING));
		assertEquals(ThreatDecision.ATTACK, ThreatRules.decide(10.0, 0.0, 2, TUNING));

		ThreatTuning custom = new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16,
				List.of(2, 4), 20, 16, SKIPPED);
		assertEquals(0.0, ThreatRules.levelBonus(3, custom), 1.0e-9, "level 3 is below the second step of [2, 4]");
		assertEquals(0.5, ThreatRules.levelBonus(4, custom), 1.0e-9);

		ThreatTuning off = new ThreatTuning(false, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16,
				List.of(3, 4), 20, 16, SKIPPED);
		assertEquals(ThreatDecision.ATTACK, ThreatRules.decide(10.0, 0.0, 4, off));
	}

	@Test
	void anotherMonsterTypeCountsAsAnAllyOnlyFromTheSecondStepAndSkippedTypesNeverDo() {
		assertTrue(ThreatRules.countsAsAlly("minecraft:zombie", "minecraft:zombie", 3, TUNING));
		assertTrue(ThreatRules.countsAsAlly("minecraft:zombie", "minecraft:zombie", 4, TUNING));
		assertFalse(ThreatRules.countsAsAlly("minecraft:zombie", "minecraft:skeleton", 3, TUNING));
		assertTrue(ThreatRules.countsAsAlly("minecraft:zombie", "minecraft:skeleton", 4, TUNING));
		assertTrue(ThreatRules.countsAsAlly("minecraft:zombie", "modid:custom/monster", 4, TUNING));

		assertFalse(ThreatRules.countsAsAlly("minecraft:zombie", "minecraft:zombified_piglin", 4, TUNING));
		assertFalse(ThreatRules.countsAsAlly("minecraft:zombie", "minecraft:wither", 4, TUNING));
		assertFalse(ThreatRules.countsAsAlly("minecraft:zombie", "minecraft:warden", 4, TUNING));
		assertFalse(ThreatRules.countsAsAlly("minecraft:zombie", "minecraft:zombie", 4,
				new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(3, 4), 20, 16,
						List.of("minecraft:zombie"))),
				"a skipped type never counts even against itself");
	}

	@Test
	void aMonsterAtLevelTwoOrASkippedTypeNeverStarts() {
		assertFalse(ThreatRules.canStart(TUNING, 2, "minecraft:zombie", false, false, false, false, false, false, false,
				true, true, 4.0, 100, 0));
		assertTrue(ThreatRules.canStart(TUNING, 3, "minecraft:zombie", false, false, false, false, false, false, false,
				true, true, 4.0, 100, 0));
		assertFalse(ThreatRules.canStart(TUNING, 3, "minecraft:wither", false, false, false, false, false, false, false,
				true, true, 4.0, 100, 0));
		assertFalse(ThreatRules.canStart(TUNING, 3, "minecraft:warden", false, false, false, false, false, false, false,
				true, true, 4.0, 100, 0));
		assertFalse(ThreatRules.canStart(TUNING, 4, "minecraft:zombified_piglin", false, false, false, false, false, false,
				false, true, true, 4.0, 100, 0));

		ThreatTuning off = new ThreatTuning(false, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16,
				List.of(3, 4), 20, 16, SKIPPED);
		assertFalse(ThreatRules.canStart(off, 4, "minecraft:zombie", false, false, false, false, false, false, false,
				true, true, 4.0, 100, 0));
	}

	@Test
	void aStartNeedsATargetInSightInRangeNoOtherBehaviourAndAPassedCooldown() {
		assertTrue(ThreatRules.canStart(TUNING, 3, "minecraft:zombie", false, false, false, false, false, false, false,
				true, true, 12.0, 100, 0), "the assess radius is inclusive");
		assertFalse(ThreatRules.canStart(TUNING, 3, "minecraft:zombie", false, false, false, false, false, false, false,
				true, true, 12.01, 100, 0), "a target farther than the assess radius is not assessed");
		assertFalse(ThreatRules.canStart(TUNING, 3, "minecraft:zombie", false, false, false, false, false, false, false,
				false, true, 4.0, 100, 0), "no target");
		assertFalse(ThreatRules.canStart(TUNING, 3, "minecraft:zombie", false, false, false, false, false, false, false,
				true, false, 4.0, 100, 0), "target not visible");
		assertFalse(ThreatRules.canStart(TUNING, 3, "minecraft:zombie", true, false, false, false, false, false, false,
				true, true, 4.0, 100, 0), "already active");
		assertFalse(ThreatRules.canStart(TUNING, 3, "minecraft:zombie", false, true, false, false, false, false, false,
				true, true, 4.0, 100, 0), "retreating");
		assertFalse(ThreatRules.canStart(TUNING, 3, "minecraft:zombie", false, false, true, false, false, false, false,
				true, true, 4.0, 100, 0), "searching");
		assertFalse(ThreatRules.canStart(TUNING, 3, "minecraft:zombie", false, false, false, true, false, false, false,
				true, true, 4.0, 100, 0), "patrolling");
		assertFalse(ThreatRules.canStart(TUNING, 3, "minecraft:zombie", false, false, false, false, true, false, false,
				true, true, 4.0, 100, 0), "backing off from numbers");
		assertFalse(ThreatRules.canStart(TUNING, 3, "minecraft:zombie", false, false, false, false, false, true, false,
				true, true, 4.0, 100, 0), "in a giving-up cooldown");
		assertFalse(ThreatRules.canStart(TUNING, 3, "minecraft:zombie", false, false, false, false, false, false, true,
				true, true, 4.0, 100, 0), "a vanilla escape goal");
		assertFalse(ThreatRules.canStart(TUNING, 3, "minecraft:zombie", false, false, false, false, false, false, false,
				true, true, 4.0, 99, 100), "inside the cooldown");
		assertTrue(ThreatRules.canStart(TUNING, 3, "minecraft:zombie", false, false, false, false, false, false, false,
				true, true, 4.0, 100, 100), "at the cooldown end");
	}

	@Test
	void theBackoffPointLiesOnTheRayAwayFromTheOpponentAtTheDistance() {
		ThreatRules.Destination destination = ThreatRules.destination(10, 5, 7, 9, 10);
		assertEquals(13.0, destination.x(), 1.0e-9);
		assertEquals(1.0, destination.z(), 1.0e-9);
		assertEquals(10.0, Math.hypot(destination.x() - 7, destination.z() - 9), 1.0e-9);

		ThreatRules.Destination further = ThreatRules.destination(15, 0, 0, 0, 10);
		assertEquals(16.0, further.x(), 1.0e-9);
		assertEquals(0.0, further.z(), 1.0e-9);

		ThreatRules.Destination atDistance = ThreatRules.destination(10, 0, 0, 0, 10);
		assertEquals(11.0, atDistance.x(), 1.0e-9, "at the distance the point is one block further away");

		ThreatRules.Destination coincident = ThreatRules.destination(4, 4, 4, 4, 10);
		assertEquals(14.0, coincident.x(), 1.0e-9, "a coincident opponent falls back to +X");
		assertEquals(4.0, coincident.z(), 1.0e-9);
	}

	@Test
	void hesitationEndsEarlyOnTheListedConditionsAndOtherwiseLastsItsDuration() {
		assertNull(hesitation(TUNING, 200, 199, true, true, false, true, false, 4.0, ThreatDecision.WAIT));
		assertEquals(ThreatEnd.DISABLED, hesitation(
				new ThreatTuning(false, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED),
				200, 10, true, true, false, true, false, 4.0, ThreatDecision.WAIT));
		assertEquals(ThreatEnd.LEFT_LEVEL, hesitation(TUNING, 200, 10, true, false, false, true, false, 4.0,
				ThreatDecision.WAIT));
		assertEquals(ThreatEnd.DIED, hesitation(TUNING, 200, 10, false, true, false, true, false, 4.0,
				ThreatDecision.WAIT));
		assertEquals(ThreatEnd.SKIPPED, hesitation(TUNING, 200, 10, true, true, true, true, false, 4.0,
				ThreatDecision.WAIT));
		assertEquals(ThreatEnd.OPPONENT_GONE, hesitation(TUNING, 200, 10, true, true, false, false, false, 4.0,
				ThreatDecision.WAIT));
		assertEquals(ThreatEnd.ATTACKING, hesitation(TUNING, 200, 10, true, true, false, true, true, 4.0,
				ThreatDecision.WAIT));
		assertEquals(ThreatEnd.RETREATING, ThreatRules.hesitationEndReason(TUNING, 200, 10, true, true, false, true,
				false, 4.0, ThreatDecision.WAIT, true, false, false, false, false, false));
		assertEquals(ThreatEnd.SEARCHING, ThreatRules.hesitationEndReason(TUNING, 200, 10, true, true, false, true,
				false, 4.0, ThreatDecision.WAIT, false, true, false, false, false, false));
		assertEquals(ThreatEnd.PATROLLING, ThreatRules.hesitationEndReason(TUNING, 200, 10, true, true, false, true,
				false, 4.0, ThreatDecision.WAIT, false, false, true, false, false, false));
		assertEquals(ThreatEnd.NUMBERS_BACKOFF, ThreatRules.hesitationEndReason(TUNING, 200, 10, true, true, false, true,
				false, 4.0, ThreatDecision.WAIT, false, false, false, true, false, false));
		assertEquals(ThreatEnd.GIVING_UP, ThreatRules.hesitationEndReason(TUNING, 200, 10, true, true, false, true,
				false, 4.0, ThreatDecision.WAIT, false, false, false, false, true, false));
		assertEquals(ThreatEnd.VANILLA_ESCAPE, ThreatRules.hesitationEndReason(TUNING, 200, 10, true, true, false, true,
				false, 4.0, ThreatDecision.WAIT, false, false, false, false, false, true));
		assertEquals(ThreatEnd.OUT_OF_RANGE, hesitation(TUNING, 200, 10, true, true, false, true, false, 12.01,
				ThreatDecision.WAIT));
		assertEquals(ThreatEnd.NO_LONGER_WAIT, hesitation(TUNING, 200, 10, true, true, false, true, false, 4.0,
				ThreatDecision.ATTACK));
		assertEquals(ThreatEnd.NO_LONGER_WAIT, hesitation(TUNING, 200, 10, true, true, false, true, false, 4.0,
				ThreatDecision.BACK_OFF));
		assertEquals(ThreatEnd.TIMED_OUT, hesitation(TUNING, 200, 200, true, true, false, true, false, 4.0,
				ThreatDecision.WAIT));
	}

	@Test
	void backoffEndsOnTakeoverATargetLossOfOpponentOrItsDuration() {
		assertNull(ThreatRules.backoffEndReason(TUNING, 200, 199, true, true, false, true, false, false, false, false,
				false, false, false));
		assertEquals(ThreatEnd.DISABLED, ThreatRules.backoffEndReason(
				new ThreatTuning(false, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED),
				200, 10, true, true, false, true, false, false, false, false, false, false, false));
		assertEquals(ThreatEnd.LEFT_LEVEL, ThreatRules.backoffEndReason(TUNING, 200, 10, true, false, false, true, false,
				false, false, false, false, false, false));
		assertEquals(ThreatEnd.DIED, ThreatRules.backoffEndReason(TUNING, 200, 10, false, true, false, true, false, false,
				false, false, false, false, false));
		assertEquals(ThreatEnd.SKIPPED, ThreatRules.backoffEndReason(TUNING, 200, 10, true, true, true, true, false, false,
				false, false, false, false, false));
		assertEquals(ThreatEnd.OPPONENT_GONE, ThreatRules.backoffEndReason(TUNING, 200, 10, true, true, false, false, false,
				false, false, false, false, false, false));
		assertEquals(ThreatEnd.ATTACKING, ThreatRules.backoffEndReason(TUNING, 200, 10, true, true, false, true, true, false,
				false, false, false, false, false));
		assertEquals(ThreatEnd.RETREATING, ThreatRules.backoffEndReason(TUNING, 200, 10, true, true, false, true, false,
				true, false, false, false, false, false));
		assertEquals(ThreatEnd.SEARCHING, ThreatRules.backoffEndReason(TUNING, 200, 10, true, true, false, true, false, false,
				true, false, false, false, false));
		assertEquals(ThreatEnd.PATROLLING, ThreatRules.backoffEndReason(TUNING, 200, 10, true, true, false, true, false, false,
				false, true, false, false, false));
		assertEquals(ThreatEnd.NUMBERS_BACKOFF, ThreatRules.backoffEndReason(TUNING, 200, 10, true, true, false, true, false,
				false, false, false, true, false, false));
		assertEquals(ThreatEnd.GIVING_UP, ThreatRules.backoffEndReason(TUNING, 200, 10, true, true, false, true, false, false,
				false, false, false, true, false));
		assertEquals(ThreatEnd.VANILLA_ESCAPE, ThreatRules.backoffEndReason(TUNING, 200, 10, true, true, false, true, false,
				false, false, false, false, false, true));
		assertEquals(ThreatEnd.TIMED_OUT, ThreatRules.backoffEndReason(TUNING, 200, 200, true, true, false, true, false,
				false, false, false, false, false, false));
	}

	@Test
	void onlyATimedOutBackoffStartsTheCooldownAndNavigationStopsOnlyForOwningEnds() {
		assertTrue(ThreatRules.startsCooldown(ThreatMode.BACK_OFF, ThreatEnd.TIMED_OUT));
		assertFalse(ThreatRules.startsCooldown(ThreatMode.HESITATE, ThreatEnd.TIMED_OUT));
		assertFalse(ThreatRules.startsCooldown(ThreatMode.BACK_OFF, ThreatEnd.ATTACKING));
		assertFalse(ThreatRules.startsCooldown(ThreatMode.BACK_OFF, ThreatEnd.OPPONENT_GONE));
		assertEquals(1100, ThreatRules.cooldownEnd(1000, TUNING));

		assertTrue(ThreatRules.stopsNavigation(ThreatEnd.DISABLED));
		assertTrue(ThreatRules.stopsNavigation(ThreatEnd.SKIPPED));
		assertTrue(ThreatRules.stopsNavigation(ThreatEnd.OPPONENT_GONE));
		assertTrue(ThreatRules.stopsNavigation(ThreatEnd.ATTACKING));
		assertTrue(ThreatRules.stopsNavigation(ThreatEnd.OUT_OF_RANGE));
		assertTrue(ThreatRules.stopsNavigation(ThreatEnd.NO_LONGER_WAIT));
		assertTrue(ThreatRules.stopsNavigation(ThreatEnd.TIMED_OUT));
		assertFalse(ThreatRules.stopsNavigation(ThreatEnd.RETREATING));
		assertFalse(ThreatRules.stopsNavigation(ThreatEnd.SEARCHING));
		assertFalse(ThreatRules.stopsNavigation(ThreatEnd.PATROLLING));
		assertFalse(ThreatRules.stopsNavigation(ThreatEnd.NUMBERS_BACKOFF));
		assertFalse(ThreatRules.stopsNavigation(ThreatEnd.GIVING_UP));
		assertFalse(ThreatRules.stopsNavigation(ThreatEnd.VANILLA_ESCAPE));
		assertFalse(ThreatRules.stopsNavigation(ThreatEnd.DIED));
		assertFalse(ThreatRules.stopsNavigation(ThreatEnd.LEFT_LEVEL));
	}

	@Test
	void theTuningRejectsInvalidOptions() {
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(4, 3), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(3, 3), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(3), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(0, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(3, 5), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, -0.1, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 2.1, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, -0.1, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 2.1, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, -0.1, 40, 60, 10, 100, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 10.1, 40, 60, 10, 100, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 0, 60, 10, 100, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 1201, 60, 10, 100, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 0, 10, 100, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 1201, 10, 100, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 0, 100, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 65, 100, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, -1, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 1201, 12, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 0, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 65, 12, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 0, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 65, 16, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 0, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 65, List.of(3, 4), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(3, 4), 1, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(3, 4), 201, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(3, 4), 20, 0, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatTuning(true, 0.5, 0.5, 1.0, 40, 60, 10, 100, 12, 12, 16, List.of(3, 4), 20, 129, SKIPPED));
	}

	private static ThreatEnd hesitation(ThreatTuning tuning, long endTime, long now, boolean mobAlive, boolean inLevel,
			boolean skipped, boolean opponentAlive, boolean hasTarget, double opponentDistance,
			ThreatDecision redecision) {
		return ThreatRules.hesitationEndReason(tuning, endTime, now, mobAlive, inLevel, skipped, opponentAlive, hasTarget,
				opponentDistance, redecision, false, false, false, false, false, false);
	}
}
