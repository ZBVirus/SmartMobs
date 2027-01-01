package dev.zbvirus.smartmobs.core.target;

import java.util.Objects;
import java.util.Optional;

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
		String reason,
		Optional<EntityRef> rival,
		double rivalScore,
		double requiredScore,
		TargetSource source) {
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
		Objects.requireNonNull(rival, "rival");
		if (!Double.isFinite(rivalScore) || rivalScore < 0.0) {
			throw new IllegalArgumentException("rivalScore must be finite and non-negative");
		}
		if (!Double.isFinite(requiredScore) || requiredScore < 0.0) {
			throw new IllegalArgumentException("requiredScore must be finite and non-negative");
		}
		Objects.requireNonNull(source, "source");
	}

	/** Preserves the original eight-argument constructor with no challenger evidence. */
	public TargetSelection(
			EntityRef target,
			Vec3 position,
			double score,
			long lastAttackedTick,
			boolean directAttacker,
			boolean recentAttacker,
			boolean switched,
			String reason) {
		this(target, position, score, lastAttackedTick, directAttacker, recentAttacker, switched, reason,
				Optional.empty(), 0.0, 0.0, TargetSource.TARGET_SELECTOR);
	}
}
