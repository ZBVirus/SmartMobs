package dev.zbvirus.smartmobs.core.api;

import java.util.List;
import java.util.Optional;

/**
 * Shared per-dimension knowledge boundary. Implementations must never coordinate across
 * dimensions and must apply the "most recent observation wins" rule.
 */
public interface KnowledgeBoard {
	void recordThreat(ThreatFact fact);

	Optional<ThreatFact> threatFor(EntityRef target, long now, int staleAfterTicks);

	List<ThreatFact> threatsInRadius(Vec3 center, double radius, long now, int staleAfterTicks);

	void recordDeath(Vec3 position, String levelKey, long gameTime);

	void clearLevel(String levelKey);
}
