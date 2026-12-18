package io.github.zbvirus.smartmobs.reinforcements;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * The pure reinforcement rules: the alert level, with and without a leader, the leader of
 * any type, mixed groups with a leader and from a stage, skipped types, the chance and
 * cap at each step including the age scaling, animals needing no leader, and targeting only
 * with no target, validity and line of sight.
 */
class ReinforcementsRulesTest {
	private static final ReinforcementsTuning TUNING = tuning(0, 1);
	private static final ReinforcementsTuning DISABLED = new ReinforcementsTuning(false, 16, 0.75, 6, 0.9, 8, 1.0, 12, 0.5, 2, List.of(2, 3), 0.05, 0.30, 3, List.of("minecraft:wither", "minecraft:warden", "minecraft:zombified_piglin"), List.of(1, 3), 0, 1, 100);
	private static final UUID A = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID B = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private static final UUID C = UUID.fromString("00000000-0000-0000-0000-000000000003");

	private static ReinforcementsTuning tuning(long ageStep, int worldStage) {
		return new ReinforcementsTuning(true, 16, 0.75, 6, 0.9, 8, 1.0, 12, 0.5, 2, List.of(2, 3), 0.05, 0.30, 3, List.of("minecraft:wither", "minecraft:warden", "minecraft:zombified_piglin"), List.of(1, 3), ageStep, worldStage, 100);
	}

	private static AlertCandidate candidate(UUID id, boolean sameType, double distance) {
		return new AlertCandidate(id, sameType, false, distance * distance, true);
	}

	private static AlertCandidate skipped(UUID id, boolean sameType, double distance) {
		return new AlertCandidate(id, sameType, true, distance * distance, true);
	}

	private static AlertCandidate animalCandidate(UUID id, boolean sameType, double distance) {
		return new AlertCandidate(id, sameType, false, distance * distance, false);
	}

	private static LeaderCandidate leader(UUID id, boolean leader, boolean alive, double distance) {
		return new LeaderCandidate(id, leader, alive, distance * distance);
	}

	@Test
	void levelOneDoesNothingAndLevelTwoIsTheBaseStep() {
		assertEquals(0, ReinforcementsRules.alertLevelForHit(1, "minecraft:zombie", true, false, TUNING));
		assertEquals(2, ReinforcementsRules.alertLevelForHit(2, "minecraft:zombie", true, false, TUNING));
		assertEquals(3, ReinforcementsRules.alertLevelForHit(3, "minecraft:zombie", true, false, TUNING));
		assertEquals(4, ReinforcementsRules.alertLevelForHit(4, "minecraft:zombie", true, false, TUNING));
		assertFalse(ReinforcementsRules.mayAlert(0, TUNING), "nothing at level 1");
		assertEquals(0, ReinforcementsRules.alertLevelForHit(3, "minecraft:wither", true, false, TUNING),
				"a skipped type never alerts others");
		assertEquals(0, ReinforcementsRules.alertLevelForHit(3, "minecraft:warden", true, false, TUNING));
		assertEquals(0, ReinforcementsRules.alertLevelForHit(3, "minecraft:zombified_piglin", true, false, TUNING));
		assertEquals(0, ReinforcementsRules.alertLevelForHit(3, "minecraft:zombie", true, false, DISABLED));
		assertFalse(ReinforcementsRules.mayAlert(3, DISABLED));
	}

	@Test
	void theStepsFollowTheConfiguredLevels() {
		ReinforcementsTuning later = new ReinforcementsTuning(true, 16, 0.75, 6, 0.9, 8, 1.0, 12, 0.5, 2, List.of(3, 4), 0.05, 0.30, 3, List.of(), List.of(2, 4), 0, 1, 100);

		assertEquals(0, ReinforcementsRules.alertLevelForHit(2, "minecraft:zombie", true, false, later));
		assertEquals(3, ReinforcementsRules.alertLevelForHit(3, "minecraft:zombie", true, false, later));
		assertEquals(4, ReinforcementsRules.alertLevelForHit(4, "minecraft:zombie", true, false, later));
		assertEquals(0, ReinforcementsRules.alertLevelForHit(1, "minecraft:cow", false, true, later),
				"animals use the first entry of fleeLevels");
		assertEquals(2, ReinforcementsRules.alertLevelForHit(2, "minecraft:cow", false, true, later));
		assertEquals(4, ReinforcementsRules.alertLevelForHit(4, "minecraft:cow", false, true, later));
	}

