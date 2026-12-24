package dev.zbvirus.smartmobs.core.alert;

/** Kinds of alerts routed between nearby mobs. */
public enum AlertKind {
	/** Source was attacked by the target. */
	ATTACKED,
	/** Source observed the target as a threat. */
	SIGHTING,
	/** Source is fleeing and nearby prey animals should panic. */
	FLEEING
}
