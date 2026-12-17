package io.github.zbvirus.smartmobs.villagers;

/**
 * Why a village shelter run ended. Only {@link #TIMED_OUT} starts the cooldown before the
 * same villager may run to a golem again.
 */
public enum VillageShelterEnd {
	/** The mechanic is switched off. */
	DISABLED,
	/** The villager left its level or is no longer on a server level. */
	LEFT_LEVEL,
	/** The villager died. */
	DIED,
	/** The golem is no longer in the level or was removed. */
	GOLEM_GONE,
	/** The golem is still there but is dead. */
	GOLEM_DIED,
	/** The villager is no longer panicking in the vanilla sense: the threat is gone. */
	PANIC_ENDED,
	/** The villager is no longer in the panic activity. */
	NOT_PANICKING,
	/** The shelter run reached its full duration. */
	TIMED_OUT
}
