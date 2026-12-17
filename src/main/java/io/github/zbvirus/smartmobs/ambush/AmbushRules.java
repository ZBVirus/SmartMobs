package io.github.zbvirus.smartmobs.ambush;

import java.util.ArrayList;
import java.util.List;

import io.github.zbvirus.smartmobs.flee.HidePoint;
import io.github.zbvirus.smartmobs.flee.SafePath;

/**
 * The pure hide-and-ambush rules: the per-target roll, the watch cone, the behind-the-player
 * approach geometry, the hiding candidates around the stalker and around the player, the
 * start and end conditions, the cooldown and the per-level values. No Minecraft class is
 * involved; line of sight, block raycasts and danger results are passed in by the server
 * code.
 */
public final class AmbushRules {
	/** The pressure level below which the mechanic never runs. */
	public static final int MIN_LEVEL = 3;
	/** The vanilla creeper swell range in blocks; within it the ambush breaks off. */
	public static final double BREAK_OFF_DISTANCE = 3.0;
	/** How far behind the player the approach destination lies, in blocks. */
	public static final double BEHIND_DISTANCE = 2.0;
	/** The minimum dot product of the player's view direction and the direction to the creeper. */
	public static final double WATCH_CONE_MIN_DOT = 0.75;
	/** The tolerance passed to the game's own look check, giving the same fixed cone. */
	public static final double WATCH_TOLERANCE = 1.0 - WATCH_CONE_MIN_DOT;
	/** The number of hiding candidates in the shared order. */
	public static final int HIDING_CANDIDATES = HidePoint.CANDIDATE_COUNT;
	private static final double[] ANGLE_OFFSETS = {0.0, 30.0, -30.0, 60.0, -60.0, 90.0, -90.0};
	private static final double EPSILON = 1.0e-6;

	private AmbushRules() {
	}

	/** A horizontal point. */
	public record Point(double x, double z) {
	}

	/** Whether the per-target roll passes at the chance for the given pressure level. */
	public static boolean rollPasses(double roll, int level, AmbushTuning tuning) {
		if (!(roll >= 0.0 && roll < 1.0)) {
			throw new IllegalArgumentException("The roll must be from 0.0 up to but not including 1.0: " + roll);
		}
		return roll < tuning.chanceFor(level);
	}

	/** Whether the target distance is between the minimum and maximum ambush distances, both included. */
	public static boolean inTriggerRange(double distance, AmbushTuning tuning) {
		return distance >= tuning.minDistance() && distance <= tuning.maxDistance();
	}

	/**
	 * Whether a creeper may start an ambush episode for its target, once the roll for that
	 * target has passed. The level must be 3 or higher and at the first configured step, the
	 * type must not be skipped, the target must be a valid player at the trigger distance,
	 * no other behaviour may own the creeper, no vanilla goal may be moving it and the
	 * cooldown must have passed.
	 */
	public static boolean canStart(AmbushTuning tuning, int level, String entityTypeId, boolean alreadyStalking,
			boolean hasPlayerTarget, double distance, boolean rollFailedForTarget, boolean retreating,
			boolean recovering, boolean searching, boolean patrolling, boolean backingOff, boolean hesitating,
			boolean underCover, boolean sheltering, boolean vanillaBusy, long now, long cooldownUntil) {
		if (!tuning.enabled() || alreadyStalking || tuning.isSkipped(entityTypeId)) {
			return false;
		}
		if (level < MIN_LEVEL || level < tuning.baseLevel()) {
			return false;
		}
		if (!hasPlayerTarget || rollFailedForTarget) {
			return false;
		}
		if (retreating || recovering || searching || patrolling || backingOff || hesitating || underCover
				|| sheltering || vanillaBusy) {
			return false;
		}
		if (now < cooldownUntil) {
			return false;
		}
		if (distance <= BREAK_OFF_DISTANCE) {
			return false;
		}
		return inTriggerRange(distance, tuning);
	}

