package io.github.zbvirus.smartmobs.sun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import io.github.zbvirus.smartmobs.sun.SunShelterRules.Candidate;
import io.github.zbvirus.smartmobs.sun.SunShelterRules.Point;
import io.github.zbvirus.smartmobs.sun.SunShelterRules.ShelterFact;

/**
 * The pure sun shelter rules: start conditions, candidate point geometry, shade and water
 * choice given facts, per-level values, end conditions, cooldown and option validation. No
 * Minecraft class is involved.
 */
class SunShelterRulesTest {
	private static final SunShelterTuning TUNING = new SunShelterTuning(true, 8, 12, 40, 1.1, List.of(2, 3), 60, 16,
			List.of("minecraft:wither", "minecraft:warden", "minecraft:zombified_piglin"));

	@Test
	void aRunStartsOnlyAtLevelTwoAndUpWhileBurningInDaylightWithAShelterPointInRange() {
		assertTrue(SunShelterRules.canStart(TUNING, 2, "minecraft:zombie", false, true, true, false, false, true, 100, 0));
		assertTrue(SunShelterRules.canStart(TUNING, 4, "minecraft:skeleton", false, true, true, false, false, true, 100, 0));
		assertFalse(SunShelterRules.canStart(TUNING, 1, "minecraft:zombie", false, true, true, false, false, true, 100, 0),
				"level 1 must do nothing");
		assertFalse(SunShelterRules.canStart(TUNING, 2, "minecraft:zombie", false, false, true, false, false, true, 100, 0),
				"night or no daylight means no start");
		assertFalse(SunShelterRules.canStart(TUNING, 2, "minecraft:zombie", false, true, false, false, false, true, 100, 0),
				"without sky light the mob is already sheltered");
		assertFalse(SunShelterRules.canStart(TUNING, 2, "minecraft:zombie", false, true, true, true, false, true, 100, 0),
				"a mob in water or rain does nothing");
		assertFalse(SunShelterRules.canStart(TUNING, 2, "minecraft:zombie", false, true, true, false, true, true, 100, 0),
				"a vanilla goal is not fought");
		assertFalse(SunShelterRules.canStart(TUNING, 2, "minecraft:zombie", false, true, true, false, false, false, 100, 0),
				"no shelter point means nothing happens");
		assertFalse(SunShelterRules.canStart(TUNING, 2, "minecraft:zombie", true, true, true, false, false, true, 100, 0),
				"an already sheltering mob must not start again");
		assertFalse(SunShelterRules.canStart(TUNING, 2, "minecraft:zombie", false, true, true, false, false, true, 99, 100),
				"inside the cooldown");
		assertTrue(SunShelterRules.canStart(TUNING, 2, "minecraft:zombie", false, true, true, false, false, true, 100, 100),
				"at the cooldown end");
		assertFalse(SunShelterRules.canStart(TUNING, 2, "minecraft:wither", false, true, true, false, false, true, 100, 0),
				"a skipped type never starts");

		SunShelterTuning off = new SunShelterTuning(false, 8, 12, 40, 1.1, List.of(2, 3), 60, 16, List.of());
		assertFalse(SunShelterRules.canStart(off, 4, "minecraft:zombie", false, true, true, false, false, true, 100, 0),
				"the switched off mechanic never starts");
	}

	@Test
	void theLevelTakenAtTheStartIsKeptAndTheRadiusWidensAtTheSecondStep() {
		SunShelterState state = SunShelterRules.startState(2, new Point(4, 64, 4), 1000);
		assertEquals(2, state.level(), "the run keeps the level it started with");
		assertEquals(new Point(4, 64, 4), state.target());
		assertEquals(1000, state.startTime());

		assertEquals(8, TUNING.radiusFor(1));
		assertEquals(8, TUNING.radiusFor(2), "level 2 is below the second step of [2, 3]");
		assertEquals(12, TUNING.radiusFor(3));
		assertEquals(12, TUNING.radiusFor(4));

		SunShelterTuning custom = new SunShelterTuning(true, 6, 10, 20, 1.2, List.of(2, 4), 30, 8, List.of());
		assertEquals(2, custom.baseLevel());
		assertEquals(4, custom.highLevel());
		assertEquals(6, custom.radiusFor(3), "level 3 is still below the second step of [2, 4]");
		assertEquals(10, custom.radiusFor(4));
		assertTrue(custom.activeAt(2));
		assertFalse(custom.activeAt(1));
	}

