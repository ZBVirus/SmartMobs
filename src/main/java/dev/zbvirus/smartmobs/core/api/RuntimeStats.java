package dev.zbvirus.smartmobs.core.api;

/** Immutable runtime counters. */
public record RuntimeStats(
		long uptimeTicks,
		int trackedEntities,
		int pendingDecisions,
		int cachedPaths,
		int registeredExtensions) {
	public RuntimeStats {
		if (uptimeTicks < 0 || trackedEntities < 0 || pendingDecisions < 0
				|| cachedPaths < 0 || registeredExtensions < 0) {
			throw new IllegalArgumentException("runtime stats must be non-negative");
		}
	}
}
