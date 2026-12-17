package io.github.zbvirus.smartmobs.formation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.github.zbvirus.smartmobs.formation.BattleLinesRules.Member;
import io.github.zbvirus.smartmobs.formation.BattleLinesRules.Point;
import io.github.zbvirus.smartmobs.formation.BattleLinesRules.Selection;

/**
 * The pure front-and-back-line rules: member selection and caps, the ranged standing point
 * behind the nearest melee ally, the melee centre point and lateral offsets, the start and
 * end conditions, per-level values, skipped types and option validation. No Minecraft class
 * is involved.
 */
class BattleLinesRulesTest {
	private static final List<String> SKIPPED = List.of("minecraft:wither", "minecraft:warden",
			"minecraft:zombified_piglin");
	private static final BattleLinesTuning TUNING = new BattleLinesTuning(true, 16, 24, 8, 12, 4, true, 6, 24, 1.1,
			List.of(2, 3), 20, 16, SKIPPED);

	@Test
	void noFormationStartsWithoutALeaderAndLevelOneOrASwitchedOffMechanicDoesNothing() {
		assertTrue(BattleLinesRules.canRangedFormation(TUNING, 2, "minecraft:skeleton", true, true, true));
		assertFalse(BattleLinesRules.canRangedFormation(TUNING, 2, "minecraft:skeleton", true, true, false),
				"no formation without a leader");
		assertFalse(BattleLinesRules.canRangedFormation(TUNING, 1, "minecraft:skeleton", true, true, true),
				"level 1 does nothing");
		assertFalse(BattleLinesRules.canRangedFormation(TUNING, 2, "minecraft:skeleton", false, true, true),
				"no target");
		assertFalse(BattleLinesRules.canRangedFormation(TUNING, 2, "minecraft:skeleton", true, false, true),
				"no melee ally to stand behind");

		assertTrue(BattleLinesRules.canMeleeFormation(TUNING, 2, "minecraft:zombie", true, true, true, 3.0));
		assertFalse(BattleLinesRules.canMeleeFormation(TUNING, 2, "minecraft:zombie", true, true, false, 3.0),
				"no formation without a leader");
		assertFalse(BattleLinesRules.canMeleeFormation(TUNING, 1, "minecraft:zombie", true, true, true, 3.0),
				"level 1 does nothing");
		assertFalse(BattleLinesRules.canMeleeFormation(TUNING, 2, "minecraft:zombie", true, true, true, 2.5),
				"a melee monster in vanilla attack range is not pulled away");
		assertFalse(BattleLinesRules.canMeleeFormation(TUNING, 2, "minecraft:zombie", true, false, true, 3.0),
				"cohesion needs another melee ally");

		BattleLinesTuning noCohesion = new BattleLinesTuning(true, 16, 24, 8, 12, 4, false, 6, 24, 1.1, List.of(2, 3), 20,
				16, SKIPPED);
		assertFalse(BattleLinesRules.canMeleeFormation(noCohesion, 2, "minecraft:zombie", true, true, true, 3.0),
				"meleeCohesionEnabled false turns melee grouping off");

		BattleLinesTuning off = new BattleLinesTuning(false, 16, 24, 8, 12, 4, true, 6, 24, 1.1, List.of(2, 3), 20, 16,
				SKIPPED);
		assertFalse(BattleLinesRules.canRangedFormation(off, 4, "minecraft:skeleton", true, true, true));
		assertFalse(BattleLinesRules.canMeleeFormation(off, 4, "minecraft:zombie", true, true, true, 5.0));
	}

	@Test
	void skippedTypesNeverTakePartInAFormation() {
		assertFalse(BattleLinesRules.canRangedFormation(TUNING, 4, "minecraft:wither", true, true, true));
		assertFalse(BattleLinesRules.canMeleeFormation(TUNING, 4, "minecraft:warden", true, true, true, 5.0));
		assertFalse(BattleLinesRules.canMeleeFormation(TUNING, 4, "minecraft:zombified_piglin", true, true, true, 5.0));
		assertTrue(BattleLinesRules.canMeleeFormation(TUNING, 4, "minecraft:zombie", true, true, true, 5.0));
	}

