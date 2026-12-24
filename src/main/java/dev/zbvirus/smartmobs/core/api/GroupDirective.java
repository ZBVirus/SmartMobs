package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

/**
 * Immutable leader directive shared with group members.
 *
 * @param kind directive kind
 * @param issuer leader that issued the directive
 * @param target optional target entity, nullable
 * @param destination optional destination, nullable
 * @param urgency directive urgency
 * @param issuedAtTick game time when issued
 */
public record GroupDirective(
		DirectiveKind kind,
		EntityRef issuer,
		EntityRef target,
		Vec3 destination,
		Urgency urgency,
		long issuedAtTick) {
	public GroupDirective {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(issuer, "issuer");
		Objects.requireNonNull(urgency, "urgency");
		if (issuedAtTick < 0) {
			throw new IllegalArgumentException("issuedAtTick must be non-negative");
		}
	}
}
