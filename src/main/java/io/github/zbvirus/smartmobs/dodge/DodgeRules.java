package io.github.zbvirus.smartmobs.dodge;

/**
 * The pure dodging-projectile rules: level gate and per-level values, the roll against the
 * chance, the per-monster cooldown, the side destination perpendicular to the projectile's
 * horizontal direction with the danger-aware fallback, and the end conditions of an active
 * dodge. No Minecraft class is involved; safety facts and time are passed in.
 */
public final class DodgeRules {
	/** The pressure level below which the mechanic never runs. */
	public static final int MIN_LEVEL = 2;

	private DodgeRules() {
	}

	/** A horizontal point for a candidate sidestep. */
	public record Point(double x, double z) {
	}

	/** A sidestep destination perpendicular to the projectile's horizontal direction. */
	public record Destination(double x, double z, int side) {
	}

	/**
	 * Whether a monster may try to dodge now: the mechanic is on, the type is not skipped,
	 * the pressure level is 2 or higher and at the first configured step or higher, no other
	 * behaviour owns the monster, no vanilla attack or panic goal is busy, and the cooldown
	 * has passed.
	 */
	public static boolean canAttempt(DodgeTuning tuning, int level, String entityTypeId, long now,
			long cooldownUntil, boolean retreating, boolean recovering, boolean searching, boolean patrolling,
			boolean backingOff, boolean hesitating, boolean kiting, boolean sheltering, boolean givingUp,
			boolean vanillaBusy) {
		if (!tuning.enabled() || tuning.isSkipped(entityTypeId)) {
			return false;
		}
		if (!tuning.activeAt(level)) {
			return false;
		}
		if (retreating || recovering || searching || patrolling || backingOff || hesitating || kiting || sheltering
				|| givingUp || vanillaBusy) {
			return false;
		}
		return !onCooldown(now, cooldownUntil);
	}

	/** Whether the monster's cooldown still blocks a dodge. */
	public static boolean onCooldown(long now, long cooldownUntil) {
		return now < cooldownUntil;
	}

	/**
	 * One sidestep point {@code distance} blocks perpendicular to the projectile's horizontal
	 * direction. Side +1 is left of the projectile's forward direction and side -1 is right.
	 * A projectile with no horizontal velocity falls back to +X as its forward direction.
	 */
	public static Point sidePoint(double mobX, double mobZ, double velocityX, double velocityZ, double distance,
			int side) {
		if (!(distance > 0.0)) {
			throw new IllegalArgumentException("The dodge distance must be positive: " + distance);
		}
		if (side != 1 && side != -1) {
			throw new IllegalArgumentException("The dodge side must be 1 or -1: " + side);
		}
		double length = Math.sqrt(velocityX * velocityX + velocityZ * velocityZ);
		double dirX;
		double dirZ;
		if (length < 1.0e-6) {
			dirX = 1.0;
			dirZ = 0.0;
		} else {
			dirX = velocityX / length;
			dirZ = velocityZ / length;
		}
		if (side > 0) {
			return new Point(mobX - dirZ * distance, mobZ + dirX * distance);
		}
		return new Point(mobX + dirZ * distance, mobZ - dirX * distance);
	}

	/** The game time at which a dodge started at {@code now} cools down. */
	public static long cooldownAfter(DodgeTuning tuning, long now) {
		return now + tuning.cooldownTicks();
	}

	/** Whether a double roll in [0, 1] succeeds against a chance; 1.0 always succeeds and 0.0 never does. */
	public static boolean rollSucceeds(double roll, double chance) {
		if (!(roll >= 0.0 && roll <= 1.0)) {
			throw new IllegalArgumentException("The roll must be from 0.0 to 1.0: " + roll);
		}
		if (!(chance >= 0.0 && chance <= 1.0)) {
			throw new IllegalArgumentException("The chance must be from 0.0 to 1.0: " + chance);
		}
		return chance >= 1.0 || (chance > 0.0 && roll < chance);
	}

	/**
	 * The sidestep destination {@code distance} blocks perpendicular to the projectile's
	 * horizontal velocity. The left side (rotated 90 degrees from the projectile's forward
	 * direction) is tried first, then the right; a dangerous side is skipped. When both sides
	 * are unsafe, or a side is not chosen, the result is null and the monster does not dodge.
	 * A projectile with no horizontal velocity falls back to +X as its forward direction.
	 */
	public static Destination sideDestination(double mobX, double mobZ, double velocityX, double velocityZ,
			double distance, boolean safePathing, boolean leftDangerous, boolean rightDangerous) {
		Point left = sidePoint(mobX, mobZ, velocityX, velocityZ, distance, 1);
		Point right = sidePoint(mobX, mobZ, velocityX, velocityZ, distance, -1);
		boolean leftSafe = !safePathing || !leftDangerous;
		boolean rightSafe = !safePathing || !rightDangerous;
		if (leftSafe) {
			return new Destination(left.x(), left.z(), 1);
		}
		if (rightSafe) {
			return new Destination(right.x(), right.z(), -1);
		}
		return null;
	}

	/**
	 * Why an active dodge ends now, or null while it continues. The order gives priority to
	 * the mechanic being off, the monster leaving or dying, another behaviour taking over,
	 * a vanilla attack or panic goal moving it, and finally arrival.
	 */
	public static DodgeEnd endReason(DodgeTuning tuning, boolean mobAlive, boolean inLevel, boolean retreating,
			boolean recovering, boolean searching, boolean patrolling, boolean backingOff, boolean hesitating,
			boolean kiting, boolean sheltering, boolean givingUp, boolean vanillaBusy, boolean reached) {
		if (!tuning.enabled()) {
			return DodgeEnd.DISABLED;
		}
		if (!inLevel) {
			return DodgeEnd.LEFT_LEVEL;
		}
		if (!mobAlive) {
			return DodgeEnd.DIED;
		}
		if (retreating) {
			return DodgeEnd.RETREATING;
		}
		if (recovering) {
			return DodgeEnd.RECOVERING;
		}
		if (searching) {
			return DodgeEnd.SEARCHING;
		}
		if (patrolling) {
			return DodgeEnd.PATROLLING;
		}
		if (backingOff) {
			return DodgeEnd.BACKING_OFF;
		}
		if (hesitating) {
			return DodgeEnd.HESITATING;
		}
		if (kiting) {
			return DodgeEnd.KITING;
		}
		if (sheltering) {
			return DodgeEnd.SHELTERING;
		}
		if (givingUp) {
			return DodgeEnd.GIVING_UP;
		}
		if (vanillaBusy) {
			return DodgeEnd.VANILLA_BUSY;
		}
		if (reached) {
			return DodgeEnd.REACHED;
		}
		return null;
	}

	/** Whether ending for this reason must stop the monster's navigation. */
	public static boolean stopsNavigation(DodgeEnd end) {
		return end == DodgeEnd.DISABLED || end == DodgeEnd.REACHED;
	}
}