	@Test
	void candidatePointsFormBoundedNearestFirstRingsWithinTheRadius() {
		List<Candidate> candidates = SunShelterRules.candidatePoints(10, 64, 20, 8);
		assertFalse(candidates.isEmpty());
		assertTrue(candidates.size() <= SunShelterRules.CANDIDATE_CHECKS);
		assertTrue(candidates.size() >= SunShelterRules.RING_POINTS, "three rings of sixteen points at radius 8");
		double previous = -1.0;
		for (Candidate candidate : candidates) {
			assertEquals(64, candidate.pos().y(), "candidates stay on the mob's Y");
			assertTrue(candidate.distanceSq() >= previous, "candidates must be ordered nearest first");
			assertTrue(candidate.distanceSq() <= 8.0 * 8.0, "every candidate lies within the search radius");
			double dx = candidate.pos().x() - 10;
			double dz = candidate.pos().z() - 20;
			assertEquals(dx * dx + dz * dz, candidate.distanceSq(), 1.0e-9);
			previous = candidate.distanceSq();
		}
		assertTrue(candidates.contains(new Candidate(new Point(14, 64, 20), 16.0)),
				"the +X point at half the radius is on the first ring");
		assertTrue(candidates.contains(new Candidate(new Point(10, 64, 28), 64.0)),
				"the +Z point at the full radius is on the outer ring");

		List<Candidate> high = SunShelterRules.candidatePoints(0, 0, 0, 12);
		assertTrue(high.size() <= SunShelterRules.CANDIDATE_CHECKS);
		for (Candidate candidate : high) {
			assertTrue(candidate.distanceSq() <= 12.0 * 12.0, "radius 12 candidates stay within 12 blocks");
		}
		assertThrows(IllegalArgumentException.class, () -> SunShelterRules.candidatePoints(0, 0, 0, 0));
	}

	@Test
	void theNearestUsableShelterIsChosenFromTheFacts() {
		ShelterFact farShade = new ShelterFact(new Point(8, 64, 0), 64.0, true, true, false);
		ShelterFact nearWater = new ShelterFact(new Point(2, 64, 0), 4.0, true, false, true);
		ShelterFact nearestUnusable = new ShelterFact(new Point(1, 64, 0), 1.0, false, true, false);
		ShelterFact open = new ShelterFact(new Point(3, 64, 0), 9.0, true, false, false);

		assertTrue(SunShelterRules.isUsable(farShade));
		assertTrue(SunShelterRules.isUsable(nearWater));
		assertFalse(SunShelterRules.isUsable(nearestUnusable), "a position the mob cannot stand in is unusable");
		assertFalse(SunShelterRules.isUsable(open), "open sky without water is unusable");
		assertEquals(Optional.of(new Point(2, 64, 0)),
				SunShelterRules.chooseShelter(List.of(farShade, open, nearestUnusable, nearWater)),
				"the nearest usable shaded or water point is chosen");
		assertEquals(Optional.of(new Point(8, 64, 0)),
				SunShelterRules.chooseShelter(List.of(farShade, open, nearestUnusable)));
		assertTrue(SunShelterRules.chooseShelter(List.of(open, nearestUnusable)).isEmpty());
		assertTrue(SunShelterRules.chooseShelter(List.of()).isEmpty());
	}

