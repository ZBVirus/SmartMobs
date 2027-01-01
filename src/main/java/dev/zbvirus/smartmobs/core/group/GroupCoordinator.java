package dev.zbvirus.smartmobs.core.group;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Pure group coordination helpers: nearest-leader assignment, deterministic maneuver slot
 * allocation, and level-scoped clustering. No static mutable state and no world access.
 */
public final class GroupCoordinator {
	private static final Comparator<EntityRef> ENTITY_ORDER = Comparator
			.comparing((EntityRef ref) -> ref.id())
			.thenComparingInt(ref -> ref.kind().ordinal());

	private static final Comparator<LeaderCandidate> LEADER_ORDER = Comparator
			.comparing((LeaderCandidate candidate) -> candidate.leader().id())
			.thenComparingInt(candidate -> candidate.leader().kind().ordinal());

	private GroupCoordinator() {
	}

	/** Immutable maneuver plan produced for a leader cluster. */
	public record ManeuverPlan(EntityRef planner, List<EntityRef> flankers, int maxFlankers) {
		public ManeuverPlan {
			Objects.requireNonNull(planner, "planner");
			flankers = List.copyOf(Objects.requireNonNull(flankers, "flankers"));
			if (maxFlankers < 1) {
				throw new IllegalArgumentException("maxFlankers must be at least 1");
			}
			if (flankers.size() > maxFlankers) {
				throw new IllegalArgumentException("flankers must not exceed maxFlankers");
			}
		}
	}

	/**
	 * Finds the nearest same-level leader within {@code maxRadius}. Ties are broken by the
	 * lower leader UUID, then kind ordinal for total determinism.
	 */
	public static Optional<LeaderCandidate> nearestLeader(
			String levelKey,
			Vec3 position,
			Collection<LeaderCandidate> candidates,
			double maxRadius) {
		return nearestLeader(levelKey, position, candidates, maxRadius, candidate -> true);
	}

	/** Finds the nearest same-level, eligible leader within {@code maxRadius}. */
	public static Optional<LeaderCandidate> nearestLeader(
			String levelKey,
			Vec3 position,
			Collection<LeaderCandidate> candidates,
			double maxRadius,
			Predicate<LeaderCandidate> eligible) {
		return nearestLeader(levelKey, position, candidates, maxRadius, eligible, null);
	}