	@Test
	void animalsNeedNoLeaderAndAlertFromTheLevelWhereFleeStarts() {
		assertEquals(1, ReinforcementsRules.alertLevelForHit(1, "minecraft:cow", false, true, TUNING),
				"animals alert from the first entry of fleeLevels, which is 1 here");
		assertEquals(3, ReinforcementsRules.alertLevelForHit(3, "minecraft:cow", false, true, TUNING));
		assertTrue(ReinforcementsRules.mayAlert(1, TUNING), "a herd alarm needs no leader");
		assertTrue(ReinforcementsRules.mayAlert(1, DISABLED) == false, "a disabled mechanic never alerts");
	}

	@Test
	void aMonsterAlertRunsWithoutALeaderAndWithAnyTypesLeaderInTheRadius() {
		assertTrue(ReinforcementsRules.mayAlert(2, TUNING), "a monster alert no longer requires a leader");
		assertTrue(ReinforcementsRules.hasLeader(false, List.of(leader(A, true, true, 16)), TUNING),
				"a leader at exactly the radius counts");
		assertFalse(ReinforcementsRules.hasLeader(false, List.of(leader(A, true, true, 16.1)), TUNING),
				"a leader just beyond the radius does not count");
		assertFalse(ReinforcementsRules.hasLeader(false, List.of(leader(A, true, false, 1)), TUNING),
				"a dead leader does not count");
		assertFalse(ReinforcementsRules.hasLeader(false, List.of(leader(A, false, true, 1)), TUNING),
				"an ordinary mob does not count as a leader");
		assertTrue(ReinforcementsRules.hasLeader(true, List.of(), TUNING), "the victim may be the leader");
	}

	@Test
	void theNearestLivingLeaderOfAnyTypeIsFoundForTheSound() {
		LeaderCandidate far = leader(A, true, true, 10);
		LeaderCandidate near = leader(B, true, true, 2);
		LeaderCandidate dead = leader(C, true, false, 1);

		assertEquals(B, ReinforcementsRules.nearestLeader(List.of(far, dead, near), TUNING).id());
		assertEquals(null, ReinforcementsRules.nearestLeader(List.of(leader(A, true, false, 1)), TUNING));
	}

	@Test
	void onlySameTypeMobsInsideTheRadiusAreEligibleWithoutALeader() {
		List<AlertCandidate> candidates = List.of(candidate(A, true, 3), candidate(B, true, 17),
				candidate(C, false, 1));

		List<AlertCandidate> chosen = ReinforcementsRules.chooseResponders(candidates, 2, true, false, false, TUNING,
				fixed(0.0));

		assertEquals(List.of(A), chosen.stream().map(AlertCandidate::id).toList());
		assertEquals(List.of(candidate(A, true, 16)),
				ReinforcementsRules.chooseResponders(List.of(candidate(A, true, 16)), 2, true, false, false, TUNING,
						fixed(0.0)),
				"a mob at exactly the radius is eligible");
		assertTrue(ReinforcementsRules.chooseResponders(List.of(candidate(A, true, 16.01)), 2, true, false, false, TUNING,
				fixed(0.0)).isEmpty(), "a mob just beyond the radius is not");
	}

	@Test
	void withoutALeaderTheChanceAndCapAreTheNoLeaderValues() {
		List<AlertCandidate> candidates = List.of(candidate(A, true, 1), candidate(B, true, 2), candidate(C, true, 3));

		assertTrue(ReinforcementsRules.chooseResponders(candidates, 2, true, false, false, TUNING, fixed(0.5)).isEmpty(),
				"a roll at the no-leader chance 0.5 fails");
		List<AlertCandidate> chosen = ReinforcementsRules.chooseResponders(candidates, 2, true, false, false, TUNING,
				fixed(0.0, 0.49, 0.0));
		assertEquals(List.of(A, B), chosen.stream().map(AlertCandidate::id).toList(),
				"the no-leader cap is 2 even when every roll passes");
	}

