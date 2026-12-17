package io.github.zbvirus.smartmobs.retreat;

/**
 * Why a recovery ended, or {@link #NONE} while it is still running.
 */
public enum RecoverEnd {
	/** The recovery is still running. */
	NONE,
	/** The recover or retreat mechanic was switched off. */
	OFF,
	/** The monster died or was removed. */
	MOB_GONE,
	/** The threat died, was removed or left the level. */
	THREAT_GONE,
	/** The threat got farther away than {@code recoverSafeDistance}. */
	SAFE_DISTANCE,
	/** The recovery time ran out. */
	DURATION,
	/** A new hit from a living attacker ended the recovery. */
	HIT
}
