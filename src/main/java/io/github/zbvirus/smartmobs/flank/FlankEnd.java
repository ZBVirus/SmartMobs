package io.github.zbvirus.smartmobs.flank;

/**
 * Why a monster stopped being steered by flanking.
 */
public enum FlankEnd {
	/** The mechanic is switched off. */
	DISABLED,
	/** The monster left its level or is no longer on a server level. */
	LEFT_LEVEL,
	/** The monster died. */
	DIED,
	/** The monster has no target or its target is gone. */
	NO_TARGET,
	/** Another behaviour owns the monster now (retreat, recovery, search, patrol, backoff, hesitation, kiting, shelter, cover or giving up). */
	YIELDING,
	/** There is no living leader within the leader radius around the target for its level. */
	NO_LEADER,
	/** The monster is no longer among the nearest {@code maxFlankers} sharing the target. */
	NOT_SELECTED,
	/** The target is within melee distance, so vanilla attack takes over. */
	IN_ATTACK_RANGE,
	/** A vanilla attack or panic goal is busy moving the monster. */
	VANILLA_BUSY
}
