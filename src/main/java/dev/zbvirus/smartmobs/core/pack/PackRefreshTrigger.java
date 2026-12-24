package dev.zbvirus.smartmobs.core.pack;

/**
 * Event triggers that may cause pack alpha/membership recomputation. Packs are never
 * recomputed per tick; only explicit damage, health change, or scheduler pass events apply.
 */
public enum PackRefreshTrigger {
	DAMAGE,
	HEALTH_CHANGED,
	PASS;

	public boolean recomputesAlpha() {
		return true;
	}
}
