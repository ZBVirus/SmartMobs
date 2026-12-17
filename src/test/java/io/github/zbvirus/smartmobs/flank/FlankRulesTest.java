package io.github.zbvirus.smartmobs.flank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import io.github.zbvirus.smartmobs.flank.FlankRules.Member;
import io.github.zbvirus.smartmobs.flank.FlankRules.Point;
import io.github.zbvirus.smartmobs.flank.FlankRules.Selection;

/**
 * The pure flanking rules: slot angles in order, the approach point geometry, the
 * safe-candidate fallback, member selection and caps, start and end conditions, the level
 * gate and steps, skipped types and option validation. No Minecraft class is involved.
 */
class FlankRulesTest {
	private static final List<String> SKIPPED = List.of("minecraft:wither", "minecraft:warden",
			"minecraft:zombified_piglin");
	private static final FlankTuning TUNING = new FlankTuning(true, 16, 24, 12, 180.0, 6, 8, 1.1, List.of(2, 3), 20,
			24, 16, SKIPPED);

	@Test
	void slotAnglesRunInOrderFromTheStraightLineToBothSides() {
		assertEquals(0.0, FlankRules.slotAngle(0, 180.0), 1.0e-9);
		assertEquals(90.0, FlankRules.slotAngle(1, 180.0), 1.0e-9);
		assertEquals(-90.0, FlankRules.slotAngle(2, 180.0), 1.0e-9);
		assertEquals(45.0, FlankRules.slotAngle(3, 180.0), 1.0e-9);
		assertEquals(-45.0, FlankRules.slotAngle(4, 180.0), 1.0e-9);
		assertEquals(135.0, FlankRules.slotAngle(5, 180.0), 1.0e-9);
		assertEquals(-135.0, FlankRules.slotAngle(6, 180.0), 1.0e-9);
		assertEquals(22.5, FlankRules.slotAngle(7, 180.0), 1.0e-9);
		assertEquals(-22.5, FlankRules.slotAngle(8, 180.0), 1.0e-9);

		assertEquals(0.0, FlankRules.slotAngle(0, 90.0), 1.0e-9);
		assertEquals(45.0, FlankRules.slotAngle(1, 90.0), 1.0e-9);
		assertEquals(-45.0, FlankRules.slotAngle(2, 90.0), 1.0e-9);
		assertEquals(22.5, FlankRules.slotAngle(3, 90.0), 1.0e-9);
		assertEquals(-22.5, FlankRules.slotAngle(4, 90.0), 1.0e-9);
		assertEquals(67.5, FlankRules.slotAngle(5, 90.0), 1.0e-9);
		assertEquals(-67.5, FlankRules.slotAngle(6, 90.0), 1.0e-9);

		assertEquals(0.0, FlankRules.slotAngle(0, 0.0), 1.0e-9);
		assertEquals(0.0, FlankRules.slotAngle(3, 0.0), 1.0e-9);
		assertEquals(180.0, FlankRules.slotAngle(1, 360.0), 1.0e-9);
		assertEquals(180.0, FlankRules.slotAngle(2, 360.0), 1.0e-9);
		assertEquals(90.0, FlankRules.slotAngle(3, 360.0), 1.0e-9);
		assertEquals(-90.0, FlankRules.slotAngle(4, 360.0), 1.0e-9);

		assertThrows(IllegalArgumentException.class, () -> FlankRules.slotAngle(-1, 180.0));
		assertThrows(IllegalArgumentException.class, () -> FlankRules.slotAngle(0, -1.0));
		assertThrows(IllegalArgumentException.class, () -> FlankRules.slotAngle(0, 361.0));
	}

