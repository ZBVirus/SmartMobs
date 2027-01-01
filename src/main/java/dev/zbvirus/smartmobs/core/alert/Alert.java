package dev.zbvirus.smartmobs.core.alert;

import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Immutable recipient-addressed alert. Pure data for the runtime to act on; routing
 * never mutates entities.
 *
 * @param kind alert kind
 * @param source mob that raised the alert
 * @param recipient mob that should react
 * @param target observed/attacking entity, nullable
 * @param position observed threat/attacker position, nullable
 * @param levelKey dimension/level key
 * @param createdAtTick game time when the original alert was created
 * @param hop propagation hop count (initial delivery is 1)
 */
public record Alert(
		AlertKind kind,
		EntityRef source,
		EntityRef recipient,
		EntityRef target,
		Vec3 position,
		String levelKey,
		long createdAtTick,
		int hop) {
	public Alert {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(recipient, "recipient");
		Objects.requireNonNull(levelKey, "levelKey");
		if (levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
		if (createdAtTick < 0) {
			throw new IllegalArgumentException("createdAtTick must be non-negative");
		}
		if (hop < 1) {
			throw new IllegalArgumentException("hop must be at least 1");
		}
	}
}
