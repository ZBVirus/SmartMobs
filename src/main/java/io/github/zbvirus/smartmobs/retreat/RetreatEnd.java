package io.github.zbvirus.smartmobs.retreat;

/**
 * Why a retreat ended, or {@link #NONE} while it is still running. Only {@link #DURATION}
 * allows the recovery of MECHANICS.md section 4.5 to start.
 */
public enum RetreatEnd {
	/** The retreat is still running. */
	NONE,
	/** The retreat mechanic was switched off. */
	OFF,
	/** The monster died or was removed. */
	MOB_GONE,
	/** The threat died, was removed or left the level. */
	THREAT_GONE,
	/** The threat got farther away than the give-up distance. */
	TOO_FAR,
	/** The retreat duration ran out. */
	DURATION
}
