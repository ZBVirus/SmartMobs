package dev.zbvirus.smartmobs.core.api;

import java.util.List;

/**
 * Extension point for future personalities, progressive difficulty, and other features
 * that contribute modifiers or behaviors without changing the decision engine.
 */
public interface RuntimeExtension {
	String id();

	default void onInitialize(RuntimeContext context) {
	}

	default void onShutdown(RuntimeContext context) {
	}

	default List<DecisionModifier> decisionModifiers() {
		return List.of();
	}

	default List<Behavior> behaviors() {
		return List.of();
	}
}