	@Test
	void memberSelectionCapsEachKindAndOrdersNearestTheTargetFirst() {
		List<Member> candidates = List.of(
				new Member(1, 10, 0, false),
				new Member(2, 3, 0, false),
				new Member(3, 5, 0, false),
				new Member(4, 4, 0, false),
				new Member(5, 9, 0, true),
				new Member(6, 2, 0, true),
				new Member(7, 6, 0, true));
		Selection selection = BattleLinesRules.selectFormation(candidates, 0, 0, 2);

		assertEquals(2, selection.melee().size());
		assertEquals(2, selection.melee().get(0).id(), "nearest melee to the target is first");
		assertEquals(4, selection.melee().get(1).id());
		assertEquals(2, selection.ranged().size());
		assertEquals(6, selection.ranged().get(0).id());
		assertEquals(7, selection.ranged().get(1).id());
		assertTrue(selection.contains(2, false));
		assertFalse(selection.contains(3, false), "the third melee is capped out");
		assertTrue(selection.contains(6, true));
		assertFalse(selection.contains(5, true), "the third ranged is capped out");
		assertEquals(List.of(4), selection.others(2, false).stream().map(Member::id).toList(),
				"others excludes the subject and stays nearest-first");
		assertEquals(List.of(7), selection.others(6, true).stream().map(Member::id).toList());

		Selection ties = BattleLinesRules.selectFormation(List.of(new Member(9, 2, 0, false),
				new Member(3, 2, 0, false)), 0, 0, 1);
		assertEquals(3, ties.melee().getFirst().id(), "ties are broken by id");
		assertThrows(IllegalArgumentException.class, () -> BattleLinesRules.selectFormation(candidates, 0, 0, 0));
	}

	@Test
	void theRangedStandingPointIsTwoBlocksBehindTheNearestMeleeAllyAndWithinTheStandoff() {
		OptionalPoint behind = point(BattleLinesRules.rangedStandingPoint(0, 0, 3, 0, 8));
		assertEquals(5.0, behind.x(), 1.0e-9, "two blocks behind the ally away from the target");
		assertEquals(0.0, behind.z(), 1.0e-9);
		assertEquals(5.0, Math.hypot(behind.x(), behind.z()), 1.0e-9);
		assertTrue(Math.hypot(behind.x(), behind.z()) <= 8.0, "within the standoff distance");

		// Diagonal: target (10, 10), ally (13, 14) at distance 5, so the point is 7 from the target.
		OptionalPoint diagonal = point(BattleLinesRules.rangedStandingPoint(10, 10, 13, 14, 8));
		double expectedLength = 7.0;
		double dx = diagonal.x() - 10;
		double dz = diagonal.z() - 10;
		assertEquals(expectedLength, Math.hypot(dx, dz), 1.0e-9);
		assertEquals(3.0 / 5.0, dx / expectedLength, 1.0e-9, "on the line from the target through the ally");
		assertEquals(4.0 / 5.0, dz / expectedLength, 1.0e-9);
		assertTrue(Math.hypot(diagonal.x() - 13, diagonal.z() - 14) > 1.9, "the ally is between point and target");

		// Ally at distance 7 with standoff 8: the point stops at 8, one block behind the ally.
		OptionalPoint capped = point(BattleLinesRules.rangedStandingPoint(0, 0, 7, 0, 8));
		assertEquals(8.0, capped.x(), 1.0e-9);
		assertEquals(8.0, Math.hypot(capped.x(), capped.z()), 1.0e-9);

		// Ally at or beyond the standoff distance: no point behind it inside the standoff.
		assertTrue(BattleLinesRules.rangedStandingPoint(0, 0, 8, 0, 8).isEmpty());
		assertTrue(BattleLinesRules.rangedStandingPoint(0, 0, 9, 0, 8).isEmpty());

		// Coincident ally and target falls back to +X.
		OptionalPoint coincident = point(BattleLinesRules.rangedStandingPoint(2, 2, 2, 2, 8));
		assertEquals(4.0, coincident.x(), 1.0e-9);
		assertEquals(2.0, coincident.z(), 1.0e-9);

		// A standoff shorter than two blocks still stays within the standoff.
		OptionalPoint shortStandoff = point(BattleLinesRules.rangedStandingPoint(0, 0, 0.5, 0, 1));
		assertEquals(1.0, shortStandoff.x(), 1.0e-9);
		assertThrows(IllegalArgumentException.class, () -> BattleLinesRules.rangedStandingPoint(0, 0, 1, 0, 0));
	}

