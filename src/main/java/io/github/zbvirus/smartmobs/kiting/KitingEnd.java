package io.github.zbvirus.smartmobs.kiting;

/**
 * Why a kiting move ended. Movement is stopped only for the ends where the move itself was
 * responsible for the monster's navigation; when another behaviour takes over, that
 * behaviour's path is left alone.
 */
public enum KitingEnd {
	/** The mechanic is switched off. */
	DISABLED,
	/** The monster left its level or is no longer on a server level. */
	LEFT_LEVEL,
	/** The monster died. */
	DIED,
	/** The monster started a retreat, which owns its movement now. */
	RETREATING,
	/** The monster started a numbers backoff, which owns its movement now. */
	BACKING_OFF,
	/** The monster started searching the last-seen position. */
	SEARCHING,
	/** The monster started patrolling the last-seen area. */
	PATROLLING,
	/** The monster started sheltering from the sun. */
	SHELTERING,
	/** The monster is giving up a chase and in its cooldown. */
	GIVING_UP,
	/** The monster no longer has a living target. */
	NO_TARGET,
	/** The target is at least the maximum distance away, so the monster stops kiting. */
	REACHED_MAX
}
