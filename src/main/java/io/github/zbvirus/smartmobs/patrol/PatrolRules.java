package io.github.zbvirus.smartmobs.patrol;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import io.github.zbvirus.smartmobs.search.SearchEnd;
import io.github.zbvirus.smartmobs.search.SearchPoint;
import io.github.zbvirus.smartmobs.search.SearchRules;
import io.github.zbvirus.smartmobs.search.SearchState;

/**
 * The pure patrol rules: when a patrol starts from a search end, the waypoint ring around
 * the last-seen position, progression through the waypoints with the pause on arrival, the
 * unreachable-waypoint skip, per-level values and end conditions. No Minecraft class is
 * involved; arrival, navigation state, line of sight and target validity are fed as facts.
 */
public final class PatrolRules {
	/** The largest allowed number of patrol waypoints. */
	public static final int MAX_POINTS = 4;
	/** The fixed direction used when the monster's approach direction is unknown (east, +X). */
	public static final double FALLBACK_DIRECTION_X = 1.0;
	public static final double FALLBACK_DIRECTION_Z = 0.0;
	/** A horizontal direction shorter than this is treated as unknown. */
	public static final double DIRECTION_EPSILON = 0.25;
	/** How long a mob may make no progress toward a waypoint before it is skipped, in ticks. */
	public static final long STUCK_TICKS = 40L;
	/** How far the mob must move from its last recorded position to count as progress, in blocks. */
	public static final double PROGRESS_DISTANCE = 1.0;

	private PatrolRules() {
	}

	/**
	 * Whether a clean search end starts a patrol. The mechanic must be on, the search must
	 * have ended because its duration ran out without finding the target, the pressure level
	 * the search ran at must be at the base patrol level or higher, the type must not be
	 * skipped, the mob must have no target, must not be retreating, backing off or in a
	 * giving-up cooldown, and the patrol cooldown must have passed.
	 */
	public static boolean canStart(PatrolTuning tuning, SearchEnd searchEnd, int level, String entityTypeId,
			boolean hasTarget, boolean retreating, boolean backingOff, boolean givingUp, long now,
			long cooldownUntil) {
		if (!tuning.enabled() || searchEnd != SearchEnd.FINISHED_NOT_FOUND) {
			return false;
		}
		if (level < tuning.baseLevel() || tuning.isSkipped(entityTypeId)) {
			return false;
		}
		if (hasTarget || retreating || backingOff || givingUp) {
			return false;
		}
		return now >= cooldownUntil;
	}

	/**
	 * The waypoints spaced evenly around the last-seen position at {@code radius} blocks,
	 * starting in the given direction. The direction does not need to be normalised; when it
	 * is shorter than {@link #DIRECTION_EPSILON} it is unknown and the fixed fallback
	 * direction (+X) is used. All waypoints share the last-seen block's height.
	 */
	public static List<SearchPoint> waypointsAround(SearchPoint lastSeen, int radius, int points, double directionX,
			double directionZ) {
		if (radius < 1) {
			throw new IllegalArgumentException("The patrol radius must be at least 1: " + radius);
		}
		if (points < 1 || points > MAX_POINTS) {
			throw new IllegalArgumentException("The patrol point count must be from 1 to " + MAX_POINTS + ", not " + points);
		}

		double length = Math.hypot(directionX, directionZ);
		double unitX;
		double unitZ;
		if (!Double.isFinite(length) || length < DIRECTION_EPSILON) {
			unitX = FALLBACK_DIRECTION_X;
			unitZ = FALLBACK_DIRECTION_Z;
		} else {
			unitX = directionX / length;
			unitZ = directionZ / length;
		}

		double startAngle = Math.atan2(unitZ, unitX);
		List<SearchPoint> result = new ArrayList<>(points);
		for (int i = 0; i < points; i++) {
			double angle = startAngle + (2.0 * Math.PI * i) / points;
			int dx = round(radius * Math.cos(angle));
			int dz = round(radius * Math.sin(angle));
			result.add(new SearchPoint(lastSeen.x() + dx, lastSeen.y(), lastSeen.z() + dz));
		}
		return List.copyOf(result);
	}

	/**
	 * Starts a patrol from the clean search end state, using the search's level, last-seen
	 * position and lost target. The waypoints start on the side the monster came from
	 * (from the last-seen position toward the monster's current position), with the fixed
	 * fallback direction when that side is unknown.
	 */
	public static PatrolState startState(SearchState search, long lastSeenTime, long now, double mobX, double mobZ,
			PatrolTuning tuning) {
		double directionX = mobX - (search.lastSeen().x() + 0.5);
		double directionZ = mobZ - (search.lastSeen().z() + 0.5);
		List<SearchPoint> waypoints = waypointsAround(search.lastSeen(), tuning.radiusFor(search.level()),
				tuning.points(), directionX, directionZ);
		long endTime = now + tuning.durationTicksFor(search.level());
		return new PatrolState(now, endTime, search.level(), search.lastSeen(), lastSeenTime, search.lostTargetId(),
				waypoints, 0, now, now, mobX, mobZ, 0);
	}

