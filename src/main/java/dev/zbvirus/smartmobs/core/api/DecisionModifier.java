package dev.zbvirus.smartmobs.core.api;

/**
 * Extension hook that adjusts a proposed score without changing the engine.
 * Used by future personality and progressive-difficulty features.
 */
@FunctionalInterface
public interface DecisionModifier {
	double adjust(IntentKind kind, double score, DecisionContext ctx);
}