	@Test
	void theApproachPointLiesAtMeleeDistanceAroundTheTargetRotatedByTheSlotAngle() {
		Point straight = FlankRules.approachPoint(0, 0, 10, 0, 0, 180.0);
		assertEquals(2.5, straight.x(), 1.0e-9);
		assertEquals(0.0, straight.z(), 1.0e-9);

		Point right = FlankRules.approachPoint(0, 0, 10, 0, 1, 180.0);
		assertEquals(0.0, right.x(), 1.0e-9);
		assertEquals(2.5, right.z(), 1.0e-9);

		Point left = FlankRules.approachPoint(0, 0, 10, 0, 2, 180.0);
		assertEquals(0.0, left.x(), 1.0e-9);
		assertEquals(-2.5, left.z(), 1.0e-9);

		Point diagonal = FlankRules.approachPoint(0, 0, 10, 0, 3, 180.0);
		assertEquals(2.5 * Math.cos(Math.PI / 4), diagonal.x(), 1.0e-9);
		assertEquals(2.5 * Math.sin(Math.PI / 4), diagonal.z(), 1.0e-9);

		// Rotated with the monster's side: a monster north of the target is the base direction.
		Point northStraight = FlankRules.approachPoint(5, 5, 5, 15, 0, 180.0);
		assertEquals(5.0, northStraight.x(), 1.0e-9);
		assertEquals(7.5, northStraight.z(), 1.0e-9);
		Point northPlus = FlankRules.approachPoint(5, 5, 5, 15, 1, 180.0);
		assertEquals(2.5, northPlus.x(), 1.0e-9);
		assertEquals(5.0, northPlus.z(), 1.0e-9);

		// Coincident monster and target fall back to +X.
		Point coincident = FlankRules.approachPoint(2, 2, 2, 2, 0, 180.0);
		assertEquals(4.5, coincident.x(), 1.0e-9);
		assertEquals(2.0, coincident.z(), 1.0e-9);

		for (int slot = 0; slot < 8; slot++) {
			Point point = FlankRules.approachPoint(3, -4, 9, 2, slot, 180.0);
			assertEquals(FlankRules.MELEE_DISTANCE, Math.hypot(point.x() - 3, point.z() + 4), 1.0e-9,
					"slot " + slot + " stays at melee distance around the target");
		}

		List<Point> candidates = FlankRules.candidatePoints(0, 0, 10, 0, 3, 180.0);
		assertEquals(3, candidates.size());
		assertEquals(straight, candidates.get(0));
		assertEquals(right, candidates.get(1));
		assertEquals(left, candidates.get(2));
		assertThrows(IllegalArgumentException.class, () -> FlankRules.candidatePoints(0, 0, 1, 0, 0, 180.0));
	}

	@Test
	void anUnsafeApproachPointTriesTheNextFlankAngleAndStopsWhenEveryAngleIsUnsafe() {
		double tx = 0;
		double tz = 0;
		double mx = 10;
		double mz = 0;
		boolean[] dangerous = new boolean[4];

		Optional<Point> first = FlankRules.safeApproachPoint(tx, tz, mx, mz, 0, 4, 180.0, dangerous);
		assertEquals(FlankRules.approachPoint(tx, tz, mx, mz, 0, 180.0), first.orElseThrow());

		dangerous[0] = true;
		Optional<Point> next = FlankRules.safeApproachPoint(tx, tz, mx, mz, 0, 4, 180.0, dangerous);
		assertEquals(FlankRules.approachPoint(tx, tz, mx, mz, 1, 180.0), next.orElseThrow(),
				"the next flank angle is used when the own slot is unsafe");

		dangerous[0] = true;
		dangerous[1] = true;
		dangerous[2] = false;
		dangerous[3] = true;
		Optional<Point> third = FlankRules.safeApproachPoint(tx, tz, mx, mz, 0, 4, 180.0, dangerous);
		assertEquals(FlankRules.approachPoint(tx, tz, mx, mz, 2, 180.0), third.orElseThrow());

		// Starting at the last slot wraps round to slot 0.
		Optional<Point> wrapped = FlankRules.safeApproachPoint(tx, tz, mx, mz, 3, 4, 180.0, dangerous);
		assertEquals(FlankRules.approachPoint(tx, tz, mx, mz, 2, 180.0), wrapped.orElseThrow());

		boolean[] all = {true, true, true, true};
		assertTrue(FlankRules.safeApproachPoint(tx, tz, mx, mz, 0, 4, 180.0, all).isEmpty(),
				"no steering when every candidate angle is unsafe");
		assertEquals(FlankRules.approachPoint(tx, tz, mx, mz, 2, 180.0),
				FlankRules.safeApproachPoint(tx, tz, mx, mz, 2, 4, 180.0, null).orElseThrow(),
				"a null danger array treats every slot as safe");
		assertThrows(IllegalArgumentException.class,
				() -> FlankRules.safeApproachPoint(tx, tz, mx, mz, 4, 4, 180.0, dangerous));
		assertThrows(IllegalArgumentException.class,
				() -> FlankRules.safeApproachPoint(tx, tz, mx, mz, -1, 4, 180.0, dangerous));
	}

