package io.github.zbvirus.smartmobs.formation;

/**
 * Why a monster stopped being steered by the front and back line formation.
 */
public enum BattleLinesEnd {
	/** The mechanic is switched off. */
	DISABLED,
	/** The monster left its level or is no longer on a server level. */
	LEFT_LEVEL,
	/** The monster died. */
	DIED,
	/** The monster has no target or its target is gone. */
	NO_TARGET,
	/** There is no living leader within the leader radius for its level. */
	NO_LEADER,
	/** Melee cohesion was switched off while the monster was being grouped. */
	COHESION_OFF,
	/** There is no other ally of the kind the formation needs sharing the target. */
	NO_ALLY,
	/** The monster is no longer among the nearest {@code maxLineAllies} of its kind to the target. */
	NOT_SELECTED,
	/** A melee monster is within its vanilla attack range, so it is left alone to fight. */
	IN_ATTACK_RANGE,
	/** The vanilla ranged attack goal is busy shooting or drawing, so navigation is not touched. */
	VANILLA_BUSY,
	/** The nearest melee ally is at or beyond the standoff distance, so vanilla movement is left alone. */
	OUT_OF_STANDOFF
}
