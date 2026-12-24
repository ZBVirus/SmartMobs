package dev.zbvirus.smartmobs.runtime;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.group.OrganizationScaling;

/**
 * Pure local leader-cluster expansion with tier-based link radii.
 *
 * <p>Starting from a seed leader, only candidates supplied in the local map are considered.
 * The link radius is derived from the local cluster's own organization tier (tier 1 shared
 * radius up to tier 4), so a distant high-tier cluster can never widen another cluster's
 * linking or assignment radius.
 */
public final class LeaderClusterPolicy {
	private static final Comparator<EntityRef> ENTITY_ORDER = Comparator
			.comparing((EntityRef ref) -> ref.id())
			.thenComparingInt(ref -> ref.kind().ordinal());

	private LeaderClusterPolicy() {
	}

	/**
	 * Computes the deterministic leader-id component containing {@code seed} within the
	 * supplied local candidate positions.
	 */
	public static List<EntityRef> clusterMembers(EntityRef seed, Map<EntityRef, Vec3> localLeaders) {
		Objects.requireNonNull(seed, "seed");
		Objects.requireNonNull(localLeaders, "localLeaders");
		if (!localLeaders.containsKey(seed)) {
			return List.of(seed);
		}
		double radius = OrganizationProfile.forTier(1).sharedKnowledgeRadius();
		Set<EntityRef> previous = Set.of();
		for (int iteration = 0; iteration <= OrganizationProfile.MAX_TIER; iteration++) {
			Set<EntityRef> component = component(seed, localLeaders, radius);
			int tier = OrganizationScaling.clampTier(OrganizationScaling.tierForLeaderCount(component.size()));
			double nextRadius = OrganizationProfile.forTier(tier).sharedKnowledgeRadius();
			if (component.equals(previous) && nextRadius <= radius) {
				return sorted(component);
			}
			previous = component;
			radius = Math.max(radius, nextRadius);
		}
		return sorted(component(seed, localLeaders, radius));
	}

	private static Set<EntityRef> component(EntityRef seed, Map<EntityRef, Vec3> localLeaders, double radius) {
		double radiusSq = radius * radius;
		Set<EntityRef> visited = new HashSet<>();
		List<EntityRef> frontier = new ArrayList<>();
		visited.add(seed);
		frontier.add(seed);
		while (!frontier.isEmpty()) {
			EntityRef current = frontier.remove(frontier.size() - 1);
			Vec3 currentPos = localLeaders.get(current);
			if (currentPos == null) {
				continue;
			}
			for (Map.Entry<EntityRef, Vec3> entry : localLeaders.entrySet()) {
				EntityRef other = entry.getKey();
				if (visited.contains(other) || entry.getValue() == null) {
					continue;
				}
				if (currentPos.distanceSquared(entry.getValue()) <= radiusSq) {
					visited.add(other);
					frontier.add(other);
				}
			}
		}
		return visited;
	}

	private static List<EntityRef> sorted(Set<EntityRef> members) {
		List<EntityRef> list = new ArrayList<>(new LinkedHashSet<>(members));
		list.sort(ENTITY_ORDER);
		return List.copyOf(list);
	}

	/** Link radius used when a cluster has {@code leaderCount} leaders. */
	public static double linkRadius(int leaderCount) {
		if (leaderCount < 1) {
			return OrganizationProfile.forTier(1).sharedKnowledgeRadius();
		}
		int tier = OrganizationScaling.clampTier(OrganizationScaling.tierForLeaderCount(leaderCount));
		return OrganizationProfile.forTier(tier).sharedKnowledgeRadius();
	}
}
