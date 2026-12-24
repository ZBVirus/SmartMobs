package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

/**
 * Immutable destination candidate produced by runtime sensors.
 *
 * <p>Runtime sensors produce a bounded list of candidates; behaviors only choose among
 * these candidates and must never query the world directly.
 *
 * @param position candidate position
 * @param kind candidate kind
 * @param quality quality score in {@code [0, 1]}, where higher is better
 */
public record DestinationCandidate(Vec3 position, DestinationKind kind, double quality) {
	public DestinationCandidate {
		Objects.requireNonNull(position, "position");
		Objects.requireNonNull(kind, "kind");
		if (!Double.isFinite(quality) || quality < 0.0 || quality > 1.0) {
			throw new IllegalArgumentException("quality must be in [0, 1]");
		}
	}
}
