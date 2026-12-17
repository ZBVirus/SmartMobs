package io.github.zbvirus.smartmobs.numbers;

/**
 * The pure gathering rules of "strength in numbers": who waits for allies before attacking,
 * the group size target per pressure level and with a leader, the hold position, the start
 * and end conditions and which ends give the remembered target back. No Minecraft class is
 * involved; distances, group counts and other facts are passed in by the server code.
 */
public final class GatherRules {
	/** Navigation speed multiplier while stepping back to the hold distance. Never an attribute change. */
	public static final double HOLD_SPEED = 1.0;
	private static final double EPSILON = 1.0e-6;

	private GatherRules() {
	}

	/** A horizontal hold point. */
	public record Point(double x, double z) {
	}

	/** The waiting group size target at a pressure level, including a leader's bonus when present. */
	public static int groupTargetSize(int level, boolean leaderNearby, GatherTuning tuning) {
		return tuning.groupSizeFor(level) + (leaderNearby ? tuning.leaderBonus() : 0);
	}

	/** Whether the monster is within the hold distance of the player horizontally. */
	public static boolean withinHoldDistance(double mobX, double mobZ, double playerX, double playerZ,
			double holdDistance) {
		return Math.hypot(mobX - playerX, mobZ - playerZ) <= holdDistance;
	}

	/**
	 * Whether a monster may start waiting now. The mechanic must be on at its level, the
	 * type must not be skipped, melee or a creeper (not a ranged attacker), no other
	 * behaviour may own it, it must have a valid visible player target, it must have arrived
	 * at the player within the hold distance, at least one other ally in the group must
	 * exist, the group must still be below its target size and there must still be an ally
	 * coming (when nobody else is coming the group is released instead of waiting).
	 */
	public static boolean canStart(GatherTuning tuning, int level, String entityTypeId, boolean rangedMob,
			boolean blocked, boolean validVisibleTarget, boolean arrived, int otherGroupMembers,
			int groupArrivedCount, int targetSize, boolean othersComing) {
		if (!tuning.enabled() || !tuning.activeAt(level) || tuning.isSkipped(entityTypeId)) {
			return false;
		}
		if (rangedMob || blocked || !validVisibleTarget || !arrived) {
			return false;
		}
		if (otherGroupMembers < 1) {
			return false;
		}
		if (groupArrivedCount >= targetSize) {
			return false;
		}
		if (!othersComing && groupArrivedCount >= 2) {
			return false;
		}
		return true;
	}

	/**
	 * The point at the hold distance from the player on the ray away from the player, when
	 * the monster is closer than that distance. Returns null when the monster is at or beyond
	 * the hold distance, in which case it holds still. When the monster and the player share
	 * a horizontal position the direction falls back to +X.
	 */
	public static Point holdPoint(double mobX, double mobZ, double playerX, double playerZ, double holdDistance) {
		if (!(holdDistance > 0.0)) {
			throw new IllegalArgumentException("The hold distance must be positive: " + holdDistance);
		}
		double dx = mobX - playerX;
		double dz = mobZ - playerZ;
		double distance = Math.hypot(dx, dz);
		if (distance >= holdDistance) {
			return null;
		}
		double unitX;
		double unitZ;
		if (distance < EPSILON) {
			unitX = 1.0;
			unitZ = 0.0;
		} else {
			unitX = dx / distance;
			unitZ = dz / distance;
		}
		return new Point(playerX + unitX * holdDistance, playerZ + unitZ * holdDistance);
	}

	/** The game time at which a wait started now at the monster's kept level ends. */
	public static long waitEnd(long now, int level, GatherTuning tuning) {
		return now + tuning.waitTicksFor(level);
	}

	/**
	 * Why an active wait ends now, or null while it continues. The order gives priority to
	 * the mechanic being off, the monster leaving or dying, a hit, the target being gone,
	 * the player coming too close, another behaviour taking over, the group being ready, no
	 * more allies coming, the group having dissolved after others waited and finally the
	 * wait timing out.
	 */
	public static GatherEnd endReason(GatherTuning tuning, long endTime, long now, boolean mobAlive,
			boolean inLevel, boolean hit, boolean targetValid, boolean playerTooClose, boolean blockedNow,
			int otherGroupMembers, int groupArrivedCount, int targetSize, boolean othersComing,
			boolean waitedWithOther) {
		if (!tuning.enabled()) {
			return GatherEnd.DISABLED;
		}
		if (!inLevel) {
			return GatherEnd.LEFT_LEVEL;
		}
		if (!mobAlive) {
			return GatherEnd.DIED;
		}
		if (hit) {
			return GatherEnd.HIT;
		}
		if (!targetValid) {
			return GatherEnd.TARGET_GONE;
		}
		if (playerTooClose) {
			return GatherEnd.PLAYER_TOO_CLOSE;
		}
		if (blockedNow) {
			return GatherEnd.TAKEOVER;
		}
		if (groupArrivedCount >= targetSize) {
			return GatherEnd.GROUP_READY;
		}
		if (!othersComing && groupArrivedCount >= 2) {
			return GatherEnd.NO_MORE_COMING;
		}
		if (otherGroupMembers == 0 && waitedWithOther) {
			return GatherEnd.NO_OTHERS_LEFT;
		}
		if (now >= endTime) {
			return GatherEnd.TIMED_OUT;
		}
		return null;
	}

	/** Whether ending for this reason gives the remembered target back if it is still in sight. */
	public static boolean restoresTarget(GatherEnd end) {
		return end == GatherEnd.DISABLED || end == GatherEnd.PLAYER_TOO_CLOSE || end == GatherEnd.GROUP_READY
				|| end == GatherEnd.NO_MORE_COMING || end == GatherEnd.NO_OTHERS_LEFT || end == GatherEnd.TIMED_OUT;
	}

	/** Whether ending for this reason must stop the navigation of the monster. */
	public static boolean stopsNavigation(GatherEnd end) {
		return end != GatherEnd.LEFT_LEVEL && end != GatherEnd.DIED && end != GatherEnd.TAKEOVER;
	}
}
