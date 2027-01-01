package dev.zbvirus.smartmobs.mc.special;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Pure gating and bounded obstacle-ray math for leader-commanded creeper demolition.
 * No blocks are ever modified here; execution uses only vanilla swell/explosion behavior.
 */
public final class CreeperDemolitionPolicy {
	public static final double DEFAULT_SEARCH_STEP = 0.5;
	public static final int DEFAULT_MAX_SAMPLES = 24;
	public static final double DEFAULT_MAX_SEARCH_DISTANCE = 12.0;
	public static final double PRIME_RANGE = 2.6;
	public static final double PRIME_HOLD_RANGE = 3.0;
	/** How close a demolition mover must get to its locked approach before it may stop. */
	public static final double APPROACH_ARRIVAL_TOLERANCE = 0.5;
	public static final int CREEPER_VERIFY_INTERVAL_TICKS = 10;
	public static final int CREEPER_PRIME_DWELL_TICKS = 10;
	public static final int CREEPER_RELEASE_DWELL_TICKS = 10;
	private static final double APPROACH_ANCHOR_DISTANCE = 4.0;

	private CreeperDemolitionPolicy() {
	}

	/** All prerequisites for executing a DEMOLISH intent on a creeper. */
	public static boolean canExecute(ResolvedProfile profile, RuleSnapshot rules, boolean leaderGroup,
			boolean selfIsLeader, boolean hasTarget, boolean protectedState, boolean obstacleFound) {
		if (profile == null || rules == null) {
			return false;
		}
		if (!profile.alive() || profile.tamed() || profile.neutral() || profile.has(MobCapability.BOSS)) {
			return false;
		}
		if (!profile.has(MobCapability.CREEPER_DEMOLITION)) {
			return false;
		}
		if (!rules.mobGriefing()) {
			return false;
		}
		if (rules.peaceful() && profile.base().category() == MobCategory.MONSTER) {
			return false;
		}
		if (!leaderGroup || selfIsLeader) {
			return false;
		}
		if (!hasTarget || protectedState || !obstacleFound) {
			return false;
		}
		return true;
	}

	/**
	 * Shared leader liveness gate: a demolition follower needs a distinct, loaded, living,
	 * non-removed leader so goal entry, start, execution, and guard all reject the same state.
	 */
	public static boolean isLeaderAliveForDemolition(boolean hasLeader, boolean selfIsLeader,
			boolean leaderLoaded, boolean leaderAlive, boolean leaderRemoved) {
		return hasLeader && !selfIsLeader && leaderLoaded && leaderAlive && !leaderRemoved;
	}

	/** Live runtime/config/peaceful gate matching the scheduled runtime pause predicate. */
	public static boolean runtimeAllowsDemolition(SmartMobsConfig config, ResolvedProfile profile,
			RuleSnapshot rules) {
		if (config == null || profile == null || rules == null) {
			return false;
		}
		if (!config.masterEnabled()) {
			return false;
		}
		boolean categoryEnabled = profile.base().category() == MobCategory.ANIMAL
				? config.animalsEnabled() : config.monstersEnabled();
		if (!categoryEnabled) {
			return false;
		}
		return !(rules.peaceful() && profile.base().category() == MobCategory.MONSTER);
	}

	/** Full live execution gate including runtime config master/category and peaceful state. */
	public static boolean canExecute(ResolvedProfile profile, RuleSnapshot rules, SmartMobsConfig config,
			boolean leaderGroup, boolean selfIsLeader, boolean hasTarget, boolean protectedState,
			boolean obstacleFound) {
		if (!runtimeAllowsDemolition(config, profile, rules)) {
			return false;
		}
		return canExecute(profile, rules, leaderGroup, selfIsLeader, hasTarget, protectedState, obstacleFound);
	}

	/**
	 * Walks a bounded ray from {@code from} toward {@code to} and returns the first sample
	 * whose predicate reports a solid obstacle. Deterministic and allocation-light.
	 */
	public static Optional<Vec3> firstSolid(Vec3 from, Vec3 to, double step, int maxSamples,
			double maxDistance, Predicate<Vec3> solid) {
		Objects.requireNonNull(solid, "solid");
		if (from == null || to == null || !(step > 0.0) || maxSamples <= 0 || !(maxDistance > 0.0)) {
			return Optional.empty();
		}
		double dx = to.x() - from.x();
		double dy = to.y() - from.y();
		double dz = to.z() - from.z();
		double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (distance < 1.0e-4) {
			return Optional.empty();
		}
		double limit = Math.min(distance, maxDistance);
		double ux = dx / distance;
		double uy = dy / distance;
		double uz = dz / distance;
		int count = Math.min(maxSamples, Math.max(1, (int) Math.ceil(limit / step)));
		for (int i = 1; i <= count; i++) {
			double d = i * step;
			if (d > limit + 1.0e-9) {
				break;
			}
			Vec3 point = new Vec3(from.x() + ux * d, from.y() + uy * d, from.z() + uz * d);
			if (solid.test(point)) {
				return Optional.of(point);
			}
		}
		return Optional.empty();
	}

