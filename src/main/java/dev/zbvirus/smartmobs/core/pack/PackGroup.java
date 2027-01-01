package dev.zbvirus.smartmobs.core.pack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.GroupView;

/**
 * Immutable wild pack snapshot. Followers exclude the alpha. A pack reuses leader-equivalent
 * coordinated rules at organization tier 1 but never permits creeper demolition orders.
 */
public record PackGroup(
		EntityRef alpha,
		List<EntityRef> followers,
		String levelKey,
		String speciesId) {
	public PackGroup {
		Objects.requireNonNull(alpha, "alpha");
		Objects.requireNonNull(followers, "followers");
		List<EntityRef> copy = new ArrayList<>(followers.size());
		for (EntityRef follower : followers) {
			if (follower == null) {
				throw new NullPointerException("followers must not contain null");
			}
			if (follower.equals(alpha)) {
				throw new IllegalArgumentException("alpha must not appear in followers");
			}
			if (copy.contains(follower)) {
				throw new IllegalArgumentException("followers must be unique");
			}
			copy.add(follower);
		}
		followers = List.copyOf(copy);
		Objects.requireNonNull(levelKey, "levelKey");
		if (levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
		Objects.requireNonNull(speciesId, "speciesId");
		if (speciesId.isBlank()) {
			throw new IllegalArgumentException("speciesId must not be blank");
		}
	}

	public int size() {
		return followers.size() + 1;
	}

	public boolean contains(EntityRef member) {
		Objects.requireNonNull(member, "member");
		return alpha.equals(member) || followers.contains(member);
	}

	public List<EntityRef> allMembers() {
		List<EntityRef> all = new ArrayList<>(followers.size() + 1);
		all.add(alpha);
		all.addAll(followers);
		return List.copyOf(all);
	}

	/**
	 * Converts the pack to a leaderless tier-1 group view. Pack membership is preserved in
	 * members/same-type allies, but pack alpha is never exposed as a leader and no directive,
	 * roster, or flank state is carried.
	 */
	public GroupView toGroupView() {
		List<EntityRef> members = allMembers();
		return new GroupView(Optional.empty(), members, members, 1, Optional.empty(), 0);
	}

	/** Converts the pack to a leaderless group view carrying a pack directive. */
	public GroupView toGroupView(GroupDirective directive, long lastDirectiveTick) {
		Objects.requireNonNull(directive, "directive");
		List<EntityRef> members = allMembers();
		return new GroupView(Optional.empty(), members, members, 1, Optional.of(directive),
				lastDirectiveTick);
	}

	/** Packs never allow creeper demolition orders. */
	public boolean allowsDemolition() {
		return false;
	}
}
