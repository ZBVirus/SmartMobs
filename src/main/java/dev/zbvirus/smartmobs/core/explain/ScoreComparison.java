package dev.zbvirus.smartmobs.core.explain;

import java.util.Objects;

/**
 * Score evidence for a choice between alternatives.
 *
 * @param chosenScore score of the chosen option
 * @param rivalScore score of the competing option, or {@code 0} when none
 * @param requiredScore threshold that had to be met, or {@code 0} when none
 * @param method how the choice was made
 * @param optionCount number of weighted options considered, or {@code 0} when not supplied
 */
public record ScoreComparison(double chosenScore, double rivalScore, double requiredScore, DecisionMethod method,
		int optionCount) {
	public ScoreComparison {
		if (!Double.isFinite(chosenScore) || !Double.isFinite(rivalScore) || !Double.isFinite(requiredScore)) {
			throw new IllegalArgumentException("scores must be finite");
		}
		Objects.requireNonNull(method, "method");
		if (optionCount < 0) {
			throw new IllegalArgumentException("optionCount must be non-negative");
		}
	}

	/** Preserves the original four-argument constructor without a weighted option count. */
	public ScoreComparison(double chosenScore, double rivalScore, double requiredScore, DecisionMethod method) {
		this(chosenScore, rivalScore, requiredScore, method, 0);
	}

	public static ScoreComparison weighted(double chosenScore, double rivalScore, double requiredScore,
			int optionCount) {
		return new ScoreComparison(chosenScore, rivalScore, requiredScore, DecisionMethod.WEIGHTED, optionCount);
	}
}
