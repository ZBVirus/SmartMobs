package io.github.zbvirus.smartmobs.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import io.github.zbvirus.smartmobs.pack.PackHuntRules.Hunter;
import io.github.zbvirus.smartmobs.pack.PackHuntRules.Point;
import io.github.zbvirus.smartmobs.pack.PackHuntRules.Selection;

/**
 * The pure pack hunting rules: pack membership, tamed exclusion, nearest-first caps, the
 * cut-off role and point geometry, the candidate fallback order, unsafe fallback, start
 * and end conditions, the level gate and steps, prey type checks and option validation.
 * No Minecraft class is involved.
 */
class PackHuntRulesTest {
	private static final List<String> PREY = List.of("minecraft:sheep", "minecraft:rabbit", "minecraft:chicken");
	private static final List<String> SKIPPED = List.of("minecraft:wither", "minecraft:warden",
			"minecraft:zombified_piglin");
	private static final PackHuntTuning TUNING = new PackHuntTuning(true, 16, 20, 4, 6, PREY, 1.1, 4, List.of(2, 3), 20,
			24, 16, SKIPPED);

	@Test
	void packsFormOnlyWithAtLeastTwoSameTypeWildHuntersAndAnAllowedPrey() {
		List<Hunter> candidates = List.of(
				new Hunter(1, "minecraft:wolf", 10, 0, false),
				new Hunter(2, "minecraft:wolf", 3, 0, false),
				new Hunter(3, "minecraft:fox", 2, 0, false),
				new Hunter(4, "minecraft:wolf", 5, 0, false),
				new Hunter(5, "minecraft:wolf", 2, 0, true),
				new Hunter(6, "minecraft:wolf", 1, 0, false));

		Selection selection = PackHuntRules.selectPack(candidates, "minecraft:wolf", "minecraft:sheep", PREY, 0, 0,
				12, 3);
		assertTrue(selection.formsPack());
		assertEquals(List.of(6, 2, 4), selection.members().stream().map(Hunter::id).toList(),
				"only wild same-type hunters count, ordered nearest the prey first and capped");
		assertEquals(6, selection.cutOffId(), "the nearest hunter takes the cut-off role");
		assertEquals(0, selection.slotOf(6));
		assertEquals(1, selection.slotOf(2));
		assertTrue(selection.contains(4));
		assertFalse(selection.contains(1), "the fourth wild same-type hunter is capped out");
		assertFalse(selection.contains(3), "another entity type never joins");
		assertFalse(selection.contains(5), "a tamed wolf never joins");
		assertEquals(-1, selection.slotOf(99));

		Selection wrongPrey = PackHuntRules.selectPack(candidates, "minecraft:wolf", "minecraft:cow", PREY, 0, 0, 12,
				3);
		assertTrue(wrongPrey.members().isEmpty(), "a prey type outside packHuntPreyTypes never forms a pack");

		Selection single = PackHuntRules.selectPack(candidates, "minecraft:fox", "minecraft:sheep", PREY, 0, 0, 12, 3);
		assertTrue(single.members().isEmpty(), "one hunter of a type is never a pack");

		Selection tamedOnly = PackHuntRules.selectPack(List.of(
				new Hunter(1, "minecraft:wolf", 1, 0, true),
				new Hunter(2, "minecraft:wolf", 2, 0, true)),
				"minecraft:wolf", "minecraft:sheep", PREY, 0, 0, 12, 3);
		assertTrue(tamedOnly.members().isEmpty(), "tamed wolves never form a pack");

		Selection outside = PackHuntRules.selectPack(List.of(
				new Hunter(1, "minecraft:wolf", 1, 0, false),
				new Hunter(2, "minecraft:wolf", 13, 0, false)),
				"minecraft:wolf", "minecraft:sheep", PREY, 0, 0, 12, 3);
		assertTrue(outside.members().isEmpty(), "a hunter beyond the radius does not count");

		assertTrue(PackHuntRules.isPrey("minecraft:sheep", PREY));
		assertTrue(PackHuntRules.isPrey("minecraft:rabbit", PREY));
		assertFalse(PackHuntRules.isPrey("minecraft:cow", PREY));
		assertFalse(PackHuntRules.isPrey(null, PREY));
		assertThrows(IllegalArgumentException.class,
				() -> PackHuntRules.selectPack(candidates, "minecraft:wolf", "minecraft:sheep", PREY, 0, 0, 12, 0));
		assertThrows(IllegalArgumentException.class,
				() -> PackHuntRules.selectPack(candidates, "minecraft:wolf", "minecraft:sheep", PREY, 0, 0, 0, 3));
	}

