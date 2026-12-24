package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;
import java.util.UUID;

/** Stable reference to an entity without holding a live game object. */
public record EntityRef(UUID id, EntityKind kind) {
	public EntityRef {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(kind, "kind");
	}
}
