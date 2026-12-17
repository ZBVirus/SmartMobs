package io.github.zbvirus.smartmobs.dodge;

/** Why an active dodge ended. Movement is stopped only for ends where the dodge owns navigation. */
public enum DodgeEnd {
	/** The mechanic is switched off. */
	DISABLED,
	/** The monster left its level or is no longer on a server level. */
	LEFT_LEVEL,
	/** The monster died. */
	DIED,
	/** The monster started a retreat, which owns its movement now. */
	RETREATING,
	/** The monster started recovering after a retreat. */
	RECOVERING,
	/** The monster started searching the last-seen position. */
	SEARCHING,
	/** The monster started patrolling the last-seen area. */
	PATROLLING,
	/** The monster started backing off, which owns its movement now. */
	BACKING_OFF,
	/** The monster started hesitating under threat assessment. */
	HESITATING,
	/** The monster started keeping distance. */
	KITING,
	/** The monster started sheltering from the sun. */
	SHELTERING,
	/** The monster is giving up a chase and in its cooldown. */
	GIVING_UP,
	/** A vanilla attack or panic goal is moving the monster. */
	VANILLA_BUSY,
	/** The monster reached its sidestep destination or its navigation finished. */
	REACHED
}
