package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

/**
 * Pure decision policy defaults and helpers.
 *
 * <p>Behavior changes are event-driven only. A non-urgent transition requires the
 * candidate score to clear the ~20% hysteresis margin and the per-transition cooldown.
 * Emergency and survival intents bypass both gates.
 */
public final class DecisionPolicy {
	/** Candidate must exceed the current score by this fraction before switching. */
	public static final double HYSTERESIS_FRACTION = 0.20;

	/** Minimum ticks between non-urgent intent transitions for one entity. */
	public static final int TRANSITION_COOLDOWN_TICKS = 10;

	/** Balanced scheduler default: decisions are staggered every 10 ticks per entity. */
	public static final int BALANCED_DECISION_INTERVAL_TICKS = 10;

	private DecisionPolicy() {
	}

	/** Returns whether an urgency may bypass hysteresis and transition cooldown. */
	public static boolean urgentBypass(Urgency urgency) {
		Objects.requireNonNull(urgency, "urgency");
		return urgency == Urgency.EMERGENCY || urgency == Urgency.SURVIVAL;
	}

	/** Returns whether the candidate score clears the 20% hysteresis margin over the current score. */
	public static boolean clearsHysteresis(double currentScore, double candidateScore) {
		if (!Double.isFinite(currentScore) || !Double.isFinite(candidateScore)) {
			throw new IllegalArgumentException("scores must be finite");
		}
		if (candidateScore <= 0.0) {
			return false;
		}
		if (currentScore <= 0.0) {
			return true;
		}
		return candidateScore >= currentScore * (1.0 + HYSTERESIS_FRACTION);
	}

	/**
	 * Returns whether an entity may transition to the candidate intent now.
	 * Urgent candidates bypass hysteresis and cooldown; non-urgent candidates must
	 * satisfy both.
	 */
	public static boolean canTransition(
			IntentKind currentKind,
			double currentScore,
			long lastTransitionTick,
			long now,
			ScoredIntent candidate) {
		Objects.requireNonNull(currentKind, "currentKind");
		Objects.requireNonNull(candidate, "candidate");
		if (now < 0 || lastTransitionTick < 0) {
			throw new IllegalArgumentException("ticks must be non-negative");
		}
		if (candidate.intent().kind() == currentKind) {
			return false;
		}
		if (candidate.intent().urgency() == Urgency.IDLE && candidate.score() <= 0.0) {
			return false;
		}
		if (urgentBypass(candidate.intent().urgency())) {
			return true;
		}
		if (now < lastTransitionTick) {
			return false;
		}
		if (now - lastTransitionTick < TRANSITION_COOLDOWN_TICKS) {
			return false;
		}
		return clearsHysteresis(currentScore, candidate.score());
	}
}