	@Test
	void thePackIsOrderedNearestFirstAndTiesBreakById() {
		List<Hunter> candidates = List.of(
				new Hunter(9, "minecraft:wolf", 2, 0, false),
				new Hunter(3, "minecraft:wolf", 2, 0, false),
				new Hunter(7, "minecraft:wolf", 1, 0, false),
				new Hunter(5, "minecraft:wolf", 4, 0, false));
		Selection selection = PackHuntRules.selectPack(candidates, "minecraft:wolf", "minecraft:chicken", PREY, 0, 0,
				16, 2);
		assertEquals(List.of(7, 3), selection.members().stream().map(Hunter::id).toList());
		assertEquals(2, selection.members().size(), "the cap keeps only the nearest hunters");
	}

	@Test
	void theCutOffPointLiesOnTheFarSideOfThePreyFromTheNearestPackMate() {
		List<Hunter> others = List.of(new Hunter(2, "minecraft:wolf", 0, -4, false));
		Point point = PackHuntRules.interceptPoint(0, 0, 1, 0, others, 4);
		assertEquals(0.0, point.x(), 1.0e-9);
		assertEquals(4.0, point.z(), 1.0e-9, "the point is on the far side of the prey from the other hunter");
		assertEquals(4.0, Math.hypot(point.x(), point.z()), 1.0e-9, "the point is the intercept distance from the prey");

		List<Hunter> nearer = List.of(
				new Hunter(1, "minecraft:wolf", -10, 0, false),
				new Hunter(2, "minecraft:wolf", 5, 0, false));
		Point fromNearest = PackHuntRules.interceptPoint(0, 0, 2, 0, nearer, 4);
		assertEquals(-4.0, fromNearest.x(), 1.0e-9, "the nearest other hunter to the cut-off hunter defines the side");
		assertEquals(0.0, fromNearest.z(), 1.0e-9);
	}

	@Test
	void theFallbackCandidatesGoRoundThePreyNearestToTheFarSideFirst() {
		List<Hunter> others = List.of(new Hunter(2, "minecraft:wolf", 0, -4, false));
		List<Point> candidates = PackHuntRules.candidatePoints(0, 0, 1, 0, others, 4);
		assertEquals(PackHuntRules.CANDIDATE_COUNT, candidates.size());
		assertPoint(0, 4, candidates.get(0), "far side first");
		assertPoint(-4, 0, candidates.get(1), "+90 degree side next");
		assertPoint(4, 0, candidates.get(2), "-90 degree side next");
		assertPoint(0, -4, candidates.get(3), "near side last");

		Point farSide = candidates.get(0);
		double previous = -1.0;
		for (Point candidate : candidates) {
			assertEquals(4.0, Math.hypot(candidate.x(), candidate.z()), 1.0e-9,
					"every candidate is at the intercept distance from the prey");
			double distance = Math.hypot(candidate.x() - farSide.x(), candidate.z() - farSide.z());
			assertTrue(distance >= previous - 1.0e-9, "candidates are ordered nearest to the far-side point first");
			previous = distance;
		}

		List<Point> noOther = PackHuntRules.candidatePoints(0, 0, 1, 0, List.of(), 4);
		assertPoint(4, 0, noOther.get(0), "with no other hunter the fallback direction is +X");

		List<Point> otherOnPrey = PackHuntRules.candidatePoints(0, 0, 2, 0,
				List.of(new Hunter(2, "minecraft:wolf", 0, 0, false)), 4);
		assertPoint(-4, 0, otherOnPrey.get(0),
				"an other hunter on the prey falls back to the direction away from the cut-off hunter through the prey");

		assertThrows(IllegalArgumentException.class,
				() -> PackHuntRules.candidatePoints(0, 0, 1, 0, others, 0.0));
	}

