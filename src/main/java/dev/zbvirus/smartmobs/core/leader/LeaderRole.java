package dev.zbvirus.smartmobs.core.leader;

import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.LeaderDetector;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;

/**
 * Classifies an entity as a vanilla leader, a coordinated member, or outside coordination.
 *
 * <p>Leader identity always comes from the injected {@link LeaderDetector}, which reads the
 * vanilla {@code minecraft:leader_zombie_bonus} attribute modifier. This helper never sets
 * or clears attributes, NBT, health, damage, speed, or effects.
 */
public enum LeaderRole {
	/** Entity carries the vanilla leader modifier and can command an organization. */
	LEADER,
	/** Overworld hostile, non-boss, non-tamed, currently hostile entity eligible to follow. */
	MEMBER,
	/** Entity cannot participate in leader coordination. */
	NONE;

	public boolean isLeader() {
		return this == LEADER;
	}

	public boolean isMember() {
		return this == MEMBER;
	}

	public boolean participates() {
		return this != NONE;
	}

	/** Classifies an entity for leader coordination using only frozen contracts. */
	public static LeaderRole classify(
			EntityRef entity,
			ResolvedProfile profile,
			LeaderDetector detector,
			RuleSnapshot rules) {
		Objects.requireNonNull(entity, "entity");
		Objects.requireNonNull(profile, "profile");
		Objects.requireNonNull(detector, "detector");
		Objects.requireNonNull(rules, "rules");
		if (rules.peaceful()) {
			return NONE;
		}
		if (detector.canLead(entity, profile, rules)
				&& profile.has(MobCapability.LEADER_CAPABLE)
				&& profile.has(MobCapability.OVERWORLD_HOSTILE)) {
			return LEADER;
		}
		return isEligibleMember(profile, detector) ? MEMBER : NONE;
	}

	/** Returns whether the entity is a vanilla leader eligible to command. */
	public static boolean isLeaderEntity(
			EntityRef entity,
			ResolvedProfile profile,
			LeaderDetector detector,
			RuleSnapshot rules) {
		Objects.requireNonNull(entity, "entity");
		Objects.requireNonNull(profile, "profile");
		Objects.requireNonNull(detector, "detector");
		Objects.requireNonNull(rules, "rules");
		return classify(entity, profile, detector, rules) == LEADER;
	}

	/** Returns whether the entity can join a leader's group right now. */
	public static boolean isEligibleMember(ResolvedProfile profile, LeaderDetector detector) {
		Objects.requireNonNull(profile, "profile");
		Objects.requireNonNull(detector, "detector");
		if (!profile.alive() || profile.tamed() || profile.neutral()) {
			return false;
		}
		if (detector.isBoss(profile)) {
			return false;
		}
		return detector.isOverworldHostile(profile);
	}

	/**
	 * Returns whether the entity is a non-boss Overworld hostile monster that a leader can
	 * command. Neutral or conditional mobs are included only while currently hostile
	 * ({@link ResolvedProfile#neutral()} must be false).
	 */
	public static boolean canBeCommanded(ResolvedProfile profile, LeaderDetector detector) {
		return isEligibleMember(profile, detector);
	}

	/** Returns whether {@code self} is the group's leader reference. */
	public static boolean isGroupLeader(EntityRef self, GroupView group) {
		Objects.requireNonNull(self, "self");
		Objects.requireNonNull(group, "group");
		return group.leader().map(leader -> leader.equals(self)).orElse(false);
	}
}
