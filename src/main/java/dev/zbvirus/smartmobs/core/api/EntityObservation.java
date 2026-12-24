package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

/**
 * Immutable observation of a nearby entity or current target.
 *
 * <p>Used for nearby allies, young, prey, and target details. Runtime supplies bounded
 * lists only.
 *
 * @param entity entity reference
 * @param position observed position
 * @param profile resolved dynamic profile
 * @param healthFraction health fraction in {@code [0, 1]}
 */
public record EntityObservation(
		EntityRef entity,
		Vec3 position,
		ResolvedProfile profile,
		double healthFraction) {
	public EntityObservation {
		Objects.requireNonNull(entity, "entity");
		Objects.requireNonNull(position, "position");
		Objects.requireNonNull(profile, "profile");
		if (!Double.isFinite(healthFraction) || healthFraction < 0.0 || healthFraction > 1.0) {
			throw new IllegalArgumentException("healthFraction must be in [0, 1]");
		}
	}
}
