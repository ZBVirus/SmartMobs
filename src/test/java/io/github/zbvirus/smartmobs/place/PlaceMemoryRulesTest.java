package io.github.zbvirus.smartmobs.place;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.github.zbvirus.smartmobs.flee.HidePoint;

/**
 * The pure place memory rules: level gate and per-level radius and decay, tangent geometry,
 * side choice with hazard facts, line crossing, past-spot detection, start and end conditions
 * and option validation. No Minecraft class is involved.
 */
class PlaceMemoryRulesTest {
	private static final String ZOMBIE = "minecraft:zombie";
	private static final List<String> SKIPPED = List.of("minecraft:wither", "minecraft:warden",
			"minecraft:zombified_piglin");
	private static final PlaceMemoryTuning TUNING = new PlaceMemoryTuning(true, 8, 12, 300, 600, 3, 20, 16, 1.0, 100,
			List.of(2, 4), 256, 16, SKIPPED);

	@Test
	void nothingRunsAtLevelOneAndTheHighStepChangesRadiusAndDecay() {
		assertFalse(TUNING.activeAt(1));
		assertTrue(TUNING.activeAt(2));
		assertTrue(TUNING.activeAt(3));
		assertTrue(TUNING.activeAt(4));
		assertEquals(8, TUNING.radiusFor(2));
		assertEquals(8, TUNING.radiusFor(3));
		assertEquals(12, TUNING.radiusFor(4));
		assertEquals(6000L, TUNING.decayTicksFor(2));
		assertEquals(6000L, TUNING.decayTicksFor(3));
		assertEquals(12000L, TUNING.decayTicksFor(4));

		PlaceMemoryTuning custom = new PlaceMemoryTuning(true, 5, 9, 10, 20, 2, 20, 16, 1.0, 100, List.of(3, 4), 256,
				16, SKIPPED);
		assertFalse(custom.activeAt(2));
		assertTrue(custom.activeAt(3));
		assertEquals(5, custom.radiusFor(3));
		assertEquals(9, custom.radiusFor(4));
		assertEquals(200L, custom.decayTicksFor(3));
		assertEquals(400L, custom.decayTicksFor(4));

		PlaceMemoryTuning off = new PlaceMemoryTuning(false, 8, 12, 300, 600, 3, 20, 16, 1.0, 100, List.of(2, 4), 256,
				16, SKIPPED);
		assertFalse(off.activeAt(4));
		assertFalse(off.activeAt(2));
	}

	@Test
	void recordingUsesTheLevelOfTheDeathForRadiusAndDecay() {
		PlaceMemoryTuning tuning = new PlaceMemoryTuning(true, 8, 12, 300, 600, 2, 20, 16, 1.0, 100, List.of(2, 4),
				256, 16, SKIPPED);
		PlaceMemory base = new PlaceMemory();
		base.recordDeath("minecraft:overworld", ZOMBIE, 0, 0, 0, 0, 2, tuning);
		base.recordDeath("minecraft:overworld", ZOMBIE, 11, 0, 0, 10, 2, tuning);
		assertEquals(0, base.activeSpotCount(10), "two base-level deaths 11 blocks apart do not share a radius 8 spot");

		PlaceMemory high = new PlaceMemory();
		high.recordDeath("minecraft:overworld", ZOMBIE, 0, 0, 0, 0, 4, tuning);
		high.recordDeath("minecraft:overworld", ZOMBIE, 11, 0, 0, 10, 4, tuning);
		assertEquals(1, high.activeSpotCount(10), "at level 4 a radius 12 spot holds deaths 11 blocks apart");
		assertTrue(high.activeSpotNear("minecraft:overworld", ZOMBIE, 0, 0, 3000, 12).isPresent(),
				"a level 4 spot lasts until its 600 second decay");

		PlaceMemory low = new PlaceMemory();
		low.recordDeath("minecraft:overworld", ZOMBIE, 0, 0, 0, 0, 2, tuning);
		low.recordDeath("minecraft:overworld", ZOMBIE, 0, 0, 0, 0, 2, tuning);
		assertTrue(low.activeSpotNear("minecraft:overworld", ZOMBIE, 0, 0, 5999, 8).isPresent());
		assertTrue(low.activeSpotNear("minecraft:overworld", ZOMBIE, 0, 0, 6000, 8).isEmpty(),
				"a level 2 spot expires at 300 seconds");

		PlaceMemory levelOne = new PlaceMemory();
		levelOne.recordDeath("minecraft:overworld", ZOMBIE, 0, 0, 0, 0, 1, tuning);
		levelOne.recordDeath("minecraft:overworld", ZOMBIE, 0, 0, 0, 1, 1, tuning);
		assertEquals(0, levelOne.size(), "nothing is recorded at level 1");
	}

