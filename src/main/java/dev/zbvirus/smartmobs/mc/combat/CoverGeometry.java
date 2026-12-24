package dev.zbvirus.smartmobs.mc.combat;

import java.util.ArrayList;
import java.util.List;

import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Pure cover-approach geometry: bounded candidate points advancing toward the target with
 * lateral options, occlusion box intersection, and cover quality scoring.
 */
public final class CoverGeometry {
	private CoverGeometry() {
	}

	/** Axis-aligned solid box used by pure occlusion tests. */
	public record Aabb(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
		public Aabb {
			if (!(maxX >= minX) || !(maxY >= minY) || !(maxZ >= minZ)) {
				throw new IllegalArgumentException("invalid aabb bounds");
			}
		}
	}

	/**
	 * Deterministic bounded candidate approach points from self toward target. Points are on
	 * the self Y plane and are intended to be validated for safe footing/headroom and
	 * occlusion by the caller.
	 */
	public static List<Vec3> coverApproachPoints(Vec3 selfPos, Vec3 targetPos, int maxCandidates) {
		if (selfPos == null || targetPos == null || maxCandidates <= 0) {
			return List.of();
		}
		double dx = targetPos.x() - selfPos.x();
		double dz = targetPos.z() - selfPos.z();
		double length = Math.sqrt(dx * dx + dz * dz);
		double fx;
		double fz;
		if (length < 1.0e-3) {
			fx = 1.0;
			fz = 0.0;
		} else {
			fx = dx / length;
			fz = dz / length;
		}
		double rx = -fz;
		double rz = fx;
		double[][] offsets = {
				{3.0, 0.0}, {5.0, 0.0}, {3.0, 3.0}, {3.0, -3.0},
				{5.0, 3.0}, {5.0, -3.0}, {2.0, 4.0}, {2.0, -4.0}
		};
		List<Vec3> points = new ArrayList<>(Math.min(maxCandidates, offsets.length));
		for (int i = 0; i < offsets.length && points.size() < maxCandidates; i++) {
			double forward = offsets[i][0];
			double lateral = offsets[i][1];
			double x = selfPos.x() + fx * forward + rx * lateral;
			double z = selfPos.z() + fz * forward + rz * lateral;
			Vec3 candidate = new Vec3(x, selfPos.y(), z);
			if (horizontal(twoD(candidate, targetPos)) < 1.0) {
				continue;
			}
			points.add(candidate);
		}
		return List.copyOf(points);
	}

	/** Scores an occluded cover position, rewarding progress toward the target. */
	public static double scoreCover(boolean occluded, double distanceBefore, double distanceAfter,
			double safety) {
		if (!occluded) {
			return 0.0;
		}
		double before = Math.max(1.0, distanceBefore);
		double progress = (before - Math.max(0.0, distanceAfter)) / before;
		double closeness = 1.0 - clamp01(Math.max(0.0, distanceAfter) / 24.0);
		return clamp01(0.45 + 0.25 * clamp01(safety) + 0.20 * closeness + 0.10 * clamp01(progress));
	}

	/** Slab test for whether the segment {@code from -> to} intersects an axis-aligned box. */
	public static boolean segmentIntersectsAabb(Vec3 from, Vec3 to, Aabb box) {
		if (from == null || to == null || box == null) {
			return false;
		}
		double[] origin = {from.x(), from.y(), from.z()};
		double[] delta = {to.x() - from.x(), to.y() - from.y(), to.z() - from.z()};
		double[] min = {box.minX(), box.minY(), box.minZ()};
		double[] max = {box.maxX(), box.maxY(), box.maxZ()};
		double tMin = 0.0;
		double tMax = 1.0;
		for (int axis = 0; axis < 3; axis++) {
			if (Math.abs(delta[axis]) < 1.0e-9) {
				if (origin[axis] < min[axis] || origin[axis] > max[axis]) {
					return false;
				}
				continue;
			}
			double inv = 1.0 / delta[axis];
			double t1 = (min[axis] - origin[axis]) * inv;
			double t2 = (max[axis] - origin[axis]) * inv;
			if (t1 > t2) {
				double swap = t1;
				t1 = t2;
				t2 = swap;
			}
			tMin = Math.max(tMin, t1);
			tMax = Math.min(tMax, t2);
			if (tMin > tMax) {
				return false;
			}
		}
		return true;
	}

	/** True when any box intersects the line of sight segment. */
	public static boolean isOccludedByBoxes(Vec3 fromEye, Vec3 toEye, List<Aabb> boxes) {
		if (fromEye == null || toEye == null || boxes == null || boxes.isEmpty()) {
			return false;
		}
		for (Aabb box : boxes) {
			if (box != null && segmentIntersectsAabb(fromEye, toEye, box)) {
				return true;
			}
		}
		return false;
	}

	private static Vec3 twoD(Vec3 a, Vec3 b) {
		return new Vec3(a.x() - b.x(), 0.0, a.z() - b.z());
	}

	private static double horizontal(Vec3 v) {
		return Math.sqrt(v.x() * v.x() + v.z() * v.z());
	}

	private static double clamp01(double value) {
		if (!Double.isFinite(value)) {
			return 0.0;
		}
		if (value <= 0.0) {
			return 0.0;
		}
		if (value >= 1.0) {
			return 1.0;
		}
		return value;
	}
}