	@Test
	void theMeleeCentrePointIsOffsetTowardTheTargetAndHasDistinctLateralOffsets() {
		List<Member> group = List.of(
				new Member(1, 4, 3, false),
				new Member(2, 4, 5, false),
				new Member(3, 5, 3, false),
				new Member(4, 5, 5, false));
		double centroidX = 4.5;
		double centroidZ = 4.0;
		double centroidDistance = Math.hypot(centroidX, centroidZ);

		Point first = BattleLinesRules.meleeCentrePoint(0, 0, group, 1);
		Point second = BattleLinesRules.meleeCentrePoint(0, 0, group, 2);
		Point third = BattleLinesRules.meleeCentrePoint(0, 0, group, 3);
		Point fourth = BattleLinesRules.meleeCentrePoint(0, 0, group, 4);

		assertTrue(Math.hypot(first.x(), first.z()) < centroidDistance, "the point is nudged toward the target");
		List<Point> points = List.of(first, second, third, fourth);
		for (int i = 0; i < points.size(); i++) {
			assertTrue(Math.hypot(points.get(i).x() - centroidX, points.get(i).z() - centroidZ) <= 1.2,
					"the point stays near the group centre");
			assertTrue(Math.hypot(points.get(i).x(), points.get(i).z()) < centroidDistance,
					"every member is nudged toward the target");
			for (int j = i + 1; j < points.size(); j++) {
				double gap = Math.hypot(points.get(i).x() - points.get(j).x(),
						points.get(i).z() - points.get(j).z());
				assertTrue(gap >= 0.39, "members choose distinct points, gap " + gap);
			}
		}

		assertEquals(0.0, BattleLinesRules.lateralOffset(0), 1.0e-9);
		assertEquals(0.4, BattleLinesRules.lateralOffset(1), 1.0e-9);
		assertEquals(-0.4, BattleLinesRules.lateralOffset(2), 1.0e-9);
		assertEquals(0.8, BattleLinesRules.lateralOffset(3), 1.0e-9);
		assertEquals(-0.8, BattleLinesRules.lateralOffset(4), 1.0e-9);
		assertThrows(IllegalArgumentException.class, () -> BattleLinesRules.lateralOffset(-1));

		// A group standing on the target still gets distinct points, falling back to +X/+Z axes.
		List<Member> onTarget = List.of(new Member(1, 0, 0, false), new Member(2, 0, 0, false));
		Point a = BattleLinesRules.meleeCentrePoint(0, 0, onTarget, 1);
		Point b = BattleLinesRules.meleeCentrePoint(0, 0, onTarget, 2);
		assertTrue(Math.hypot(a.x() - b.x(), a.z() - b.z()) >= 0.39, "coincident members still separate");

		assertThrows(IllegalArgumentException.class,
				() -> BattleLinesRules.meleeCentrePoint(0, 0, List.of(), 1));
		assertThrows(IllegalArgumentException.class,
				() -> BattleLinesRules.meleeCentrePoint(0, 0, group, 99));
	}

