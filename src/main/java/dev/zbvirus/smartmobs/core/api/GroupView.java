package dev.zbvirus.smartmobs.core.api;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable view of the local group for one decision.
 *
 * @param leader current leader when present
 * @param members group members
 * @param sameTypeAllies nearby same-type allies used for same-type alerts
 * @param organizationTier organization tier in {@code [0, 4]}; 0 means no organization
 * @param directive current group directive when present
 * @param lastDirectiveTick game time of the latest directive, or 0 when none
 */
public record GroupView(
		Optional<EntityRef> leader,
		List<EntityRef> members,
		List<EntityRef> sameTypeAllies,
		int organizationTier,
		Optional<GroupDirective> directive,
		long lastDirectiveTick) {
	public GroupView {
		Objects.requireNonNull(leader, "leader");
		members = List.copyOf(Objects.requireNonNull(members, "members"));
		sameTypeAllies = List.copyOf(Objects.requireNonNull(sameTypeAllies, "sameTypeAllies"));
		if (organizationTier < 0 || organizationTier > OrganizationProfile.MAX_TIER) {
			throw new IllegalArgumentException("organizationTier must be in [0, " + OrganizationProfile.MAX_TIER + "]");
		}
		Objects.requireNonNull(directive, "directive");
		if (lastDirectiveTick < 0) {
			throw new IllegalArgumentException("lastDirectiveTick must be non-negative");
		}
	}

	public static GroupView ungrouped() {
		return new GroupView(Optional.empty(), List.of(), List.of(), 0, Optional.empty(), 0);
	}
}