	/** Whether the creeper is close enough to an obstacle for a vanilla explosion to clear it. */
	public static boolean withinPrimeRange(Vec3 creeperPos, Vec3 obstacle, double range) {
		if (creeperPos == null || obstacle == null || !(range > 0.0)) {
			return false;
		}
		return creeperPos.distanceSquared(obstacle) <= range * range;
	}

	/** Hold band after priming starts, allowing slight drift without immediate defuse. */
	public static boolean withinHoldRange(Vec3 creeperPos, Vec3 obstacle) {
		return withinPrimeRange(creeperPos, obstacle, PRIME_HOLD_RANGE);
	}

	/** Whether a locked approach point is anchored near its locked obstacle block. */
	public static boolean isApproachAnchored(Vec3 approach, Vec3 obstacle) {
		if (approach == null || obstacle == null) {
			return false;
		}
		return approach.distanceSquared(obstacle) <= APPROACH_ANCHOR_DISTANCE * APPROACH_ANCHOR_DISTANCE;
	}

	/**
	 * Whether a safe standable candidate is usable as an approach; never the solid obstacle
	 * center. The candidate must be anchored to the obstacle and close enough that stopping
	 * within {@link #APPROACH_ARRIVAL_TOLERANCE} of it still leaves the mob inside
	 * {@link #PRIME_RANGE} of the obstacle (triangle inequality).
	 */
	public static boolean isUsableApproachCandidate(Vec3 safeCandidate, Vec3 obstacle) {
		if (safeCandidate == null || obstacle == null) {
			return false;
		}
		return isApproachAnchored(safeCandidate, obstacle)
				&& withinPrimeRange(safeCandidate, obstacle,
						PRIME_RANGE - APPROACH_ARRIVAL_TOLERANCE);
	}

	/** Whether two points refer to the same obstacle block (adjacent/diagonal blocks differ). */
	public static boolean sameObstacleBlock(Vec3 a, Vec3 b) {
		if (a == null || b == null) {
			return false;
		}
		return (int) Math.floor(a.x()) == (int) Math.floor(b.x())
				&& (int) Math.floor(a.y()) == (int) Math.floor(b.y())
				&& (int) Math.floor(a.z()) == (int) Math.floor(b.z());
	}

	/**
	 * Extracts a real group directive destination, ignoring the target-position-filled
	 * destination produced by {@code CreeperDemolishBehavior} when no directive exists.
	 */
	public static Vec3 directiveDestination(Vec3 intentDestination, Vec3 decisionTimeTargetPos,
			Vec3 liveTargetPos) {
		if (intentDestination == null) {
			return null;
		}
		Vec3 snapshot = decisionTimeTargetPos != null ? decisionTimeTargetPos : liveTargetPos;
		if (snapshot != null && intentDestination.distanceSquared(snapshot) <= 1.0e-4) {
			return null;
		}
		return intentDestination;
	}

	/** Whether a non-ignited, non-removed smart-owned swell must be cancelled on a reset. */
	public static boolean shouldDefuseOwnedSwell(boolean ignited, boolean removed, boolean priming,
			boolean markerOwned) {
		return !ignited && !removed && (priming || markerOwned);
	}

	/**
	 * Whether a defuse/abort transition must record CREEPER_DEFUSED. With a live creeper the
	 * swell cancellation is the transition; headless state-only clears log priming endings.
	 */
	public static boolean shouldRecordDefused(boolean creeperPresent, boolean wasPriming,
			boolean cancelledSwell) {
		return creeperPresent ? cancelledSwell : wasPriming;
	}

	/**
	 * Safety gate for release dwell while primed: outside the hold band a swell may only
	 * continue when its remaining fuse is known to outlast the dwell. Unknown fuse (-1)
	 * always forces immediate defuse.
	 */
	public static boolean canContinueSwellDuringReleaseDwell(boolean withinHold, int fuseTicksRemaining,
			int releaseDwellTicks) {
		if (withinHold) {
			return true;
		}
		if (fuseTicksRemaining < 0 || releaseDwellTicks < 0) {
			return false;
		}
		return fuseTicksRemaining > releaseDwellTicks;
	}
}
