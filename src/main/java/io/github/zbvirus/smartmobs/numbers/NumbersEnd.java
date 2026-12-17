package io.github.zbvirus.smartmobs.numbers;

/**
 * Why a backoff ended. Only {@link #TIMED_OUT} starts the cooldown before the monster may
 * back off again.
 */
public enum NumbersEnd {
	/** The mechanic is switched off. */
	DISABLED,
	/** The monster left its level or is no longer on a server level. */
	LEFT_LEVEL,
	/** The monster died. */
	DIED,
	/** The monster started a retreat, which owns its movement now. */
	RETREATING,
	/** The monster started searching the last-seen position. */
	SEARCHING,
	/** The monster is giving up a chase and in its cooldown. */
	GIVING_UP,
	/** A vanilla panic or avoid goal is moving the monster. */
	VANILLA_ESCAPE,
	/** The monster got a target and started an attack. */
	ATTACKING,
	/** The monster is no longer outnumbered. */
	NOT_OUTNUMBERED,
	/** The backoff ran its full duration. */
	TIMED_OUT
}
