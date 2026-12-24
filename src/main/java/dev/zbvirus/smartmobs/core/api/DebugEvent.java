package dev.zbvirus.smartmobs.core.api;

import java.util.Map;
import java.util.Objects;

/**
 * Immutable debug event emitted to {@link DebugSink}.
 *
 * @param gameTime game time of the event
 * @param category short category key
 * @param entity related entity, nullable
 * @param message human-readable message
 * @param data immutable extra key/value data
 */
public record DebugEvent(
		long gameTime,
		String category,
		EntityRef entity,
		String message,
		Map<String, String> data) {
	public DebugEvent {
		if (gameTime < 0) {
			throw new IllegalArgumentException("gameTime must be non-negative");
		}
		Objects.requireNonNull(category, "category");
		Objects.requireNonNull(message, "message");
		Objects.requireNonNull(data, "data");
		data = Map.copyOf(data);
	}
}