	@Test
	void withALeaderTheChanceAndCapAreTheLeaderValuesAndScaleWithAge() {
		List<AlertCandidate> candidates = List.of(candidate(A, true, 1), candidate(B, true, 2), candidate(C, true, 3),
				candidate(UUID.fromString("00000000-0000-0000-0000-000000000004"), true, 4),
				candidate(UUID.fromString("00000000-0000-0000-0000-000000000005"), true, 5),
				candidate(UUID.fromString("00000000-0000-0000-0000-000000000006"), true, 6),
				candidate(UUID.fromString("00000000-0000-0000-0000-000000000007"), true, 7),
				candidate(UUID.fromString("00000000-0000-0000-0000-000000000008"), true, 8));

		assertTrue(ReinforcementsRules.chooseResponders(candidates, 2, true, true, false, TUNING, fixed(0.75)).isEmpty(),
				"a roll at the base chance 0.75 fails");
		assertEquals(6, ReinforcementsRules.chooseResponders(candidates, 2, true, true, false, TUNING, fixed(0.0)).size(),
				"the base cap is 6");
		assertEquals(8, ReinforcementsRules.chooseResponders(candidates, 3, true, true, false, TUNING, fixed(0.0)).size(),
				"the higher cap is 8 at age step 0");

		ReinforcementsTuning aged = tuning(11, 4);
		assertEquals(1.0, aged.chanceFor(3));
		assertEquals(12, aged.maxFor(3));
		assertEquals(10, tuning(7, 4).maxFor(3));
		assertEquals(0.95, tuning(7, 4).chanceFor(3), 1.0e-9);
		assertEquals(8, tuning(3, 4).maxFor(3));
		assertEquals(0.9, tuning(3, 4).chanceFor(3), 1.0e-9);
		// At level 2 the base chance and cap do not grow.
		assertEquals(0.75, aged.chanceFor(2));
		assertEquals(6, aged.maxFor(2));
	}

	@Test
	void skippedTypesAreNeverAlertedEvenInAMixedGroup() {
		List<AlertCandidate> candidates = List.of(candidate(A, true, 1), skipped(B, true, 2), skipped(C, false, 3));

		List<AlertCandidate> chosen = ReinforcementsRules.chooseResponders(candidates, 3, true, true, true, tuning(11, 4),
				fixed(0.0));
		assertEquals(List.of(A), chosen.stream().map(AlertCandidate::id).toList());
	}

	@Test
	void mixedGroupsNeedALeaderAndAWorldStageAtOrAboveTheConfiguredStage() {
		List<AlertCandidate> candidates = List.of(candidate(A, true, 1), candidate(B, false, 2));

		List<AlertCandidate> beforeStageWithLeader = ReinforcementsRules.chooseResponders(candidates, 2, true, true, false,
				TUNING, fixed(0.0));
		assertEquals(List.of(A), beforeStageWithLeader.stream().map(AlertCandidate::id).toList(),
				"before the stage a leader alerts only the same type");

		List<AlertCandidate> atStageWithLeader = ReinforcementsRules.chooseResponders(candidates, 2, true, true, true,
				tuning(2, 3), fixed(0.0));
		assertEquals(List.of(A, B), atStageWithLeader.stream().map(AlertCandidate::id).toList(),
				"from the stage a leader alerts every type");

		List<AlertCandidate> atStageWithoutLeader = ReinforcementsRules.chooseResponders(candidates, 2, true, false, true,
				tuning(2, 3), fixed(0.0));
		assertEquals(List.of(A), atStageWithoutLeader.stream().map(AlertCandidate::id).toList(),
				"mixed groups always need a leader");

		List<AlertCandidate> animal = ReinforcementsRules.chooseResponders(candidates, 1, false, true, true, tuning(2, 3),
				fixed(0.0));
		assertEquals(List.of(A), animal.stream().map(AlertCandidate::id).toList(), "animals stay same-type");
	}

