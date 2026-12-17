package io.github.zbvirus.smartmobs.patrol;

/** Why a patrol ended. */
public enum PatrolEnd {
	/** The patrol ran its full duration. */
	FINISHED,
	/** The mob saw the target it had lost again. */
	FOUND_TARGET,
	/** The mob was given a target again by some other means. */
	NEW_TARGET,
	/** The mob started a retreat, so the patrol was abandoned. */
	RETREATED,
	/** The mob started a backoff, so the patrol was abandoned. */
	BACKED_OFF,
	/** The mob's type is a skipped type. */
	SKIPPED,
	/** The mob died or was removed. */
	DIED,
	/** The mob left its level or the server. */
	LEFT_LEVEL,
	/** The mechanic was switched off. */
	DISABLED,
	/** No waypoint could be reached. */
	NO_WAYPOINT
}