	private static Optional<LeaderCandidate> nearestLeader(
			String levelKey,
			Vec3 position,
			Collection<LeaderCandidate> candidates,
			double maxRadius,
			Predicate<LeaderCandidate> eligible,
			EntityRef exclude) {
		Objects.requireNonNull(levelKey, "levelKey");
		if (levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
		Objects.requireNonNull(position, "position");
		Objects.requireNonNull(candidates, "candidates");
		Objects.requireNonNull(eligible, "eligible");
		if (!Double.isFinite(maxRadius) || maxRadius < 0.0) {
			throw new IllegalArgumentException("maxRadius must be finite and non-negative");
		}
		double maxDistanceSquared = maxRadius * maxRadius;
		LeaderCandidate best = null;
		double bestDistanceSquared = Double.POSITIVE_INFINITY;
		for (LeaderCandidate candidate : candidates) {
			if (candidate == null) {
				throw new NullPointerException("candidates must not contain null");
			}
			if (!candidate.levelKey().equals(levelKey)) {
				continue;
			}
			if (exclude != null && candidate.leader().equals(exclude)) {
				continue;
			}
			if (!eligible.test(candidate)) {
				continue;
			}
			double distanceSquared = position.distanceSquared(candidate.position());
			if (distanceSquared > maxDistanceSquared) {
				continue;
			}
			if (best == null
					|| distanceSquared < bestDistanceSquared
					|| (distanceSquared == bestDistanceSquared && LEADER_ORDER.compare(candidate, best) < 0)) {
				best = candidate;
				bestDistanceSquared = distanceSquared;
			}
		}
		return Optional.ofNullable(best);
	}

	/**
	 * Assigns each member to its nearest eligible same-level leader within {@code maxRadius}.
	 * Members without an eligible leader in range are omitted. Ties go to the lower leader
	 * UUID.
	 */
	public static Map<EntityRef, EntityRef> assignMembers(
			String levelKey,
			Map<EntityRef, Vec3> memberPositions,
			Collection<LeaderCandidate> candidates,
			double maxRadius) {
		return assignMembers(levelKey, memberPositions, candidates, maxRadius, candidate -> true);
	}

	/** Assigns each member to its nearest eligible same-level leader within {@code maxRadius}. */
	public static Map<EntityRef, EntityRef> assignMembers(
			String levelKey,
			Map<EntityRef, Vec3> memberPositions,
			Collection<LeaderCandidate> candidates,
			double maxRadius,
			Predicate<LeaderCandidate> eligible) {
		Objects.requireNonNull(levelKey, "levelKey");
		Objects.requireNonNull(memberPositions, "memberPositions");
		Objects.requireNonNull(candidates, "candidates");
		Objects.requireNonNull(eligible, "eligible");
		List<EntityRef> members = new ArrayList<>();
		for (EntityRef member : memberPositions.keySet()) {
			if (member == null) {
				throw new NullPointerException("memberPositions must not contain null keys");
			}
			members.add(member);
		}
		members.sort(ENTITY_ORDER);
		Map<EntityRef, EntityRef> assignments = new LinkedHashMap<>();
		for (EntityRef member : members) {
			Vec3 memberPosition = memberPositions.get(member);
			Objects.requireNonNull(memberPosition, "member position");
			Optional<LeaderCandidate> leader = nearestLeader(levelKey, memberPosition, candidates, maxRadius,
					eligible, member);
			if (leader.isPresent()) {
				assignments.put(member, leader.get().leader());
			}
		}
		return Collections.unmodifiableMap(assignments);
	}

	/** Builds the level-scoped cluster for the supplied leaders. */
	public static Optional<LeaderCluster> clusterForLevel(String levelKey, Collection<EntityRef> leaders) {
		Objects.requireNonNull(leaders, "leaders");
		List<EntityRef> nonNull = new ArrayList<>();
		for (EntityRef leader : leaders) {
			if (leader == null) {
				throw new NullPointerException("leaders must not contain null");
			}
			nonNull.add(leader);
		}
		if (nonNull.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(LeaderCluster.of(levelKey, nonNull));
	}

	/**
	 * Groups same-level leaders into connected clusters linked at {@code linkRadius}. The
	 * result is sorted deterministically by each cluster's lowest-UUID leader.
	 */
	public static List<LeaderCluster> clusterByProximity(
			String levelKey,
			Map<EntityRef, Vec3> leaderPositions,
			double linkRadius) {
		Objects.requireNonNull(levelKey, "levelKey");
		if (levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
		Objects.requireNonNull(leaderPositions, "leaderPositions");
		if (!Double.isFinite(linkRadius) || linkRadius < 0.0) {
			throw new IllegalArgumentException("linkRadius must be finite and non-negative");
		}
		List<EntityRef> ordered = new ArrayList<>();
		for (Map.Entry<EntityRef, Vec3> entry : leaderPositions.entrySet()) {
			if (entry.getKey() == null) {
				throw new NullPointerException("leaderPositions must not contain null keys");
			}
			Objects.requireNonNull(entry.getValue(), "leader position");
			ordered.add(entry.getKey());
		}
		ordered.sort(ENTITY_ORDER);
		double limitSquared = linkRadius * linkRadius;
		Set<EntityRef> visited = new HashSet<>();
		List<LeaderCluster> clusters = new ArrayList<>();
		for (EntityRef start : ordered) {
			if (visited.contains(start)) {
				continue;
			}
			List<EntityRef> component = new ArrayList<>();
			List<EntityRef> frontier = new ArrayList<>();
			frontier.add(start);
			visited.add(start);
			while (!frontier.isEmpty()) {
				EntityRef current = frontier.remove(frontier.size() - 1);
				component.add(current);
				Vec3 currentPos = leaderPositions.get(current);
				for (EntityRef other : ordered) {
					if (visited.contains(other)) {
						continue;
					}
					Vec3 otherPos = leaderPositions.get(other);
					if (currentPos.distanceSquared(otherPos) <= limitSquared) {
						visited.add(other);
						frontier.add(other);
					}
				}
			}
			clusters.add(LeaderCluster.of(levelKey, component));
		}
		clusters.sort(Comparator.comparing(cluster -> cluster.leaders().get(0), ENTITY_ORDER));
		return List.copyOf(clusters);
	}

	/** Allocates flanker slots excluding the planning leader and all cluster leaders. */
	public static List<EntityRef> allocateFlankers(
			Collection<EntityRef> members,
			EntityRef leader,
			int maxFlankers) {
		return DirectiveResolver.allocateSlots(members, leader, maxFlankers);
	}

	/**
	 * Plans maneuver slots for a leader cluster. The lowest-UUID leader plans deterministically;
	 * flanker slots are assigned to non-leader members in ascending UUID order up to the tier's
	 * {@code maxFlankers}. Returns empty when there are no eligible flanker members.
	 */
	public static Optional<ManeuverPlan> planManeuvers(
			LeaderCluster cluster,
			Collection<EntityRef> groupMembers) {
		Objects.requireNonNull(cluster, "cluster");
		Objects.requireNonNull(groupMembers, "groupMembers");
		Optional<EntityRef> planner = DirectiveResolver.planningLeader(cluster.leaders());
		if (planner.isEmpty()) {
			return Optional.empty();
		}
		List<EntityRef> eligible = new ArrayList<>();
		Set<EntityRef> clusterLeaders = new HashSet<>(cluster.leaders());
		for (EntityRef member : groupMembers) {
			if (member == null) {
				throw new NullPointerException("groupMembers must not contain null");
			}
			if (!clusterLeaders.contains(member) && !member.equals(planner.get()) && !eligible.contains(member)) {
				eligible.add(member);
			}
		}
		eligible.sort(ENTITY_ORDER);
		int maxFlankers = cluster.organization().maxFlankers();
		if (eligible.isEmpty()) {
			return Optional.empty();
		}
		int limit = Math.min(maxFlankers, eligible.size());
		return Optional.of(new ManeuverPlan(planner.get(), List.copyOf(eligible.subList(0, limit)), maxFlankers));
	}

	/** Deterministic UUID ordering used by this coordinator. */
	public static Comparator<EntityRef> entityOrder() {
		return ENTITY_ORDER;
	}
}