	@Test
	void aMonsterAlertOnlyConsidersMonstersEvenInAMixedGroup() {
		List<AlertCandidate> candidates = List.of(candidate(A, true, 1), animalCandidate(B, false, 2),
				animalCandidate(C, true, 3));

		List<AlertCandidate> chosen = ReinforcementsRules.chooseResponders(candidates, 3, true, true, true, tuning(2, 3),
				fixed(0.0));

		assertEquals(List.of(A), chosen.stream().map(AlertCandidate::id).toList(),
				"a monster alert must not alert animals even with a leader and mixed groups active");

		List<AlertCandidate> animals = List.of(animalCandidate(A, true, 1), animalCandidate(B, false, 2));
		List<AlertCandidate> animalChosen = ReinforcementsRules.chooseResponders(animals, 1, false, true, true,
				tuning(2, 3), fixed(0.0));
		assertEquals(List.of(A), animalChosen.stream().map(AlertCandidate::id).toList(),
				"the animal alert path still alerts same-type animals");
	}

	@Test
	void theMixedGroupsStageFollowsTheConfig() {
		assertFalse(tuning(0, 1).mixedGroupsActive());
		assertFalse(tuning(1, 2).mixedGroupsActive());
		assertTrue(tuning(2, 3).mixedGroupsActive());
		assertTrue(tuning(3, 4).mixedGroupsActive());
		assertTrue(tuning(0, 4).mixedGroupsActive(), "world stage 4 is past the default stage 3");
		assertFalse(new ReinforcementsTuning(true, 16, 0.75, 6, 0.9, 8, 1.0, 12, 0.5, 2, List.of(2, 3), 0.05, 0.30, 4, List.of(), List.of(1, 3), 0, 3, 100).mixedGroupsActive(), "the configured stage 4 waits for stage 4");
	}

	@Test
	void anAlertedMonsterTargetsAtOnceOnlyWithNoTargetValidityAndSight() {
		assertTrue(ReinforcementsRules.targetsOnAlert(false, true, true));
		assertFalse(ReinforcementsRules.targetsOnAlert(true, true, true), "a mob with a target only remembers");
		assertFalse(ReinforcementsRules.targetsOnAlert(false, false, true), "an invalid attacker is not targeted");
		assertFalse(ReinforcementsRules.targetsOnAlert(false, true, false), "line of sight is required to target");
	}


	@Test
	void theLeaderAlertCooldownGateBlocksUntilItsEnd() {
		long nextAllowed = ReinforcementsRules.nextLeaderAlertTime(100, 100);

		assertEquals(200, nextAllowed);
		assertTrue(ReinforcementsRules.leaderMayAlert(100, 100), "the leader may alert at its allowed time");
		assertFalse(ReinforcementsRules.leaderMayAlert(199, nextAllowed),
				"the leader may not alert one tick before the cooldown ends");
		assertTrue(ReinforcementsRules.leaderMayAlert(200, nextAllowed), "the cooldown ends at the stored time");
		assertTrue(ReinforcementsRules.leaderMayAlert(201, nextAllowed));
		assertFalse(ReinforcementsRules.leaderMayAlert(100, nextAllowed), "a hit inside the cooldown alerts nobody");
	}

	@Test
	void tuningRejectsALeaderAlertCooldownOutsideItsRange() {
		assertThrows(IllegalArgumentException.class, () -> new ReinforcementsTuning(true, 16, 0.75, 6, 0.9, 8, 1.0,
				12, 0.5, 2, List.of(2, 3), 0.05, 0.30, 3, List.of(), List.of(1, 3), 0, 1, 0));
		assertThrows(IllegalArgumentException.class, () -> new ReinforcementsTuning(true, 16, 0.75, 6, 0.9, 8, 1.0,
				12, 0.5, 2, List.of(2, 3), 0.05, 0.30, 3, List.of(), List.of(1, 3), 0, 1, 1201));
	}

	/** A random that keeps the candidate order and returns the given rolls in order. */
	private static Random fixed(double... rolls) {
		return new FixedRandom(rolls);
	}

	private static final class FixedRandom extends Random {
		private final double[] rolls;
		private int index;

		FixedRandom(double[] rolls) {
			this.rolls = rolls;
		}

		@Override
		public int nextInt(int bound) {
			return bound - 1;
		}

		@Override
		public double nextDouble() {
			return rolls[index++ % rolls.length];
		}
	}
}
