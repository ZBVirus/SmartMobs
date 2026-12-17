package io.github.zbvirus.smartmobs.threat;

/** Which threat-assessment state a monster is in right now. */
public enum ThreatMode {
	/** Standing its ground, looking at the opponent with no target. */
	HESITATE,
	/** Moving away from the opponent with no target. */
	BACK_OFF
}
