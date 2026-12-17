package io.github.zbvirus.smartmobs.threat;

/**
 * The coarse decision a monster makes about an opponent it can see: attack as normal, wait
 * for help, or back off. Equal strength is an attack; waiting needs a positive margin, and
 * backing off needs a margin strictly above the configured back-off margin.
 */
public enum ThreatDecision {
	/** Commit to the attack as normal. */
	ATTACK,
	/** Hold position without a target for a short time. */
	WAIT,
	/** Clear the target and fall back from the opponent. */
	BACK_OFF
}
