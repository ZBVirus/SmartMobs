package io.github.zbvirus.smartmobs.flee;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * The pure herd alarm rules: the distance-only first ring, the line-of-sight chain, skipped
 * animals, the cap and nearest-first order, the cooldown, and that an alarmed animal does
 * not start a new distance-only ring.
 */
class HerdAlarmRulesTest {
	private static final UUID A = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID B = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private static final UUID C = UUID.fromString("00000000-0000-0000-0000-000000000003");
	private static final UUID D = UUID.fromString("00000000-0000-0000-0000-000000000004");
	private static final UUID MONSTER = UUID.fromString("00000000-0000-0000-0000-000000000005");

	private static final HerdAlarmTuning TUNING = new HerdAlarmTuning(true, 12, 12, 8, 100, List.of(2));
	private static final FleeTuning FLEE_TUNING = new FleeTuning(true, true, 10, 7, 10, true, 10, 1.25, 30, 15, 200, 20, 16,
			List.of(1, 3));

	private static AlarmCandidate candidate(UUID id, boolean sameType, double distance) {
		return new AlarmCandidate(id, sameType, distance * distance, false, false, false, 0, true);
	}

	private static AlarmCandidate chainCandidate(UUID id, boolean sameType, double distance, boolean visible) {
		return new AlarmCandidate(id, sameType, distance * distance, false, false, false, 0, visible);
	}

	@Test
	void onlySameTypeAnimalsInsideTheRadiusAreChosen() {
		AlarmCandidate nearCow = candidate(A, true, 3);
		AlarmCandidate farCow = candidate(B, true, 13);
		AlarmCandidate nearPig = candidate(C, false, 1);

		List<AlarmCandidate> chosen = HerdAlarmRules.choose(List.of(nearCow, farCow, nearPig), TUNING, 0);

		assertEquals(List.of(A), chosen.stream().map(AlarmCandidate::id).toList());
	}

	@Test
	void theNearestAreChosenFirstAndTheCapIsRespected() {
		HerdAlarmTuning capped = new HerdAlarmTuning(true, 12, 12, 2, 100, List.of(2));
		List<AlarmCandidate> candidates = List.of(candidate(D, true, 8), candidate(B, true, 2), candidate(C, true, 5),
				candidate(A, true, 1));

		List<AlarmCandidate> chosen = HerdAlarmRules.choose(candidates, capped, 0);

		assertEquals(2, chosen.size());
		assertEquals(List.of(A, B), chosen.stream().map(AlarmCandidate::id).toList());
	}

	@Test
	void anAnimalAtExactlyTheRadiusIsChosen() {
		assertTrue(HerdAlarmRules.eligible(candidate(A, true, 12), TUNING, 0));
		assertFalse(HerdAlarmRules.eligible(candidate(A, true, 12.1), TUNING, 0));
	}

	@Test
	void skippedAnimalsAlreadyFleeingAndVanillaEscapeAreLeftAlone() {
		AlarmCandidate alreadyFleeing = new AlarmCandidate(A, true, 1, true, false, false, 0, true);
		AlarmCandidate skipped = new AlarmCandidate(B, true, 1, false, true, false, 0, true);
		AlarmCandidate vanilla = new AlarmCandidate(C, true, 1, false, false, true, 0, true);
		AlarmCandidate ok = new AlarmCandidate(D, true, 1, false, false, false, 0, true);

		List<AlarmCandidate> chosen = HerdAlarmRules.choose(List.of(alreadyFleeing, skipped, vanilla, ok), TUNING, 0);

		assertEquals(List.of(D), chosen.stream().map(AlarmCandidate::id).toList());
		assertFalse(HerdAlarmRules.eligible(candidate(A, true, 1), new HerdAlarmTuning(false, 12, 12, 8, 100, List.of(2)), 0),
				"a disabled herd alarm affects nobody");
	}

	@Test
	void anAnimalIsNotAlarmedAgainDuringItsCooldown() {
		AlarmCandidate cooling = new AlarmCandidate(A, true, 1, false, false, false, 200, true);

		assertFalse(HerdAlarmRules.eligible(cooling, TUNING, 199), "one tick before the cooldown ends");
		assertTrue(HerdAlarmRules.eligible(cooling, TUNING, 200), "the cooldown ends at the stored time");
		assertEquals(300, HerdAlarmRules.nextAlarmTime(200, 100));
	}

