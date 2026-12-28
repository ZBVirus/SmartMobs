package dev.zbvirus.smartmobs.mc.debug;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Pure helpers for toggling mobs in and out of a player's debug focus with the debug
 * selection stick.
 */
public final class DebugSelectionPolicy {
	public enum Outcome {
		ADDED,
		REMOVED,
		CAPPED,
		UNCHANGED
	}

	public record ToggleResult(Set<UUID> focus, Outcome outcome) {
		public ToggleResult {
			focus = focus == null ? Set.of() : focus;
			Objects.requireNonNull(outcome, "outcome");
		}

		public boolean added() {
			return outcome == Outcome.ADDED;
		}

		public boolean removed() {
			return outcome == Outcome.REMOVED;
		}

		public boolean capped() {
			return outcome == Outcome.CAPPED;
		}
	}

	private DebugSelectionPolicy() {
	}

	/**
	 * Toggles {@code mobId} in the bounded focus selection. Existing entries are deduped
	 * and preserved in encounter order. Removing a focused mob always succeeds, even at
	 * the cap; adding a new mob at {@code max} returns {@link Outcome#CAPPED} without
	 * changing the selection. Null ids and non-positive caps are no-ops.
	 */
	public static ToggleResult toggle(Collection<UUID> currentFocus, UUID mobId, int max) {
		int limit = Math.max(0, max);
		if (limit == 0) {
			return new ToggleResult(DebugFocusPolicy.normalize(currentFocus), Outcome.UNCHANGED);
		}
		LinkedHashSet<UUID> focus = new LinkedHashSet<>();
		if (currentFocus != null) {
			for (UUID id : currentFocus) {
				if (id == null) {
					continue;
				}
				focus.add(id);
				if (focus.size() >= limit) {
					break;
				}
			}
		}
		Set<UUID> current = immutable(focus);
		if (mobId == null) {
			return new ToggleResult(current, Outcome.UNCHANGED);
		}
		if (focus.remove(mobId)) {
			return new ToggleResult(immutable(focus), Outcome.REMOVED);
		}
		if (focus.size() >= limit) {
			return new ToggleResult(current, Outcome.CAPPED);
		}
		focus.add(mobId);
		return new ToggleResult(immutable(focus), Outcome.ADDED);
	}

	/** Convenience overload using the standard 32-entity debug focus cap. */
	public static ToggleResult toggle(Collection<UUID> currentFocus, UUID mobId) {
		return toggle(currentFocus, mobId, DebugFocusPolicy.MAX_FOCUSED_ENTITY_IDS);
	}

	/** Concise hint when a player uses the stick while their debug is disabled. */
	public static String disabledStickHint() {
		return "[SmartMobs] Enable debug first with /smartmobs debug on";
	}

	/** Concise chat feedback for a stick toggle, using the canonical entity tag. */
	public static String toggleFeedback(UUID mobId, String mobName, ToggleResult result) {
		return toggleFeedback(mobId, mobName, result, null);
	}

	/** Tag-provider-aware chat feedback for a stick toggle. */
	public static String toggleFeedback(UUID mobId, String mobName, ToggleResult result,
			DebugTagProvider provider) {
		Objects.requireNonNull(result, "result");
		String label = DebugFormat.labelText(mobId, mobName, provider);
		return switch (result.outcome()) {
			case ADDED -> "[SmartMobs] Debug focus added " + label
					+ " (" + result.focus().size() + " focused)";
			case REMOVED -> "[SmartMobs] Debug focus removed " + label
					+ (result.focus().isEmpty()
							? "; showing all nearby mobs"
							: " (" + result.focus().size() + " focused)");
			case CAPPED -> "[SmartMobs] Debug focus full (" + result.focus().size()
					+ "); cannot add " + label;
			case UNCHANGED -> "[SmartMobs] Debug focus unchanged for " + label;
		};
	}

	private static Set<UUID> immutable(LinkedHashSet<UUID> focus) {
		if (focus.isEmpty()) {
			return Set.of();
		}
		return Collections.unmodifiableSet(new LinkedHashSet<>(focus));
	}
}