	@Test
	void thePerLevelValuesUseTheHighStandoffAndLeaderRadiusFromTheSecondStep() {
		assertEquals(2, TUNING.baseLevel());
		assertEquals(3, TUNING.highLevel());
		assertTrue(TUNING.activeAt(2));
		assertFalse(TUNING.activeAt(1));
		assertEquals(8, TUNING.rangedStandoffDistanceFor(1));
		assertEquals(8, TUNING.rangedStandoffDistanceFor(2));
		assertEquals(12, TUNING.rangedStandoffDistanceFor(3));
		assertEquals(12, TUNING.rangedStandoffDistanceFor(4));
		assertEquals(16, TUNING.leaderRadiusFor(2));
		assertEquals(24, TUNING.leaderRadiusFor(3));
		assertEquals(24, TUNING.leaderRadiusFor(4));

		BattleLinesTuning custom = new BattleLinesTuning(true, 10, 30, 7, 14, 4, true, 6, 24, 1.1, List.of(2, 4), 20, 16,
				SKIPPED);
		assertEquals(7, custom.rangedStandoffDistanceFor(3), "level 3 is still below the second step of [2, 4]");
		assertEquals(10, custom.leaderRadiusFor(3));
		assertEquals(14, custom.rangedStandoffDistanceFor(4));
		assertEquals(30, custom.leaderRadiusFor(4));
		assertTrue(custom.isSkipped("minecraft:wither"));
		assertTrue(custom.isSkipped("minecraft:warden"));
		assertTrue(custom.isSkipped("minecraft:zombified_piglin"));
	}

	@Test
	void theEndConditionsGivePriorityToTheMechanicOffAndLeavingAndCheckVanillaLast() {
		BattleLinesTuning off = new BattleLinesTuning(false, 16, 24, 8, 12, 4, true, 6, 24, 1.1, List.of(2, 3), 20, 16,
				SKIPPED);
		assertEquals(BattleLinesEnd.DISABLED, BattleLinesRules.endReason(off, true, true, true, true, true, true, true,
				false, false, false));
		assertEquals(BattleLinesEnd.LEFT_LEVEL, BattleLinesRules.endReason(TUNING, true, true, false, true, true, true, true,
				false, false, false));
		assertEquals(BattleLinesEnd.DIED, BattleLinesRules.endReason(TUNING, true, false, true, true, true, true, true,
				false, false, false));
		assertEquals(BattleLinesEnd.NO_TARGET, BattleLinesRules.endReason(TUNING, true, true, true, false, true, true, true,
				false, false, false));
		assertEquals(BattleLinesEnd.NO_LEADER, BattleLinesRules.endReason(TUNING, true, true, true, true, false, true, true,
				false, false, false));
		BattleLinesTuning noCohesion = new BattleLinesTuning(true, 16, 24, 8, 12, 4, false, 6, 24, 1.1, List.of(2, 3), 20,
				16, SKIPPED);
		assertEquals(BattleLinesEnd.COHESION_OFF, BattleLinesRules.endReason(noCohesion, false, true, true, true, true, true,
				true, false, false, false));
		assertNull(BattleLinesRules.endReason(noCohesion, true, true, true, true, true, true, true, false, false, false),
				"cohesion off does not end a ranged formation");
		assertEquals(BattleLinesEnd.NO_ALLY, BattleLinesRules.endReason(TUNING, true, true, true, true, true, false, true,
				false, false, false));
		assertEquals(BattleLinesEnd.NOT_SELECTED, BattleLinesRules.endReason(TUNING, true, true, true, true, true, true, false,
				false, false, false));
		assertEquals(BattleLinesEnd.IN_ATTACK_RANGE, BattleLinesRules.endReason(TUNING, false, true, true, true, true, true,
				true, true, false, false));
		assertEquals(BattleLinesEnd.VANILLA_BUSY, BattleLinesRules.endReason(TUNING, true, true, true, true, true, true, true,
				false, true, false));
		assertEquals(BattleLinesEnd.OUT_OF_STANDOFF, BattleLinesRules.endReason(TUNING, true, true, true, true, true, true,
				true, false, false, true));
		assertNull(BattleLinesRules.endReason(TUNING, true, true, true, true, true, true, true, false, false, false));
		assertNull(BattleLinesRules.endReason(TUNING, false, true, true, true, true, true, true, false, false, false));

		assertTrue(BattleLinesRules.stopsNavigation(BattleLinesEnd.DISABLED));
		assertTrue(BattleLinesRules.stopsNavigation(BattleLinesEnd.NO_TARGET));
		assertTrue(BattleLinesRules.stopsNavigation(BattleLinesEnd.NO_LEADER));
		assertTrue(BattleLinesRules.stopsNavigation(BattleLinesEnd.COHESION_OFF));
		assertTrue(BattleLinesRules.stopsNavigation(BattleLinesEnd.NO_ALLY));
		assertTrue(BattleLinesRules.stopsNavigation(BattleLinesEnd.NOT_SELECTED));
		assertFalse(BattleLinesRules.stopsNavigation(BattleLinesEnd.IN_ATTACK_RANGE));
		assertFalse(BattleLinesRules.stopsNavigation(BattleLinesEnd.VANILLA_BUSY));
		assertFalse(BattleLinesRules.stopsNavigation(BattleLinesEnd.OUT_OF_STANDOFF));
		assertFalse(BattleLinesRules.stopsNavigation(BattleLinesEnd.DIED));
		assertFalse(BattleLinesRules.stopsNavigation(BattleLinesEnd.LEFT_LEVEL));
	}

