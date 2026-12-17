package io.github.zbvirus.smartmobs.pack;

/**
 * Why a hunter stopped being steered by pack hunting.
 */
public enum PackHuntEnd {
	/** The mechanic is switched off. */
	DISABLED,
	/** The hunter left its level or is no longer on a server level. */
	LEFT_LEVEL,
	/** The hunter died. */
	DIED,
	/** The hunter has no target or its target is gone. */
	NO_TARGET,
	/** The target is not an allowed prey animal any more. */
	INVALID_TARGET,
	/** The hunter is tamed and never joins a pack. */
	TAMED,
	/** Another behaviour owns the hunter now (retreat, recovery, search, patrol, backoff, hesitation, kiting, shelter, cover or giving up). */
	YIELDING,
	/** Fewer than two same-type hunters are within the pack radius of the prey. */
	NO_PACK,
	/** Another hunter of the pack is nearer the prey and has taken the cut-off role. */
	NOT_CUT_OFF,
	/** The prey is within melee distance, so vanilla attack takes over. */
	IN_ATTACK_RANGE,
	/** A vanilla attack or panic goal is busy moving the hunter. */
	VANILLA_BUSY
}