	@Test
	void tangentPointsLieOnTheSpotCircleAndTheNearerSideComesFirst() {
		double mobX = 0.0;
		double mobZ = 0.0;
		double targetX = 10.0;
		double targetZ = 0.0;
		double spotX = 5.0;
		double spotZ = 1.0;
		double radius = 2.0;

		List<HidePoint.Point> points = PlaceMemoryRules.detourCandidates(mobX, mobZ, targetX, targetZ, spotX, spotZ,
				radius);
		assertEquals(PlaceMemoryRules.DETOUR_CANDIDATES, points.size());
		double firstLineDistance = Double.NaN;
		double secondLineDistance = Double.NaN;
		for (int i = 0; i < points.size(); i++) {
			HidePoint.Point point = points.get(i);
			double toCentreX = point.x() - spotX;
			double toCentreZ = point.z() - spotZ;
			assertEquals(radius, Math.hypot(toCentreX, toCentreZ), 1.0e-6, "each tangent point is at the radius");
			double toMobX = point.x() - mobX;
			double toMobZ = point.z() - mobZ;
			double dot = toCentreX * toMobX + toCentreZ * toMobZ;
			assertEquals(0.0, dot, 1.0e-6, "the line from the monster touches the circle at the tangent point");
			double lineDistance = Math.abs(point.z() - mobZ);
			if (i == 0) {
				firstLineDistance = lineDistance;
			} else {
				secondLineDistance = lineDistance;
			}
		}
		assertTrue(firstLineDistance <= secondLineDistance,
				"the tangent point nearer the straight line is preferred first: " + firstLineDistance + " vs "
						+ secondLineDistance);
		assertTrue(points.getFirst().z() < spotZ, "the nearer point is on the side of the straight line");
	}

	@Test
	void aMonsterInsideTheSpotStillGetsTwoUsableCandidates() {
		List<HidePoint.Point> points = PlaceMemoryRules.detourCandidates(5.0, 0.0, 10.0, 0.0, 5.0, 0.0, 2.0);
		assertEquals(2, points.size());
		for (HidePoint.Point point : points) {
			assertEquals(2.0, Math.hypot(point.x() - 5.0, point.z()), 1.0e-6);
			assertFalse(Double.isNaN(point.x()) || Double.isNaN(point.z()));
		}
		assertTrue(points.get(0).x() != points.get(1).x() || points.get(0).z() != points.get(1).z());
	}

	@Test
	void theDetourChoiceSkipsAHazardousCandidateOnlyWhenSafePathingIsOn() {
		List<HidePoint.Point> candidates = PlaceMemoryRules.detourCandidates(0.0, 0.0, 10.0, 0.0, 5.0, 1.0, 2.0);
		boolean[] firstDangerous = {true, false};
		boolean[] secondDangerous = {false, true};
		boolean[] bothDangerous = {true, true};

		assertEquals(candidates.get(1), PlaceMemoryRules.chooseDetour(candidates, true, firstDangerous));
		assertEquals(candidates.get(0), PlaceMemoryRules.chooseDetour(candidates, true, secondDangerous));
		assertEquals(candidates.get(0), PlaceMemoryRules.chooseDetour(candidates, true, bothDangerous),
				"when both candidates are dangerous the first is still used so the mob moves");
		assertEquals(candidates.get(0), PlaceMemoryRules.chooseDetour(candidates, false, firstDangerous),
				"with safe pathing off the hazard facts are ignored");
		assertThrows(IllegalArgumentException.class,
				() -> PlaceMemoryRules.chooseDetour(List.of(candidates.get(0)), true, null));
	}