	@Test
	void memberSelectionIsNearestFirstCappedAndTiesAreBrokenById() {
		List<Member> candidates = List.of(
				new Member(1, 10, 0),
				new Member(2, 3, 0),
				new Member(3, 5, 0),
				new Member(4, 4, 0),
				new Member(5, 2, 0));
		Selection selection = FlankRules.selectGroup(candidates, 0, 0, 3);
		assertEquals(List.of(5, 2, 4), selection.members().stream().map(Member::id).toList());
		assertTrue(selection.contains(5));
		assertEquals(0, selection.slotOf(5));
		assertEquals(1, selection.slotOf(2));
		assertEquals(2, selection.slotOf(4));
		assertFalse(selection.contains(3), "the fourth is capped out");
		assertEquals(-1, selection.slotOf(99));
		assertEquals(3, selection.members().size(), "cap keeps only the nearest three");

		Selection ties = FlankRules.selectGroup(List.of(new Member(9, 2, 0), new Member(3, 2, 0)), 0, 0, 2);
		assertEquals(List.of(3, 9), ties.members().stream().map(Member::id).toList(),
				"ties are broken by id");
		assertThrows(IllegalArgumentException.class, () -> FlankRules.selectGroup(candidates, 0, 0, 0));
	}

	@Test
	void noFlankingStartsWithoutALeaderAtLevelOneOrWhenAnotherConditionFails() {
		assertTrue(FlankRules.canStart(TUNING, 2, "minecraft:zombie", true, true, true, 5.0, false, false));
		assertFalse(FlankRules.canStart(TUNING, 2, "minecraft:zombie", true, false, true, 5.0, false, false),
				"no flanking without a leader");
		assertFalse(FlankRules.canStart(TUNING, 1, "minecraft:zombie", true, true, true, 5.0, false, false),
				"level 1 does nothing");
		assertFalse(FlankRules.canStart(TUNING, 2, "minecraft:zombie", false, true, true, 5.0, false, false),
				"needs a target");
		assertFalse(FlankRules.canStart(TUNING, 2, "minecraft:zombie", true, true, false, 5.0, false, false),
				"only the selected flankers steer");
		assertFalse(FlankRules.canStart(TUNING, 2, "minecraft:zombie", true, true, true, 2.5, false, false),
				"inside melee range vanilla attack takes over");
		assertFalse(FlankRules.canStart(TUNING, 2, "minecraft:zombie", true, true, true, 5.0, true, false),
				"another behaviour taking over yields");
		assertFalse(FlankRules.canStart(TUNING, 2, "minecraft:zombie", true, true, true, 5.0, false, true),
				"a busy vanilla attack or panic goal is not interrupted");
		assertFalse(FlankRules.canStart(TUNING, 2, "minecraft:wither", true, true, true, 5.0, false, false),
				"skipped types never flank");

		FlankTuning off = new FlankTuning(false, 16, 24, 12, 180.0, 6, 8, 1.1, List.of(2, 3), 20, 24, 16, SKIPPED);
		assertFalse(FlankRules.canStart(off, 4, "minecraft:zombie", true, true, true, 5.0, false, false));
	}

	@Test
	void theEndConditionsStopSteeringWithPriority() {
		assertEquals(FlankEnd.DISABLED, FlankRules.endReason(
				new FlankTuning(false, 16, 24, 12, 180.0, 6, 8, 1.1, List.of(2, 3), 20, 24, 16, SKIPPED),
				true, true, true, true, true, false, 5.0, false));
		assertEquals(FlankEnd.LEFT_LEVEL,
				FlankRules.endReason(TUNING, true, false, true, true, true, false, 5.0, false));
		assertEquals(FlankEnd.DIED, FlankRules.endReason(TUNING, false, true, true, true, true, false, 5.0, false));
		assertEquals(FlankEnd.NO_TARGET,
				FlankRules.endReason(TUNING, true, true, false, true, true, false, 5.0, false));
		assertEquals(FlankEnd.YIELDING,
				FlankRules.endReason(TUNING, true, true, true, true, true, true, 5.0, false));
		assertEquals(FlankEnd.NO_LEADER,
				FlankRules.endReason(TUNING, true, true, true, false, true, false, 5.0, false));
		assertEquals(FlankEnd.NOT_SELECTED,
				FlankRules.endReason(TUNING, true, true, true, true, false, false, 5.0, false));
		assertEquals(FlankEnd.IN_ATTACK_RANGE,
				FlankRules.endReason(TUNING, true, true, true, true, true, false, 2.5, false));
		assertEquals(FlankEnd.VANILLA_BUSY,
				FlankRules.endReason(TUNING, true, true, true, true, true, false, 5.0, true));
		assertEquals(null, FlankRules.endReason(TUNING, true, true, true, true, true, false, 5.0, false));

		assertTrue(FlankRules.stopsNavigation(FlankEnd.DISABLED));
		assertTrue(FlankRules.stopsNavigation(FlankEnd.NO_TARGET));
		assertTrue(FlankRules.stopsNavigation(FlankEnd.NO_LEADER));
		assertTrue(FlankRules.stopsNavigation(FlankEnd.NOT_SELECTED));
		assertFalse(FlankRules.stopsNavigation(FlankEnd.YIELDING));
		assertFalse(FlankRules.stopsNavigation(FlankEnd.IN_ATTACK_RANGE));
		assertFalse(FlankRules.stopsNavigation(FlankEnd.VANILLA_BUSY));
		assertFalse(FlankRules.stopsNavigation(FlankEnd.DIED));
		assertFalse(FlankRules.stopsNavigation(FlankEnd.LEFT_LEVEL));
	}

