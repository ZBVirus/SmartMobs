package dev.zbvirus.smartmobs.core.decision;

import java.util.List;
import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.ScoredIntent;

/**
 * Immutable result of one decision.
 *
 * @param chosen selected scored intent, never null
 * @param nextState state to carry into the next decision
 * @param candidates filtered/scored proposals considered for this decision
 * @param transitioned whether the chosen intent kind differs from the previous intent kind
 */
public record DecisionResult(ScoredIntent chosen, DecisionState nextState, List<ScoredIntent> candidates,
		boolean transitioned) {
	public DecisionResult {
		Objects.requireNonNull(chosen, "chosen");
		Objects.requireNonNull(nextState, "nextState");
		candidates = List.copyOf(Objects.requireNonNull(candidates, "candidates"));
	}
}
