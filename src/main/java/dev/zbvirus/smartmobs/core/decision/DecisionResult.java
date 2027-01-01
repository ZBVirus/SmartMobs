package dev.zbvirus.smartmobs.core.decision;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;

/**
 * Immutable result of one decision.
 *
 * @param chosen selected scored intent, never null
 * @param nextState state to carry into the next decision
 * @param candidates filtered/scored proposals considered for this decision
 * @param transitioned whether the chosen intent kind differs from the previous intent kind
 * @param change optional explanation for this decision
 * @param holdOutcome optional hold/lane description when the current intent was kept or
 *        selected by the directive lane; carries whether a margin comparison occurred
 */
public record DecisionResult(ScoredIntent chosen, DecisionState nextState, List<ScoredIntent> candidates,
		boolean transitioned, Optional<ChangeExplanation> change, Optional<HoldOutcome> holdOutcome) {
	public DecisionResult {
		Objects.requireNonNull(chosen, "chosen");
		Objects.requireNonNull(nextState, "nextState");
		candidates = List.copyOf(Objects.requireNonNull(candidates, "candidates"));
		Objects.requireNonNull(change, "change");
		Objects.requireNonNull(holdOutcome, "holdOutcome");
	}

	/** Preserves the original five-argument constructor with no hold outcome. */
	public DecisionResult(ScoredIntent chosen, DecisionState nextState, List<ScoredIntent> candidates,
			boolean transitioned, Optional<ChangeExplanation> change) {
		this(chosen, nextState, candidates, transitioned, change, Optional.empty());
	}

	/** Preserves the original four-argument constructor with no change explanation. */
	public DecisionResult(ScoredIntent chosen, DecisionState nextState, List<ScoredIntent> candidates,
			boolean transitioned) {
		this(chosen, nextState, candidates, transitioned, Optional.empty(), Optional.empty());
	}

	/** Returns whether the normal/IDLE lane actually evaluated a rival margin for this hold. */
	public boolean marginEvaluated() {
		return holdOutcome.map(HoldOutcome::marginEvaluated).orElse(false);
	}

	/** Returns the hold kind when this result kept the current intent, otherwise empty. */
	public Optional<HoldKind> holdKind() {
		return holdOutcome.map(HoldOutcome::kind);
	}

	/** Lane/gate classification for a hold decision. */
	public enum HoldKind {
		/** Kept because an active directive order selected this intent. */
		DIRECTIVE,
		/** Kept/fell through the urgent (EMERGENCY/SURVIVAL) lanes. */
		URGENT,
		/** Kept by the emergency overload/reconsideration lane. */
		EMERGENCY,
		/** Kept because the transition cooldown had not elapsed. */
		COOLDOWN,
		/** Kept because the commitment window had not elapsed. */
		COMMITMENT,
		/** Kept while the incumbent proposal was absent inside absence grace. */
		ABSENT_GRACE,
		/** Kept because a stale proposal was still inside the stale cooldown. */
		STALE_COOLDOWN,
		/** Kept with no rival kind available to compare against. */
		NO_CHALLENGER,
		/** Kept after a rival/margin comparison found no challenger clearing the margin. */
		BELOW_MARGIN
	}

	/**
	 * Hold outcome description.
	 *
	 * @param kind lane/gate that kept the current intent
	 * @param marginEvaluated whether a rival/margin comparison actually occurred
	 */
	public record HoldOutcome(HoldKind kind, boolean marginEvaluated) {
		public HoldOutcome {
			Objects.requireNonNull(kind, "kind");
		}
	}
}