	@Test
	void thePerLevelValuesUseTheHighValuesFromTheSecondStep() {
		assertEquals(2, TUNING.baseLevel());
		assertEquals(3, TUNING.highLevel());
		assertFalse(TUNING.activeAt(1));
		assertTrue(TUNING.activeAt(2));
		assertTrue(TUNING.activeAt(3));
		assertTrue(TUNING.activeAt(4));
		assertEquals(16, TUNING.leaderRadiusFor(2));
		assertEquals(24, TUNING.leaderRadiusFor(3));
		assertEquals(24, TUNING.leaderRadiusFor(4));
		assertEquals(6, TUNING.maxFlankersFor(2));
		assertEquals(8, TUNING.maxFlankersFor(3));
		assertEquals(8, TUNING.maxFlankersFor(4));

		FlankTuning custom = new FlankTuning(true, 10, 30, 12, 180.0, 4, 9, 1.1, List.of(2, 4), 20, 24, 16, SKIPPED);
		assertEquals(10, custom.leaderRadiusFor(3), "level 3 is still below the second step of [2, 4]");
		assertEquals(30, custom.leaderRadiusFor(4));
		assertEquals(4, custom.maxFlankersFor(3));
		assertEquals(9, custom.maxFlankersFor(4));

		FlankTuning startsAtOne = new FlankTuning(true, 16, 24, 12, 180.0, 6, 8, 1.1, List.of(1, 3), 20, 24, 16,
				SKIPPED);
		assertFalse(startsAtOne.activeAt(1), "level 1 never runs even when the first step is lowered to 1");
		assertTrue(startsAtOne.activeAt(2));
		assertTrue(custom.isSkipped("minecraft:wither"));
		assertTrue(custom.isSkipped("minecraft:warden"));
		assertTrue(custom.isSkipped("minecraft:zombified_piglin"));
	}

	@Test
	void theTuningRejectsInvalidOptions() {
		assertThrows(IllegalArgumentException.class,
				() -> new FlankTuning(true, 16, 24, 12, 180.0, 6, 8, 1.1, List.of(3, 2), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new FlankTuning(true, 16, 24, 12, 180.0, 6, 8, 1.1, List.of(2, 2), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new FlankTuning(true, 16, 24, 12, 180.0, 6, 8, 1.1, List.of(2), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new FlankTuning(true, 0, 24, 12, 180.0, 6, 8, 1.1, List.of(2, 3), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new FlankTuning(true, 16, 65, 12, 180.0, 6, 8, 1.1, List.of(2, 3), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new FlankTuning(true, 16, 24, 0, 180.0, 6, 8, 1.1, List.of(2, 3), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new FlankTuning(true, 16, 24, 12, -1.0, 6, 8, 1.1, List.of(2, 3), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new FlankTuning(true, 16, 24, 12, 361.0, 6, 8, 1.1, List.of(2, 3), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new FlankTuning(true, 16, 24, 12, Double.NaN, 6, 8, 1.1, List.of(2, 3), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new FlankTuning(true, 16, 24, 12, 180.0, 0, 8, 1.1, List.of(2, 3), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new FlankTuning(true, 16, 24, 12, 180.0, 6, 17, 1.1, List.of(2, 3), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new FlankTuning(true, 16, 24, 12, 180.0, 6, 8, 0.4, List.of(2, 3), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new FlankTuning(true, 16, 24, 12, 180.0, 6, 8, 1.1, List.of(2, 3), 1, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new FlankTuning(true, 16, 24, 12, 180.0, 6, 8, 1.1, List.of(2, 3), 20, 0, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new FlankTuning(true, 16, 24, 12, 180.0, 6, 8, 1.1, List.of(2, 3), 20, 24, 0, SKIPPED));
	}
}
