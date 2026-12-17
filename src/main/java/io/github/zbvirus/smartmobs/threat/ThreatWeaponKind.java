package io.github.zbvirus.smartmobs.threat;

/** The three coarse main-hand weapon classes used by the threat score. */
public enum ThreatWeaponKind {
	/** A sword or an axe. */
	MELEE,
	/** A bow, a crossbow or a trident. */
	RANGED,
	/** Any other item, including an empty hand. */
	OTHER
}
