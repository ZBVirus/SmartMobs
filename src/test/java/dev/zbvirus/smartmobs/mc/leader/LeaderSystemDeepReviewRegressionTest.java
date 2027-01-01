package dev.zbvirus.smartmobs.mc.leader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.PackTargetAuthority;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.LeaderAssignmentReason;
import dev.zbvirus.smartmobs.core.explain.PackTargetReason;
import dev.zbvirus.smartmobs.core.group.DirectivePlanPolicy;
import dev.zbvirus.smartmobs.core.group.LeaderAssignmentPolicy;
import dev.zbvirus.smartmobs.core.group.LeaderCandidate;
import dev.zbvirus.smartmobs.core.group.RosterPolicy;
import dev.zbvirus.smartmobs.core.pack.PackStabilityPolicy;
import org.junit.jupiter.api.Test;

class LeaderSystemDeepReviewRegressionTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final String WOLF = "minecraft:wolf";
	private static final Vec3 ORIGIN = new Vec3(0, 64, 0);

	private static EntityRef ref(int id) {
		return new EntityRef(new UUID(0L, id), EntityKind.HOSTILE_MOB);
	}

	private static EntityRef entityRef(int id, EntityKind kind) {
		return new EntityRef(new UUID(0L, id), kind);
	}

	private static EntityRef wolfRef(int id) {
		return entityRef(id, EntityKind.PASSIVE_MOB);
	}

	private static ResolvedProfile wolf() {
		MobProfile base = new MobProfile(WOLF, MobCategory.ANIMAL,
				Set.of(MobCapability.PACK_HUNTER, MobCapability.TAMEABLE), 0.3, 8.0);
		return new ResolvedProfile(base, false, null, false, false, false, false, true);
	}

	private static ResolvedProfile cow() {
		MobProfile base = new MobProfile("minecraft:cow", MobCategory.ANIMAL,
				Set.of(MobCapability.SMALL_PREY), 0.2, 10.0);
		return new ResolvedProfile(base, false, null, false, false, false, false, true);
	}

	private static ResolvedProfile player() {
		MobProfile base = new MobProfile("minecraft:player", MobCategory.MONSTER, Set.of(), 0.1, 20.0);
		return new ResolvedProfile(base, false, null, false, false, false, false, true);
	}

	private static LeaderSystem system() {
		return new LeaderSystem(OVERWORLD, id -> null, SmartMobsConfig.defaults());
	}

	private static LeaderAssignmentPolicy.Option option(EntityRef leader, Vec3 pos, int tier,
			double radius) {
		return new LeaderAssignmentPolicy.Option(new LeaderCandidate(leader, OVERWORLD, pos), tier,
				radius);
	}

	private static PackStabilityPolicy.MemberObservation member(EntityRef ref, double x, double health) {
		return new PackStabilityPolicy.MemberObservation(ref, new Vec3(x, 64, 0), health, wolf(),
				OVERWORLD, true);
	}

	private static EntityObservation cowObs(EntityRef ref, double x) {
		return new EntityObservation(ref, new Vec3(x, 64, 0), cow(), 1.0);
	}

	private static EntityObservation playerObs(EntityRef ref, double x) {
		return new EntityObservation(ref, new Vec3(x, 64, 0), player(), 1.0);
	}

	private static ThreatFact fact(EntityRef target, EntityRef observer, long tick) {
		return new ThreatFact(target, new Vec3(3, 64, 0), tick, observer, OVERWORLD, 0.9);
	}

	private static DirectivePlanPolicy.Request focusRequest(long now, EntityRef leader,
			EntityRef target) {
		return new DirectivePlanPolicy.Request(now, leader, true, true,
				OrganizationProfile.forTier(1), 0.9, false,
				Optional.of(new DirectivePlanPolicy.TargetState(target, true, true)), true, List.of());
	}

	@Test
	void hardClearedLeaderMarkerClearsWhenLeaderIsReconfirmedStructural() {
		LeaderSystem system = system();
		EntityRef leader = ref(1);
		EntityRef follower = ref(10);
		system.reconcileAssignment(follower, new Vec3(5, 64, 0), false, 1, false, 100,
				List.of(option(leader, ORIGIN, 1, 32.0)));
		assertTrue(system.assignment(follower).isPresent());

		// Pause/peaceful/cleanup hard clear brands the leader and drops follower assignments.
		system.cleanup(leader.id(), LeaderSystem.CleanupReason.PROTECTED, false, 110);
		assertTrue(system.isIncumbentHardInvalid(leader, 111));
		assertTrue(system.assignment(follower).isEmpty());

		// Re-enabling re-confirms the leader as a valid structural leader, clearing the brand.
		system.confirmStructuralLeader(leader);
		assertFalse(system.isIncumbentHardInvalid(leader, 120));
		LeaderAssignmentPolicy.Decision reassigned = system.reconcileAssignment(follower,
				new Vec3(5, 64, 0), false, 1, system.isIncumbentHardInvalid(leader, 120), 120,
				List.of(option(leader, ORIGIN, 1, 32.0)));
		assertEquals(LeaderAssignmentReason.INITIAL, reassigned.reason());
		assertEquals(leader, reassigned.incumbent().orElseThrow().leader());

		// Subsequent decisions keep the incumbent instead of assign/leave flip-flopping.
		LeaderAssignmentPolicy.Decision retained = system.reconcileAssignment(follower,
				new Vec3(5, 64, 0), false, 1, system.isIncumbentHardInvalid(leader, 140), 140,
				List.of(option(leader, ORIGIN, 1, 32.0)));
		assertEquals(LeaderAssignmentReason.RETAINED, retained.reason());
		assertEquals(leader, retained.incumbent().orElseThrow().leader());
		assertFalse(system.isIncumbentHardInvalid(leader, 140));
	}

	@Test
	void unloadedMemberAndLeaderStatesExpireAfterGraceAndCapsEvictOldest() {
		LeaderSystem system = system();
		EntityRef leader = ref(1);
		EntityRef member = ref(10);
		system.reconcileAssignment(member, new Vec3(5, 64, 0), false, 1, false, 100,
				List.of(option(leader, ORIGIN, 1, 32.0)));
		system.reconcileRoster(leader, ORIGIN, 1, 100,
				List.of(new RosterPolicy.MemberInput(member, new Vec3(5, 64, 0), true, true,
						false)));
		assertEquals(1, system.memberStateCount());
		assertEquals(1, system.roster(leader).size());

		system.cleanup(member.id(), LeaderSystem.CleanupReason.UNLOAD, false, 200);
		system.pruneTransientStates(239);
		assertEquals(1, system.memberStateCount());
		assertTrue(system.assignment(member).isPresent());
		system.pruneTransientStates(240);
		assertEquals(0, system.memberStateCount());
		assertTrue(system.assignment(member).isEmpty());
		assertTrue(system.roster(leader).isEmpty());
		assertTrue(system.flankSlots(leader).isEmpty());

		// Unloaded leader state (directive/roster) expires after the same bounded grace.
		LeaderSystem leaderUnload = system();
		EntityRef unloadedLeader = ref(2);
		leaderUnload.updateDirectivePlan(unloadedLeader,
				focusRequest(100, unloadedLeader, entityRef(20, EntityKind.PLAYER)));
		assertEquals(1, leaderUnload.leaderStateCount());
		leaderUnload.cleanup(unloadedLeader.id(), LeaderSystem.CleanupReason.UNLOAD, false, 300);
		leaderUnload.pruneTransientStates(339);
		assertEquals(1, leaderUnload.leaderStateCount());
		assertTrue(leaderUnload.directivePlan(unloadedLeader).isPresent());
		leaderUnload.pruneTransientStates(340);
		assertEquals(0, leaderUnload.leaderStateCount());
		assertTrue(leaderUnload.directivePlan(unloadedLeader).isEmpty());

		// Deterministic oldest-eviction keeps member and leader maps bounded.
		LeaderSystem cappedMembers = system();
		EntityRef capLeader = ref(1);
		for (int i = 0; i < 1100; i++) {
			cappedMembers.reconcileAssignment(ref(1000 + i), new Vec3(5, 64, 0), false, 1, false,
					1000 + i, List.of(option(capLeader, ORIGIN, 1, 32.0)));
		}
		assertEquals(1024, cappedMembers.memberStateCount());
		assertTrue(cappedMembers.assignment(ref(1000)).isEmpty());
		assertTrue(cappedMembers.assignment(ref(2099)).isPresent());

		LeaderSystem cappedLeaders = system();
		for (int i = 0; i < 1100; i++) {
			EntityRef capLeaderRef = ref(3000 + i);
			cappedLeaders.updateDirectivePlan(capLeaderRef,
					focusRequest(100 + i, capLeaderRef, entityRef(20, EntityKind.PLAYER)));
		}
		assertEquals(1024, cappedLeaders.leaderStateCount());
		assertTrue(cappedLeaders.directivePlan(ref(3000)).isEmpty());
		assertTrue(cappedLeaders.directivePlan(ref(4099)).isPresent());
	}

	private static LeaderSystem.CoordinationResult resolve(LeaderSystem system, EntityRef self,
			List<PackStabilityPolicy.MemberObservation> observations, List<EntityObservation> nearby,
			long now) {
		return system.resolvePackDecision(self, wolf(), ORIGIN, 0.6, observations, nearby, null, now,
				SmartMobsConfig.defaults());
	}

	@Test
	void incumbentDirectAttackerProposalPreventsCloserPreyAtAlphaRefresh() {
		LeaderSystem system = system();
		EntityRef a = wolfRef(1);
		EntityRef b = wolfRef(2);
		EntityRef incumbent = entityRef(4, EntityKind.PASSIVE_MOB);
		EntityRef closer = entityRef(5, EntityKind.PASSIVE_MOB);
		List<PackStabilityPolicy.MemberObservation> observations = List.of(member(a, 0, 0.5),
				member(b, 2, 0.9));
		resolve(system, a, observations, List.of(cowObs(incumbent, 3)), 100);
		PackTargetAuthority initial = system.packStateStore().why(a).orElseThrow().target().orElseThrow();
		assertEquals(incumbent, initial.target());
		assertEquals(PackTargetReason.PREY_NEAREST, initial.reason());

		MemoryView memory = new MemoryView(List.of(fact(incumbent, a, 118)), List.of(), List.of(),
				120);
		Function<EntityRef, Optional<EntityObservation>> observer = id -> id.equals(incumbent)
				? Optional.of(cowObs(incumbent, 3)) : Optional.empty();
		LeaderSystem.CoordinationResult refreshed = system.resolvePackDecision(a, wolf(), ORIGIN, 0.6,
				observations, List.of(cowObs(closer, 0.5)), memory, 120, SmartMobsConfig.defaults(),
				observer, observer);
		PackTargetAuthority target = refreshed.why().pack().orElseThrow().target().orElseThrow();
		assertEquals(incumbent, target.target());
		assertEquals(PackTargetReason.DIRECT_ATTACKER, target.reason());
	}

	@Test
	void newerPreyCrowdingDoesNotEvictActiveDirectAttackerAtAlphaRefresh() {
		LeaderSystem system = system();
		EntityRef a = wolfRef(1);
		EntityRef b = wolfRef(2);
		EntityRef incumbent = entityRef(4, EntityKind.PASSIVE_MOB);
		EntityRef attacker = entityRef(9, EntityKind.PLAYER);
		EntityRef closer = entityRef(5, EntityKind.PASSIVE_MOB);
		List<PackStabilityPolicy.MemberObservation> observations = List.of(member(a, 0, 0.5),
				member(b, 2, 0.9));
		resolve(system, a, observations, List.of(cowObs(incumbent, 3)), 100);
		for (int i = 1; i <= 8; i++) {
			system.recordPackThreatProposals(a, ORIGIN, null,
					List.of(cowObs(entityRef(100 + i, EntityKind.PASSIVE_MOB), 10 + i)), 103 + i,
					SmartMobsConfig.defaults());
		}
		assertEquals(8, system.packStateStore().proposalCount(
				system.packStateStore().packIdOf(a).orElseThrow()));

		MemoryView memory = new MemoryView(List.of(fact(attacker, a, 104)), List.of(), List.of(),
				120);
		Function<EntityRef, Optional<EntityObservation>> observer = id -> {
			if (id.equals(attacker)) {
				return Optional.of(playerObs(attacker, 5));
			}
			if (id.equals(incumbent)) {
				return Optional.of(cowObs(incumbent, 3));
			}
			return Optional.empty();
		};
		LeaderSystem.CoordinationResult refreshed = system.resolvePackDecision(a, wolf(), ORIGIN, 0.6,
				observations, List.of(cowObs(closer, 0.5)), memory, 120, SmartMobsConfig.defaults(),
				observer, observer);
		PackTargetAuthority target = refreshed.why().pack().orElseThrow().target().orElseThrow();
		assertEquals(attacker, target.target());
		assertEquals(PackTargetReason.DIRECT_ATTACKER, target.reason());
	}

	@Test
	void directAttackerProposalRefreshUpdatesPendingObservation() {
		LeaderSystem system = system();
		EntityRef a = wolfRef(1);
		EntityRef b = wolfRef(2);
		EntityRef attacker = entityRef(9, EntityKind.PLAYER);
		List<PackStabilityPolicy.MemberObservation> observations = List.of(member(a, 0, 0.5),
				member(b, 2, 0.9));
		resolve(system, a, observations, List.of(), 100);
		long packId = system.packStateStore().packIdOf(a).orElseThrow();

		Function<EntityRef, Optional<EntityObservation>> firstObserver = id -> id.equals(attacker)
				? Optional.of(playerObs(attacker, 5)) : Optional.empty();
		MemoryView firstMemory = new MemoryView(List.of(fact(attacker, a, 104)), List.of(), List.of(),
				105);
		system.resolvePackDecision(a, wolf(), ORIGIN, 0.6, observations, List.of(), firstMemory, 105,
				SmartMobsConfig.defaults(), firstObserver, firstObserver);
		PackTargetAuthority first = system.packStateStore().why(a).orElseThrow().target().orElseThrow();
		assertEquals(attacker, first.target());
		assertEquals(new Vec3(5, 64, 0), first.lastKnownPosition());
		assertEquals(1, system.packStateStore().proposalCount(packId));

		Function<EntityRef, Optional<EntityObservation>> secondObserver = id -> id.equals(attacker)
				? Optional.of(playerObs(attacker, 6)) : Optional.empty();
		MemoryView secondMemory = new MemoryView(List.of(fact(attacker, a, 104)), List.of(), List.of(),
				110);
		system.resolvePackDecision(a, wolf(), ORIGIN, 0.6, observations, List.of(), secondMemory, 110,
				SmartMobsConfig.defaults(), secondObserver, secondObserver);
		PackTargetAuthority refreshed = system.packStateStore().why(a).orElseThrow().target()
				.orElseThrow();
		assertEquals(attacker, refreshed.target());
		assertEquals(new Vec3(6, 64, 0), refreshed.lastKnownPosition());
		assertEquals(1, system.packStateStore().proposalCount(packId));
	}

	@Test
	void deadPackTargetClearsImmediatelyInsteadOfUnloadedGrace() {
		LeaderSystem system = system();
		EntityRef a = wolfRef(1);
		EntityRef b = wolfRef(2);
		EntityRef cowRef = entityRef(4, EntityKind.PASSIVE_MOB);
		List<PackStabilityPolicy.MemberObservation> observations = List.of(member(a, 0, 0.5),
				member(b, 2, 0.9));
		resolve(system, a, observations, List.of(cowObs(cowRef, 3)), 100);
		assertEquals(cowRef, system.packStateStore().why(a).orElseThrow().target().orElseThrow().target());

		system.markDead(cowRef, 110);
		LeaderSystem.CoordinationResult result = resolve(system, a, observations, List.of(), 110);
		assertTrue(result.why().pack().orElseThrow().target().isEmpty());
	}

	@Test
	void duplicatePackProposalsAreDeduplicatedByObserverAndTarget() {
		LeaderSystem system = system();
		EntityRef a = wolfRef(1);
		EntityRef b = wolfRef(2);
		EntityRef cowRef = entityRef(4, EntityKind.PASSIVE_MOB);
		List<PackStabilityPolicy.MemberObservation> observations = List.of(member(a, 0, 0.5),
				member(b, 2, 0.9));
		resolve(system, a, observations, List.of(), 100);
		long packId = system.packStateStore().packIdOf(a).orElseThrow();
		assertEquals(0, system.packStateStore().proposalCount(packId));

		system.recordPackThreatProposals(a, ORIGIN, null, List.of(cowObs(cowRef, 3)), 105,
				SmartMobsConfig.defaults());
		system.recordPackThreatProposals(a, ORIGIN, null, List.of(cowObs(cowRef, 3)), 106,
				SmartMobsConfig.defaults());
		assertEquals(1, system.packStateStore().proposalCount(packId));

		// A different observer targeting the same prey remains a distinct proposal.
		system.recordPackThreatProposals(b, ORIGIN, null, List.of(cowObs(cowRef, 3)), 107,
				SmartMobsConfig.defaults());
		assertEquals(2, system.packStateStore().proposalCount(packId));
	}

	@Test
	void memoryAttackerProposalOverridesImmediatelyOutsideAlphaRefresh() {
		LeaderSystem system = system();
		EntityRef a = wolfRef(1);
		EntityRef b = wolfRef(2);
		EntityRef incumbent = entityRef(4, EntityKind.PASSIVE_MOB);
		EntityRef attacker = entityRef(9, EntityKind.PLAYER);
		EntityRef closer = entityRef(5, EntityKind.PASSIVE_MOB);
		List<PackStabilityPolicy.MemberObservation> observations = List.of(member(a, 0, 0.5),
				member(b, 2, 0.9));
		resolve(system, a, observations, List.of(cowObs(incumbent, 3)), 100);
		assertEquals(incumbent, system.packStateStore().why(a).orElseThrow().target().orElseThrow().target());

		MemoryView memory = new MemoryView(List.of(fact(attacker, a, 104)), List.of(), List.of(),
				105);
		Function<EntityRef, Optional<EntityObservation>> observer = id -> {
			if (id.equals(attacker)) {
				return Optional.of(playerObs(attacker, 5));
			}
			if (id.equals(incumbent)) {
				return Optional.of(cowObs(incumbent, 3));
			}
			return Optional.empty();
		};
		LeaderSystem.CoordinationResult result = system.resolvePackDecision(a, wolf(), ORIGIN, 0.6,
				observations, List.of(cowObs(closer, 0.5)), memory, 105, SmartMobsConfig.defaults(),
				observer, observer);
		PackTargetAuthority target = result.why().pack().orElseThrow().target().orElseThrow();
		assertEquals(attacker, target.target());
		assertEquals(PackTargetReason.DIRECT_ATTACKER, target.reason());
	}
}
