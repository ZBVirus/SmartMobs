package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

/**
 * Incoming projectile from the current target or attacker on an intersecting trajectory.
 * Own or allied projectiles are excluded by runtime sensors.
 *
 * @param projectile projectile entity reference
 * @param owner projectile owner, nullable when unknown
 * @param position current projectile position
 * @param velocity projectile velocity vector, finite components
 * @param expectedImpact expected impact position
 * @param ticksToImpact estimated ticks until impact, non-negative
 */
public record ProjectileThreat(
		EntityRef projectile,
		EntityRef owner,
		Vec3 position,
		Vec3 velocity,
		Vec3 expectedImpact,
		int ticksToImpact) {
	public ProjectileThreat {
		Objects.requireNonNull(projectile, "projectile");
		Objects.requireNonNull(position, "position");
		Objects.requireNonNull(velocity, "velocity");
		Objects.requireNonNull(expectedImpact, "expectedImpact");
		if (!Double.isFinite(velocity.x()) || !Double.isFinite(velocity.y()) || !Double.isFinite(velocity.z())) {
			throw new IllegalArgumentException("velocity components must be finite");
		}
		if (ticksToImpact < 0) {
			throw new IllegalArgumentException("ticksToImpact must be non-negative");
		}
	}
}
