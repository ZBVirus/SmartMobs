package dev.zbvirus.smartmobs.runtime;

import dev.zbvirus.smartmobs.core.api.PathStatus;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Pure path cache cooldown, backoff, and invalidation math.
 *
 * <p>Every mob keeps at least a 20-tick cooldown between path plans. Repeated failures apply
 * exponential backoff capped at 320 ticks. Requeued destinations within the tolerance reuse
 * the cached path without replanning.
 */
public final class PathCachePolicy {
	public static final int MIN_COOLDOWN_TICKS = 20;
	public static final int MAX_BACKOFF_TICKS = 320;
	public static final double DESTINATION_TOLERANCE_BLOCKS = 2.0;
	public static final double DESTINATION_TOLERANCE_SQ =
			DESTINATION_TOLERANCE_BLOCKS * DESTINATION_TOLERANCE_BLOCKS;

	private PathCachePolicy() {
	}

	/** Cooldown in ticks for the given accumulated failure count (0 means last plan succeeded). */
	public static long cooldownTicks(int failureCount) {
		if (failureCount <= 0) {
			return MIN_COOLDOWN_TICKS;
		}
		int shift = Math.min(failureCount - 1, 4);
		long ticks = (long) MIN_COOLDOWN_TICKS * (1L << shift);
		return Math.min(MAX_BACKOFF_TICKS, ticks);
	}

	/** Earliest tick the next plan is allowed, or 0 when no plan was attempted yet. */
	public static long nextAllowedTick(long lastPlanTick, int failureCount) {
		if (lastPlanTick < 0) {
			return 0;
		}
		return lastPlanTick + cooldownTicks(failureCount);
	}

	public static boolean canPlan(long now, long lastPlanTick, int failureCount) {
		if (lastPlanTick < 0) {
			return true;
		}
		return now >= nextAllowedTick(lastPlanTick, failureCount);
	}

	public static boolean destinationChanged(Vec3 cached, Vec3 requested) {
		if (cached == null || requested == null) {
			return true;
		}
		return cached.distanceSquared(requested) > DESTINATION_TOLERANCE_SQ;
	}

	public static boolean isReusableDestination(Vec3 cached, Vec3 requested) {
		return !destinationChanged(cached, requested);
	}

	/**
	 * Whether a destination change should trigger a replan attempt now. The existing path is
	 * kept until a replan is actually allowed and succeeds.
	 */
	public static boolean shouldAttemptReplan(boolean destinationChanged, boolean canPlan) {
		return destinationChanged && canPlan;
	}

	/** Pending/deferred path requests wait without dropping the goal or existing path. */
	public static boolean isDeferred(PathStatus status) {
		return status == PathStatus.PENDING || status == PathStatus.STALE;
	}

	/** Hard failure statuses that justify dropping a path/goal after a real planning attempt. */
	public static boolean isTerminalFailure(PathStatus status) {
		return status == PathStatus.UNREACHABLE || status == PathStatus.CANCELLED;
	}
}
