package dev.zbvirus.smartmobs.mc.leader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupAuthority;
import dev.zbvirus.smartmobs.core.api.GroupWhy;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.PackAuthority;
import dev.zbvirus.smartmobs.core.api.PackTargetAuthority;
import dev.zbvirus.smartmobs.core.api.PackWhy;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.PackStatusReason;
import dev.zbvirus.smartmobs.core.explain.PackTargetReason;
import dev.zbvirus.smartmobs.core.pack.PackRefreshTrigger;
import dev.zbvirus.smartmobs.core.pack.PackStabilityPolicy;
import dev.zbvirus.smartmobs.core.pack.PackTargetPolicy;
import org.junit.jupiter.api.Test;

class LeaderSystemPackStateTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final String WOLF = "minecraft:wolf";
	private static final Vec3 ORIGIN = new Vec3(0, 64, 0);

	private static EntityRef ref(int id, EntityKind kind) {
		return new EntityRef(new UUID(0L, id), kind);
	}

	private static EntityRef wolfRef(int id) {
		return ref(id, EntityKind.PASSIVE_MOB);
	}

	private static ResolvedProfile wolf() {
		MobProfile base = new MobProfile(WOLF, MobCategory.ANIMAL,
				Set.of(MobCapability.PACK_HUNTER, MobCapability.TAMEABLE), 0.3, 8.0);
		return new ResolvedProfile(base, false, null, false, false, false, false, true);
	}

	private static ResolvedProfile tamedWolf() {
		MobProfile base = new MobProfile(WOLF, MobCategory.ANIMAL,
				Set.of(MobCapability.PACK_HUNTER, MobCapability.TAMEABLE), 0.3, 8.0);
		return new ResolvedProfile(base, true, new UUID(0L, 999L), false, false, false, false, true);
	}

	private static ResolvedProfile cow() {
		MobProfile base = new MobProfile("minecraft:cow", MobCategory.ANIMAL,
				Set.of(MobCapability.SMALL_PREY), 0.2, 10.0);
		return new ResolvedProfile(base, false, null, false, false, false, false, true);
	}

	private static ResolvedProfile babyCow() {
		return new ResolvedProfile(cow().base(), false, null, true, false, false, false, true);
	}

	private static ResolvedProfile player() {
		MobProfile base = new MobProfile("minecraft:player", MobCategory.MONSTER, Set.of(), 0.1, 20.0);
		return new ResolvedProfile(base, false, null, false, false, false, false, true);
	}

	private static LeaderSystem system() {
		return new LeaderSystem(OVERWORLD, id -> null, SmartMobsConfig.defaults());
	}

	private static PackStabilityPolicy.MemberObservation member(EntityRef ref, double x, double health) {
		return new PackStabilityPolicy.MemberObservation(ref, new Vec3(x, 64, 0), health, wolf(),
				OVERWORLD, true);
	}

	private static EntityObservation cowObs(EntityRef ref, double x) {
		return new EntityObservation(ref, new Vec3(x, 64, 0), cow(), 1.0);
	}

	private static LeaderSystem.CoordinationResult resolve(LeaderSystem system, EntityRef self,
			List<PackStabilityPolicy.MemberObservation> observations, List<EntityObservation> nearby,
			long now) {
		return system.resolvePackDecision(self, wolf(), ORIGIN, 0.6, observations, nearby, null, now,
				SmartMobsConfig.defaults());
	}

	@Test
	void packFormationBuildsPackLaneWithEmptyLeaderStateAndSharedPreyTarget() {
		LeaderSystem system = system();
		EntityRef a = wolfRef(1);
		EntityRef b = wolfRef(2);
		EntityRef cowRef = ref(4, EntityKind.PASSIVE_MOB);
		List<PackStabilityPolicy.MemberObservation> observations = List.of(member(a, 0, 0.5),
				member(b, 2, 0.9));
		LeaderSystem.CoordinationResult result = resolve(system, a, observations,
				List.of(cowObs(cowRef, 3)), 100);

		assertTrue(result != null);
		assertEquals(LeaderSystem.CoordinationKind.PACK, result.kind());
		assertFalse(result.selfIsLeader());
		assertTrue(result.group().leader().isEmpty());
		assertEquals(1, result.group().organizationTier());
		assertEquals(List.of(b, a), result.group().members());
		assertTrue(result.group().directive().isEmpty());
		assertFalse(result.hasFlankSlot());

		GroupWhy why = result.why();
		assertTrue(why.leader().isEmpty());
		assertTrue(why.directive().isEmpty());
		assertTrue(why.flank().isEmpty());
		assertTrue(why.pack().isPresent());
		PackWhy packWhy = why.pack().get();
		assertEquals(b, packWhy.alpha());
		assertFalse(packWhy.selfAlpha());
		assertEquals(2, packWhy.memberCount());
		assertTrue(packWhy.target().isPresent());
		assertEquals(cowRef, packWhy.target().get().target());
		assertEquals(PackTargetReason.PREY_NEAREST, packWhy.target().get().reason());

		GroupAuthority authority = result.authority();
		assertTrue(authority.directive().isEmpty());
		assertTrue(authority.pack().isPresent());
		PackAuthority packAuthority = authority.pack().get();
		assertEquals(b, packAuthority.alpha());
		assertEquals(Optional.of(cowRef), packAuthority.target().map(PackTargetAuthority::target));

		// Pack-only members never receive leader/roster/flank state.
		assertTrue(system.assignment(a).isEmpty());
		assertTrue(system.roster(b).isEmpty());
		assertTrue(system.flankSlots(b).isEmpty());
		GroupWhy explained = system.explainGroup(a, 100).orElseThrow();
		assertTrue(explained.leader().isEmpty());
		assertTrue(explained.directive().isEmpty());
		assertTrue(explained.flank().isEmpty());
		assertTrue(explained.pack().isPresent());
		assertEquals(1L, system.packStateStore().packIdOf(a).orElseThrow());
	}

	@Test
	void unloadedTargetUsesFortyTickGraceThenLoses() {
		LeaderSystem system = system();
		EntityRef a = wolfRef(1);
		EntityRef b = wolfRef(2);
		EntityRef cowRef = ref(4, EntityKind.PASSIVE_MOB);
		List<PackStabilityPolicy.MemberObservation> observations = List.of(member(a, 0, 0.5),
				member(b, 2, 0.9));
		resolve(system, a, observations, List.of(cowObs(cowRef, 3)), 100);
		assertEquals(cowRef, system.packStateStore().why(a).orElseThrow().target().orElseThrow().target());

		// Target absent (resolver returns null) starts the 40-tick unavailable grace.
		resolve(system, a, observations, List.of(), 110);
		PackTargetAuthority held = system.packStateStore().why(a).orElseThrow().target().orElseThrow();
		assertEquals(cowRef, held.target());
		assertEquals(PackTargetReason.RETAINED_GRACE, held.reason());

		resolve(system, a, observations, List.of(), 149);
		assertEquals(cowRef, system.packStateStore().why(a).orElseThrow().target().orElseThrow().target());
		resolve(system, a, observations, List.of(), 150);
		assertTrue(system.packStateStore().why(a).orElseThrow().target().isEmpty());
	}

	@Test
	void preyProposalsWaitForAlphaRefreshAndDedupeAgainstIncumbent() {
		LeaderSystem system = system();
		EntityRef a = wolfRef(1);
		EntityRef b = wolfRef(2);
		EntityRef cowRef = ref(4, EntityKind.PASSIVE_MOB);
		List<PackStabilityPolicy.MemberObservation> observations = List.of(member(a, 0, 0.5),
				member(b, 2, 0.9));
		// Form with no nearby prey: no target yet, lastRefreshTick = 100.
		LeaderSystem.CoordinationResult formed = resolve(system, a, observations, List.of(), 100);
		assertTrue(formed.why().pack().orElseThrow().target().isEmpty());
		long packId = system.packStateStore().packIdOf(a).orElseThrow();
		assertEquals(0, system.packStateStore().proposalCount(packId));

		// A prey proposal recorded at 105 is not resolved until the 20-tick alpha refresh.
		system.recordPackThreatProposals(a, ORIGIN, null, List.of(cowObs(cowRef, 3)), 105,
				SmartMobsConfig.defaults());
		assertEquals(1, system.packStateStore().proposalCount(packId));
		LeaderSystem.CoordinationResult waiting = resolve(system, a, observations, List.of(), 110);
		assertTrue(waiting.why().pack().orElseThrow().target().isEmpty());
		assertEquals(1, system.packStateStore().proposalCount(packId));

		LeaderSystem.CoordinationResult refreshed = resolve(system, a, observations, List.of(), 120);
		assertEquals(cowRef, refreshed.why().pack().orElseThrow().target().orElseThrow().target());
		assertEquals(0, system.packStateStore().proposalCount(packId));

		// Already incumbent: duplicate prey proposal is dropped instead of stored.
		system.recordPackThreatProposals(a, ORIGIN, null, List.of(cowObs(cowRef, 3)), 121,
				SmartMobsConfig.defaults());
		assertEquals(0, system.packStateStore().proposalCount(packId));
	}

	@Test
	void recordDamageRefreshesAlphaAndImmediatelyRetaliatesThenInvalidateClears() {
		LeaderSystem system = system();
		EntityRef a = wolfRef(1);
		EntityRef b = wolfRef(2);
		EntityRef playerRef = ref(9, EntityKind.PLAYER);
		EntityObservation attacker = new EntityObservation(playerRef, new Vec3(5, 64, 0), player(), 1.0);
		resolve(system, a, List.of(member(a, 0, 0.5), member(b, 2, 0.9)), List.of(), 100);

		system.recordPackDamage(a, 0.2, attacker, 110);
		PackWhy afterDamage = system.packStateStore().why(a).orElseThrow();
		assertEquals(b, afterDamage.alpha());
		assertTrue(afterDamage.target().isPresent());
		assertEquals(playerRef, afterDamage.target().get().target());
		assertEquals(PackTargetReason.DIRECT_ATTACKER, afterDamage.target().get().reason());

		// Invalidating the rejected shared target clears only that pack target.
		system.invalidatePackTarget(a, playerRef, 120);
		assertTrue(system.packStateStore().why(a).orElseThrow().target().isEmpty());
		assertTrue(system.packStateStore().packIdOf(a).isPresent());
		assertEquals(2, system.packStateStore().snapshot(system.packStateStore().packIdOf(a)
				.orElseThrow()).orElseThrow().size());

		// Tamed or dead-profile attackers are not legal retaliation proposals.
		LeaderSystem illegal = system();
		EntityRef c = wolfRef(10);
		EntityRef d = wolfRef(11);
		resolve(illegal, c, List.of(member(c, 0, 0.5), member(d, 2, 0.9)), List.of(), 100);
		EntityRef tamedRef = ref(12, EntityKind.TAMED_PET);
		EntityObservation tamed = new EntityObservation(tamedRef, new Vec3(4, 64, 0), tamedWolf(), 1.0);
		assertFalse(PackTargetPolicy.canTarget(tamed, true));
		illegal.recordPackDamage(c, 0.4, tamed, 110);
		assertTrue(illegal.packStateStore().why(c).orElseThrow().target().isEmpty());
	}

	@Test
	void babyAttackerAndBabyPreyAreIgnoredByPackProposals() {
		EntityRef a = wolfRef(1);
		EntityRef b = wolfRef(2);
		List<PackStabilityPolicy.MemberObservation> observations = List.of(member(a, 0, 0.5),
				member(b, 2, 0.9));

		// Observed baby attacker submits no direct-attacker proposal or target.
		LeaderSystem attackerSystem = system();
		resolve(attackerSystem, a, observations, List.of(), 100);
		EntityRef babyAttackerRef = ref(4, EntityKind.PASSIVE_MOB);
		EntityObservation babyAttacker = new EntityObservation(babyAttackerRef,
				new Vec3(5, 64, 0), babyCow(), 1.0);
		assertFalse(PackTargetPolicy.canTarget(babyAttacker, true));
		attackerSystem.recordPackDamage(a, 0.3, babyAttacker, 110);
		assertTrue(attackerSystem.packStateStore().why(a).orElseThrow().target().isEmpty());

		// Baby prey is ignored; an adult cow is proposed even when the baby is closer.
		LeaderSystem preySystem = system();
		resolve(preySystem, a, observations, List.of(), 100);
		long packId = preySystem.packStateStore().packIdOf(a).orElseThrow();
		EntityRef cowRef = ref(6, EntityKind.PASSIVE_MOB);
		EntityRef babyPreyRef = ref(5, EntityKind.PASSIVE_MOB);
		EntityObservation babyPrey = new EntityObservation(babyPreyRef, new Vec3(1, 64, 0),
				babyCow(), 1.0);
		preySystem.recordPackThreatProposals(a, ORIGIN, null, List.of(babyPrey), 105,
				SmartMobsConfig.defaults());
		assertEquals(0, preySystem.packStateStore().proposalCount(packId));
		preySystem.recordPackThreatProposals(a, ORIGIN, null,
				List.of(babyPrey, cowObs(cowRef, 3)), 106, SmartMobsConfig.defaults());
		assertEquals(1, preySystem.packStateStore().proposalCount(packId));
		LeaderSystem.CoordinationResult refreshed = resolve(preySystem, a, observations, List.of(), 120);
		assertEquals(cowRef, refreshed.why().pack().orElseThrow().target().orElseThrow().target());
		assertEquals(0, preySystem.packStateStore().proposalCount(packId));
	}

	@Test
	void existingPackIsRefreshedInsteadOfDuplicatingAndJoinsWithinLeaveRadius() {
		LeaderSystem system = system();
		EntityRef a = wolfRef(1);
		EntityRef b = wolfRef(2);
		EntityRef c = wolfRef(3);
		resolve(system, a, List.of(member(a, 0, 0.5), member(b, 2, 0.9)), List.of(), 0);
		assertEquals(1, system.packStateStore().packCount());

		// Not due (5 < 20): observed existing pack is refreshed but c cannot join yet and no
		// duplicate pack is formed beside the existing one.
		LeaderSystem.CoordinationResult early = resolve(system, c,
				List.of(member(c, 4, 0.7), member(a, 0, 0.5), member(b, 2, 0.9)), List.of(), 5);
		assertTrue(early == null);
		assertEquals(1, system.packStateStore().packCount());
		assertTrue(system.packStateStore().packIdOf(c).isEmpty());

		// Due refresh joins c into the existing stable pack id.
		LeaderSystem.CoordinationResult joined = resolve(system, c,
				List.of(member(c, 4, 0.7), member(a, 0, 0.5), member(b, 2, 0.9)), List.of(), 20);
		assertTrue(joined != null);
		assertEquals(1L, system.packStateStore().packIdOf(c).orElseThrow());
		assertEquals(1, system.packStateStore().packCount());
		assertEquals(3, system.packStateStore().snapshot(1L).orElseThrow().size());
	}

	@Test
	void cleanupUnloadRetainsPackWithGraceWhileHardCleanupRemovesMember() {
		LeaderSystem system = system();
		EntityRef a = wolfRef(1);
		EntityRef b = wolfRef(2);
		resolve(system, a, List.of(member(a, 0, 0.5), member(b, 2, 0.9)), List.of(), 0);
		long packId = system.packStateStore().packIdOf(a).orElseThrow();

		// Unload marks the member unloaded but retains pack membership for leave grace.
		system.cleanup(a.id(), LeaderSystem.CleanupReason.UNLOAD, false);
		assertTrue(system.packStateStore().why(a).isPresent());
		system.packStateStore().refresh(30, packId, PackRefreshTrigger.PASS, List.of());
		assertTrue(system.packStateStore().why(a).isPresent());
		system.packStateStore().refresh(90, packId, PackRefreshTrigger.PASS, List.of());
		assertTrue(system.packStateStore().why(a).isEmpty());
		assertTrue(system.packStateStore().why(b).isPresent());

		// Hard cleanup removes the member and a singleton pack is removed on hard cleanup.
		LeaderSystem hard = system();
		EntityRef c = wolfRef(3);
		EntityRef d = wolfRef(4);
		resolve(hard, c, List.of(member(c, 0, 0.5), member(d, 2, 0.9)), List.of(), 0);
		hard.cleanup(d.id(), LeaderSystem.CleanupReason.DEAD, false);
		assertTrue(hard.packStateStore().why(d).isEmpty());
		assertEquals(1, hard.packStateStore().snapshot(1L).orElseThrow().size());
		assertEquals(PackStatusReason.PENDING_DISSOLVE,
				hard.packStateStore().why(c).orElseThrow().status());
		hard.cleanup(c.id(), LeaderSystem.CleanupReason.RUNTIME_CLEAR, false);
		assertTrue(hard.packStateStore().why(c).isEmpty());
		assertEquals(0, hard.packStateStore().packCount());

		system.clear();
		assertEquals(0, system.packStateStore().packCount());
		assertTrue(system.explainGroup(b, 100).isEmpty());
	}
}
