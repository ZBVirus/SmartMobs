package io.github.zbvirus.smartmobs.reinforcements;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * The pure reinforcement rules: the alert level, the leader requirement, the leader being
 * the victim, same type, radius, chance and cap, the higher step, animals needing no
 * leader, and targeting only with no target, validity and line of sight.
 */
class ReinforcementsRulesTest {
	private static final ReinforcementsTuning TUNING = new ReinforcementsTuning(true, 16, 0.75, 6, 0.9, 8,
			List.of(2, 3), 0.1, 40, List.of("minecraft:wither", "minecraft:warden"), List.of(1, 3));
	private static final ReinforcementsTuning DISABLED = new ReinforcementsTuning(false, 16, 0.75, 6, 0.9, 8,
			List.of(2, 3), 0.1, 40, List.of(), List.of(1, 3));
	private static final UUID A = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID B = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private static final UUID C = UUID.fromString("00000000-0000-0000-0000-000000000003");

	private static AlertCandidate candidate(UUID id, boolean sameType, double distance) {
		return new AlertCandidate(id, sameType, distance * distance);
	}

	private static LeaderCandidate leader(UUID id, boolean sameType, boolean leader, boolean alive, double distance) {
		return new LeaderCandidate(id, sameType, leader, alive, distance * distance);
	}

	@Test
	void levelOneDoesNothingAndLevelTwoIsTheBaseStep() {
		assertEquals(0, ReinforcementsRules.alertLevelForHit(1, "minecraft:zombie", true, false, TUNING));
		assertEquals(2, ReinforcementsRules.alertLevelForHit(2, "minecraft:zombie", true, false, TUNING));
		assertEquals(3, ReinforcementsRules.alertLevelForHit(3, "minecraft:zombie", true, false, TUNING));
		assertEquals(4, ReinforcementsRules.alertLevelForHit(4, "minecraft:zombie", true, false, TUNING));
		assertFalse(ReinforcementsRules.mayAlert(0, true, true, List.of(), TUNING), "nothing at level 1");
		assertEquals(0, ReinforcementsRules.alertLevelForHit(3, "minecraft:wither", true, false, TUNING),
				"a skipped type never alerts others");
		assertEquals(0, ReinforcementsRules.alertLevelForHit(3, "minecraft:warden", true, false, TUNING));
		assertEquals(0, ReinforcementsRules.alertLevelForHit(3, "minecraft:zombie", true, false, DISABLED));
		assertFalse(ReinforcementsRules.mayAlert(3, true, true, List.of(), DISABLED));
	}

	@Test
	void theStepsFollowTheConfiguredLevels() {
		ReinforcementsTuning later = new ReinforcementsTuning(true, 16, 0.75, 6, 0.9, 8, List.of(3, 4), 0.1, 40,
				List.of(), List.of(2, 4));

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
		assertTrue(ReinforcementsRules.mayAlert(1, false, false, List.of(), TUNING),
				"a herd alarm needs no leader");
		assertFalse(ReinforcementsRules.mayAlert(1, true, false, List.of(), TUNING),
				"a monster alert needs a leader");
	}

	@Test
	void aMonsterAlertNeedsALivingLeaderOfTheSameTypeInTheRadius() {
		assertFalse(ReinforcementsRules.mayAlert(2, true, false, List.of(), TUNING), "no leader, no alert");
		assertTrue(ReinforcementsRules.mayAlert(2, true, true, List.of(), TUNING), "the victim may be the leader");
		assertTrue(ReinforcementsRules.hasLeader(false, List.of(leader(A, true, true, true, 16)), TUNING),
				"a leader at exactly the radius counts");
		assertFalse(ReinforcementsRules.hasLeader(false, List.of(leader(A, true, true, true, 16.1)), TUNING),
				"a leader just beyond the radius does not count");
		assertFalse(ReinforcementsRules.hasLeader(false, List.of(leader(A, false, true, true, 1)), TUNING),
				"another type's leader does not count");
		assertFalse(ReinforcementsRules.hasLeader(false, List.of(leader(A, true, true, false, 1)), TUNING),
				"a dead leader does not count");
		assertFalse(ReinforcementsRules.hasLeader(false, List.of(leader(A, true, false, true, 1)), TUNING),
				"an ordinary mob does not count as a leader");
	}

	@Test
	void theNearestLivingLeaderIsFoundForTheSound() {
		LeaderCandidate far = leader(A, true, true, true, 10);
		LeaderCandidate near = leader(B, true, true, true, 2);
		LeaderCandidate dead = leader(C, true, true, false, 1);

		assertEquals(B, ReinforcementsRules.nearestLeader(List.of(far, dead, near), TUNING).id());
		assertEquals(null, ReinforcementsRules.nearestLeader(List.of(leader(A, true, true, false, 1)), TUNING));
	}

