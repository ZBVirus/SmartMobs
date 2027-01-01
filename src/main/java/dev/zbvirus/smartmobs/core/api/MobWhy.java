package dev.zbvirus.smartmobs.core.api;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.decision.DestinationCommitment;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.target.TargetSelection;

/**
 * Immutable "why" explanation snapshot for a mob at a point in time.
 *
 * @param entity inspected entity
 * @param tick game time of this snapshot
 * @param intent current intent, nullable when none
 * @param intentScore current intent score
 * @param lastDecisionTick game time of the last decision
 * @param target selected target, when present
 * @param destination committed destination, when present
 * @param lastChange most recent change explanation, when present
 * @param recentChanges recent changes newest-first
 * @param holdingReasons explanations for why the current state is being held
 */
public record MobWhy(
		EntityRef entity,
		long tick,
		Intent intent,
		double intentScore,
		long lastDecisionTick,
		Optional<TargetSelection> target,
		Optional<DestinationCommitment> destination,
		Optional<ChangeExplanation> lastChange,
		List<ChangeExplanation> recentChanges,
		List<ChangeExplanation> holdingReasons) {
	public MobWhy {
		Objects.requireNonNull(entity, "entity");
		if (tick < 0) {
			throw new IllegalArgumentException("tick must be non-negative");
		}
		if (!Double.isFinite(intentScore)) {
			throw new IllegalArgumentException("intentScore must be finite");
		}
		if (lastDecisionTick < 0) {
			throw new IllegalArgumentException("lastDecisionTick must be non-negative");
		}
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(destination, "destination");
		Objects.requireNonNull(lastChange, "lastChange");
		recentChanges = List.copyOf(Objects.requireNonNull(recentChanges, "recentChanges"));
		holdingReasons = List.copyOf(Objects.requireNonNull(holdingReasons, "holdingReasons"));
	}
}
