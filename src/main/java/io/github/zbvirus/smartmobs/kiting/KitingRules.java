package io.github.zbvirus.smartmobs.kiting;

import io.github.zbvirus.smartmobs.flee.HidePoint;

/**
 * The pure keeping-distance rules: when a ranged monster starts backing away, when the move
 * ends, its destination among the seven candidate points and the per-level maximum distance.
 * No Minecraft class is involved; distances, blockers and the danger facts of the candidates
 * are passed in by the server code.
 */
public final class KitingRules {
	/** The pressure level below which the mechanic never runs. */
	public static final int MIN_LEVEL = 2;

	private KitingRules() {
	}

	/** A horizontal kiting destination. */
	public record Destination(double x, double z) {
	}

	/**
	 * Whether a ranged monster may start kiting now: the mechanic is on, the level is 2 or
	 * higher and at the first configured step or higher, no other behaviour owns the monster,
	 * no ranged attack is in progress, and the target is closer horizontally than the minimum
	 * distance.
	 */
	public static boolean canStart(KitingTuning tuning, int level, double targetDistance, boolean alreadyKiting,
			boolean retreating, boolean backingOff, boolean searching, boolean patrolling, boolean sheltering,
			boolean givingUp, boolean attackInProgress) {
		if (!tuning.enabled() || alreadyKiting) {
			return false;
		}
		if (retreating || backingOff || searching || patrolling || sheltering || givingUp || attackInProgress) {
			return false;
		}
		if (level < MIN_LEVEL || level < tuning.baseLevel()) {
			return false;
		}
		return targetDistance < tuning.minDistance();
	}

	/**
	 * Why an active kiting move ends now, or null while it continues. The order gives
	 * priority to the mechanic being off, the monster leaving or dying, another behaviour
	 * taking over, the target being lost and finally the target reaching the maximum distance
	 * for the level the move started with.
	 */
	public static KitingEnd endReason(KitingTuning tuning, int level, boolean mobAlive, boolean inLevel,
			boolean hasTarget, boolean retreating, boolean backingOff, boolean searching, boolean patrolling,
			boolean sheltering, boolean givingUp, double targetDistance) {
		if (!tuning.enabled()) {
			return KitingEnd.DISABLED;
		}
		if (!inLevel) {
			return KitingEnd.LEFT_LEVEL;
		}
		if (!mobAlive) {
			return KitingEnd.DIED;
		}
		if (retreating) {
			return KitingEnd.RETREATING;
		}
		if (backingOff) {
			return KitingEnd.BACKING_OFF;
		}
		if (searching) {
			return KitingEnd.SEARCHING;
		}
		if (patrolling) {
			return KitingEnd.PATROLLING;
		}
		if (sheltering) {
			return KitingEnd.SHELTERING;
		}
		if (givingUp) {
			return KitingEnd.GIVING_UP;
		}
		if (!hasTarget) {
			return KitingEnd.NO_TARGET;
		}
		if (targetDistance >= tuning.maxDistanceFor(level)) {
			return KitingEnd.REACHED_MAX;
		}
		return null;
	}

	/** Whether ending for this reason must stop the monster's navigation. */
	public static boolean stopsNavigation(KitingEnd end) {
		return end == KitingEnd.DISABLED || end == KitingEnd.REACHED_MAX || end == KitingEnd.NO_TARGET;
	}

	/**
	 * The point on the ray from the target through the monster at {@code maxDistance} from
	 * the target, or the next safe candidate in {@link HidePoint} order (straight, then 30,
	 * 60 and 90 degrees to either side) when the straight point is dangerous. Returns null
	 * when the monster is already at or beyond the maximum distance or every candidate is
	 * dangerous (cornered), meaning it does not move.
	 */
	public static Destination destination(double mobX, double mobZ, double targetX, double targetZ,
			double maxDistance, boolean safePathing, boolean[] dangerous) {
		if (maxDistance <= 0.0) {
			throw new IllegalArgumentException("The kiting distance must be positive: " + maxDistance);
		}
		double dx = mobX - targetX;
		double dz = mobZ - targetZ;
		double distance = Math.sqrt(dx * dx + dz * dz);
		if (distance >= maxDistance) {
			return null;
		}
		if (safePathing && dangerous != null && dangerous.length > 0 && allDangerous(dangerous)) {
			return null;
		}
		HidePoint.Point point = HidePoint.choose(mobX, mobZ, targetX, targetZ, maxDistance, false, null,
				safePathing, dangerous);
		return new Destination(point.x(), point.z());
	}

	private static boolean allDangerous(boolean[] dangerous) {
		for (boolean entry : dangerous) {
			if (!entry) {
				return false;
			}
		}
		return true;
	}
}