	/**
	 * Why an active patrol ends now, or null if it continues. The order gives priority to the
	 * mechanic being off, the mob leaving or dying, a skipped type, a retreat, a backoff, a
	 * new target, seeing the lost target again and finally the duration running out.
	 */
	public static PatrolEnd endReason(PatrolTuning tuning, PatrolState state, long now, boolean mobAlive,
			boolean inLevel, boolean hasTarget, boolean retreating, boolean backingOff, boolean skipped,
			boolean targetValid, boolean targetVisible) {
		if (!tuning.enabled()) {
			return PatrolEnd.DISABLED;
		}
		if (!inLevel) {
			return PatrolEnd.LEFT_LEVEL;
		}
		if (!mobAlive) {
			return PatrolEnd.DIED;
		}
		if (skipped) {
			return PatrolEnd.SKIPPED;
		}
		if (retreating) {
			return PatrolEnd.RETREATED;
		}
		if (backingOff) {
			return PatrolEnd.BACKED_OFF;
		}
		if (hasTarget) {
			return PatrolEnd.NEW_TARGET;
		}
		if (targetValid && targetVisible) {
			return PatrolEnd.FOUND_TARGET;
		}
		if (now >= state.endTime()) {
			return PatrolEnd.FINISHED;
		}
		return null;
	}

	/** Whether ending for this reason must stop the mob's navigation. */
	public static boolean stopsNavigation(PatrolEnd end) {
		return end != PatrolEnd.RETREATED && end != PatrolEnd.BACKED_OFF && end != PatrolEnd.DIED
				&& end != PatrolEnd.LEFT_LEVEL;
	}

	/** The cooldown end after a patrol ends at {@code now}. */
	public static long cooldownEnd(long now, PatrolTuning tuning) {
		return now + tuning.cooldownTicks();
	}

	/** Whether the mob is currently pausing and looking around at a waypoint. */
	public static boolean paused(PatrolState state, long now) {
		return now < state.pauseUntil();
	}

	/** Whether the mob has reached the waypoint within the arrival tolerance. */
	public static boolean arrived(double mobX, double mobY, double mobZ, SearchPoint waypoint) {
		return SearchRules.arrived(mobX, mobY, mobZ, waypoint);
	}

	/** The action and state update for one interval check of an active patrol. */
	public record Step(PatrolState state, PatrolAction action, PatrolEnd end, boolean forceMove) {
	}

	/**
	 * Advances one patrol check: pauses at a reached waypoint, moves to the current waypoint,
	 * or skips a waypoint that navigation finished without reaching or that made no progress
	 * for {@link #STUCK_TICKS}. A full run of unreachable waypoints ends the patrol.
	 */
	public static Step progress(PatrolTuning tuning, PatrolState state, long now, double mobX, double mobY,
			double mobZ, boolean navigationDone) {
		if (paused(state, now)) {
			return new Step(state, PatrolAction.PAUSE_AND_LOOK, null, false);
		}

		SearchPoint current = state.currentWaypoint();
		if (arrived(mobX, mobY, mobZ, current)) {
			int nextIndex = (state.waypointIndex() + 1) % state.waypoints().size();
			long pauseUntil = now + tuning.waypointPauseTicks();
			PatrolState updated = state.withProgress(nextIndex, pauseUntil, pauseUntil, mobX, mobZ, 0);
			PatrolAction action = tuning.waypointPauseTicks() > 0 ? PatrolAction.PAUSE_AND_LOOK
					: PatrolAction.MOVE_TO_WAYPOINT;
			return new Step(updated, action, null, true);
		}

		double lastX = state.lastX();
		double lastZ = state.lastZ();
		long lastProgress = state.lastProgressTime();
		if (Math.hypot(mobX - lastX, mobZ - lastZ) >= PROGRESS_DISTANCE) {
			lastX = mobX;
			lastZ = mobZ;
			lastProgress = now;
		}

		boolean stuck = now - lastProgress >= STUCK_TICKS;
		boolean finishedEarly = navigationDone && now > state.lastProgressTime();
		if (stuck || finishedEarly) {
			int skips = state.unreachableSkips() + 1;
			if (skips >= state.waypoints().size()) {
				return new Step(state, PatrolAction.MOVE_TO_WAYPOINT, PatrolEnd.NO_WAYPOINT, false);
			}
			int nextIndex = (state.waypointIndex() + 1) % state.waypoints().size();
			PatrolState updated = state.withProgress(nextIndex, now, now, mobX, mobZ, skips);
			return new Step(updated, PatrolAction.MOVE_TO_WAYPOINT, null, true);
		}

		PatrolState updated = state.withProgress(state.waypointIndex(), state.pauseUntil(), lastProgress, lastX, lastZ,
				state.unreachableSkips());
		return new Step(updated, PatrolAction.MOVE_TO_WAYPOINT, null, false);
	}

	/** A state helper for tests and the manager: the target waypoint and remaining pause. */
	public static long pauseRemaining(PatrolState state, long now) {
		return Math.max(0L, state.pauseUntil() - now);
	}

	/** The UUID the patrol still treats as its lost target, or null if unknown. */
	public static UUID lostTarget(PatrolState state) {
		return state.lostTargetId();
	}

	/** Rounds a coordinate to the nearest block, halves away from zero so the ring stays symmetric. */
	private static int round(double value) {
		return (int) Math.copySign(Math.floor(Math.abs(value) + 0.5), value);
	}
}
