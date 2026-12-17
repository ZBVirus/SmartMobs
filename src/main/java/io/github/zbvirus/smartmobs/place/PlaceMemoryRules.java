package io.github.zbvirus.smartmobs.place;

import java.util.List;

import io.github.zbvirus.smartmobs.flee.HidePoint;
import io.github.zbvirus.smartmobs.flee.SafePath;

/**
 * The pure place memory rules: the detour tangent geometry and side choice, whether a
 * straight line crosses a spot, when a monster is past a spot, when a detour may start and
 * why it ends. No Minecraft class is involved; positions, line of sight style facts and
 * hazard results are passed in by the server code.
 */
public final class PlaceMemoryRules {
	/** How many tangent candidate waypoints a detour chooses between. */
	public static final int DETOUR_CANDIDATES = 2;
	private static final double EPSILON = 1.0e-9;

	private PlaceMemoryRules() {
	}

	/**
	 * Squared horizontal distance from the point {@code (px, pz)} to the line segment from
	 * {@code (startX, startZ)} to {@code (endX, endZ)}.
	 */
	public static double distanceSquaredToSegment(double px, double pz, double startX, double startZ, double endX,
			double endZ) {
		double dx = endX - startX;
		double dz = endZ - startZ;
		double lengthSquared = dx * dx + dz * dz;
		if (lengthSquared < EPSILON) {
			double ox = px - startX;
			double oz = pz - startZ;
			return ox * ox + oz * oz;
		}
		double t = ((px - startX) * dx + (pz - startZ) * dz) / lengthSquared;
		if (t < 0.0) {
			t = 0.0;
		} else if (t > 1.0) {
			t = 1.0;
		}
		double closestX = startX + dx * t;
		double closestZ = startZ + dz * t;
		double ox = px - closestX;
		double oz = pz - closestZ;
		return ox * ox + oz * oz;
	}

	/**
	 * Whether the horizontal straight line from the monster to its target passes through the
	 * danger spot's circle (closer than {@code radius} to the spot's centre).
	 */
	public static boolean linePassesThroughSpot(double mobX, double mobZ, double targetX, double targetZ,
			double spotX, double spotZ, double radius) {
		if (!(radius > 0.0)) {
			throw new IllegalArgumentException("The place memory radius must be positive: " + radius);
		}
		return distanceSquaredToSegment(spotX, spotZ, mobX, mobZ, targetX, targetZ) < radius * radius;
	}

	/**
	 * Whether the monster is past the danger spot on the way to its target: it lies on the
	 * target side of the plane through the spot's centre perpendicular to the spot-to-target
	 * direction.
	 */
	public static boolean pastSpot(double mobX, double mobZ, double targetX, double targetZ, double spotX,
			double spotZ) {
		double tx = targetX - spotX;
		double tz = targetZ - spotZ;
		double length = Math.sqrt(tx * tx + tz * tz);
		if (length < EPSILON) {
			tx = 1.0;
			tz = 0.0;
			length = 1.0;
		}
		double projection = ((mobX - spotX) * tx + (mobZ - spotZ) * tz) / length;
		return projection > 0.0;
	}

	/**
	 * The two tangent waypoints around a danger spot: each lies at {@code radius} blocks from
	 * the spot's centre and the line from the monster touches the spot's circle there. They are
	 * ordered with the point nearer the straight line from the monster to its target first;
	 * ties keep the first tangent. When the monster is inside or on the circle the two points
	 * on the circle perpendicular to the straight line are used instead.
	 */
	public static List<HidePoint.Point> detourCandidates(double mobX, double mobZ, double targetX, double targetZ,
			double spotX, double spotZ, double radius) {
		if (!(radius > 0.0)) {
			throw new IllegalArgumentException("The place memory radius must be positive: " + radius);
		}
		double lineX = targetX - mobX;
		double lineZ = targetZ - mobZ;
		double lineLength = Math.sqrt(lineX * lineX + lineZ * lineZ);
		if (lineLength < EPSILON) {
			lineX = spotX - mobX;
			lineZ = spotZ - mobZ;
			lineLength = Math.sqrt(lineX * lineX + lineZ * lineZ);
		}
		if (lineLength < EPSILON) {
			lineX = 1.0;
			lineZ = 0.0;
			lineLength = 1.0;
		}
		double unitX = lineX / lineLength;
		double unitZ = lineZ / lineLength;

		double toMobX = mobX - spotX;
		double toMobZ = mobZ - spotZ;
		double distance = Math.sqrt(toMobX * toMobX + toMobZ * toMobZ);
		HidePoint.Point first;
		HidePoint.Point second;
		if (distance > radius + EPSILON) {
			double base = Math.atan2(toMobZ, toMobX);
			double theta = Math.acos(Math.max(-1.0, Math.min(1.0, radius / distance)));
			double angleA = base + theta;
			double angleB = base - theta;
			first = new HidePoint.Point(spotX + radius * Math.cos(angleA), spotZ + radius * Math.sin(angleA));
			second = new HidePoint.Point(spotX + radius * Math.cos(angleB), spotZ + radius * Math.sin(angleB));
		} else {
			double perpendicularX = -unitZ;
			double perpendicularZ = unitX;
			first = new HidePoint.Point(spotX + perpendicularX * radius, spotZ + perpendicularZ * radius);
			second = new HidePoint.Point(spotX - perpendicularX * radius, spotZ - perpendicularZ * radius);
		}

		double firstDistance = distanceSquaredToLine(first.x(), first.z(), mobX, mobZ, unitX, unitZ);
		double secondDistance = distanceSquaredToLine(second.x(), second.z(), mobX, mobZ, unitX, unitZ);
		if (secondDistance < firstDistance) {
			return List.of(second, first);
		}
		return List.of(first, second);
	}

