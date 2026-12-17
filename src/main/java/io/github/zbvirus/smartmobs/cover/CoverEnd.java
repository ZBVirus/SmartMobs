package io.github.zbvirus.smartmobs.cover;

/**
 * Why a cover-steering run ended. Only {@link #NO_CANDIDATE}, {@link #STALLED} and
 * {@link #UNREACHABLE} start the cooldown before the monster may be steered again.
 */
public enum CoverEnd {
	/** The mechanic is switched off. */
	DISABLED,
	/** The monster left its level or is no longer on a server level. */
	LEFT_LEVEL,
	/** The monster died. */
	DIED,
	/** The monster no longer has a living target. */
	NO_TARGET,
	/** The monster started a retreat, which owns its movement now. */
	RETREATING,
	/** The monster is recovering from a retreat, which owns its movement now. */
	RECOVERING,
	/** The monster started searching the last-seen position. */
	SEARCHING,
	/** The monster started patrolling the last-seen area. */
	PATROLLING,
	/** The monster started backing off. */
	BACKING_OFF,
	/** The monster is hesitating under threat assessment. */
	HESITATING,
	/** The monster started sheltering from the sun. */
	SHELTERING,
	/** The monster is kiting. */
	KITING,
	/** The monster is giving up a chase and in its cooldown. */
	GIVING_UP,
	/** A vanilla attack or panic goal is moving the monster. */
	VANILLA_BUSY,
	/** The target is within the minimum distance or melee range; vanilla attack takes over. */
	TARGET_CLOSE,
	/** No safe, hidden candidate exists within the search radius. */
	NO_CANDIDATE,
	/** The current waypoint made no progress within the stall time. */
	STALLED,
	/** The monster could not reach two waypoints in a row. */
	UNREACHABLE
}
