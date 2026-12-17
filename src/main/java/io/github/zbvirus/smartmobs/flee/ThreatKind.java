package io.github.zbvirus.smartmobs.flee;

/** The three kinds of threat a passive animal runs from. */
public enum ThreatKind {
	/** The attacker the animal remembers from its memory record. */
	REMEMBERED_ATTACKER,
	/** A nearby monster. */
	MONSTER,
	/** A nearby player who is sprinting or holding a sword or axe. */
	PLAYER
}
