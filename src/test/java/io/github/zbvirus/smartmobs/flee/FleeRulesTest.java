package io.github.zbvirus.smartmobs.flee;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The pure flee rules: threat selection, line of sight as a fact, the player rule, the
 * tamed owner rule, skipped animals, the flee lifecycle and the pressure levels. No
 * Minecraft class is involved.
 */
class FleeRulesTest {
	private static final UUID ANIMAL = UUID.fromString("00000000-0000-0000-0000-000000000010");
	private static final UUID ATTACKER = UUID.fromString("00000000-0000-0000-0000-000000000011");
	private static final UUID MONSTER = UUID.fromString("00000000-0000-0000-0000-000000000012");
	private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000013");
	private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000014");

	private static final FleeTuning TUNING = new FleeTuning(true, 10, 7, 10, true, 10, 1.25, 30, 15, 200, 20, 16,
			List.of(2, 3));
	private static final FleeTuning UNARMED_TUNING = new FleeTuning(true, 10, 7, 10, false, 10, 1.25, 30, 15, 200, 20,
			16, List.of(2, 3));

	private static ThreatCandidate monster(double distance, boolean visible) {
		return ThreatCandidate.ofEntity(MONSTER, ThreatKind.MONSTER, distance * distance, 0, 0, 0, visible, false);
	}

	private static ThreatCandidate attacker(double distance, boolean visible) {
		return ThreatCandidate.ofEntity(ATTACKER, ThreatKind.REMEMBERED_ATTACKER, distance * distance, 0, 0, 0,
				visible, false);
	}

	private static ThreatCandidate player(double distance, boolean visible, boolean sprinting, boolean armed) {
		return ThreatCandidate.ofPlayer(PLAYER, distance * distance, distance, 0, 0, visible, false, sprinting, armed);
	}

	@Test
	void theNearestVisibleThreatIsChosen() {
		ThreatCandidate farMonster = ThreatCandidate.ofEntity(OTHER, ThreatKind.MONSTER, 36, 6, 0, 0, true, false);
		ThreatCandidate nearMonster = monster(3, true);
		ThreatCandidate armedPlayer = player(2, true, false, true);

		assertEquals(PLAYER, FleeRules.chooseThreat(List.of(farMonster, nearMonster, armedPlayer), 2, TUNING, false)
				.orElseThrow().id());
		assertEquals(MONSTER, FleeRules.chooseThreat(List.of(farMonster, nearMonster), 2, TUNING, false).orElseThrow().id());
	}

	@Test
	void tiesPreferTheRememberedAttackerThenMonsterThenPlayer() {
		ThreatCandidate attacker = attacker(3, true);
		ThreatCandidate monster = monster(3, true);
		ThreatCandidate player = player(3, true, true, true);

		assertEquals(ATTACKER, FleeRules.chooseThreat(List.of(player, monster, attacker), 2, TUNING, false).orElseThrow().id());
		assertEquals(MONSTER, FleeRules.chooseThreat(List.of(player, monster), 2, TUNING, false).orElseThrow().id());
	}

	@Test
	void aThreatTheAnimalCannotSeeDoesNotCount() {
		assertTrue(FleeRules.chooseThreat(List.of(monster(2, false)), 2, TUNING, false).isEmpty());
		assertTrue(FleeRules.decide(null, 0, 2, List.of(monster(2, false)), 0, 0, TUNING).kind() == FleeAction.Kind.NONE);

		ThreatCandidate hiddenNear = monster(2, false);
		ThreatCandidate visibleFar = monster(6, true);
		assertEquals(MONSTER, FleeRules.chooseThreat(List.of(hiddenNear, visibleFar), 2, TUNING, false).orElseThrow().id());
	}

	@Test
	void anArmedOrSprintingPlayerCounts() {
		assertEquals(PLAYER, FleeRules.chooseThreat(List.of(player(4, true, true, false)), 2, TUNING, false).orElseThrow().id(),
				"a sprinting player");
		assertEquals(PLAYER, FleeRules.chooseThreat(List.of(player(4, true, false, true)), 2, TUNING, false).orElseThrow().id(),
				"a player holding a sword or axe");
		assertTrue(FleeRules.chooseThreat(List.of(player(4, true, false, false)), 2, TUNING, false).isEmpty(),
				"a walking, unarmed player is not a threat");
	}

	@Test
	void waryOfArmedPlayersOffStillLeavesSprintingPlayersAsThreats() {
		assertTrue(FleeRules.chooseThreat(List.of(player(4, true, false, true)), 2, UNARMED_TUNING, false).isEmpty());
		assertEquals(PLAYER,
				FleeRules.chooseThreat(List.of(player(4, true, true, true)), 2, UNARMED_TUNING, false).orElseThrow().id());
	}

