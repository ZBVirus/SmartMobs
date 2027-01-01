package dev.zbvirus.smartmobs.core.explain;

import java.util.Objects;
import java.util.Optional;

/**
 * Immutable record of a human-explainable state change.
 *
 * @param tick game time of the change
 * @param domain subsystem that changed
 * @param cause closed cause label
 * @param source trigger source
 * @param before short description of the previous state, empty when none
 * @param after short description of the new state, empty when none
 * @param detail extra human-readable detail, empty when none
 * @param comparison optional score evidence
 */
public record ChangeExplanation(
		long tick,
		ChangeDomain domain,
		ChangeCause cause,
		TriggerSource source,
		String before,
		String after,
		String detail,
		Optional<ScoreComparison> comparison) {
	public ChangeExplanation {
		if (tick < 0) {
			throw new IllegalArgumentException("tick must be non-negative");
		}
		Objects.requireNonNull(domain, "domain");
		Objects.requireNonNull(cause, "cause");
		Objects.requireNonNull(source, "source");
		before = before == null ? "" : before;
		after = after == null ? "" : after;
		detail = detail == null ? "" : detail;
		Objects.requireNonNull(comparison, "comparison");
	}
}
