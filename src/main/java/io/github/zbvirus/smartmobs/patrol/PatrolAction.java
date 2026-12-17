package io.github.zbvirus.smartmobs.patrol;

/** What the server should do for a patrolling monster on one interval check. */
public enum PatrolAction {
	/** Move to the current waypoint through the mob's own navigation. */
	MOVE_TO_WAYPOINT,
	/** Stay at the waypoint and turn the look control around until the pause ends. */
	PAUSE_AND_LOOK
}
