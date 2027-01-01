package dev.zbvirus.smartmobs.core.decision;

import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Immutable committed destination held across decisions.
 *
 * @param point resolved destination point
 * @param kind intent kind that owns the commitment
 * @param target entity target, nullable when not tied to an entity
 * @param candidateKind destination candidate kind, nullable when unknown
 * @param targetRelative whether the point is stored relative to the target
 * @param targetOffset offset from the target when target-relative
 * @param committedTick game time the destination was committed
 * @param revision monotonic revision counter for destination updates
 */
public record DestinationCommitment(
		Vec3 point,
		IntentKind kind,
		EntityRef target,
		DestinationKind candidateKind,
		boolean targetRelative,
		Vec3 targetOffset,
		long committedTick,
		int revision) {
	public DestinationCommitment {
		Objects.requireNonNull(point, "point");
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(targetOffset, "targetOffset");
		if (committedTick < 0) {
			throw new IllegalArgumentException("committedTick must be non-negative");
		}
		if (revision < 0) {
			throw new IllegalArgumentException("revision must be non-negative");
		}
	}
}