	private static void assertPoint(double x, double z, Point point, String message) {
		assertEquals(x, point.x(), 1.0e-9, message);
		assertEquals(z, point.z(), 1.0e-9, message);
	}

	@Test
	void anUnsafeCutOffPointTriesTheNextCandidateAndStopsWhenEveryCandidateIsUnsafe() {
		List<Point> candidates = PackHuntRules.candidatePoints(0, 0, 1, 0,
				List.of(new Hunter(2, "minecraft:wolf", 0, -4, false)), 4);
		boolean[] dangerous = new boolean[candidates.size()];

		Optional<Point> first = PackHuntRules.safeInterceptPoint(candidates, dangerous);
		assertEquals(candidates.get(0), first.orElseThrow());

		dangerous[0] = true;
		Optional<Point> next = PackHuntRules.safeInterceptPoint(candidates, dangerous);
		assertEquals(candidates.get(1), next.orElseThrow(), "the next candidate around the prey is used");

		dangerous[0] = true;
		dangerous[1] = true;
		dangerous[2] = false;
		dangerous[3] = true;
		assertEquals(candidates.get(2), PackHuntRules.safeInterceptPoint(candidates, dangerous).orElseThrow());

		boolean[] all = {true, true, true, true};
		assertTrue(PackHuntRules.safeInterceptPoint(candidates, all).isEmpty(),
				"when every candidate is unsafe nobody cuts off this pass");
		assertEquals(candidates.get(0), PackHuntRules.safeInterceptPoint(candidates, null).orElseThrow(),
				"a null danger array treats every candidate as safe");
		assertTrue(PackHuntRules.safeInterceptPoint(List.of(), dangerous).isEmpty());
	}

	@Test
	void noCutOffStartsAtLevelOneOrWhenAConditionFails() {
		assertTrue(PackHuntRules.canStart(TUNING, 2, "minecraft:wolf", true, false, true, true, true, 5.0, false, false));
		assertFalse(PackHuntRules.canStart(TUNING, 1, "minecraft:wolf", true, false, true, true, true, 5.0, false,
				false), "level 1 does nothing");
		assertFalse(PackHuntRules.canStart(TUNING, 2, "minecraft:wolf", false, false, true, true, true, 5.0, false,
				false), "the target must be an allowed prey animal");
		assertFalse(PackHuntRules.canStart(TUNING, 2, "minecraft:wolf", true, true, true, true, true, 5.0, false,
				false), "a tamed wolf never joins");
		assertFalse(PackHuntRules.canStart(TUNING, 2, "minecraft:wolf", true, false, false, true, true, 5.0, false,
				false), "needs a target");
		assertFalse(PackHuntRules.canStart(TUNING, 2, "minecraft:wolf", true, false, true, false, true, 5.0, false,
				false), "needs at least two same-type hunters");
		assertFalse(PackHuntRules.canStart(TUNING, 2, "minecraft:wolf", true, false, true, true, false, 5.0, false,
				false), "only the nearest hunter cuts off");
		assertFalse(PackHuntRules.canStart(TUNING, 2, "minecraft:wolf", true, false, true, true, true, 2.5, false,
				false), "inside melee range vanilla attack takes over");
		assertFalse(PackHuntRules.canStart(TUNING, 2, "minecraft:wolf", true, false, true, true, true, 5.0, true,
				false), "another behaviour taking over yields");
		assertFalse(PackHuntRules.canStart(TUNING, 2, "minecraft:wolf", true, false, true, true, true, 5.0, false,
				true), "a busy vanilla attack or panic goal is not interrupted");
		assertFalse(PackHuntRules.canStart(TUNING, 2, "minecraft:wither", true, false, true, true, true, 5.0, false,
				false), "skipped types never hunt in a pack");

		PackHuntTuning off = new PackHuntTuning(false, 16, 20, 4, 6, PREY, 1.1, 4, List.of(2, 3), 20, 24, 16, SKIPPED);
		assertFalse(PackHuntRules.canStart(off, 4, "minecraft:wolf", true, false, true, true, true, 5.0, false, false));
	}

