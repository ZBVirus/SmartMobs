package dev.zbvirus.smartmobs.mc.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class CoverGeometryTest {
	@Test
	void coverApproachPointsAdvanceTowardTargetAndStayBounded() {
		Vec3 self = new Vec3(0, 64, 0);
		Vec3 target = new Vec3(12, 64, 0);
		List<Vec3> points = CoverGeometry.coverApproachPoints(self, target, 6);
		assertEquals(6, points.size());
		assertTrue(points.get(0).x() > self.x());
		assertTrue(points.get(0).distance(target) < self.distance(target));
		assertTrue(CoverGeometry.coverApproachPoints(self, target, 0).isEmpty());
		// Bound is always respected even when requesting more than generated.
		assertTrue(CoverGeometry.coverApproachPoints(self, target, 100).size() <= 8);
	}

	@Test
	void coverScoreRewardsOcclusionAndProgress() {
		assertEquals(0.0, CoverGeometry.scoreCover(false, 12, 6, 1.0), 1.0e-9);
		double approaching = CoverGeometry.scoreCover(true, 12, 6, 1.0);
		double retreating = CoverGeometry.scoreCover(true, 12, 18, 1.0);
		assertTrue(approaching > retreating);
		assertTrue(approaching <= 1.0 && approaching >= 0.0);
	}

	@Test
	void segmentBoxIntersectionAndOcclusion() {
		CoverGeometry.Aabb box = new CoverGeometry.Aabb(4, 0, -1, 6, 3, 1);
		assertTrue(CoverGeometry.segmentIntersectsAabb(new Vec3(0, 1.5, 0), new Vec3(10, 1.5, 0), box));
		assertFalse(CoverGeometry.segmentIntersectsAabb(new Vec3(0, 1.5, 5), new Vec3(10, 1.5, 5), box));
		assertTrue(CoverGeometry.isOccludedByBoxes(new Vec3(0, 1.5, 0), new Vec3(10, 1.5, 0), List.of(box)));
		assertFalse(CoverGeometry.isOccludedByBoxes(new Vec3(0, 5, 0), new Vec3(10, 5, 0), List.of(box)));
	}
}
