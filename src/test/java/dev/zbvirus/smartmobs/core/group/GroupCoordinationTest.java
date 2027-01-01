package dev.zbvirus.smartmobs.core.group;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class GroupCoordinationTest {
	private static final UUID U1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID U2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private static final UUID U3 = UUID.fromString("00000000-0000-0000-0000-000000000003");
	private static final UUID U4 = UUID.fromString("00000000-0000-0000-0000-000000000004");
	private static final UUID U5 = UUID.fromString("00000000-0000-0000-0000-000000000005");
	private static final UUID U6 = UUID.fromString("00000000-0000-0000-0000-000000000006");

	private static EntityRef ref(UUID id) {
		return new EntityRef(id, EntityKind.HOSTILE_MOB);
	}

	@Test
	void organizationScalingMapsLeaderCountsToFrozenTiers() {
		assertEquals(0, OrganizationScaling.tierForLeaderCount(0));
		assertEquals(1, OrganizationScaling.tierForLeaderCount(1));
		assertEquals(2, OrganizationScaling.tierForLeaderCount(2));
		assertEquals(3, OrganizationScaling.tierForLeaderCount(3));
		assertEquals(3, OrganizationScaling.tierForLeaderCount(4));
		assertEquals(4, OrganizationScaling.tierForLeaderCount(5));
		assertEquals(4, OrganizationScaling.tierForLeaderCount(50));
		assertThrows(IllegalArgumentException.class, () -> OrganizationScaling.tierForLeaderCount(-1));
		assertThrows(IllegalArgumentException.class, () -> OrganizationScaling.profileForLeaderCount(0));

		assertEquals(OrganizationProfile.forTier(1), OrganizationScaling.profileForLeaderCount(1));
		assertEquals(OrganizationProfile.forTier(2), OrganizationScaling.profileForLeaderCount(2));
		assertEquals(OrganizationProfile.forTier(3), OrganizationScaling.profileForLeaderCount(4));
		assertEquals(OrganizationProfile.forTier(4), OrganizationScaling.profileForLeaderCount(5));
		assertTrue(OrganizationScaling.optionalProfileForLeaderCount(0).isEmpty());
		assertEquals(16.0, OrganizationScaling.commandRadius(1));
		assertEquals(56.0, OrganizationScaling.sharedKnowledgeRadius(5));
		assertEquals(0, OrganizationScaling.alertCooldownTicks(5));
		assertEquals(0.40, OrganizationScaling.retreatHealthThreshold(5));
		assertEquals(4, OrganizationScaling.maxFlankers(5));
	}

	@Test
	void leaderClusterSortsDeduplicatesAndEnforcesLevelAndTier() {
		LeaderCluster cluster = LeaderCluster.of("minecraft:overworld",
				List.of(ref(U5), ref(U1), ref(U3), ref(U1)));
		assertEquals(List.of(ref(U1), ref(U3), ref(U5)), cluster.leaders());
		assertEquals(3, cluster.leaderCount());
		assertEquals(3, cluster.tier());
		assertEquals(Optional.of(ref(U1)), cluster.planningLeader());
		assertTrue(cluster.containsLeader(ref(U3)));
		assertTrue(cluster.matchesLevel("minecraft:overworld"));
		assertFalse(cluster.matchesLevel("minecraft:the_nether"));
		assertThrows(IllegalArgumentException.class, () -> LeaderCluster.of("", List.of(ref(U1))));
		assertThrows(IllegalArgumentException.class, () -> LeaderCluster.of("minecraft:overworld", List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new LeaderCluster("minecraft:overworld", List.of(ref(U1)), OrganizationProfile.forTier(2)));
	}

	@Test
	void groupSnapshotConvertsToFrozenGroupView() {
		GroupSnapshot snapshot = GroupSnapshot.ungrouped("minecraft:overworld");
		assertFalse(snapshot.organized());
		assertFalse(snapshot.hasLeader());
		assertEquals(GroupView.ungrouped(), snapshot.toGroupView());

		GroupDirective directive = new GroupDirective(DirectiveKind.RETREAT, ref(U1), null,
				new Vec3(1, 2, 3), Urgency.SURVIVAL, 50);
		GroupSnapshot updated = snapshot.withDirective(directive, 50);
		assertEquals(Optional.of(directive), updated.toGroupView().directive());
		assertEquals(50, updated.toGroupView().lastDirectiveTick());
	}

	@Test
	void directiveResolverNewestTickThenLowerIssuerUuid() {
		GroupDirective older = new GroupDirective(DirectiveKind.FOCUS_TARGET, ref(U1), ref(U2), null,
				Urgency.TACTICAL, 100);
		GroupDirective newer = new GroupDirective(DirectiveKind.RETREAT, ref(U2), null, null,
				Urgency.SURVIVAL, 101);
		assertTrue(DirectiveResolver.supersedes(newer, older));
		assertFalse(DirectiveResolver.supersedes(older, newer));
		assertEquals(newer, DirectiveResolver.resolve(older, newer));

		GroupDirective tieHigh = new GroupDirective(DirectiveKind.FLANK, ref(U2), null, null,
				Urgency.TACTICAL, 100);
		GroupDirective tieLow = new GroupDirective(DirectiveKind.FOCUS_TARGET, ref(U1), null, null,
				Urgency.TACTICAL, 100);
		assertTrue(DirectiveResolver.supersedes(tieLow, tieHigh));
		assertFalse(DirectiveResolver.supersedes(tieHigh, tieLow));
		assertEquals(tieLow, DirectiveResolver.resolveAll(List.of(tieHigh, tieLow, older)).orElseThrow());
		assertTrue(DirectiveResolver.resolveAll(List.of()).isEmpty());
	}

	@Test
	void directiveResolverPlansManeuverSlotsDeterministically() {
		assertEquals(Optional.of(ref(U1)), DirectiveResolver.planningLeader(List.of(ref(U3), ref(U1), ref(U2))));
		assertEquals(List.of(ref(U1), ref(U2)),
				DirectiveResolver.allocateSlots(List.of(ref(U3), ref(U2), ref(U1), ref(U2)), 2));
		assertEquals(List.of(ref(U2), ref(U3)),
				DirectiveResolver.allocateSlots(List.of(ref(U3), ref(U1), ref(U2)), ref(U1), 5));
		assertTrue(DirectiveResolver.allocateSlots(List.of(ref(U1)), ref(U1), 1).isEmpty());
		assertThrows(IllegalArgumentException.class,
				() -> DirectiveResolver.allocateSlots(List.of(ref(U1)), -1));
	}

	@Test
	void nearestLeaderIsSameLevelWithinRadiusWithUuidTieBreak() {
		Vec3 origin = new Vec3(0, 64, 0);
		List<LeaderCandidate> candidates = List.of(
				new LeaderCandidate(ref(U2), "minecraft:overworld", new Vec3(3, 64, 0)),
				new LeaderCandidate(ref(U1), "minecraft:overworld", new Vec3(-3, 64, 0)),
				new LeaderCandidate(ref(U1), "minecraft:the_nether", new Vec3(0, 64, 0)));
		Optional<LeaderCandidate> nearest = GroupCoordinator.nearestLeader("minecraft:overworld", origin,
				candidates, 16.0);
		assertTrue(nearest.isPresent());
		assertEquals(ref(U1), nearest.get().leader());
		assertTrue(GroupCoordinator.nearestLeader("minecraft:overworld", origin, candidates, 2.0).isEmpty());
		assertTrue(GroupCoordinator.nearestLeader("minecraft:the_end", origin, candidates, 16.0).isEmpty());
	}

	@Test
	void assignMembersChoosesNearestSameLevelLeaderAndSkipsSelf() {
		Map<EntityRef, Vec3> members = new LinkedHashMap<>();
		EntityRef member1 = new EntityRef(U5, EntityKind.HOSTILE_MOB);
		EntityRef member2 = new EntityRef(U6, EntityKind.HOSTILE_MOB);
		EntityRef leader1 = ref(U1);
		EntityRef leader2 = ref(U2);
		members.put(member1, new Vec3(4, 64, 0));
		members.put(member2, new Vec3(100, 64, 0));
		members.put(leader1, new Vec3(0, 64, 0));
		List<LeaderCandidate> leaders = List.of(
				new LeaderCandidate(leader1, "minecraft:overworld", new Vec3(0, 64, 0)),
				new LeaderCandidate(leader2, "minecraft:overworld", new Vec3(5, 64, 0)),
				new LeaderCandidate(ref(U3), "minecraft:overworld", new Vec3(4, 64, 0)));
		Map<EntityRef, EntityRef> assignments = GroupCoordinator.assignMembers("minecraft:overworld",
				members, leaders, 16.0);
		assertEquals(ref(U3), assignments.get(member1));
		assertFalse(assignments.containsKey(member2));
		// Leader1 is excluded from assigning to itself; U3 at distance 4 is nearer than U2 at 5.
		assertEquals(ref(U3), assignments.get(leader1));
	}

	@Test
	void clusterByProximitySplitsConnectedComponentsAndPlanUsesTierFlankerCap() {
		Map<EntityRef, Vec3> positions = new LinkedHashMap<>();
		positions.put(ref(U1), new Vec3(0, 64, 0));
		positions.put(ref(U2), new Vec3(10, 64, 0));
		positions.put(ref(U3), new Vec3(100, 64, 0));
		List<LeaderCluster> clusters = GroupCoordinator.clusterByProximity("minecraft:overworld", positions, 16.0);
		assertEquals(2, clusters.size());
		assertEquals(List.of(ref(U1), ref(U2)), clusters.get(0).leaders());
		assertEquals(List.of(ref(U3)), clusters.get(1).leaders());

		LeaderCluster pair = LeaderCluster.of("minecraft:overworld", List.of(ref(U2), ref(U1)));
		EntityRef m1 = new EntityRef(U4, EntityKind.HOSTILE_MOB);
		EntityRef m2 = new EntityRef(U5, EntityKind.HOSTILE_MOB);
		EntityRef m3 = new EntityRef(U6, EntityKind.HOSTILE_MOB);
		Optional<GroupCoordinator.ManeuverPlan> plan = GroupCoordinator.planManeuvers(pair,
				List.of(m3, m2, m1, ref(U1), ref(U2)));
		assertTrue(plan.isPresent());
		assertEquals(ref(U1), plan.get().planner());
		assertEquals(2, plan.get().maxFlankers());
		assertEquals(List.of(m1, m2), plan.get().flankers());
		assertTrue(GroupCoordinator.planManeuvers(pair, List.of(ref(U1), ref(U2))).isEmpty());
	}
}
