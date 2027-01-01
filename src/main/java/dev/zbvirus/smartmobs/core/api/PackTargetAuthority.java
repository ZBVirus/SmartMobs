package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

import dev.zbvirus.smartmobs.core.explain.PackTargetReason;

/**
 * Immutable pack shared-target authority snapshot.
 *
 * @param target shared pack target
 * @param lastKnownPosition last known target position
 * @param reason why the target is held
 * @param sinceTick game time when the current target was adopted
 * @param leaseExpiresAtTick game time when the target lease expires without observation
 */
public record PackTargetAuthority(
		EntityRef target,
		Vec3 lastKnownPosition,
		PackTargetReason reason,
		long sinceTick,
		long leaseExpiresAtTick) {
	public PackTargetAuthority {
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(lastKnownPosition, "lastKnownPosition");
		Objects.requireNonNull(reason, "reason");
		if (sinceTick < 0) {
			throw new IllegalArgumentException("sinceTick must be non-negative");
		}
		if (leaseExpiresAtTick < 0) {
			throw new IllegalArgumentException("leaseExpiresAtTick must be non-negative");
		}
	}
}
