package dev.zbvirus.smartmobs.core.target;

import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Vec3;

/** Immutable result of target selection. */
public record TargetSelection(
		EntityRef target,
		Vec3 position,
		double score,
		long lastAttackedTick,
		boolean directAttacker,
		boolean recentAttacker,
		boolean switched,
		String reason) {
	public TargetSelection {
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(position, "position");
		if (!Double.isFinite(score) || score < 0.0) {
			throw new IllegalArgumentException("score must be finite and non-negative");
		}
		if (lastAttackedTick < -1) {
			throw new IllegalArgumentException("lastAttackedTick must be >= -1");
		}
		Objects.requireNonNull(reason, "reason");
	}
}
