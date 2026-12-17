package io.github.zbvirus.smartmobs.place;

/**
 * Why a detour around a remembered danger spot ended. Only reasons that stop our own
 * navigation call release it; a behaviour that took over (retreat, search, attack, panic,
 * and so on) owns the movement now.
 */
public enum PlaceMemoryEnd {
	/** The mechanic is switched off. */
	DISABLED,
	/** The monster left its level or is no longer on a server level. */
	LEFT_LEVEL,
	/** A new hit landed on the monster, which reacts as usual. */
	NEW_HIT,
	/** The monster died. */
	DIED,
	/** The target is gone, dead or in another level. */
	NO_TARGET,
	/** The monster started a retreat or is recovering from one. */
	RETREATING,
	/** The monster started searching the last-seen position. */
	SEARCHING,
	/** The monster started patrolling the last-seen area. */
	PATROLLING,
	/** The monster started backing off. */
	BACKING_OFF,
	/** The threat-assessment mechanic is making the monster hesitate. */
	HESITATING,
	/** The monster started sheltering from sunlight. */
	SUN_SHELTERING,
	/** A vanilla panic or avoid goal is moving the monster. */
	VANILLA_ESCAPE,
	/** The monster is already in a vanilla attack (aggressive or using its weapon). */
	ATTACKING,
	/** The target is close enough for a melee attack. */
	IN_MELEE_RANGE,
	/** The danger spot has decayed or been evicted. */
	SPOT_GONE,
	/** The monster is past the danger spot on the way to its target. */
	PAST_SPOT,
	/** The straight line to the target no longer crosses a danger spot. */
	NO_LONGER_CROSSES,
	/** The detour ran its full duration. */
	TIMED_OUT
}