	@Test
	void anAlarmedAnimalDoesNotStartAnotherAlarm() {
		FleeState alarmed = HerdAlarmRules.alarmedState(2, 100, 30, 5, 0, 0, 0, 10);
		FleeAction continued = FleeRules.decide(alarmed, 110, 2, List.of(), 5, 0, FLEE_TUNING);

		assertEquals(FleeAction.Kind.CONTINUE, continued.kind(), "an alarmed animal keeps fleeing, it never starts afresh");
		assertTrue(continued.state().alarmed(), "continuing keeps the alarmed flag");
		assertFalse(HerdAlarmRules.startsAlarm(continued, 2));
		assertFalse(HerdAlarmRules.startsAlarm(FleeAction.start(alarmed, ThreatCandidate.ofEntity(MONSTER,
				ThreatKind.MONSTER, 1, 0, 0, 0, true, false)), 2), "an alarmed state cannot start an alarm");
	}

	@Test
	void aRealFleeStartAlarmsOnlyFromTheHerdAlarmLevel() {
		ThreatCandidate threat = ThreatCandidate.ofEntity(MONSTER, ThreatKind.MONSTER, 1, 0, 0, 0, true, false);
		FleeAction levelOne = FleeRules.decide(null, 100, 1, List.of(threat), 5, 0, FLEE_TUNING);
		FleeAction levelTwo = FleeRules.decide(null, 100, 2, List.of(threat), 5, 0, FLEE_TUNING);

		assertEquals(FleeAction.Kind.START, levelOne.kind(), "flee starts at level 1");
		assertFalse(HerdAlarmRules.startsAlarm(levelOne, 2), "the herd alarm starts at level 2");
		assertTrue(HerdAlarmRules.startsAlarm(levelTwo, 2));
		assertEquals(2, TUNING.baseLevel());
	}

	@Test
	void anAlarmedAnimalFleesFromTheThreatPositionOfTheAnimalThatAlarmedIt() {
		// The threat is at (7, 9) and the alarmed animal at (10, 5): the ray away from the
		// threat has unit direction (3, -4) / 5, so the ring 10 blocks out is (13, 1).
		FleeState state = HerdAlarmRules.alarmedState(3, 100, 30, 10, 5, 7, 9, 10);

		assertEquals(3, state.level(), "the alarmed animal keeps the alarming animal's level");
		assertEquals(100, state.startedAt());
		assertEquals(130, state.minEndTime());
		assertTrue(state.alarmed());
		assertEquals(13.0, state.targetX(), 1.0e-9);
		assertEquals(1.0, state.targetZ(), 1.0e-9);
		assertEquals(10.0, Math.hypot(state.targetX() - 7, state.targetZ() - 9), 1.0e-9,
				"the escape point is fleeDistance from the alarming animal's threat position");
	}

	@Test
	void anAlarmedAnimalStopsByTheNormalFleeRules() {
		FleeState alarmed = HerdAlarmRules.alarmedState(2, 100, 30, 5, 0, 0, 0, 10);
		List<ThreatCandidate> none = new ArrayList<>();

		assertEquals(FleeAction.Kind.CONTINUE, FleeRules.decide(alarmed, 129, 2, none, 5, 0, FLEE_TUNING).kind());
		assertEquals(FleeAction.Kind.STOP, FleeRules.decide(alarmed, 130, 2, none, 5, 0, FLEE_TUNING).kind());
	}

	@Test
	void theChainPicksSameTypeVisibleAnimalsInsideTheHopDistance() {
		AlarmCandidate nearVisibleCow = chainCandidate(A, true, 3, true);
		AlarmCandidate farVisibleCow = chainCandidate(B, true, 13, true);
		AlarmCandidate behindWallCow = chainCandidate(C, true, 2, false);
		AlarmCandidate nearVisiblePig = chainCandidate(D, false, 1, true);

		List<AlarmCandidate> chosen = HerdAlarmRules.chooseChain(
				List.of(nearVisibleCow, farVisibleCow, behindWallCow, nearVisiblePig), TUNING, 0);

		assertEquals(List.of(A), chosen.stream().map(AlarmCandidate::id).toList());
		assertTrue(HerdAlarmRules.chainEligible(chainCandidate(A, true, 12, true), TUNING, 0),
				"a visible animal at exactly the hop distance is reached");
		assertFalse(HerdAlarmRules.chainEligible(chainCandidate(A, true, 12.1, true), TUNING, 0));
	}