	@Test
	void theEndConditionsStopSteeringWithPriority() {
		PackHuntTuning off = new PackHuntTuning(false, 16, 20, 4, 6, PREY, 1.1, 4, List.of(2, 3), 20, 24, 16, SKIPPED);
		assertEquals(PackHuntEnd.DISABLED, PackHuntRules.endReason(off, true, true, true, true, false, false, true, true,
				5.0, false));
		assertEquals(PackHuntEnd.LEFT_LEVEL, PackHuntRules.endReason(TUNING, true, false, true, true, false, false, true,
				true, 5.0, false));
		assertEquals(PackHuntEnd.DIED, PackHuntRules.endReason(TUNING, false, true, true, true, false, false, true, true,
				5.0, false));
		assertEquals(PackHuntEnd.NO_TARGET, PackHuntRules.endReason(TUNING, true, true, false, true, false, false, true,
				true, 5.0, false));
		assertEquals(PackHuntEnd.INVALID_TARGET, PackHuntRules.endReason(TUNING, true, true, true, false, false, false,
				true, true, 5.0, false));
		assertEquals(PackHuntEnd.TAMED, PackHuntRules.endReason(TUNING, true, true, true, true, true, false, true, true,
				5.0, false));
		assertEquals(PackHuntEnd.YIELDING, PackHuntRules.endReason(TUNING, true, true, true, true, false, true, true, true,
				5.0, false));
		assertEquals(PackHuntEnd.NO_PACK, PackHuntRules.endReason(TUNING, true, true, true, true, false, false, false,
				true, 5.0, false));
		assertEquals(PackHuntEnd.NOT_CUT_OFF, PackHuntRules.endReason(TUNING, true, true, true, true, false, false, true,
				false, 5.0, false));
		assertEquals(PackHuntEnd.IN_ATTACK_RANGE, PackHuntRules.endReason(TUNING, true, true, true, true, false, false,
				true, true, 2.5, false));
		assertEquals(PackHuntEnd.VANILLA_BUSY, PackHuntRules.endReason(TUNING, true, true, true, true, false, false, true,
				true, 5.0, true));
		assertNull(PackHuntRules.endReason(TUNING, true, true, true, true, false, false, true, true, 5.0, false));

		assertTrue(PackHuntRules.stopsNavigation(PackHuntEnd.DISABLED));
		assertTrue(PackHuntRules.stopsNavigation(PackHuntEnd.NO_TARGET));
		assertTrue(PackHuntRules.stopsNavigation(PackHuntEnd.INVALID_TARGET));
		assertTrue(PackHuntRules.stopsNavigation(PackHuntEnd.TAMED));
		assertTrue(PackHuntRules.stopsNavigation(PackHuntEnd.NO_PACK));
		assertTrue(PackHuntRules.stopsNavigation(PackHuntEnd.NOT_CUT_OFF));
		assertFalse(PackHuntRules.stopsNavigation(PackHuntEnd.YIELDING));
		assertFalse(PackHuntRules.stopsNavigation(PackHuntEnd.IN_ATTACK_RANGE));
		assertFalse(PackHuntRules.stopsNavigation(PackHuntEnd.VANILLA_BUSY));
		assertFalse(PackHuntRules.stopsNavigation(PackHuntEnd.DIED));
		assertFalse(PackHuntRules.stopsNavigation(PackHuntEnd.LEFT_LEVEL));
	}

