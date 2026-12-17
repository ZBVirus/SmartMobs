package io.github.zbvirus.smartmobs.flee;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.github.zbvirus.smartmobs.numbers.NumbersRules;
import io.github.zbvirus.smartmobs.retreat.RetreatRules;

/**
 * The danger-aware destination selection through the four pure rule sets: flee, retreat,
 * alarmed herd animals and strength-in-numbers backoff. No Minecraft class is involved.
 */
class SafePathingRulesTest {
	private static final int COUNT = HidePoint.CANDIDATE_COUNT;

	private static boolean[] dangerousAt(int... indices) {
		boolean[] dangerous = new boolean[COUNT];
		for (int index : indices) {
			dangerous[index] = true;
		}
		return dangerous;
	}

	private static boolean[] hiddenAt(int index) {
		boolean[] hidden = new boolean[COUNT];
		hidden[index] = true;
		return hidden;
	}

	@Test
	void hiddenSafeCandidatesWinOverEarlierVisibleSafeCandidates() {
		FleeState state = HerdAlarmRules.alarmedState(2, 100, 30, 5, 0, 0, 0, 10, true, hiddenAt(4), true,
				dangerousAt(0));

		assertEquals(10 * Math.cos(Math.toRadians(-60)), state.targetX(), 1.0e-9);
		assertEquals(10 * Math.sin(Math.toRadians(-60)), state.targetZ(), 1.0e-9);
	}

	@Test
	void fleeDestinationSkipsDangerousStraightAwayAndFallsBackWhenAllAreDangerous() {
		FleeRules.Destination next = FleeRules.destination(5, 0, 0, 0, 10, true, new boolean[COUNT], true,
				dangerousAt(0));
		assertEquals(10 * Math.cos(Math.toRadians(30)), next.x(), 1.0e-9);
		assertEquals(10 * Math.sin(Math.toRadians(30)), next.z(), 1.0e-9);

		boolean[] all = new boolean[COUNT];
		Arrays.fill(all, true);
		FleeRules.Destination straight = FleeRules.destination(5, 0, 0, 0, 10, true, hiddenAt(3), true, all);
		assertEquals(10.0, straight.x(), 1.0e-9);
		assertEquals(0.0, straight.z(), 1.0e-9);
	}

	@Test
	void fleeRulesPassDangerFactsAtTheStartAndIgnoreThemWhenSwitchedOff() {
		ThreatCandidate threat = ThreatCandidate.ofEntity(java.util.UUID.randomUUID(), ThreatKind.MONSTER, 25, 0, 0, 0,
				true, false);
		FleeTuning tuning = new FleeTuning(true, true, 10, 7, 10, true, 10, 1.25, 30, 15, 200, 20, 16, List.of(1, 3));
		boolean[] dangerous = dangerousAt(0);

		FleeAction safe = FleeRules.decide(null, 100, 1, List.of(threat), 5, 0, tuning, chosen -> new boolean[COUNT],
				true, chosen -> dangerous);
		assertEquals(10 * Math.cos(Math.toRadians(30)), safe.state().targetX(), 1.0e-9);
		assertEquals(10 * Math.sin(Math.toRadians(30)), safe.state().targetZ(), 1.0e-9);

		FleeAction off = FleeRules.decide(null, 100, 1, List.of(threat), 5, 0, tuning, chosen -> hiddenAt(3), false,
				chosen -> dangerous);
		double hiddenX = 10 * Math.cos(Math.toRadians(60));
		double hiddenZ = 10 * Math.sin(Math.toRadians(60));
		assertEquals(hiddenX, off.state().targetX(), 1.0e-9);
		assertEquals(hiddenZ, off.state().targetZ(), 1.0e-9);
	}

	@Test
	void retreatDestinationSkipsDangerousCandidatesAndRestoresTheOldChoiceWhenOff() {
		RetreatRules.Destination safe = RetreatRules.destination(5, 0, 0, 0, 10, false, null, true, dangerousAt(0));
		assertEquals(10 * Math.cos(Math.toRadians(30)), safe.x(), 1.0e-9);
		assertEquals(10 * Math.sin(Math.toRadians(30)), safe.z(), 1.0e-9);

		RetreatRules.Destination off = RetreatRules.destination(5, 0, 0, 0, 10, true, hiddenAt(2), false,
				dangerousAt(0, 1, 2, 3, 4, 5, 6));
		assertEquals(10 * Math.cos(Math.toRadians(-30)), off.x(), 1.0e-9);
		assertEquals(10 * Math.sin(Math.toRadians(-30)), off.z(), 1.0e-9);
	}

	@Test
	void numbersDestinationSkipsDangerousCandidatesAndRestoresTheOldChoiceWhenOff() {
		NumbersRules.Destination safe = NumbersRules.destination(5, 0, 0, 0, 10, true, dangerousAt(0));
		assertEquals(10 * Math.cos(Math.toRadians(30)), safe.x(), 1.0e-9);
		assertEquals(10 * Math.sin(Math.toRadians(30)), safe.z(), 1.0e-9);

		NumbersRules.Destination off = NumbersRules.destination(5, 0, 0, 0, 10, false,
				dangerousAt(0, 1, 2, 3, 4, 5, 6));
		assertEquals(10.0, off.x(), 1.0e-9);
		assertEquals(0.0, off.z(), 1.0e-9);
	}

	@Test
	void alarmedStateUsesSafetyAndKeepsTheOldChoiceWhenOff() {
		FleeState safe = HerdAlarmRules.alarmedState(2, 100, 30, 5, 0, 0, 0, 10, false, null, true, dangerousAt(0));
		assertEquals(10 * Math.cos(Math.toRadians(30)), safe.targetX(), 1.0e-9);
		assertEquals(10 * Math.sin(Math.toRadians(30)), safe.targetZ(), 1.0e-9);

		FleeState off = HerdAlarmRules.alarmedState(2, 100, 30, 5, 0, 0, 0, 10, true, hiddenAt(4), false,
				dangerousAt(0, 1, 2, 3, 4, 5, 6));
		assertEquals(10 * Math.cos(Math.toRadians(-60)), off.targetX(), 1.0e-9);
		assertEquals(10 * Math.sin(Math.toRadians(-60)), off.targetZ(), 1.0e-9);
	}
}