	@Test
	void theTamedOwnersOwnerIsNotAThreat() {
		ThreatCandidate ownerPlayer = ThreatCandidate.ofPlayer(PLAYER, 4, 4, 0, 0, true, true, true, true);
		ThreatCandidate ownerAttacker = ThreatCandidate.ofEntity(ATTACKER, ThreatKind.REMEMBERED_ATTACKER, 4, 4, 0, 0, true,
				true);

		assertTrue(FleeRules.chooseThreat(List.of(ownerPlayer), 2, TUNING, false).isEmpty());
		assertTrue(FleeRules.chooseThreat(List.of(ownerAttacker), 2, TUNING, false).isEmpty());
		assertEquals(PLAYER,
				FleeRules.chooseThreat(List.of(player(4, true, true, true)), 2, TUNING, false).orElseThrow().id(),
				"another threatening player still counts");
	}

	@Test
	void skippedAnimalsAreFedAsFacts() {
		assertFalse(FleeRules.skipped(false, false, false, false, false));
		assertTrue(FleeRules.skipped(true, false, false, false, false), "leashed");
		assertTrue(FleeRules.skipped(false, true, false, false, false), "riding");
		assertTrue(FleeRules.skipped(false, false, true, false, false), "being ridden");
		assertTrue(FleeRules.skipped(false, false, false, true, false), "in love");
		assertTrue(FleeRules.skipped(false, false, false, false, true), "vanilla panic or avoid");
	}

	@Test
	void aFleeStartsOnAThreatAtLevelTwoOrHigher() {
		FleeAction action = FleeRules.decide(null, 100, 2, List.of(monster(4, true)), 20, 0, TUNING);

		assertEquals(FleeAction.Kind.START, action.kind());
		assertEquals(2, action.state().level());
		assertEquals(100, action.state().startedAt());
		assertEquals(130, action.state().minEndTime(), "the minimum flee time is minFleeTicks");
		assertEquals(MONSTER, action.threat().id());
	}

	@Test
	void nothingHappensAtLevelOneOrBelowTheFirstLevel() {
		assertEquals(FleeAction.Kind.NONE, FleeRules.decide(null, 100, 1, List.of(monster(1, true)), 20, 0, TUNING).kind());
		assertEquals(FleeAction.Kind.NONE, FleeRules.decide(null, 100, 1, List.of(player(1, true, true, true)), 20, 0, TUNING).kind());

		FleeTuning later = new FleeTuning(true, 10, 7, 10, true, 10, 1.25, 30, 15, 200, 20, 16, List.of(3, 4));
		assertEquals(FleeAction.Kind.NONE, FleeRules.decide(null, 100, 2, List.of(monster(1, true)), 20, 0, later).kind());
		assertEquals(FleeAction.Kind.START, FleeRules.decide(null, 100, 3, List.of(monster(1, true)), 20, 0, later).kind());
	}

	@ParameterizedTest(name = "player at {0} blocks at level {1} triggers at {2}")
	@CsvSource({
			"6, 2, 7",
			"7, 2, 7",
			"8, 2, 7",
			"9, 3, 10",
			"10, 3, 10",
			"10.1, 3, 10"
	})
	void theWaryPlayerRadiusFollowsTheLevel(double distance, int level, double radius) {
		ThreatCandidate candidate = player(distance, true, false, true);
		boolean expected = distance <= radius;

		assertEquals(expected, FleeRules.isThreat(candidate, level, TUNING, false),
				"level " + level + " radius " + radius + ", distance " + distance);
	}

	@Test
	void theBasePassiveRadiusIsTenBlocksAtLevelTwo() {
		assertEquals(10, TUNING.passiveFleeRadius());
		assertTrue(FleeRules.isThreat(monster(10, true), 2, TUNING, false));
		assertFalse(FleeRules.isThreat(monster(10.1, true), 2, TUNING, false));
		assertTrue(FleeRules.isThreat(attacker(10, true), 2, TUNING, false));
	}

	@Test
	void theLevelAtStartIsKeptUntilTheFleeEnds() {
		FleeState state = new FleeState(2, 100, 130, 0, 0);
		FleeAction action = FleeRules.decide(state, 110, 4, List.of(monster(3, true)), 5, 0, TUNING);

		assertEquals(FleeAction.Kind.CONTINUE, action.kind());
		assertEquals(2, action.state().level(), "the level of the start is kept");
		assertEquals(100, action.state().startedAt());
		assertEquals(130, action.state().minEndTime());
	}