	@Test
	void aMobInWaterOrRainDoesNotBurnAndTheRunEndsWhenItNoLongerBurns() {
		assertEquals(SunShelterEnd.DISABLED,
				SunShelterRules.endReason(new SunShelterTuning(false, 8, 12, 40, 1.1, List.of(2, 3), 60, 16, List.of()),
						true, true, true, true, false, false));
		assertEquals(SunShelterEnd.LEFT_LEVEL, SunShelterRules.endReason(TUNING, true, false, true, true, false, false));
		assertEquals(SunShelterEnd.DIED, SunShelterRules.endReason(TUNING, false, true, true, true, false, false));
		assertEquals(SunShelterEnd.ATTACKED, SunShelterRules.endReason(TUNING, true, true, true, true, false, true));
		assertEquals(SunShelterEnd.NO_LONGER_BURNS,
				SunShelterRules.endReason(TUNING, true, true, false, true, false, false), "night ends the run");
		assertEquals(SunShelterEnd.NO_LONGER_BURNS,
				SunShelterRules.endReason(TUNING, true, true, true, false, false, false), "shade ends the run");
		assertEquals(SunShelterEnd.NO_LONGER_BURNS,
				SunShelterRules.endReason(TUNING, true, true, true, true, true, false), "water or rain ends the run");
		assertNull(SunShelterRules.endReason(TUNING, true, true, true, true, false, false),
				"the run continues while the sun burns and the mob is exposed");

		assertTrue(SunShelterRules.startsCooldown(SunShelterEnd.NO_LONGER_BURNS));
		assertTrue(SunShelterRules.startsCooldown(SunShelterEnd.ATTACKED));
		assertFalse(SunShelterRules.startsCooldown(SunShelterEnd.DIED));
		assertFalse(SunShelterRules.startsCooldown(SunShelterEnd.LEFT_LEVEL));
		assertFalse(SunShelterRules.startsCooldown(SunShelterEnd.DISABLED));
		assertTrue(SunShelterRules.stopsNavigation(SunShelterEnd.NO_LONGER_BURNS));
		assertTrue(SunShelterRules.stopsNavigation(SunShelterEnd.ATTACKED));
		assertTrue(SunShelterRules.stopsNavigation(SunShelterEnd.DISABLED));
		assertFalse(SunShelterRules.stopsNavigation(SunShelterEnd.DIED));
		assertFalse(SunShelterRules.stopsNavigation(SunShelterEnd.LEFT_LEVEL));
	}

	@Test
	void theCooldownBlocksANewRunUntilItEnds() {
		long end = SunShelterRules.cooldownEnd(1000, TUNING);
		assertEquals(1060, end);
		assertFalse(SunShelterRules.canStart(TUNING, 2, "minecraft:zombie", false, true, true, false, false, true, 1059, end),
				"inside the cooldown");
		assertTrue(SunShelterRules.canStart(TUNING, 2, "minecraft:zombie", false, true, true, false, false, true, 1060, end),
				"at the cooldown end");
		SunShelterTuning noCooldown = new SunShelterTuning(true, 8, 12, 40, 1.1, List.of(2, 3), 0, 16, List.of());
		assertEquals(1000, SunShelterRules.cooldownEnd(1000, noCooldown));
	}

	@Test
	void theTuningRejectsInvalidOptions() {
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 12, 40, 1.1, List.of(3, 2), 60, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 12, 40, 1.1, List.of(2, 2), 60, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 12, 40, 1.1, List.of(2), 60, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 12, 40, 1.1, List.of(0, 3), 60, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 12, 40, 1.1, List.of(2, 5), 60, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 0, 12, 40, 1.1, List.of(2, 3), 60, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 65, 12, 40, 1.1, List.of(2, 3), 60, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 0, 40, 1.1, List.of(2, 3), 60, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 65, 40, 1.1, List.of(2, 3), 60, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 12, 3, 1.1, List.of(2, 3), 60, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 12, 401, 1.1, List.of(2, 3), 60, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 12, 40, 0.4, List.of(2, 3), 60, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 12, 40, 3.1, List.of(2, 3), 60, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 12, 40, Double.NaN, List.of(2, 3), 60, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 12, 40, 1.1, List.of(2, 3), -1, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 12, 40, 1.1, List.of(2, 3), 1201, 16, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 12, 40, 1.1, List.of(2, 3), 60, 0, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new SunShelterTuning(true, 8, 12, 40, 1.1, List.of(2, 3), 60, 129, List.of()));
	}
}
