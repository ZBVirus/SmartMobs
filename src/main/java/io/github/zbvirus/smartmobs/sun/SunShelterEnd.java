package io.github.zbvirus.smartmobs.sun;

/**
 * Why a sun shelter run ended. A run that ended because the mob was attacked or no longer
 * burns starts the cooldown before it may seek shelter again.
 */
public enum SunShelterEnd {
	/** The mechanic is switched off. */
	DISABLED,
	/** The mob left its level or is no longer on a server level. */
	LEFT_LEVEL,
	/** The mob died. */
	DIED,
	/** The mob was attacked and reacts as usual. */
	ATTACKED,
	/** The mob no longer burns: it is night, raining, in water, or under cover. */
	NO_LONGER_BURNS
}