	@Test
	void onlySameTypeMobsInsideTheRadiusAreEligible() {
		List<AlertCandidate> candidates = List.of(candidate(A, true, 3), candidate(B, true, 17),
				candidate(C, false, 1));

		List<AlertCandidate> chosen = ReinforcementsRules.chooseResponders(candidates, 2, TUNING, fixed(0.0));

		assertEquals(List.of(A), chosen.stream().map(AlertCandidate::id).toList());
		assertEquals(List.of(candidate(A, true, 16)),
				ReinforcementsRules.chooseResponders(List.of(candidate(A, true, 16)), 2, TUNING, fixed(0.0)),
				"a mob at exactly the radius is eligible");
		assertTrue(ReinforcementsRules.chooseResponders(List.of(candidate(A, true, 16.01)), 2, TUNING, fixed(0.0))
				.isEmpty(), "a mob just beyond the radius is not");
	}

	@Test
	void theChanceRollsEachCandidateAndTheCapStopsTheAlert() {
		List<AlertCandidate> candidates = List.of(candidate(A, true, 1), candidate(B, true, 2), candidate(C, true, 3));

		assertTrue(ReinforcementsRules.chooseResponders(candidates, 2, TUNING, fixed(0.75)).isEmpty(),
				"a roll at the chance does not pass: 0.75 is not selected by chance 0.75");
		List<AlertCandidate> chosen = ReinforcementsRules.chooseResponders(candidates, 2, TUNING,
				fixed(0.0, 0.74, 0.75));
		assertEquals(List.of(A, B), chosen.stream().map(AlertCandidate::id).toList(),
				"the first two pass their roll; the third is exactly at the chance and fails");

		List<AlertCandidate> many = List.of(candidate(A, true, 1), candidate(B, true, 2), candidate(C, true, 3),
				candidate(UUID.fromString("00000000-0000-0000-0000-000000000004"), true, 4),
				candidate(UUID.fromString("00000000-0000-0000-0000-000000000005"), true, 5),
				candidate(UUID.fromString("00000000-0000-0000-0000-000000000006"), true, 6),
				candidate(UUID.fromString("00000000-0000-0000-0000-000000000007"), true, 7),
				candidate(UUID.fromString("00000000-0000-0000-0000-000000000008"), true, 8));
		assertEquals(6, ReinforcementsRules.chooseResponders(many, 2, TUNING, fixed(0.0)).size(),
				"the base cap is 6");
		assertEquals(8, ReinforcementsRules.chooseResponders(many, 3, TUNING, fixed(0.0)).size(),
				"the higher cap is 8");
	}

	@Test
	void theHigherStepUsesTheHigherChanceAndCap() {
		List<AlertCandidate> candidates = List.of(candidate(A, true, 1), candidate(B, true, 2),
				candidate(C, true, 3));

		assertTrue(ReinforcementsRules.chooseResponders(candidates, 2, TUNING, fixed(0.8, 0.8, 0.8)).isEmpty(),
				"0.8 fails the base chance 0.75");
		List<AlertCandidate> high = ReinforcementsRules.chooseResponders(candidates, 3, TUNING,
				fixed(0.8, 0.89, 0.9));
		assertEquals(List.of(A, B), high.stream().map(AlertCandidate::id).toList(),
				"0.8 and 0.89 pass the higher chance 0.9, 0.9 does not");
		assertEquals(0.9, TUNING.chanceFor(3));
		assertEquals(8, TUNING.maxFor(3));
	}

	@Test
	void anAlertedMonsterTargetsAtOnceOnlyWithNoTargetValidityAndSight() {
		assertTrue(ReinforcementsRules.targetsOnAlert(false, true, true));
		assertFalse(ReinforcementsRules.targetsOnAlert(true, true, true), "a mob with a target only remembers");
		assertFalse(ReinforcementsRules.targetsOnAlert(false, false, true), "an invalid attacker is not targeted");
		assertFalse(ReinforcementsRules.targetsOnAlert(false, true, false), "line of sight is required to target");
	}

	@Test
	void theLeaderSoundRespectsItsCooldown() {
		assertTrue(ReinforcementsRules.playsAlertSound(true, true, 100, 100));
		assertFalse(ReinforcementsRules.playsAlertSound(true, true, 99, 100), "one tick before the cooldown ends");
		assertFalse(ReinforcementsRules.playsAlertSound(false, true, 100, 0), "no monster was alerted");
		assertFalse(ReinforcementsRules.playsAlertSound(true, false, 100, 0), "no leader to play it");
		assertEquals(140, ReinforcementsRules.nextAlertSoundTime(100, 40));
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
