package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.target.TargetSelection;

/**
 * Resolved runtime target authority view for one decision.
 *
 * @param selection selected target when the runtime resolved one; empty preserves legacy behavior
 */
public record TargetView(Optional<TargetSelection> selection) {
	public TargetView {
		Objects.requireNonNull(selection, "selection");
	}

	public static TargetView empty() {
		return new TargetView(Optional.empty());
	}

	public static TargetView of(TargetSelection selection) {
		return new TargetView(Optional.of(Objects.requireNonNull(selection, "selection")));
	}

	public boolean resolved() {
		return selection.isPresent();
	}
}
