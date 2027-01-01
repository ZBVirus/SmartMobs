package dev.zbvirus.smartmobs.mc.debug;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Pure policy helpers for per-player debug focus targeting.
 *
 * <p>An empty (or missing) focus means "show all nearby mobs". A non-empty focus
 * restricts debug events and leader markers to the selected mob UUIDs.
 */
public final class DebugFocusPolicy {
	public static final int MAX_FOCUSED_ENTITY_IDS = 32;

	private DebugFocusPolicy() {
	}

	/**
	 * Normalizes a focus selection: skips null entries, removes duplicates while
	 * preserving encounter order, and bounds the result to at most
	 * {@link #MAX_FOCUSED_ENTITY_IDS} ids. Returns an immutable set.
	 */
	public static Set<UUID> normalize(Collection<UUID> mobIds) {
		if (mobIds == null || mobIds.isEmpty()) {
			return Set.of();
		}
		LinkedHashSet<UUID> result = new LinkedHashSet<>();
		for (UUID id : mobIds) {
			if (id == null) {
				continue;
			}
			result.add(id);
			if (result.size() >= MAX_FOCUSED_ENTITY_IDS) {
				break;
			}
		}
		if (result.isEmpty()) {
			return Set.of();
		}
		return Collections.unmodifiableSet(result);
	}

	/**
	 * Returns true when the event should be shown to a player with the given focus.
	 * Empty or null focus allows every event; non-empty focus rejects null entity ids
	 * and any entity id not in the focus set.
	 */
	public static boolean matches(Set<UUID> focus, UUID entityId) {
		if (focus == null || focus.isEmpty()) {
			return true;
		}
		return entityId != null && focus.contains(entityId);
	}
}
