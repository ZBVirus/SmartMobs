package dev.zbvirus.smartmobs.core.group;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;

/**
 * Immutable, level-scoped group snapshot helper that converts directly to the frozen
 * {@link GroupView}.
 */
public record GroupSnapshot(
		String levelKey,
		Optional<EntityRef> leader,
		List<EntityRef> members,
		List<EntityRef> sameTypeAllies,
		int organizationTier,
		Optional<GroupDirective> directive,
		long lastDirectiveTick) {
	public GroupSnapshot {
		Objects.requireNonNull(levelKey, "levelKey");
		if (levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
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

	public static GroupSnapshot ungrouped(String levelKey) {
		return new GroupSnapshot(levelKey, Optional.empty(), List.of(), List.of(), 0, Optional.empty(), 0);
	}

	public static GroupSnapshot fromGroupView(String levelKey, GroupView view) {
		Objects.requireNonNull(view, "view");
		return new GroupSnapshot(levelKey, view.leader(), view.members(), view.sameTypeAllies(),
				view.organizationTier(), view.directive(), view.lastDirectiveTick());
	}

	/** Returns a copy with the supplied directive and directive tick. */
	public GroupSnapshot withDirective(GroupDirective newDirective, long tick) {
		Objects.requireNonNull(newDirective, "newDirective");
		if (tick < 0) {
			throw new IllegalArgumentException("tick must be non-negative");
		}
		return new GroupSnapshot(levelKey, leader, members, sameTypeAllies, organizationTier,
				Optional.of(newDirective), tick);
	}

	public boolean organized() {
		return organizationTier > 0;
	}

	public boolean hasLeader() {
		return leader.isPresent();
	}

	public Optional<OrganizationProfile> organizationProfile() {
		if (organizationTier == 0) {
			return Optional.empty();
		}
		return Optional.of(OrganizationProfile.forTier(organizationTier));
	}

	public GroupView toGroupView() {
		return new GroupView(leader, members, sameTypeAllies, organizationTier, directive, lastDirectiveTick);
	}
}
