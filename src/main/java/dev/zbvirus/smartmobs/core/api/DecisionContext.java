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
		long gameTime,
		TargetView targetView,
		GroupAuthority groupAuthority) {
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
		Objects.requireNonNull(targetView, "targetView");
		Objects.requireNonNull(groupAuthority, "groupAuthority");
	}

	/** Constructor preserving the resolved target view with no group authority. */
	public DecisionContext(
			EntityRef self,
			ResolvedProfile profile,
			SenseSnapshot senses,
			MemoryView memory,
			GroupView group,
			RuleSnapshot rules,
			long gameTime,
			TargetView targetView) {
		this(self, profile, senses, memory, group, rules, gameTime, targetView, GroupAuthority.none());
	}

	/** Legacy constructor preserving the original seven-component context with no resolved target view. */
	public DecisionContext(
			EntityRef self,
			ResolvedProfile profile,
			SenseSnapshot senses,
			MemoryView memory,
			GroupView group,
			RuleSnapshot rules,
			long gameTime) {
		this(self, profile, senses, memory, group, rules, gameTime, TargetView.empty());
	}

	/** Returns a copy with the supplied group authority. */
	public DecisionContext withGroupAuthority(GroupAuthority authority) {
		return new DecisionContext(self, profile, senses, memory, group, rules, gameTime, targetView,
				Objects.requireNonNull(authority, "authority"));
	}
}