	@Test
	void thePerLevelValuesUseTheHighValuesFromTheSecondStep() {
		assertEquals(2, TUNING.baseLevel());
		assertEquals(3, TUNING.highLevel());
		assertFalse(TUNING.activeAt(1));
		assertTrue(TUNING.activeAt(2));
		assertTrue(TUNING.activeAt(3));
		assertTrue(TUNING.activeAt(4));
		assertEquals(16, TUNING.radiusFor(2));
		assertEquals(20, TUNING.radiusFor(3));
		assertEquals(20, TUNING.radiusFor(4));
		assertEquals(4, TUNING.maxHuntersFor(2));
		assertEquals(6, TUNING.maxHuntersFor(3));
		assertEquals(6, TUNING.maxHuntersFor(4));
		assertTrue(TUNING.isPrey("minecraft:sheep"));
		assertTrue(TUNING.isPrey("minecraft:rabbit"));
		assertTrue(TUNING.isPrey("minecraft:chicken"));
		assertFalse(TUNING.isPrey("minecraft:cow"));
		assertTrue(TUNING.isSkipped("minecraft:wither"));
		assertTrue(TUNING.isSkipped("minecraft:warden"));
		assertTrue(TUNING.isSkipped("minecraft:zombified_piglin"));

		PackHuntTuning custom = new PackHuntTuning(true, 10, 30, 3, 9, PREY, 1.1, 4, List.of(2, 4), 20, 24, 16, SKIPPED);
		assertEquals(10, custom.radiusFor(3), "level 3 is still below the second step of [2, 4]");
		assertEquals(30, custom.radiusFor(4));
		assertEquals(3, custom.maxHuntersFor(3));
		assertEquals(9, custom.maxHuntersFor(4));

		PackHuntTuning startsAtOne = new PackHuntTuning(true, 16, 20, 4, 6, PREY, 1.1, 4, List.of(1, 4), 20, 24, 16,
				SKIPPED);
		assertFalse(startsAtOne.activeAt(1), "level 1 never runs even when the first step is lowered to 1");
		assertTrue(startsAtOne.activeAt(2));
		assertEquals(16, startsAtOne.radiusFor(2));
		assertEquals(20, startsAtOne.radiusFor(4));
	}

	@Test
	void theTuningRejectsInvalidOptions() {
		assertThrows(IllegalArgumentException.class,
				() -> new PackHuntTuning(true, 16, 20, 4, 6, PREY, 1.1, 4, List.of(3, 2), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new PackHuntTuning(true, 16, 20, 4, 6, PREY, 1.1, 4, List.of(2, 2), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new PackHuntTuning(true, 16, 20, 4, 6, PREY, 1.1, 4, List.of(2), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new PackHuntTuning(true, 0, 20, 4, 6, PREY, 1.1, 4, List.of(2, 3), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new PackHuntTuning(true, 16, 65, 4, 6, PREY, 1.1, 4, List.of(2, 3), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new PackHuntTuning(true, 16, 20, 0, 6, PREY, 1.1, 4, List.of(2, 3), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new PackHuntTuning(true, 16, 20, 4, 17, PREY, 1.1, 4, List.of(2, 3), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new PackHuntTuning(true, 16, 20, 4, 6, PREY, 0.4, 4, List.of(2, 3), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new PackHuntTuning(true, 16, 20, 4, 6, PREY, 1.1, 0, List.of(2, 3), 20, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new PackHuntTuning(true, 16, 20, 4, 6, PREY, 1.1, 4, List.of(2, 3), 1, 24, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new PackHuntTuning(true, 16, 20, 4, 6, PREY, 1.1, 4, List.of(2, 3), 20, 0, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new PackHuntTuning(true, 16, 20, 4, 6, PREY, 1.1, 4, List.of(2, 3), 20, 24, 0, SKIPPED));
	}
}
