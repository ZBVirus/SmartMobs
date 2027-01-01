package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

/**
 * Immutable decision output.
 *
 * @param kind intent kind, non-null
 * @param urgency urgency level, non-null
 * @param target target entity reference, nullable when the intent has no entity target
 * @param destination destination position, nullable when the intent has no destination
 * @param protectee entity to protect, nullable when not a protection intent
 * @param speed requested movement speed, finite and non-negative
 * @param reason short human-readable reason, non-null
 */
public record Intent(
		IntentKind kind,
		Urgency urgency,
		EntityRef target,
		Vec3 destination,
		EntityRef protectee,
		double speed,
		String reason) {
	public Intent {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(urgency, "urgency");
		if (!Double.isFinite(speed) || speed < 0.0) {
			throw new IllegalArgumentException("speed must be finite and non-negative");
		}
		Objects.requireNonNull(reason, "reason");
	}
}
