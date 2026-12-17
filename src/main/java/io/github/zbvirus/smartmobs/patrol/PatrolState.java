package io.github.zbvirus.smartmobs.patrol;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import io.github.zbvirus.smartmobs.search.SearchPoint;

/**
 * One monster's active patrol. The pressure level is the one its search ran at and is kept
 * until the patrol ends; the start and end times come from that level. The last-seen
 * position and the lost target are the ones the search used; the patrol does not keep a
 * second memory record.
 *
 * @param startTime       the game time the patrol started
 * @param endTime         the game time at which the patrol ends
 * @param level           the pressure level the search ran at
 * @param lastSeen        the last position at which the target was seen
 * @param lastSeenTime    the game time at which the last-seen position was remembered
 * @param lostTargetId    the UUID of the target that was lost, or null if unknown
 * @param waypoints       the waypoints around the last-seen position, in visiting order
 * @param waypointIndex   the index of the current waypoint
 * @param pauseUntil      the game time until which the mob pauses at a reached waypoint
 * @param lastProgressTime the game time the mob last made progress toward the current waypoint
 * @param lastX           the x position at which progress was last recorded
 * @param lastZ           the z position at which progress was last recorded
 * @param unreachableSkips how many waypoints in a row have been skipped as unreachable
 */
public record PatrolState(long startTime, long endTime, int level, SearchPoint lastSeen, long lastSeenTime,
		UUID lostTargetId, List<SearchPoint> waypoints, int waypointIndex, long pauseUntil, long lastProgressTime,
		double lastX, double lastZ, int unreachableSkips) {
	public PatrolState {
		if (startTime < 0) {
			throw new IllegalArgumentException("The patrol start time must not be negative: " + startTime);
		}
		if (endTime < startTime) {
			throw new IllegalArgumentException("The patrol cannot end before it starts: " + endTime + " < " + startTime);
		}
		if (level < 1 || level > 4) {
			throw new IllegalArgumentException("A patrol level is from 1 to 4, not " + level);
		}
		Objects.requireNonNull(lastSeen, "lastSeen");
		if (lastSeenTime < 0) {
			throw new IllegalArgumentException("The last-seen time must not be negative: " + lastSeenTime);
		}
		waypoints = List.copyOf(Objects.requireNonNull(waypoints, "waypoints"));
		if (waypoints.isEmpty()) {
			throw new IllegalArgumentException("A patrol needs at least one waypoint");
		}
		if (waypointIndex < 0 || waypointIndex >= waypoints.size()) {
			throw new IllegalArgumentException("The waypoint index " + waypointIndex + " is outside " + waypoints.size());
		}
		if (unreachableSkips < 0) {
			throw new IllegalArgumentException("The unreachable skip count must not be negative: " + unreachableSkips);
		}
	}

	/** The waypoint the mob is currently walking to or pausing at. */
	public SearchPoint currentWaypoint() {
		return waypoints.get(waypointIndex);
	}

	/** The same patrol with the progression fields replaced. */
	PatrolState withProgress(int newWaypointIndex, long newPauseUntil, long newLastProgressTime, double newLastX,
			double newLastZ, int newUnreachableSkips) {
		return new PatrolState(startTime, endTime, level, lastSeen, lastSeenTime, lostTargetId, waypoints,
				newWaypointIndex, newPauseUntil, newLastProgressTime, newLastX, newLastZ, newUnreachableSkips);
	}
}
