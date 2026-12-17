package io.github.zbvirus.smartmobs.ambush;

/**
 * Why a hide-and-ambush episode ended. Only {@link #WAIT_TIMEOUT} starts the ambush
 * cooldown before the creeper may start another episode.
 */
public enum AmbushEnd {
	/** The mechanic is switched off. */
	DISABLED,
	/** The creeper left its level or is no longer on a server level. */
	LEFT_LEVEL,
	/** The creeper died. */
	DIED,
	/** The creeper was hit and reacts as in vanilla. */
	HIT,
	/** The creeper has no target, or its target is gone or changed. */
	NO_TARGET,
	/** The target is farther away than the maximum ambush distance. */
	TOO_FAR,
	/** The creeper started a retreat or its recovery. */
	RETREATING,
	/** The creeper is recovering after a retreat. */
	RECOVERING,
	/** The creeper started searching the last-seen position. */
	SEARCHING,
	/** The creeper started patrolling the last-seen area. */
	PATROLLING,
	/** The creeper started backing off. */
	BACKING_OFF,
	/** The creeper started hesitating. */
	HESITATING,
	/** The creeper is being steered under cover. */
	UNDER_COVER,
	/** The creeper started sheltering from the sun. */
	SHELTERING,
	/** A vanilla goal is moving the creeper, so its navigation is left alone. */
	VANILLA_BUSY,
	/** The stalker got within the vanilla creeper swell range of the target. */
	BREAK_OFF,
	/** The creeper waited while watched for its full wait time. */
	WAIT_TIMEOUT
}
