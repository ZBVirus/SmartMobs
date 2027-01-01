package dev.zbvirus.smartmobs.core.target;

import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Immutable view of the target an entity currently holds before selection runs.
 *
 * @param target current target, non-null
 * @param sinceTick game time the current target was acquired
 * @param lastKnownPosition last known target position, nullable when unknown
 * @param loaded whether the target entity is currently loaded
 * @param source origin of the current target
 */
public record TargetIncumbent(
		EntityRef target,
		long sinceTick,
		Vec3 lastKnownPosition,
		boolean loaded,
		TargetSource source) {
	public TargetIncumbent {
		Objects.requireNonNull(target, "target");
		if (sinceTick < 0) {
			throw new IllegalArgumentException("sinceTick must be non-negative");
		}
		Objects.requireNonNull(source, "source");
	}
}
