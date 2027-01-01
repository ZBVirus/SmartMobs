package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

/** An intent paired with a finite decision score. */
public record ScoredIntent(Intent intent, double score) {
	public ScoredIntent {
		Objects.requireNonNull(intent, "intent");
		if (!Double.isFinite(score)) {
			throw new IllegalArgumentException("score must be finite");
		}
	}
}
