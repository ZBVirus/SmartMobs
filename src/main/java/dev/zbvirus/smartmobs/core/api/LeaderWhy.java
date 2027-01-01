package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

import dev.zbvirus.smartmobs.core.explain.LeaderAssignmentReason;

/**
 * Immutable leader assignment explanation for one entity.
 *
 * @param leader assigned leader
 * @param selfLeader whether the inspected entity is the leader itself
 * @param tier organization tier of the leader's cluster
 * @param onCommandRoster whether the entity is on the leader's command roster
 * @param reason why the assignment is held
 * @param sinceTick game time when the assignment began
 * @param graceUntilTick game time when any pending loss grace expires, or 0 when none;
 *        callers should set this to {@code max(assignment grace, roster unseen grace)}
 * @param rosterGraceUntilTick game time when the roster unseen-grace expires, or 0 when none
 */
public record LeaderWhy(
		EntityRef leader,
		boolean selfLeader,
		int tier,
		boolean onCommandRoster,
		LeaderAssignmentReason reason,
		long sinceTick,
		long graceUntilTick,
		long rosterGraceUntilTick) {
	public LeaderWhy {
		Objects.requireNonNull(leader, "leader");
		Objects.requireNonNull(reason, "reason");
		if (tier < 0 || tier > OrganizationProfile.MAX_TIER) {
			throw new IllegalArgumentException("tier must be in [0, " + OrganizationProfile.MAX_TIER + "]");
		}
		if (sinceTick < 0) {
			throw new IllegalArgumentException("sinceTick must be non-negative");
		}
		if (graceUntilTick < 0) {
			throw new IllegalArgumentException("graceUntilTick must be non-negative");
		}
		if (rosterGraceUntilTick < 0) {
			throw new IllegalArgumentException("rosterGraceUntilTick must be non-negative");
		}
	}

	/** Source-compatible constructor with no roster unseen grace active. */
	public LeaderWhy(
			EntityRef leader,
			boolean selfLeader,
			int tier,
			boolean onCommandRoster,
			LeaderAssignmentReason reason,
			long sinceTick,
			long graceUntilTick) {
		this(leader, selfLeader, tier, onCommandRoster, reason, sinceTick, graceUntilTick, 0L);
	}
}