	/**
	 * Why an active ambush episode ends now, or null while it continues. The order gives
	 * priority to the mechanic being off, the creeper leaving or dying, a hit, losing the
	 * target, another behaviour taking over, a vanilla goal moving it, break-off, being too
	 * far away and finally the watched wait timing out.
	 */
	public static AmbushEnd endReason(AmbushTuning tuning, boolean alive, boolean inLevel, boolean hit,
			boolean hasTarget, double distance, boolean retreating, boolean recovering, boolean searching,
			boolean patrolling, boolean backingOff, boolean hesitating, boolean underCover, boolean sheltering,
			boolean vanillaBusy, boolean waitExpired) {
		if (!tuning.enabled()) {
			return AmbushEnd.DISABLED;
		}
		if (!inLevel) {
			return AmbushEnd.LEFT_LEVEL;
		}
		if (!alive) {
			return AmbushEnd.DIED;
		}
		if (hit) {
			return AmbushEnd.HIT;
		}
		if (!hasTarget) {
			return AmbushEnd.NO_TARGET;
		}
		if (retreating) {
			return AmbushEnd.RETREATING;
		}
		if (recovering) {
			return AmbushEnd.RECOVERING;
		}
		if (searching) {
			return AmbushEnd.SEARCHING;
		}
		if (patrolling) {
			return AmbushEnd.PATROLLING;
		}
		if (backingOff) {
			return AmbushEnd.BACKING_OFF;
		}
		if (hesitating) {
			return AmbushEnd.HESITATING;
		}
		if (underCover) {
			return AmbushEnd.UNDER_COVER;
		}
		if (sheltering) {
			return AmbushEnd.SHELTERING;
		}
		if (vanillaBusy) {
			return AmbushEnd.VANILLA_BUSY;
		}
		if (distance <= BREAK_OFF_DISTANCE) {
			return AmbushEnd.BREAK_OFF;
		}
		if (distance > tuning.maxDistance()) {
			return AmbushEnd.TOO_FAR;
		}
		if (waitExpired) {
			return AmbushEnd.WAIT_TIMEOUT;
		}
		return null;
	}

	/** Whether ending for this reason starts the cooldown before another ambush episode. */
	public static boolean startsCooldown(AmbushEnd end) {
		return end == AmbushEnd.WAIT_TIMEOUT;
	}

	/** The game time at which the cooldown of a timed-out ambush episode ends. */
	public static long cooldownEnd(long now, AmbushTuning tuning) {
		return now + tuning.cooldownTicks();
	}

	/**
	 * Whether the per-target roll is used up by this end, so the creeper behaves as vanilla
	 * for that target from now on (until it targets something else).
	 */
	public static boolean consumesRoll(AmbushEnd end) {
		return end == AmbushEnd.HIT || end == AmbushEnd.BREAK_OFF;
	}

	/** Whether ending for this reason must stop the navigation the ambush itself issued. */
	public static boolean stopsNavigation(AmbushEnd end) {
		return switch (end) {
			case DISABLED, HIT, NO_TARGET, TOO_FAR, BREAK_OFF, WAIT_TIMEOUT -> true;
			case LEFT_LEVEL, DIED, RETREATING, RECOVERING, SEARCHING, PATROLLING, BACKING_OFF, HESITATING, UNDER_COVER,
					SHELTERING, VANILLA_BUSY -> false;
		};
	}

	/**
	 * Whether the direction from the viewer to the watched entity is within the fixed watch
	 * cone of the viewer's look direction (dot product above {@link #WATCH_CONE_MIN_DOT}).
	 * Zero-length vectors are not within the cone.
	 */
	public static boolean isWithinWatchCone(double viewX, double viewY, double viewZ, double toX, double toY,
			double toZ) {
		double viewLength = Math.sqrt(viewX * viewX + viewY * viewY + viewZ * viewZ);
		double toLength = Math.sqrt(toX * toX + toY * toY + toZ * toZ);
		if (viewLength < EPSILON || toLength < EPSILON) {
			return false;
		}
		double dot = (viewX * toX + viewY * toY + viewZ * toZ) / (viewLength * toLength);
		return dot > WATCH_CONE_MIN_DOT;
	}

	/**
	 * The point about {@code distance} blocks behind the player on the far side from the
	 * player's horizontal facing direction. The view direction is normalized horizontally;
	 * when it has no horizontal component the direction falls back to +X.
	 */
	public static Point behindPoint(double playerX, double playerZ, double viewX, double viewZ, double distance) {
		return approachCandidates(playerX, playerZ, viewX, viewZ, distance).get(0);
	}

