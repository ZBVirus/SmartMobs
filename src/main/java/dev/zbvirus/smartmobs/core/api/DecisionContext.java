package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

/** Immutable input passed to behaviors and modifiers for a single decision. */
public record DecisionContext(
		EntityRef self,
		ResolvedProfile profile,
		SenseSnapshot senses,
		MemoryView memory,
		GroupView group,
		RuleSnapshot rules,
		long gameTime) {
	public DecisionContext {
		Objects.requireNonNull(self, "self");
		Objects.requireNonNull(profile, "profile");
		Objects.requireNonNull(senses, "senses");
		Objects.requireNonNull(memory, "memory");
		Objects.requireNonNull(group, "group");
		Objects.requireNonNull(rules, "rules");
		if (gameTime < 0) {
			throw new IllegalArgumentException("gameTime must be non-negative");
		}
	}
}