	/**
	 * The detour waypoint chosen from the two candidates. The candidate nearer the straight
	 * line is picked first; a candidate the shared danger-aware check marks dangerous is
	 * skipped when {@code safePathing} is on, and when both are dangerous the first candidate
	 * is still used so a mob never stalls.
	 */
	public static HidePoint.Point chooseDetour(List<HidePoint.Point> candidates, boolean safePathing,
			boolean[] dangerous) {
		if (candidates.size() != DETOUR_CANDIDATES) {
			throw new IllegalArgumentException("A detour needs two candidates: " + candidates.size());
		}
		int index = SafePath.chooseIndex(DETOUR_CANDIDATES, false, null, safePathing, dangerous);
		return candidates.get(index);
	}

	/**
	 * Whether a monster may start a detour now: the mechanic is on at its pressure level,
	 * its type is not skipped, it has a valid target outside melee range, it is not already
	 * attacking or fleeing, no other behaviour is moving it, it is not already detouring and
	 * the straight line to its target crosses an active spot.
	 */
	public static boolean canStart(PlaceMemoryTuning tuning, int level, String typeId, boolean alreadyDetouring,
			boolean hasValidTarget, boolean inMeleeRange, boolean attacking, boolean vanillaEscape, boolean retreating,
			boolean searching, boolean patrolling, boolean backingOff, boolean hesitating, boolean sheltering,
			boolean linePassesThrough) {
		if (!tuning.activeAt(level) || tuning.isSkipped(typeId) || alreadyDetouring || !hasValidTarget) {
			return false;
		}
		if (inMeleeRange || attacking || vanillaEscape || retreating || searching || patrolling || backingOff
				|| hesitating || sheltering) {
			return false;
		}
		return linePassesThrough;
	}

	/**
	 * Why an active detour ends now, or null if it continues. The order gives priority to the
	 * mechanic being off, the monster leaving or dying, losing its target, another behaviour
	 * taking over, a vanilla attack, the spot being gone or passed, the line no longer crossing
	 * it, and finally the detour duration running out.
	 */
	public static PlaceMemoryEnd endReason(PlaceMemoryTuning tuning, long endTime, long now, boolean mobAlive,
			boolean inLevel, boolean hasValidTarget, boolean inMeleeRange, boolean attacking, boolean vanillaEscape,
			boolean retreating, boolean searching, boolean patrolling, boolean backingOff, boolean hesitating,
			boolean sheltering, boolean spotActive, boolean pastSpot, boolean linePassesThrough) {
		if (!tuning.enabled()) {
			return PlaceMemoryEnd.DISABLED;
		}
		if (!inLevel) {
			return PlaceMemoryEnd.LEFT_LEVEL;
		}
		if (!mobAlive) {
			return PlaceMemoryEnd.DIED;
		}
		if (!hasValidTarget) {
			return PlaceMemoryEnd.NO_TARGET;
		}
		if (retreating) {
			return PlaceMemoryEnd.RETREATING;
		}
		if (searching) {
			return PlaceMemoryEnd.SEARCHING;
		}
		if (patrolling) {
			return PlaceMemoryEnd.PATROLLING;
		}
		if (backingOff) {
			return PlaceMemoryEnd.BACKING_OFF;
		}
		if (hesitating) {
			return PlaceMemoryEnd.HESITATING;
		}
		if (sheltering) {
			return PlaceMemoryEnd.SUN_SHELTERING;
		}
		if (vanillaEscape) {
			return PlaceMemoryEnd.VANILLA_ESCAPE;
		}
		if (attacking) {
			return PlaceMemoryEnd.ATTACKING;
		}
		if (inMeleeRange) {
			return PlaceMemoryEnd.IN_MELEE_RANGE;
		}
		if (!spotActive) {
			return PlaceMemoryEnd.SPOT_GONE;
		}
		if (pastSpot) {
			return PlaceMemoryEnd.PAST_SPOT;
		}
		if (!linePassesThrough) {
			return PlaceMemoryEnd.NO_LONGER_CROSSES;
		}
		if (now >= endTime) {
			return PlaceMemoryEnd.TIMED_OUT;
		}
		return null;
	}

	/** Whether ending for this reason must stop the navigation move the detour issued. */
	public static boolean stopsNavigation(PlaceMemoryEnd end) {
		return switch (end) {
			case DISABLED, NEW_HIT, NO_TARGET, SPOT_GONE, PAST_SPOT, NO_LONGER_CROSSES, TIMED_OUT -> true;
			case LEFT_LEVEL, DIED, RETREATING, SEARCHING, PATROLLING, BACKING_OFF, HESITATING, SUN_SHELTERING,
					VANILLA_ESCAPE, ATTACKING, IN_MELEE_RANGE -> false;
		};
	}

	private static double distanceSquaredToLine(double px, double pz, double originX, double originZ, double unitX,
			double unitZ) {
		double ox = px - originX;
		double oz = pz - originZ;
		double cross = ox * unitZ - oz * unitX;
		return cross * cross;
	}
}