	/**
	 * The seven approach candidates at {@code distance} blocks around the player: behind the
	 * player first, then 30, 60 and 90 degrees to either side of the behind direction. When
	 * the view direction has no horizontal component the behind direction falls back to -X.
	 */
	public static List<Point> approachCandidates(double playerX, double playerZ, double viewX, double viewZ,
			double distance) {
		if (!(distance > 0.0)) {
			throw new IllegalArgumentException("The approach distance must be positive: " + distance);
		}
		double length = Math.hypot(viewX, viewZ);
		double unitX;
		double unitZ;
		if (length < EPSILON) {
			unitX = 1.0;
			unitZ = 0.0;
		} else {
			unitX = viewX / length;
			unitZ = viewZ / length;
		}
		double behindX = -unitX;
		double behindZ = -unitZ;
		return ring(playerX, playerZ, behindX, behindZ, distance);
	}

	/**
	 * The seven hiding candidates at {@code radius} blocks around the stalker itself, in the
	 * shared order: straight away from the player first, then 30, 60 and 90 degrees to either
	 * side. When the stalker and the player share a horizontal position the away direction
	 * falls back to +X.
	 */
	public static List<Point> repositionCandidates(double mobX, double mobZ, double playerX, double playerZ,
			double radius) {
		if (!(radius > 0.0)) {
			throw new IllegalArgumentException("The reposition radius must be positive: " + radius);
		}
		double dx = mobX - playerX;
		double dz = mobZ - playerZ;
		double length = Math.hypot(dx, dz);
		double unitX;
		double unitZ;
		if (length < EPSILON) {
			unitX = 1.0;
			unitZ = 0.0;
		} else {
			unitX = dx / length;
			unitZ = dz / length;
		}
		return ring(mobX, mobZ, unitX, unitZ, radius);
	}

	private static List<Point> ring(double centerX, double centerZ, double baseX, double baseZ, double radius) {
		double baseAngle = Math.atan2(baseZ, baseX);
		List<Point> points = new ArrayList<>(HIDING_CANDIDATES);
		for (double offset : ANGLE_OFFSETS) {
			double angle = baseAngle + Math.toRadians(offset);
			points.add(new Point(centerX + Math.cos(angle) * radius, centerZ + Math.sin(angle) * radius));
		}
		return List.copyOf(points);
	}

	/**
	 * The first safe hidden candidate of the reposition candidates in shared order, or null
	 * when no candidate is both safe and hidden, in which case the stalker holds still.
	 */
	public static Point chooseHidden(List<Point> candidates, boolean[] hidden, boolean safePathing,
			boolean[] dangerous) {
		if (candidates.size() != HIDING_CANDIDATES) {
			throw new IllegalArgumentException("Expected " + HIDING_CANDIDATES + " hiding candidates: "
					+ candidates.size());
		}
		for (int i = 0; i < HIDING_CANDIDATES; i++) {
			if (hidden != null && i < hidden.length && hidden[i] && isSafe(i, safePathing, dangerous)) {
				return candidates.get(i);
			}
		}
		return null;
	}

	/**
	 * The approach destination chosen from the seven candidates around the player. The behind
	 * point (index 0) is used when it is safe. When it is dangerous by the shared
	 * danger-aware rules, the first hidden safe candidate in shared order is used, and when
	 * none is both safe and hidden the stalker holds still (null).
	 */
	public static Point choosePlayerDestination(List<Point> candidates, boolean[] hidden, boolean safePathing,
			boolean[] dangerous) {
		if (candidates.size() != HIDING_CANDIDATES) {
			throw new IllegalArgumentException("Expected " + HIDING_CANDIDATES + " approach candidates: "
					+ candidates.size());
		}
		if (!safePathing || dangerous == null || dangerous.length == 0 || !dangerous[0]) {
			return candidates.get(0);
		}
		int index = SafePath.chooseIndex(HIDING_CANDIDATES, true, hidden, true, dangerous);
		if (hidden != null && index < hidden.length && hidden[index] && index < dangerous.length
				&& !dangerous[index]) {
			return candidates.get(index);
		}
		return null;
	}

	private static boolean isSafe(int index, boolean safePathing, boolean[] dangerous) {
		if (!safePathing || dangerous == null || index >= dangerous.length) {
			return true;
		}
		return !dangerous[index];
	}
}
