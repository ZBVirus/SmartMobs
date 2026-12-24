package dev.zbvirus.smartmobs.core.api;

/**
 * Detects vanilla leader identity. Adapters must check the vanilla
 * {@code minecraft:leader_zombie_bonus} modifier server-side only; no custom
 * leader flag or NBT is introduced.
 */
public interface LeaderDetector {
	/** Returns whether the entity currently carries the vanilla leader modifier. */
	boolean isLeader(EntityRef entity, ResolvedProfile profile);

	/** Returns whether the profile is a boss excluded from leader coordination. */
	boolean isBoss(ResolvedProfile profile);

	/** Returns whether the profile is an Overworld hostile monster eligible for leadership. */
	boolean isOverworldHostile(ResolvedProfile profile);

	/**
	 * Combined eligibility check: vanilla leader, Overworld hostile, not a boss,
	 * and not neutral or tamed.
	 */
	default boolean canLead(EntityRef entity, ResolvedProfile profile, RuleSnapshot rules) {
		if (entity == null || profile == null || rules == null) {
			return false;
		}
		if (rules.peaceful() || !profile.alive() || profile.tamed() || profile.neutral()) {
			return false;
		}
		return isLeader(entity, profile) && isOverworldHostile(profile) && !isBoss(profile);
	}
}
