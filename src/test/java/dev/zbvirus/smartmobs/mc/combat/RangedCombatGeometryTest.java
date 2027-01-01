package dev.zbvirus.smartmobs.mc.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class RangedCombatGeometryTest {
	@Test
	void blocksShotOnlyWhenBlockerIntersectsInteriorOfSegment() {
		Vec3 from = new Vec3(0, 1.5, 0);
		Vec3 to = new Vec3(10, 1.5, 0);
		assertTrue(RangedCombatGeometry.blocksShot(from, to, new Vec3(5, 1.5, 0), 0.5, 0.25));
		assertFalse(RangedCombatGeometry.blocksShot(from, to, new Vec3(5, 5, 0), 0.5, 0.25));
		// Behind shooter or beyond target.
		assertFalse(RangedCombatGeometry.blocksShot(from, to, new Vec3(-1, 1.5, 0), 0.5, 0.25));
		assertFalse(RangedCombatGeometry.blocksShot(from, to, new Vec3(11, 1.5, 0), 0.5, 0.25));
	}

	@Test
	void isShotBlockedChecksAnyBlocker() {
		List<RangedCombatGeometry.Blocker> blockers = List.of(
				new RangedCombatGeometry.Blocker(new Vec3(5, 5, 0), 0.5),
				new RangedCombatGeometry.Blocker(new Vec3(5, 1.5, 0), 0.5));
		assertTrue(RangedCombatGeometry.isShotBlocked(new Vec3(0, 1.5, 0), new Vec3(10, 1.5, 0),
				blockers, 0.25));
		assertFalse(RangedCombatGeometry.isShotBlocked(new Vec3(0, 1.5, 0), new Vec3(10, 1.5, 0),
				List.of(), 0.25));
	}

	@Test
	void needsRepositionForRangeFriendlyFireAndBeingInFrontOfAlly() {
		Vec3 target = new Vec3(0, 1, 0);
		// Too close.
		assertTrue(RangedCombatGeometry.needsReposition(new Vec3(3, 1, 0), target, List.of(), 5, 14, 28));
		// In band with no allies.
		assertFalse(RangedCombatGeometry.needsReposition(new Vec3(10, 1, 0), target, List.of(), 5, 14, 28));
		// Too far but within far limit.
		assertTrue(RangedCombatGeometry.needsReposition(new Vec3(16, 1, 0), target, List.of(), 5, 14, 28));
		// Beyond far limit: vanilla handles approach.
		assertFalse(RangedCombatGeometry.needsReposition(new Vec3(40, 1, 0), target, List.of(), 5, 14, 28));
		// Ally directly in the shot line between shooter and target.
		assertTrue(RangedCombatGeometry.needsReposition(new Vec3(10, 1, 0), target,
				List.of(new Vec3(5, 1, 0)), 5, 14, 28));
		// Shooter is closer to target than a nearby melee ally (standing in front).
		assertTrue(RangedCombatGeometry.needsReposition(new Vec3(6, 1, 0), target,
				List.of(new Vec3(10, 1, 0)), 5, 14, 28));
	}

	@Test
	void standoffDistancePushesBehindFarthestAllyAndClamps() {
		Vec3 target = new Vec3(0, 1, 0);
		Vec3 shooter = new Vec3(8, 1, 0);
		assertEquals(9.0, RangedCombatGeometry.standoffDistance(shooter, target, List.of(), 9, 5, 14), 1.0e-9);
		double pushed = RangedCombatGeometry.standoffDistance(shooter, target,
				List.of(new Vec3(11, 1, 0)), 9, 5, 14);
		assertEquals(12.5, pushed, 1.0e-9);
		double clamped = RangedCombatGeometry.standoffDistance(shooter, target,
				List.of(new Vec3(13.5, 1, 0)), 9, 5, 14);
		assertEquals(14.0, clamped, 1.0e-9);
	}

	@Test
	void standoffCandidatesAreBoundedAndOnStandoffRing() {
		Vec3 target = new Vec3(0, 1, 0);
		Vec3 shooter = new Vec3(8, 2, 0);
		List<Vec3> candidates = RangedCombatGeometry.standoffCandidates(shooter, target, 10.0, 4);
		assertEquals(4, candidates.size());
		for (Vec3 candidate : candidates) {
			double dx = candidate.x() - target.x();
			double dz = candidate.z() - target.z();
			assertEquals(10.0, Math.sqrt(dx * dx + dz * dz), 1.0e-9);
			assertEquals(2.0, candidate.y(), 1.0e-9);
		}
	}

	@Test
	void scoreRejectsBlockedOrOutOfBandCandidates() {
		Vec3 target = new Vec3(0, 1, 0);
		assertEquals(0.0, RangedCombatGeometry.scoreStandoffCandidate(new Vec3(2, 1, 0), target, List.of(),
				9, 5, 14), 1.0e-9);
		assertEquals(0.0, RangedCombatGeometry.scoreStandoffCandidate(new Vec3(10, 1, 0), target,
				List.of(new Vec3(5, 1, 0)), 9, 5, 14), 1.0e-9);
		double good = RangedCombatGeometry.scoreStandoffCandidate(new Vec3(9.165, 1, 4), target,
				List.of(new Vec3(4, 1, 0)), 9, 5, 14);
		double near = RangedCombatGeometry.scoreStandoffCandidate(new Vec3(8.485, 1, 3), target,
				List.of(new Vec3(4, 1, 0)), 9, 5, 14);
		assertTrue(good > 0.0);
		assertTrue(near > good);
	}

	@Test
	void existingGeometryBandBoundariesRemainUnchanged() {
		Vec3 target = new Vec3(0, 1, 0);
		assertFalse(RangedCombatGeometry.needsReposition(new Vec3(5, 1, 0), target, List.of(), 5, 14, 28));
		assertFalse(RangedCombatGeometry.needsReposition(new Vec3(14, 1, 0), target, List.of(), 5, 14, 28));
		assertTrue(RangedCombatGeometry.needsReposition(new Vec3(4.9, 1, 0), target, List.of(), 5, 14, 28));
		assertTrue(RangedCombatGeometry.needsReposition(new Vec3(14.1, 1, 0), target, List.of(), 5, 14, 28));
	}
}