	@Test
	void theTuningRejectsInvalidOptions() {
		assertThrows(IllegalArgumentException.class,
				() -> new BattleLinesTuning(true, 16, 24, 8, 12, 4, true, 6, 24, 1.1, List.of(3, 2), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BattleLinesTuning(true, 16, 24, 8, 12, 4, true, 6, 24, 1.1, List.of(2, 2), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BattleLinesTuning(true, 16, 24, 8, 12, 4, true, 6, 24, 1.1, List.of(2), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BattleLinesTuning(true, 0, 24, 8, 12, 4, true, 6, 24, 1.1, List.of(2, 3), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BattleLinesTuning(true, 16, 65, 8, 12, 4, true, 6, 24, 1.1, List.of(2, 3), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BattleLinesTuning(true, 16, 24, 0, 12, 4, true, 6, 24, 1.1, List.of(2, 3), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BattleLinesTuning(true, 16, 24, 8, 65, 4, true, 6, 24, 1.1, List.of(2, 3), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BattleLinesTuning(true, 16, 24, 8, 12, 0, true, 6, 24, 1.1, List.of(2, 3), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BattleLinesTuning(true, 16, 24, 8, 12, 17, true, 6, 24, 1.1, List.of(2, 3), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BattleLinesTuning(true, 16, 24, 8, 12, 4, true, 0, 24, 1.1, List.of(2, 3), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BattleLinesTuning(true, 16, 24, 8, 12, 4, true, 6, 0, 1.1, List.of(2, 3), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BattleLinesTuning(true, 16, 24, 8, 12, 4, true, 6, 24, 0.4, List.of(2, 3), 20, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BattleLinesTuning(true, 16, 24, 8, 12, 4, true, 6, 24, 1.1, List.of(2, 3), 1, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BattleLinesTuning(true, 16, 24, 8, 12, 4, true, 6, 24, 1.1, List.of(2, 3), 20, 0, SKIPPED));
	}

	private record OptionalPoint(double x, double z) {
	}

	private static OptionalPoint point(java.util.Optional<Point> point) {
		assertTrue(point.isPresent(), "a standing point should be present");
		return new OptionalPoint(point.get().x(), point.get().z());
	}
}