	@Test
	void theChainLeavesAlreadyAlarmedSkippedVanillaAndCoolingAnimalsAlone() {
		AlarmCandidate alreadyFleeing = new AlarmCandidate(A, true, 1, true, false, false, 0, true);
		AlarmCandidate skipped = new AlarmCandidate(B, true, 1, false, true, false, 0, true);
		AlarmCandidate vanilla = new AlarmCandidate(C, true, 1, false, false, true, 0, true);
		AlarmCandidate cooling = new AlarmCandidate(D, true, 1, false, false, false, 50, true);
		UUID okId = UUID.fromString("00000000-0000-0000-0000-000000000006");
		AlarmCandidate ok = new AlarmCandidate(okId, true, 1, false, false, false, 0, true);

		List<AlarmCandidate> chosen = HerdAlarmRules.chooseChain(
				List.of(alreadyFleeing, skipped, vanilla, cooling, ok), TUNING, 49);

		assertEquals(List.of(okId), chosen.stream().map(AlarmCandidate::id).toList(),
				"only the eligible animal is reached, while the cooling one is still in cooldown");
		assertTrue(HerdAlarmRules.chainEligible(cooling, TUNING, 50), "the cooldown ends at the stored time");
	}

	@Test
	void theChainIsCappedPerAlarmedAnimalNearestFirst() {
		HerdAlarmTuning capped = new HerdAlarmTuning(true, 12, 12, 2, 100, List.of(2));
		List<AlarmCandidate> candidates = List.of(chainCandidate(D, true, 8, true), chainCandidate(B, true, 2, true),
				chainCandidate(C, true, 5, true), chainCandidate(A, true, 1, true));

		List<AlarmCandidate> chosen = HerdAlarmRules.chooseChain(candidates, capped, 0);

		assertEquals(2, chosen.size());
		assertEquals(List.of(A, B), chosen.stream().map(AlarmCandidate::id).toList());
	}

	@Test
	void aChainedAlarmDoesNotStartADistanceOnlyRing() {
		FleeState alarmed = HerdAlarmRules.alarmedState(2, 100, 30, 5, 0, 0, 0, 10);
		ThreatCandidate threat = ThreatCandidate.ofEntity(MONSTER, ThreatKind.MONSTER, 1, 0, 0, 0, true, false);
		FleeAction continued = FleeRules.decide(alarmed, 110, 2, List.of(threat), 5, 0, FLEE_TUNING);

		assertEquals(FleeAction.Kind.CONTINUE, continued.kind());
		assertFalse(HerdAlarmRules.startsAlarm(continued, 2), "an alarmed animal passes the alarm by sight, not by a ring");
	}

	@Test
	void anAnimalCannotBeAlarmedTwiceInsideOneCooldown() {
		AlarmCandidate chosenOnce = new AlarmCandidate(A, true, 4, false, false, false,
				HerdAlarmRules.nextAlarmTime(100, TUNING.cooldownTicks()), true);
		assertFalse(HerdAlarmRules.chainEligible(chosenOnce, TUNING, 150));
		assertTrue(HerdAlarmRules.chainEligible(chosenOnce, TUNING, 200));
	}

	@Test
	void anAlarmedAnimalAlsoRunsToAHiddenPointWithHidingOn() {
		// Threat at (0,0), animal at (5,0): the straight-away point is (10,0). The 60 degree
		// candidate on the +Z side is hidden, so the alarmed animal runs there.
		double expectedX = 10.0 * Math.cos(Math.toRadians(60));
		double expectedZ = 10.0 * Math.sin(Math.toRadians(60));
		boolean[] hidden = {false, false, false, true, false, false, false};
		FleeState state = HerdAlarmRules.alarmedState(2, 100, 30, 5, 0, 0, 0, 10, true, hidden);

		assertTrue(state.alarmed());
		assertEquals(expectedX, state.targetX(), 1.0e-9);
		assertEquals(expectedZ, state.targetZ(), 1.0e-9);
		assertEquals(10.0, Math.hypot(state.targetX(), state.targetZ()), 1.0e-9);
	}
}
