package dev.zbvirus.smartmobs.core.decision;

import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;

/**
 * Immutable per-entity decision state carried between decisions.
 *
 * @param currentIntent current scored intent, nullable when no intent has been chosen
 * @param lastTransitionTick game time of the last intent-kind transition
 */
public record DecisionState(ScoredIntent currentIntent, long lastTransitionTick) {
	public DecisionState {
		if (lastTransitionTick < 0) {
			throw new IllegalArgumentException("lastTransitionTick must be non-negative");
		}
	}

	public static DecisionState initial() {
		return new DecisionState(null, 0);
	}

	public boolean hasIntent() {
		return currentIntent != null;
	}

	public IntentKind currentKind() {
		return currentIntent == null ? IntentKind.IDLE : currentIntent.intent().kind();
	}

	public double currentScore() {
		return currentIntent == null ? 0.0 : currentIntent.score();
	}

	public DecisionState with(ScoredIntent nextIntent, long transitionTick) {
		Objects.requireNonNull(nextIntent, "nextIntent");
		return new DecisionState(nextIntent, transitionTick);
	}
}
