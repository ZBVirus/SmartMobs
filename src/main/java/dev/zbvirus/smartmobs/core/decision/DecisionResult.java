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
 */
public record DecisionResult(ScoredIntent chosen, DecisionState nextState, List<ScoredIntent> candidates,
		boolean transitioned, Optional<ChangeExplanation> change) {
	public DecisionResult {
		Objects.requireNonNull(chosen, "chosen");
		Objects.requireNonNull(nextState, "nextState");
		candidates = List.copyOf(Objects.requireNonNull(candidates, "candidates"));
		Objects.requireNonNull(change, "change");
	}

	/** Preserves the original four-argument constructor with no change explanation. */
	public DecisionResult(ScoredIntent chosen, DecisionState nextState, List<ScoredIntent> candidates,
			boolean transitioned) {
		this(chosen, nextState, candidates, transitioned, Optional.empty());
	}
}
