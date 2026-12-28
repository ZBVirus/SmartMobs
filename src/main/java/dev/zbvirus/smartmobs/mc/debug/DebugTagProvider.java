package dev.zbvirus.smartmobs.mc.debug;

import java.util.Objects;
import java.util.UUID;

/**
 * Supplies the canonical debug tag for an entity UUID on one surface (labels,
 * events, inspection, selection feedback).
 */
@FunctionalInterface
public interface DebugTagProvider {
	/** Returns the tag string shown for {@code id}; may be called with null. */
	String tag(UUID id);

	/**
	 * Whether tags use the human-readable name style ({@code Name — Mob}) rather
	 * than the compact UUID style ({@code #tag Mob}).
	 */
	default boolean usesNameStyle() {
		return false;
	}

	/** Provider that always uses the canonical short {@code #tag}. */
	static DebugTagProvider uuid() {
		return id -> DebugFormat.entityTag(id);
	}

	/** Provider backed by a shared, bounded name assigner. */
	static DebugTagProvider names(DebugNameAssigner assigner) {
		Objects.requireNonNull(assigner, "assigner");
		return new DebugTagProvider() {
			@Override
			public String tag(UUID id) {
				return assigner.tagFor(id);
			}

			@Override
			public boolean usesNameStyle() {
				return true;
			}
		};
	}
}
