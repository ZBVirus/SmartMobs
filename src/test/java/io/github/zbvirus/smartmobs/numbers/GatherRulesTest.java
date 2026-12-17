package io.github.zbvirus.smartmobs.numbers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The pure gathering rules of strength in numbers: who waits, the group size target per
 * level and with a leader, the hold position, the start and end conditions, the target
 * restore rule, skipped types and option validation. No Minecraft class is involved.
 */
class GatherRulesTest {
	private static final List<String> SKIPPED = List.of("minecraft:wither", "minecraft:warden",
			"minecraft:zombified_piglin");
	private static final GatherTuning TUNING = new GatherTuning(true, List.of(2, 4), 12, 3, 4, 2, 80, 120, 6, SKIPPED);

	@Test
	void aLoneMonsterNeverWaits() {
		assertFalse(GatherRules.canStart(TUNING, 2, "minecraft:zombie", false, false, true, true, 0, 1, 3, false),
				"without another ally the monster attacks at once");
		assertFalse(GatherRules.canStart(TUNING, 4, "minecraft:zombie", false, false, true, true, 0, 1, 4, false));
	}

	@Test
	void aMonsterWaitsWhenAnAllyTargetsThePlayerAndTheGroupIsBelowSize() {
		assertTrue(GatherRules.canStart(TUNING, 2, "minecraft:zombie", false, false, true, true, 1, 1, 3, true));
		assertTrue(GatherRules.canStart(TUNING, 2, "minecraft:zombie", false, false, true, true, 2, 2, 4, true),
				"two arrived with a third coming and target 4 still waits");
		assertFalse(GatherRules.canStart(TUNING, 2, "minecraft:zombie", false, false, true, false, 1, 1, 3, true),
				"a monster that has not arrived keeps approaching");
		assertFalse(GatherRules.canStart(TUNING, 2, "minecraft:zombie", false, false, false, true, 1, 1, 3, true),
				"a monster that cannot see the target does not wait");
	}

	@Test
	void rangedMonstersAndSkippedTypesNeverWait() {
		assertFalse(GatherRules.canStart(TUNING, 2, "minecraft:skeleton", true, false, true, true, 1, 1, 3, true),
				"a ranged monster keeps shooting");
		assertFalse(GatherRules.canStart(TUNING, 4, "minecraft:wither", false, false, true, true, 1, 1, 4, true));
		assertFalse(GatherRules.canStart(TUNING, 4, "minecraft:zombified_piglin", false, false, true, true, 1, 1, 4, true));
		GatherTuning custom = new GatherTuning(true, List.of(2, 4), 12, 3, 4, 2, 80, 120, 6, List.of("minecraft:zombie"));
		assertFalse(GatherRules.canStart(custom, 2, "minecraft:zombie", false, false, true, true, 1, 1, 3, true));
		assertTrue(GatherRules.canStart(custom, 2, "minecraft:creeper", false, false, true, true, 1, 1, 3, true));
	}

	@Test
	void levelOneAndTheSwitchedOffMechanicNeverWait() {
		assertFalse(TUNING.activeAt(1));
		assertTrue(TUNING.activeAt(2));
		assertFalse(GatherRules.canStart(TUNING, 1, "minecraft:zombie", false, false, true, true, 1, 1, 3, true));
		GatherTuning off = new GatherTuning(false, List.of(2, 4), 12, 3, 4,2, 80, 120, 6, SKIPPED);
		assertFalse(GatherRules.canStart(off, 4, "minecraft:zombie", false, false, true, true, 1, 1, 4, true));
	}

	@Test
	void theGroupSizeIsThreeAtTheBaseStepAndFourAtTheHighStep() {
		assertEquals(3, TUNING.groupSizeFor(1));
		assertEquals(3, TUNING.groupSizeFor(2));
		assertEquals(3, TUNING.groupSizeFor(3));
		assertEquals(4, TUNING.groupSizeFor(4));
		assertEquals(80, TUNING.waitTicksFor(2));
		assertEquals(80, TUNING.waitTicksFor(3));
		assertEquals(120, TUNING.waitTicksFor(4));
	}

	@Test
	void theLeaderBonusAddsTwoToTheGroupSizeTarget() {
		assertEquals(3, GatherRules.groupTargetSize(2, false, TUNING));
		assertEquals(5, GatherRules.groupTargetSize(2, true, TUNING));
		assertEquals(4, GatherRules.groupTargetSize(4, false, TUNING));
		assertEquals(6, GatherRules.groupTargetSize(4, true, TUNING));
		GatherTuning custom = new GatherTuning(true, List.of(2, 4), 12, 3, 4, 1, 80, 120, 6, SKIPPED);
		assertEquals(4, GatherRules.groupTargetSize(2, true, custom));
		assertEquals(5, GatherRules.groupTargetSize(4, true, custom));
	}

	@Test
	void holdPositionStepsBackToTheDistanceAndOtherwiseHoldsStill() {
		GatherRules.Point point = GatherRules.holdPoint(10, 5, 7, 9, 6);
		// Direction away from (7, 9) at (10, 5) is the unit vector (3, -4) / 5.
		assertEquals(10.6, point.x(), 1.0e-9);
		assertEquals(4.2, point.z(), 1.0e-9);
		assertEquals(6.0, Math.hypot(point.x() - 7, point.z() - 9), 1.0e-9);

		assertNull(GatherRules.holdPoint(15, 0, 0, 0, 6), "beyond the hold distance the monster holds still");
		assertNull(GatherRules.holdPoint(6, 0, 0, 0, 6), "at the hold distance the monster holds still");

		GatherRules.Point coincident = GatherRules.holdPoint(4, 4, 4, 4, 6);
		assertEquals(10.0, coincident.x(), 1.0e-9, "a coincident player falls back to +X");
		assertEquals(4.0, coincident.z(), 1.0e-9);
	}

