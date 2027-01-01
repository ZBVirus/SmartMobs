package dev.zbvirus.smartmobs.mc.combat;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Pure ranged standoff hysteresis and dwell policy. No Minecraft types are used.
 *
 * <p>Repositioning enters immediately when out of the enter band, the shot line is blocked,
 * or a melee ally blocks the line. Release requires the narrower release band with clear
 * line/ally checks to persist for {@link #RANGED_RELEASE_DWELL_TICKS} ticks.
 */
public final class RangedStandoffPolicy {
	public static final double ENTER_MIN_DISTANCE = 4.5;
	public static final double ENTER_MAX_DISTANCE = 15.0;
	public static final double RELEASE_MIN_DISTANCE = 5.5;
	public static final double RELEASE_MAX_DISTANCE = 13.5;
	public static final int RANGED_RELEASE_DWELL_TICKS = 30;
	public static final int EVALUATION_INTERVAL_TICKS = 10;
	public static final int DESTINATION_VALIDATION_INTERVAL_TICKS = 20;
	public static final double NEAR_DESTINATION_DISTANCE = 1.5;
	public static final double FORCED_MOVE_RADIUS = 2.5;
	public static final int NEAR_DESTINATION_ABORT_TICKS = 20;
	public static final int NULL_DESTINATION_RETRY_COOLDOWN_TICKS = 40;
	public static final long NO_TICK = Long.MIN_VALUE / 4;
	private static final double ALLY_RADIUS = 16.0;
	private static final double MAX_ALLY_IN_FRONT_CHECK = 14.0;
	private static final double ALLY_BEHIND_MARGIN = 2.0;

	private RangedStandoffPolicy() {
	}

	/** Geometry inputs for one bounded standoff evaluation. */
	public record Evaluation(double horizontalDistance, boolean shotLineBlocked, boolean allyBlocking) {
		public Evaluation {
			if (!Double.isFinite(horizontalDistance) || horizontalDistance < 0.0) {
				throw new IllegalArgumentException("horizontalDistance must be finite and non-negative");
			}
		}

		public boolean blocked() {
			return shotLineBlocked || allyBlocking;
		}
	}

	/** Whether the throttled evaluation interval has elapsed for the given tick. */
	public static boolean evaluationIntervalElapsed(long lastEvaluationTick, long now, int intervalTicks) {
		if (lastEvaluationTick == NO_TICK || now < lastEvaluationTick || intervalTicks <= 0) {
			return true;
		}
		return now - lastEvaluationTick >= intervalTicks;
	}

	/**
	 * Bounded target-keyed evaluation cache. The expensive LOS/ally evaluation runs at most
	 * once per interval per target; a changed target or reset forces immediate reevaluation.
	 */
	public static final class EvaluationCache {
		private UUID targetId;
		private long tick = NO_TICK;
		private Evaluation evaluation;

		public boolean isDue(UUID currentTargetId, long now, int intervalTicks) {
			if (evaluation == null || currentTargetId == null || targetId == null
					|| !targetId.equals(currentTargetId)) {
				return true;
			}
			return evaluationIntervalElapsed(tick, now, intervalTicks);
		}

		public Evaluation get(UUID currentTargetId, long now, int intervalTicks,
				Supplier<Evaluation> evaluator) {
			Objects.requireNonNull(evaluator, "evaluator");
			if (!isDue(currentTargetId, now, intervalTicks)) {
				return evaluation;
			}
			Evaluation fresh = evaluator.get();
			if (fresh == null) {
				reset();
				return null;
			}
			targetId = currentTargetId;
			tick = now;
			evaluation = fresh;
			return fresh;
		}

		public void reset() {
			targetId = null;
			tick = NO_TICK;
			evaluation = null;
		}
	}

	/** Whether re-entering repositioning is allowed after a null-destination abort. */
	public static boolean destinationRetryAllowed(long lastFailureTick, long now, int cooldownTicks) {
		if (lastFailureTick == NO_TICK || now < lastFailureTick || cooldownTicks <= 0) {
			return true;
		}
		return now - lastFailureTick >= cooldownTicks;
	}

	public static boolean destinationRetryAllowed(long lastFailureTick, long now) {
		return destinationRetryAllowed(lastFailureTick, now, NULL_DESTINATION_RETRY_COOLDOWN_TICKS);
	}

	/** Whether the shooter must enter/continue repositioning. */
	public static boolean enterReposition(double horizontalDistance, boolean shotLineBlocked,
			boolean allyBlocking, double farLimit) {
		if (!Double.isFinite(horizontalDistance) || horizontalDistance < 0.0) {
			return false;
		}
		// Immediate line-of-fire / melee-ally failures must not be masked by the far-limit
		// shortcut; only the plain distance out-of-band check respects FAR_LIMIT.
		if (shotLineBlocked || allyBlocking) {
			return true;
		}
		if (horizontalDistance > farLimit) {
			// Existing far-limit behavior: vanilla handles approach beyond FAR_LIMIT.
			return false;
		}
		return horizontalDistance < ENTER_MIN_DISTANCE
				|| horizontalDistance > ENTER_MAX_DISTANCE;
	}

	/**
	 * Whether a smart ranged monster's vanilla chase navigation must be suppressed so it does
	 * not pull the shooter out of its standoff during release dwell or inside the far limit.
	 * Pure predicate: no Minecraft types and no mutation.
	 */
	public static boolean shouldSuppressVanillaChase(boolean smartRangedEngaged,
			boolean targetMatchesIntent, boolean releaseDwellActive, double horizontalDistance,
			double farLimit) {
		if (!smartRangedEngaged || !targetMatchesIntent) {
			return false;
		}
		if (releaseDwellActive) {
			return true;
		}
		return Double.isFinite(horizontalDistance) && horizontalDistance >= 0.0
				&& Double.isFinite(farLimit) && farLimit >= 0.0
				&& horizontalDistance <= farLimit;
	}

	/** Whether a horizontal distance lies inside the releasable narrow band. */
	public static boolean isReleaseBandDistance(double horizontalDistance) {
		if (!Double.isFinite(horizontalDistance)) {
			return false;
		}
		return horizontalDistance >= RELEASE_MIN_DISTANCE
				&& horizontalDistance <= RELEASE_MAX_DISTANCE;
	}

	/** Whether a destination lies inside the releasable narrow band around a target. */
	public static boolean destinationInReleaseBand(Vec3 destination, Vec3 target) {
		if (destination == null || target == null) {
			return false;
		}
		return isReleaseBandDistance(horizontalDistance(destination, target));
	}

	/**
	 * Whether a chosen destination must be replaced: only hard invalidation (unsafe or
	 * outside the releasable band) replaces it; transient LOS/ally/score failures preserve it.
	 */
	public static boolean destinationNeedsReplacement(boolean safeStandable, double horizontalDistance) {
		return !safeStandable || !isReleaseBandDistance(horizontalDistance);
	}

	/** Whether the current distance is in the enter band but not in the releasable band. */
	public static boolean inDeadZone(double horizontalDistance) {
		if (!Double.isFinite(horizontalDistance) || horizontalDistance < 0.0) {
			return false;
		}
		boolean lowerDeadZone = horizontalDistance >= ENTER_MIN_DISTANCE
				&& horizontalDistance < RELEASE_MIN_DISTANCE;
		boolean upperDeadZone = horizontalDistance > RELEASE_MAX_DISTANCE
				&& horizontalDistance <= ENTER_MAX_DISTANCE;
		return lowerDeadZone || upperDeadZone;
	}

	/** Whether current conditions satisfy the narrow release band and clear line checks. */
	public static boolean releasesReposition(double horizontalDistance, boolean shotLineBlocked,
			boolean allyBlocking) {
		if (!Double.isFinite(horizontalDistance)) {
			return false;
		}
		return isReleaseBandDistance(horizontalDistance)
				&& !shotLineBlocked && !allyBlocking;
	}

	/** Starts or preserves the release dwell timestamp. */
	public static long beginReleaseDwell(long currentStartTick, long now) {
		return currentStartTick == NO_TICK ? now : currentStartTick;
	}

	/** Whether a release dwell has continuously persisted for the required ticks. */
	public static boolean releaseDwellElapsed(long releaseStartTick, long now, int dwellTicks) {
		if (releaseStartTick == NO_TICK || dwellTicks < 0 || now < releaseStartTick) {
			return false;
		}
		return now - releaseStartTick >= dwellTicks;
	}

	/** Whether the current release condition candidate is still valid at this tick. */
	public static long updateReleaseDwell(long currentStartTick, boolean releaseConditionSatisfied, long now) {
		if (!releaseConditionSatisfied) {
			return NO_TICK;
		}
		return beginReleaseDwell(currentStartTick, now);
	}

	/**
	 * Whether a candidate destination is far enough from the shooter to represent real
	 * movement instead of a zero-progress near-destination choice in the dead zone.
	 */
	public static boolean candidateSatisfiesForcedMove(Vec3 candidate, Vec3 current,
			double minDistance) {
		if (candidate == null || current == null) {
			return false;
		}
		if (!Double.isFinite(minDistance) || minDistance <= 0.0) {
			return true;
		}
		return candidate.distanceSquared(current) > minDistance * minDistance;
	}

	/** Starts or preserves the consecutive near-destination non-release streak timestamp. */
	public static long updateNearDestinationStreak(long currentStartTick, boolean nearWithoutRelease,
			long now) {
		if (!nearWithoutRelease) {
			return NO_TICK;
		}
		return currentStartTick == NO_TICK ? now : currentStartTick;
	}

	/** Whether the bounded near-destination non-release streak has expired. */
	public static boolean nearDestinationAbortElapsed(long nearStartTick, long now, int maxTicks) {
		if (nearStartTick == NO_TICK || maxTicks < 0 || now < nearStartTick) {
			return false;
		}
		return now - nearStartTick >= maxTicks;
	}

	/** Horizontal distance helper shared by pure evaluation and tests. */
	public static double horizontalDistance(Vec3 a, Vec3 b) {
		Objects.requireNonNull(a, "a");
		Objects.requireNonNull(b, "b");
		double dx = a.x() - b.x();
		double dz = a.z() - b.z();
		return Math.sqrt(dx * dx + dz * dz);
	}

	/**
	 * Whether any melee ally blocks the shot line or the shooter stands in front of an ally,
	 * matching the existing geometry checks without modifying them.
	 */
	public static boolean alliesBlock(Vec3 shooterPos, Vec3 targetPos, List<Vec3> meleeAllies,
			double maxStandoff) {
		if (shooterPos == null || targetPos == null || meleeAllies == null || meleeAllies.isEmpty()) {
			return false;
		}
		double dist = horizontalDistance(shooterPos, targetPos);
		for (Vec3 ally : meleeAllies) {
			if (ally == null) {
				continue;
			}
			if (RangedCombatGeometry.blocksShot(shooterPos, targetPos, ally, 0.75, 0.25)) {
				return true;
			}
			double allyTarget = horizontalDistance(targetPos, ally);
			double allyShooter = horizontalDistance(shooterPos, ally);
			if (allyTarget > dist + ALLY_BEHIND_MARGIN
					&& allyShooter <= MAX_ALLY_IN_FRONT_CHECK
					&& allyTarget <= maxStandoff + ALLY_BEHIND_MARGIN + 4.0) {
				return true;
			}
		}
		return false;
	}

	public static double allyRadius() {
		return ALLY_RADIUS;
	}
}
