package dev.zbvirus.smartmobs.core.api;

import java.util.List;
import java.util.Objects;

/**
 * Immutable read view of an entity's memory for one decision.
 *
 * @param attackerGrudges remembered attackers
 * @param lastKnownPositions remembered last-known positions
 * @param deathSites remembered death sites for soft avoidance
 * @param capturedAtTick game time when the view was captured
 */
public record MemoryView(
		List<ThreatFact> attackerGrudges,
		List<ThreatFact> lastKnownPositions,
		List<DeathSiteMemory> deathSites,
		long capturedAtTick) {
	public MemoryView {
		attackerGrudges = List.copyOf(Objects.requireNonNull(attackerGrudges, "attackerGrudges"));
		lastKnownPositions = List.copyOf(Objects.requireNonNull(lastKnownPositions, "lastKnownPositions"));
		deathSites = List.copyOf(Objects.requireNonNull(deathSites, "deathSites"));
		if (capturedAtTick < 0) {
			throw new IllegalArgumentException("capturedAtTick must be non-negative");
		}
	}
}
