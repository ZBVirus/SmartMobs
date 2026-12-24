package dev.zbvirus.smartmobs.core.api;

import java.util.Optional;

/** A proposal source for individual or coordinated intents. */
@FunctionalInterface
public interface Behavior {
	/** Returns a scoring proposal, or {@link Optional#empty()} when this behavior has nothing to propose. */
	Optional<ScoredIntent> propose(DecisionContext ctx);
}