	@Test
	void theStraightLineToTheTargetCrossesTheSpotOnlyThroughItsInterior() {
		assertTrue(PlaceMemoryRules.linePassesThroughSpot(0, 0, 10, 0, 5, 0, 2));
		assertTrue(PlaceMemoryRules.linePassesThroughSpot(0, 0, 10, 0, 5, 1.9, 2));
		assertFalse(PlaceMemoryRules.linePassesThroughSpot(0, 0, 10, 0, 5, 2.0, 2),
				"a line exactly tangent at the radius is not through the spot");
		assertFalse(PlaceMemoryRules.linePassesThroughSpot(0, 0, 10, 0, 5, 2.1, 2));
		assertFalse(PlaceMemoryRules.linePassesThroughSpot(0, 0, 10, 0, 12, 0, 2),
				"a spot beyond both ends of the segment is not between them");
		assertThrows(IllegalArgumentException.class,
				() -> PlaceMemoryRules.linePassesThroughSpot(0, 0, 10, 0, 5, 0, 0));
	}

	@Test
	void aMonsterIsPastTheSpotOnTheTargetSideOfItsCentre() {
		assertFalse(PlaceMemoryRules.pastSpot(0, 0, 10, 0, 5, 0));
		assertFalse(PlaceMemoryRules.pastSpot(4, 0, 10, 0, 5, 0));
		assertFalse(PlaceMemoryRules.pastSpot(5, 0, 10, 0, 5, 0));
		assertTrue(PlaceMemoryRules.pastSpot(6, 0, 10, 0, 5, 0));
		assertTrue(PlaceMemoryRules.pastSpot(6, 3, 10, 0, 5, 0));
	}

	@Test
	void aDetourStartsOnlyWhenAllStartConditionsHold() {
		assertTrue(PlaceMemoryRules.canStart(TUNING, 2, ZOMBIE, false, true, false, false, false, false, false, false,
				false, false, false, true));
		assertFalse(PlaceMemoryRules.canStart(TUNING, 1, ZOMBIE, false, true, false, false, false, false, false, false,
				false, false, false, true));
		assertFalse(PlaceMemoryRules.canStart(TUNING, 2, "minecraft:wither", false, true, false, false, false, false,
				false, false, false, false, false, true));
		assertFalse(PlaceMemoryRules.canStart(TUNING, 2, ZOMBIE, true, true, false, false, false, false, false, false,
				false, false, false, true));
		assertFalse(PlaceMemoryRules.canStart(TUNING, 2, ZOMBIE, false, false, false, false, false, false, false, false,
				false, false, false, true));
		assertFalse(PlaceMemoryRules.canStart(TUNING, 2, ZOMBIE, false, true, true, false, false, false, false, false,
				false, false, false, true));
		assertFalse(PlaceMemoryRules.canStart(TUNING, 2, ZOMBIE, false, true, false, true, false, false, false, false,
				false, false, false, true));
		assertFalse(PlaceMemoryRules.canStart(TUNING, 2, ZOMBIE, false, true, false, false, true, false, false, false,
				false, false, false, true));
		assertFalse(PlaceMemoryRules.canStart(TUNING, 2, ZOMBIE, false, true, false, false, false, true, false, false,
				false, false, false, true));
		assertFalse(PlaceMemoryRules.canStart(TUNING, 2, ZOMBIE, false, true, false, false, false, false, true, false,
				false, false, false, true));
		assertFalse(PlaceMemoryRules.canStart(TUNING, 2, ZOMBIE, false, true, false, false, false, false, false, true,
				false, false, false, true));
		assertFalse(PlaceMemoryRules.canStart(TUNING, 2, ZOMBIE, false, true, false, false, false, false, false, false,
				true, false, false, true));
		assertFalse(PlaceMemoryRules.canStart(TUNING, 2, ZOMBIE, false, true, false, false, false, false, false, false,
				false, true, false, true));
		assertFalse(PlaceMemoryRules.canStart(TUNING, 2, ZOMBIE, false, true, false, false, false, false, false, false,
				false, false, true, true));
		assertFalse(PlaceMemoryRules.canStart(TUNING, 2, ZOMBIE, false, true, false, false, false, false, false, false,
				false, false, false, false));
	}