	@Test
	void theFleeContinuesForAtLeastTheMinimumTimeWithoutAThreat() {
		FleeState state = new FleeState(2, 100, 130, -10, 0);
		FleeAction during = FleeRules.decide(state, 129, 2, List.of(), 5, 0, TUNING);

		assertEquals(FleeAction.Kind.CONTINUE, during.kind());
		assertEquals(-10, during.state().targetX(), "the last escape point is kept when no threat is seen");
		assertTrue(during.threat() == null);

		FleeAction atEnd = FleeRules.decide(state, 130, 2, List.of(), 5, 0, TUNING);
		assertEquals(FleeAction.Kind.STOP, atEnd.kind());
	}

	@Test
	void theFleeExtendsWhileTheThreatStaysWithinTheStopDistance() {
		FleeState state = new FleeState(2, 100, 130, -10, 0);

		// 12 blocks is beyond the 10 block trigger radius but within the 15 block stop distance.
		FleeAction close = FleeRules.decide(state, 130, 2, List.of(monster(12, true)), 5, 0, TUNING);
		assertEquals(FleeAction.Kind.CONTINUE, close.kind());
		assertEquals(MONSTER, close.threat().id());

		FleeAction far = FleeRules.decide(state, 130, 2, List.of(monster(16, true)), 5, 0, TUNING);
		assertEquals(FleeAction.Kind.STOP, far.kind(), "beyond the stop distance the flee ends");

		FleeAction hidden = FleeRules.decide(state, 130, 2, List.of(monster(3, false)), 5, 0, TUNING);
		assertEquals(FleeAction.Kind.STOP, hidden.kind(), "a hidden threat no longer holds the flee");
	}

	@Test
	void aThreatWithinTheStopDistanceMovesTheEscapePointAwayFromIt() {
		FleeState state = new FleeState(2, 100, 130, 0, 0);
		FleeAction action = FleeRules.decide(state, 130, 2, List.of(monster(5, true)), 5, 0, TUNING);

		assertEquals(FleeAction.Kind.CONTINUE, action.kind());
		// Monster candidate is at x=0; the animal at x=5 runs to the ring 10 blocks from x=0.
		assertEquals(10.0, action.state().targetX(), 1.0e-9);
		assertEquals(0.0, action.state().targetZ(), 1.0e-9);
	}

	@Test
	void anAnimalCloserThanFleeDistanceRunsToTheRingAroundTheThreat() {
		FleeRules.Destination destination = FleeRules.destination(10, 5, 7, 9, 10);

		// Direction away from (7, 9) at (10, 5) is the unit vector (3, -4) / 5.
		assertEquals(13.0, destination.x(), 1.0e-9);
		assertEquals(1.0, destination.z(), 1.0e-9);
		assertEquals(10.0, Math.hypot(destination.x() - 7, destination.z() - 9), 1.0e-9,
				"the escape point lies on the ring fleeDistance from the threat");
	}

	@Test
	void anAnimalAlreadyOnTheRingMovesOneBlockFurtherFromTheThreat() {
		FleeRules.Destination destination = FleeRules.destination(10, 5, 7, 9, 5);

		// The animal is exactly fleeDistance from (7, 9) in the direction (3, -4) / 5.
		assertEquals(10.6, destination.x(), 1.0e-9);
		assertEquals(4.2, destination.z(), 1.0e-9);
		assertEquals(1.0, Math.hypot(destination.x() - 10, destination.z() - 5), 1.0e-9,
				"the escape point is one block further from the threat than the animal");
	}

	@Test
	void anAnimalBeyondFleeDistanceMovesOneBlockFurtherFromTheThreat() {
		FleeRules.Destination destination = FleeRules.destination(22, -1, 7, 9, 10);

		// Direction away from (7, 9) is the unit vector (15, -10) / sqrt(325).
		double unitX = 15.0 / Math.sqrt(325.0);
		double unitZ = -10.0 / Math.sqrt(325.0);
		assertEquals(22.0 + unitX, destination.x(), 1.0e-9);
		assertEquals(-1.0 + unitZ, destination.z(), 1.0e-9);
		assertEquals(1.0, Math.hypot(destination.x() - 22, destination.z() - -1), 1.0e-9);
	}

	@Test
	void theDestinationFollowsTheLineFromTheThreatThroughTheAnimalNotTheOldTarget() {
		FleeState state = new FleeState(2, 100, 130, -10, 0);
		FleeAction action = FleeRules.decide(state, 130, 2, List.of(monster(5, true)), 5, 0, TUNING);

		assertEquals(FleeAction.Kind.CONTINUE, action.kind());
		assertEquals(10.0, action.state().targetX(), 1.0e-9);
		assertEquals(0.0, action.state().targetZ(), 1.0e-9);
	}

	@Test
	void theDestinationHasAFallbackWhenAnimalAndThreatShareAPosition() {
		FleeRules.Destination destination = FleeRules.destination(4, 4, 4, 4, 10);

		assertEquals(14.0, destination.x(), 1.0e-9);
		assertEquals(4.0, destination.z(), 1.0e-9);
	}
}
