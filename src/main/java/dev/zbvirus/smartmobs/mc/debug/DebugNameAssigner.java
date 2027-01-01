package dev.zbvirus.smartmobs.mc.debug;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Deterministic, bounded assignment of generated names to entity UUIDs.
 *
 * <p>The same UUID always receives the same name for the lifetime of the
 * assigner (a server session). The initial slot comes from a stable hash of the
 * UUID; collisions are resolved by bounded linear probing over the name list.
 * When the assignment cap or the list is exhausted, {@link #tagFor(UUID)} falls
 * back to the canonical UUID tag. Names are keyed by UUID only, so every debug
 * player sees the same name for a mob.
 */
public final class DebugNameAssigner {
	public static final int DEFAULT_MAX_ASSIGNMENTS = 8192;

	private final List<String> names;
	private final int maxAssignments;
	private final Map<UUID, String> assigned = new HashMap<>();
	private final Set<String> used = new HashSet<>();

	public DebugNameAssigner(List<String> names) {
		this(names, DEFAULT_MAX_ASSIGNMENTS);
	}

	public DebugNameAssigner(List<String> names, int maxAssignments) {
		Objects.requireNonNull(names, "names");
		this.names = List.copyOf(names);
		this.maxAssignments = Math.min(Math.max(0, maxAssignments), this.names.size());
	}

	public int maxAssignments() {
		return maxAssignments;
	}

	public int assignedCount() {
		return assigned.size();
	}

	/** Deterministically returns the stable name (or UUID fallback) for {@code id}. */
	public synchronized String tagFor(UUID id) {
		if (id == null) {
			return "unknown";
		}
		String existing = assigned.get(id);
		if (existing != null) {
			return existing;
		}
		if (names.isEmpty() || assigned.size() >= maxAssignments) {
			return DebugFormat.entityTag(id);
		}
		int start = initialIndex(id, names.size());
		for (int offset = 0; offset < names.size(); offset++) {
			String candidate = names.get((start + offset) % names.size());
			if (used.add(candidate)) {
				assigned.put(id, candidate);
				return candidate;
			}
		}
		return DebugFormat.entityTag(id);
	}

	/** Clears all assignments for a fresh session. */
	public synchronized void clear() {
		assigned.clear();
		used.clear();
	}

	/** Package-private deterministic start slot for tests. */
	static int initialIndex(UUID id, int size) {
		if (id == null || size <= 0) {
			return 0;
		}
		long mixed = mix64(id.getMostSignificantBits() ^ mix64(id.getLeastSignificantBits()));
		return (int) Math.floorMod(mixed, (long) size);
	}

	private static long mix64(long z) {
		z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
		z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
		return z ^ (z >>> 31);
	}
}
