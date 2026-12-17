package io.github.zbvirus.smartmobs.threat;

/** Why a hesitation or a backoff ended. */
public enum ThreatEnd {
	/** The mechanic is switched off. */
	DISABLED,
	/** The monster left its level or is no longer on a server level. */
	LEFT_LEVEL,
	/** The monster died. */
	DIED,
	/** The monster's type is listed in {@code revenge.skippedTypes}. */
	SKIPPED,
	/** The opponent died, is gone or is no longer a valid target. */
	OPPONENT_GONE,
	/** The monster got a target and started an attack. */
	ATTACKING,
	/** The opponent is farther away than the assessment radius. */
	OUT_OF_RANGE,
	/** Re-assessing the opponent no longer gives a wait decision. */
	NO_LONGER_WAIT,
	/** The monster started a retreat, which owns its movement now. */
	RETREATING,
	/** The monster started searching the last-seen position. */
	SEARCHING,
	/** The monster started patrolling the last-seen area. */
	PATROLLING,
	/** Strength in numbers owns the monster's movement with its own backoff. */
	NUMBERS_BACKOFF,
	/** The monster is giving up a chase and in its cooldown. */
	GIVING_UP,
	/** A vanilla panic or avoid goal is moving the monster. */
	VANILLA_ESCAPE,
	/** The hesitation or backoff ran its full duration. */
	TIMED_OUT
}
