package dev.zbvirus.smartmobs.core.group;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;

/**
 * Immutable cluster of leaders in one level key.
 *
 * <p>A cluster is keyed by level key and never spans dimensions. Its organization profile
 * is derived from the leader count through {@link OrganizationScaling}; leader loss simply
 * recomputes the cluster on the next event-driven refresh and never promotes a replacement
 * leader.
 */
public record LeaderCluster(
		String levelKey,
		List<EntityRef> leaders,
		OrganizationProfile organization) {
	private static final Comparator<EntityRef> LEADER_ORDER = Comparator
			.comparing((EntityRef ref) -> ref.id())
			.thenComparingInt(ref -> ref.kind().ordinal());

	public LeaderCluster {
		Objects.requireNonNull(levelKey, "levelKey");
		if (levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
		Objects.requireNonNull(leaders, "leaders");
		List<EntityRef> sorted = new ArrayList<>(leaders.size());
		for (EntityRef leader : leaders) {
			if (leader == null) {
				throw new NullPointerException("leaders must not contain null");
			}
			sorted.add(leader);
		}
		sorted.sort(LEADER_ORDER);
		for (int i = 1; i < sorted.size(); i++) {
			if (sorted.get(i).equals(sorted.get(i - 1))) {
				throw new IllegalArgumentException("leaders must be unique");
			}
		}
		if (sorted.isEmpty()) {
			throw new IllegalArgumentException("leaders must not be empty");
		}
		leaders = List.copyOf(sorted);
		Objects.requireNonNull(organization, "organization");
		int expectedTier = OrganizationScaling.tierForLeaderCount(leaders.size());
		if (organization.tier() != expectedTier) {
			throw new IllegalArgumentException("organization tier " + organization.tier()
					+ " does not match leader count " + leaders.size() + " (expected " + expectedTier + ")");
		}
	}

	/** Creates a cluster from leaders, sorting and deduplicating deterministically. */
	public static LeaderCluster of(String levelKey, Collection<EntityRef> leaders) {
		Objects.requireNonNull(levelKey, "levelKey");
		Objects.requireNonNull(leaders, "leaders");
		List<EntityRef> unique = new ArrayList<>();
		for (EntityRef leader : leaders) {
			if (leader == null) {
				throw new NullPointerException("leaders must not contain null");
			}
			if (!unique.contains(leader)) {
				unique.add(leader);
			}
		}
		if (unique.isEmpty()) {
			throw new IllegalArgumentException("leaders must not be empty");
		}
		int tier = OrganizationScaling.tierForLeaderCount(unique.size());
		return new LeaderCluster(levelKey, unique, OrganizationProfile.forTier(tier));
	}

	public int tier() {
		return organization.tier();
	}

	public int leaderCount() {
		return leaders.size();
	}

	public boolean containsLeader(EntityRef leader) {
		Objects.requireNonNull(leader, "leader");
		return leaders.contains(leader);
	}

	/** Lowest-UUID leader; deterministically plans maneuver slots for the cluster. */
	public Optional<EntityRef> planningLeader() {
		return leaders.isEmpty() ? Optional.empty() : Optional.of(leaders.get(0));
	}

	/** Whether this cluster belongs to the supplied level key. */
	public boolean matchesLevel(String otherLevelKey) {
		Objects.requireNonNull(otherLevelKey, "otherLevelKey");
		return levelKey.equals(otherLevelKey);
	}
}
