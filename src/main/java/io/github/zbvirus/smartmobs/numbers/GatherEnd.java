package io.github.zbvirus.smartmobs.numbers;

/**
 * Why the gathering wait of one monster ended.
 */
public enum GatherEnd {
	/** The gathering behaviour is switched off. */
	DISABLED,
	/** The monster left its level or is no longer on a server level. */
	LEFT_LEVEL,
	/** The monster died. */
	DIED,
	/** A living attacker hit the monster and it reacts as in vanilla. */
	HIT,
	/** The target died, left the level or is no longer a valid target. */
	TARGET_GONE,
	/** The player came within the hold distance of the waiting monster. */
	PLAYER_TOO_CLOSE,
	/** Another behaviour took over the monster's movement. */
	TAKEOVER,
	/** Enough of the group arrived: the waiting group size target was reached. */
	GROUP_READY,
	/** No other ally is still coming and the group waited together. */
	NO_MORE_COMING,
	/** Nobody else targeting the player is left in the radius after others waited with it. */
	NO_OTHERS_LEFT,
	/** The wait ran its full duration. */
	TIMED_OUT
}
