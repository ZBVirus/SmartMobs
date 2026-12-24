package dev.zbvirus.smartmobs.mc.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Pure geometry and standoff policy for ranged combat: shot-line friendly-fire checks and
 * standoff range positioning behind melee allies. No Minecraft types are used.
 */
public final class RangedCombatGeometry {
	private RangedCombatGeometry() {
	}

	/** Bounded spherical blocker used for shot-line checks. */
	public record Blocker(Vec3 center, double radius) {
		public Blocker {
			Objects.requireNonNull(center, "center");
			if (!(radius > 0.0) || !Double.isFinite(radius)) {
				throw new IllegalArgumentException("radius must be finite and positive");
			}
		}
	}

	/** True when a blocker intersects the segment from {@code from} to {@code to}. */
	public static boolean blocksShot(Vec3 from, Vec3 to, Vec3 blockerCenter, double blockerRadius,
			double clearance) {
		if (from == null || to == null || blockerCenter == null) {
			return false;
		}
		double dx = to.x() - from.x();
		double dy = to.y() - from.y();
		double dz = to.z() - from.z();
		double lenSq = dx * dx + dy * dy + dz * dz;
		if (lenSq < 1.0e-6) {
			return false;
		}
		double px = blockerCenter.x() - from.x();
		double py = blockerCenter.y() - from.y();
		double pz = blockerCenter.z() - from.z();
		double t = (px * dx + py * dy + pz * dz) / lenSq;
		if (t <= 0.02 || t >= 0.98) {
			return false;
		}
		double cx = from.x() + dx * t;
		double cy = from.y() + dy * t;
		double cz = from.z() + dz * t;
		double ex = blockerCenter.x() - cx;
		double ey = blockerCenter.y() - cy;
		double ez = blockerCenter.z() - cz;
		double radius = Math.max(0.0, blockerRadius) + Math.max(0.0, clearance);
		return ex * ex + ey * ey + ez * ez <= radius * radius;
	}

	/** True when any blocker intersects the shot line. */
	public static boolean isShotBlocked(Vec3 from, Vec3 to, List<Blocker> blockers, double clearance) {
		if (from == null || to == null || blockers == null || blockers.isEmpty()) {
			return false;
		}
		for (Blocker blocker : blockers) {
			if (blocker != null && blocksShot(from, to, blocker.center(), blocker.radius(), clearance)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether a ranged shooter should reposition: too close/too far from the standoff band,
	 * a melee ally in the shot line, or the shooter standing in front of a melee ally
	 * (closer to the target than that ally).
	 */
	public static boolean needsReposition(Vec3 shooterPos, Vec3 targetPos, List<Vec3> meleeAllies,
			double minStandoff, double maxStandoff, double farLimit) {
		if (shooterPos == null || targetPos == null) {
			return false;
		}
		double dx = shooterPos.x() - targetPos.x();
		double dz = shooterPos.z() - targetPos.z();
		double dist = Math.sqrt(dx * dx + dz * dz);
		if (dist > farLimit) {
			return false;
		}
		if (dist < minStandoff || dist > maxStandoff) {
			return true;
		}
		if (meleeAllies == null || meleeAllies.isEmpty()) {
			return false;
		}
		for (Vec3 ally : meleeAllies) {
			if (ally == null) {
				continue;
			}
			if (blocksShot(shooterPos, targetPos, ally, 0.75, 0.25)) {
				return true;
			}
			double allyTarget = horizontalDistance(targetPos, ally);
			double allyShooter = horizontalDistance(shooterPos, ally);
			if (allyTarget > dist + 2.0 && allyShooter <= 14.0 && allyTarget <= maxStandoff + 6.0) {
				return true;
			}
		}
		return false;
	}

	/** Desired standoff distance, pushed slightly behind the farthest nearby melee ally. */
	public static double standoffDistance(Vec3 shooterPos, Vec3 targetPos, List<Vec3> meleeAllies,
			double preferred, double minStandoff, double maxStandoff) {
		double desired = preferred;
		if (meleeAllies != null) {
			for (Vec3 ally : meleeAllies) {
				if (ally == null) {
					continue;
				}
				double allyTarget = horizontalDistance(targetPos, ally);
				if (allyTarget <= maxStandoff) {
					desired = Math.max(desired, allyTarget + 1.5);
				}
			}
		}
		if (!Double.isFinite(desired)) {
			desired = preferred;
		}
		return Math.max(minStandoff, Math.min(maxStandoff, desired));
	}

	/** Deterministic bounded candidate ring around the target at the standoff distance. */
	public static List<Vec3> standoffCandidates(Vec3 shooterPos, Vec3 targetPos, double standoffDistance,
			int maxCandidates) {
		if (shooterPos == null || targetPos == null || !(standoffDistance > 0.0) || maxCandidates <= 0) {
			return List.of();
		}
		double dx = shooterPos.x() - targetPos.x();
		double dz = shooterPos.z() - targetPos.z();
		double baseAngle = (dx * dx + dz * dz) < 1.0e-6 ? 0.0 : Math.atan2(dz, dx);
		double[] offsets = {0.0, 0.45, -0.45, 0.9, -0.9, 1.4, -1.4, Math.PI};
		List<Vec3> points = new ArrayList<>(Math.min(maxCandidates, offsets.length));
		for (int i = 0; i < offsets.length && points.size() < maxCandidates; i++) {
			double angle = baseAngle + offsets[i];
			double x = targetPos.x() + Math.cos(angle) * standoffDistance;
			double z = targetPos.z() + Math.sin(angle) * standoffDistance;
			points.add(new Vec3(x, shooterPos.y(), z));
		}
		return points;
	}

	/**
	 * Scores a valid candidate in {@code [0, 1]}; returns 0 when out of the standoff band or
	 * when a melee ally still blocks its shot line to the target.
	 */
	public static double scoreStandoffCandidate(Vec3 candidate, Vec3 targetPos, List<Vec3> meleeAllies,
			double preferred, double minStandoff, double maxStandoff) {
		if (candidate == null || targetPos == null) {
			return 0.0;
		}
		double dist = horizontalDistance(candidate, targetPos);
		if (dist < minStandoff || dist > maxStandoff) {
			return 0.0;
		}
		double maxAllyDist = 0.0;
		if (meleeAllies != null) {
			for (Vec3 ally : meleeAllies) {
				if (ally == null) {
					continue;
				}
				if (blocksShot(candidate, targetPos, ally, 0.75, 0.25)) {
					return 0.0;
				}
				maxAllyDist = Math.max(maxAllyDist, horizontalDistance(ally, targetPos));
			}
		}
		double closeness = 1.0 - clamp01(Math.abs(dist - preferred) / Math.max(1.0, maxStandoff));
		double behind = dist + 0.5 >= maxAllyDist ? 1.0 : 0.0;
		return clamp01(0.50 + 0.30 * closeness + 0.20 * behind);
	}

	private static double horizontalDistance(Vec3 a, Vec3 b) {
		double dx = a.x() - b.x();
		double dz = a.z() - b.z();
		return Math.sqrt(dx * dx + dz * dz);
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