	@Test
	void theWaitReleasesAtTheGroupSizeWhenNobodyElseIsLeftWhenThePlayerIsTooCloseAndOnTimeout() {
		assertEquals(GatherEnd.GROUP_READY, GatherRules.endReason(TUNING, 200, 10, true, true, false, true, false, false,
				2, 3, 3, true, false));
		assertEquals(GatherEnd.NO_MORE_COMING, GatherRules.endReason(TUNING, 200, 10, true, true, false, true, false,
				false, 1, 2, 3, false, false),
				"the second arriving with no more coming releases the group");
		assertEquals(GatherEnd.NO_OTHERS_LEFT, GatherRules.endReason(TUNING, 200, 10, true, true, false, true, false,
				false, 0, 1, 3, false, true),
				"nobody else left after others waited together releases the wait");
		assertEquals(GatherEnd.PLAYER_TOO_CLOSE, GatherRules.endReason(TUNING, 200, 10, true, true, false, true, true,
				false, 1, 1, 3, true, false));
		assertEquals(GatherEnd.TIMED_OUT, GatherRules.endReason(TUNING, 200, 200, true, true, false, true, false, false,
				1, 1, 3, true, false));
		assertNull(GatherRules.endReason(TUNING, 200, 199, true, true, false, true, false, false, 1, 1, 3, true, false));
	}

	@Test
	void theEndConditionsGivePriorityToTheMechanicOffTheMonsterTheHitAndTheTarget() {
		GatherTuning off = new GatherTuning(false, List.of(2, 4), 12, 3, 4, 2, 80, 120, 6, SKIPPED);
		assertEquals(GatherEnd.DISABLED, GatherRules.endReason(off, 200, 10, false, false, true, false, true, true, 0,
				1, 3, false, false));
		assertEquals(GatherEnd.LEFT_LEVEL, GatherRules.endReason(TUNING, 200, 10, false, false, true, false, true, true,
				0, 1, 3, false, false));
		assertEquals(GatherEnd.DIED, GatherRules.endReason(TUNING, 200, 10, false, true, true, false, true, true, 0, 1,
				3, false, false));
		assertEquals(GatherEnd.HIT, GatherRules.endReason(TUNING, 200, 10, true, true, true, false, true, true, 0, 1, 3,
				false, false));
		assertEquals(GatherEnd.TARGET_GONE, GatherRules.endReason(TUNING, 200, 10, true, true, false, false, true, true,
				0, 1, 3, false, false));
		assertEquals(GatherEnd.TAKEOVER, GatherRules.endReason(TUNING, 200, 10, true, true, false, true, false, true, 1,
				1, 3, true, false));

		assertTrue(GatherRules.restoresTarget(GatherEnd.GROUP_READY));
		assertTrue(GatherRules.restoresTarget(GatherEnd.NO_MORE_COMING));
		assertTrue(GatherRules.restoresTarget(GatherEnd.NO_OTHERS_LEFT));
		assertTrue(GatherRules.restoresTarget(GatherEnd.TIMED_OUT));
		assertTrue(GatherRules.restoresTarget(GatherEnd.PLAYER_TOO_CLOSE));
		assertTrue(GatherRules.restoresTarget(GatherEnd.DISABLED));
		assertFalse(GatherRules.restoresTarget(GatherEnd.HIT));
		assertFalse(GatherRules.restoresTarget(GatherEnd.TARGET_GONE));
		assertFalse(GatherRules.restoresTarget(GatherEnd.DIED));
		assertFalse(GatherRules.restoresTarget(GatherEnd.LEFT_LEVEL));
		assertFalse(GatherRules.restoresTarget(GatherEnd.TAKEOVER));

		assertFalse(GatherRules.stopsNavigation(GatherEnd.LEFT_LEVEL));
		assertFalse(GatherRules.stopsNavigation(GatherEnd.DIED));
		assertFalse(GatherRules.stopsNavigation(GatherEnd.TAKEOVER));
		assertTrue(GatherRules.stopsNavigation(GatherEnd.TIMED_OUT));
		assertTrue(GatherRules.stopsNavigation(GatherEnd.HIT));
	}

	@Test
	void theTuningRejectsInvalidOptions() {
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(4, 2), 12, 3, 4, 2, 80, 120, 6, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2, 2), 12, 3, 4, 2, 80, 120, 6, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2), 12, 3, 4, 2, 80, 120, 6, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2, 4), 0, 3, 4, 2, 80, 120, 6, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2, 4), 65, 3, 4, 2, 80, 120, 6, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2, 4), 12, 1, 4, 2, 80, 120, 6, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2, 4), 12, 13, 4, 2, 80, 120, 6, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2, 4), 12, 3, 1, 2, 80, 120, 6, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2, 4), 12, 3, 13, 2, 80, 120, 6, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2, 4), 12, 3, 4, -1, 80, 120, 6, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2, 4), 12, 3, 4, 9, 80, 120, 6, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2, 4), 12, 3, 4, 2, 19, 120, 6, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2, 4), 12, 3, 4, 2, 401, 120, 6, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2, 4), 12, 3, 4, 2, 80, 19, 6, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2, 4), 12, 3, 4, 2, 80, 401, 6, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2, 4), 12, 3, 4, 2, 80, 120, 2, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new GatherTuning(true, List.of(2, 4), 12, 3, 4, 2, 80, 120, 17, SKIPPED));
	}
}