	@Test
	void eachEndReasonIsReportedInOrderAndNavigationIsReleasedOnlyForOurOwnEnds() {
		long now = 100;
		long endTime = 200;
		assertNull(PlaceMemoryRules.endReason(TUNING, endTime, now, true, true, true, false, false, false, false, false,
				false, false, false, false, true, false, true));

		assertEquals(PlaceMemoryEnd.DISABLED,
				PlaceMemoryRules.endReason(new PlaceMemoryTuning(false, 8, 12, 300, 600, 3, 20, 16, 1.0, 100,
						List.of(2, 4), 256, 16, SKIPPED), endTime, now, true, true, true, false, false, false, false,
						false, false, false, false, false, true, false, true));
		assertEquals(PlaceMemoryEnd.LEFT_LEVEL,
				PlaceMemoryRules.endReason(TUNING, endTime, now, true, false, true, false, false, false, false, false,
						false, false, false, false, true, false, true));
		assertEquals(PlaceMemoryEnd.DIED,
				PlaceMemoryRules.endReason(TUNING, endTime, now, false, true, true, false, false, false, false, false,
						false, false, false, false, true, false, true));
		assertEquals(PlaceMemoryEnd.NO_TARGET,
				PlaceMemoryRules.endReason(TUNING, endTime, now, true, true, false, false, false, false, false, false,
						false, false, false, false, true, false, true));
		assertEquals(PlaceMemoryEnd.RETREATING,
				PlaceMemoryRules.endReason(TUNING, endTime, now, true, true, true, false, false, false, true, false,
						false, false, false, false, true, false, true));
		assertEquals(PlaceMemoryEnd.SEARCHING,
				PlaceMemoryRules.endReason(TUNING, endTime, now, true, true, true, false, false, false, false, true,
						false, false, false, false, true, false, true));
		assertEquals(PlaceMemoryEnd.PATROLLING,
				PlaceMemoryRules.endReason(TUNING, endTime, now, true, true, true, false, false, false, false, false,
						true, false, false, false, true, false, true));
		assertEquals(PlaceMemoryEnd.BACKING_OFF,
				PlaceMemoryRules.endReason(TUNING, endTime, now, true, true, true, false, false, false, false, false,
						false, true, false, false, true, false, true));
		assertEquals(PlaceMemoryEnd.HESITATING,
				PlaceMemoryRules.endReason(TUNING, endTime, now, true, true, true, false, false, false, false, false,
						false, false, true, false, true, false, true));
		assertEquals(PlaceMemoryEnd.SUN_SHELTERING,
				PlaceMemoryRules.endReason(TUNING, endTime, now, true, true, true, false, false, false, false, false,
						false, false, false, true, true, false, true));
		assertEquals(PlaceMemoryEnd.VANILLA_ESCAPE,
				PlaceMemoryRules.endReason(TUNING, endTime, now, true, true, true, false, false, true, false, false,
						false, false, false, false, true, false, true));
		assertEquals(PlaceMemoryEnd.ATTACKING,
				PlaceMemoryRules.endReason(TUNING, endTime, now, true, true, true, false, true, false, false, false,
						false, false, false, false, true, false, true));
		assertEquals(PlaceMemoryEnd.IN_MELEE_RANGE,
				PlaceMemoryRules.endReason(TUNING, endTime, now, true, true, true, true, false, false, false, false,
						false, false, false, false, true, false, true));
		assertEquals(PlaceMemoryEnd.SPOT_GONE,
				PlaceMemoryRules.endReason(TUNING, endTime, now, true, true, true, false, false, false, false, false,
						false, false, false, false, false, false, true));
		assertEquals(PlaceMemoryEnd.PAST_SPOT,
				PlaceMemoryRules.endReason(TUNING, endTime, now, true, true, true, false, false, false, false, false,
						false, false, false, false, true, true, true));
		assertEquals(PlaceMemoryEnd.NO_LONGER_CROSSES,
				PlaceMemoryRules.endReason(TUNING, endTime, now, true, true, true, false, false, false, false, false,
						false, false, false, false, true, false, false));
		assertEquals(PlaceMemoryEnd.TIMED_OUT,
				PlaceMemoryRules.endReason(TUNING, 100, 100, true, true, true, false, false, false, false, false, false,
						false, false, false, true, false, true));
		assertNull(PlaceMemoryRules.endReason(TUNING, 101, 100, true, true, true, false, false, false, false, false,
				false, false, false, false, true, false, true));

		assertTrue(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.DISABLED));
		assertTrue(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.NEW_HIT));
		assertTrue(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.NO_TARGET));
		assertTrue(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.SPOT_GONE));
		assertTrue(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.PAST_SPOT));
		assertTrue(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.NO_LONGER_CROSSES));
		assertTrue(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.TIMED_OUT));
		assertFalse(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.LEFT_LEVEL));
		assertFalse(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.DIED));
		assertFalse(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.RETREATING));
		assertFalse(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.SEARCHING));
		assertFalse(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.PATROLLING));
		assertFalse(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.BACKING_OFF));
		assertFalse(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.HESITATING));
		assertFalse(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.SUN_SHELTERING));
		assertFalse(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.VANILLA_ESCAPE));
		assertFalse(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.ATTACKING));
		assertFalse(PlaceMemoryRules.stopsNavigation(PlaceMemoryEnd.IN_MELEE_RANGE));
	}

	@Test
	void theTuningRejectsValuesOutsideTheirRanges() {
		assertThrows(IllegalArgumentException.class, () -> new PlaceMemoryTuning(true, 8, 12, 300, 600, 3, 20, 16, 1.0,
				100, List.of(4, 2), 256, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class, () -> new PlaceMemoryTuning(true, 8, 12, 300, 600, 3, 20, 16, 1.0,
				100, List.of(0, 4), 256, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class, () -> new PlaceMemoryTuning(true, 0, 12, 300, 600, 3, 20, 16, 1.0,
				100, List.of(2, 4), 256, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class, () -> new PlaceMemoryTuning(true, 8, 65, 300, 600, 3, 20, 16, 1.0,
				100, List.of(2, 4), 256, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class, () -> new PlaceMemoryTuning(true, 8, 12, 0, 600, 3, 20, 16, 1.0,
				100, List.of(2, 4), 256, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class, () -> new PlaceMemoryTuning(true, 8, 12, 300, 600, 17, 20, 16, 1.0,
				100, List.of(2, 4), 256, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class, () -> new PlaceMemoryTuning(true, 8, 12, 300, 600, 3, 1, 16, 1.0,
				100, List.of(2, 4), 256, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class, () -> new PlaceMemoryTuning(true, 8, 12, 300, 600, 3, 20, 16, 3.1,
				100, List.of(2, 4), 256, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class, () -> new PlaceMemoryTuning(true, 8, 12, 300, 600, 3, 20, 16, 1.0,
				1201, List.of(2, 4), 256, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class, () -> new PlaceMemoryTuning(true, 8, 12, 300, 600, 3, 20, 16, 1.0,
				100, List.of(2, 4), 4097, 16, SKIPPED));
		assertThrows(IllegalArgumentException.class, () -> new PlaceMemoryTuning(true, 8, 12, 300, 600, 3, 20, 16, 1.0,
				100, List.of(2, 4), 256, 129, SKIPPED));

		assertNotNull(TUNING.skippedTypes());
		assertTrue(TUNING.isSkipped("minecraft:warden"));
		assertFalse(TUNING.isSkipped(ZOMBIE));
	}
}
