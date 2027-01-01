package dev.zbvirus.smartmobs.core.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.PackWhy;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.PackAlphaReason;
import dev.zbvirus.smartmobs.core.explain.PackStatusReason;
import dev.zbvirus.smartmobs.core.explain.PackTargetReason;
import org.junit.jupiter.api.Test;

class PackStateStoreTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final String WOLF = "minecraft:wolf";
	private static final Vec3 ORIGIN = new Vec3(0, 64, 0);

	private static EntityRef ref(int id) {
		return new EntityRef(new UUID(0L, id), EntityKind.PASSIVE_MOB);
	}

	private static ResolvedProfile wolf() {
		MobProfile base = new MobProfile(WOLF, MobCategory.ANIMAL,
				Set.of(MobCapability.PACK_HUNTER, MobCapability.TAMEABLE), 0.3, 8.0);
		return new ResolvedProfile(base, false, null, false, false, false, false, true);
	}

	private static PackStabilityPolicy.MemberObservation obs(EntityRef entity, double x, double health) {
		return new PackStabilityPolicy.MemberObservation(entity, new Vec3(x, 64, 0), health, wolf(),
				OVERWORLD, true);
	}

	@Test
	void storeAssignsMonotonicIdsAndKeepsPackIdStableAcrossAlphaChange() {
		PackStateStore store = new PackStateStore();
		EntityRef a = ref(1);
		EntityRef b = ref(2);
		EntityRef c = ref(3);
		Optional<PackStabilityPolicy.PackIncumbent> first = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(a, 0, 0.5), obs(b, 2, 0.9), obs(c, 3, 0.9)));
		assertEquals(1, first.orElseThrow().packId());
		assertEquals(b, first.orElseThrow().alpha());

		EntityRef d = ref(10);
		EntityRef e = ref(11);
		Optional<PackStabilityPolicy.PackIncumbent> second = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(d, 0, 0.6), obs(e, 2, 0.7)));
		assertEquals(2, second.orElseThrow().packId());
		assertEquals(2, store.packCount());
		assertEquals(Optional.of(1L), store.packIdOf(a));
		assertEquals(Optional.of(2L), store.packIdOf(d));

		PackWhy initialWhy = store.why(b).orElseThrow();
		assertEquals(PackAlphaReason.INITIAL, initialWhy.alphaReason());
		assertEquals(PackStatusReason.FORMED, initialWhy.status());
		assertTrue(initialWhy.selfAlpha());
		assertEquals(3, initialWhy.memberCount());

		store.recordDamage(b, 40, 0.2);
		Optional<PackStabilityPolicy.PackIncumbent> refreshed = store.refresh(40, 1,
				PackRefreshTrigger.HEALTH_CHANGED, List.of());
		assertTrue(refreshed.isPresent());
		assertEquals(1, refreshed.get().packId());
		assertEquals(c, refreshed.get().alpha());
		assertEquals(40, refreshed.get().alphaSinceTick());
		PackWhy changedWhy = store.why(c).orElseThrow();
		assertEquals(PackAlphaReason.CHANGED_HEALTH, changedWhy.alphaReason());
		assertEquals(PackStatusReason.ACTIVE, changedWhy.status());
		assertTrue(changedWhy.selfAlpha());
		assertTrue(store.why(b).orElseThrow().selfAlpha() == false);
	}

	@Test
	void unloadAlphaHoldsGraceThenReplacesAlpha() {
		PackStateStore store = new PackStateStore();
		EntityRef alpha = ref(1);
		EntityRef follower = ref(2);
		long packId = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(alpha, 0, 0.8), obs(follower, 2, 0.6))).orElseThrow().packId();

		store.recordUnload(alpha, 100);
		store.refresh(100, packId, PackRefreshTrigger.DAMAGE, List.of());
		assertEquals(alpha, store.snapshot(packId).orElseThrow().alpha());
		assertEquals(PackAlphaReason.HELD_GRACE, store.why(alpha).orElseThrow().alphaReason());

		store.refresh(139, packId, PackRefreshTrigger.DAMAGE, List.of());
		assertEquals(alpha, store.snapshot(packId).orElseThrow().alpha());

		store.refresh(140, packId, PackRefreshTrigger.DAMAGE, List.of());
		assertEquals(follower, store.snapshot(packId).orElseThrow().alpha());
		assertEquals(PackAlphaReason.CHANGED_ALPHA_LOST, store.why(follower).orElseThrow().alphaReason());
		assertEquals(140, store.snapshot(packId).orElseThrow().alphaSinceTick());
	}

	@Test
	void outOfRangeAlphaGraceExpiryReplacesAlphaWithoutDissolvingPack() {
		PackStateStore store = new PackStateStore();
		EntityRef alpha = ref(1);
		EntityRef follower = ref(2);
		long packId = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(alpha, 0, 0.8), obs(follower, 2, 0.6))).orElseThrow().packId();

		List<PackStabilityPolicy.MemberObservation> strayed = List.of(obs(alpha, 100, 0.8),
				obs(follower, 2, 0.6));
		store.refresh(50, packId, PackRefreshTrigger.DAMAGE, strayed);
		assertEquals(alpha, store.snapshot(packId).orElseThrow().alpha());
		assertEquals(PackAlphaReason.HELD_GRACE, store.why(alpha).orElseThrow().alphaReason());

		store.refresh(89, packId, PackRefreshTrigger.DAMAGE, strayed);
		assertEquals(alpha, store.snapshot(packId).orElseThrow().alpha());

		Optional<PackStabilityPolicy.PackIncumbent> replaced = store.refresh(90, packId,
				PackRefreshTrigger.DAMAGE, strayed);
		assertTrue(replaced.isPresent());
		assertEquals(follower, replaced.get().alpha());
		assertEquals(90, replaced.get().alphaSinceTick());
		assertEquals(PackAlphaReason.CHANGED_ALPHA_LOST,
				store.why(follower).orElseThrow().alphaReason());
		assertEquals(PackStatusReason.ACTIVE, store.why(follower).orElseThrow().status());
	}

	@Test
	void unloadFollowerStartsLeaveGraceThenDissolvesPackAndPruneRemovesIt() {
		PackStateStore store = new PackStateStore();
		EntityRef alpha = ref(1);
		EntityRef follower = ref(2);
		long packId = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(alpha, 0, 0.8), obs(follower, 2, 0.6))).orElseThrow().packId();

		store.recordUnload(follower, 100);
		store.refresh(100, packId, PackRefreshTrigger.DAMAGE, List.of());
		assertTrue(store.why(follower).isPresent());
		assertEquals(2, store.snapshot(packId).orElseThrow().size());

		store.refresh(159, packId, PackRefreshTrigger.DAMAGE, List.of());
		assertTrue(store.why(follower).isPresent());

		store.refresh(160, packId, PackRefreshTrigger.DAMAGE, List.of());
		assertTrue(store.why(follower).isEmpty());
		PackWhy alphaWhy = store.why(alpha).orElseThrow();
		assertEquals(PackStatusReason.PENDING_DISSOLVE, alphaWhy.status());
		assertEquals(1, alphaWhy.memberCount());
		assertEquals(1, store.trackedMembers());

		store.pruneDissolves(220);
		assertTrue(store.why(alpha).isEmpty());
		assertEquals(0, store.packCount());
	}

	@Test
	void removeMemberReplacesAlphaAndTracksPendingDissolve() {
		PackStateStore store = new PackStateStore();
		EntityRef alpha = ref(1);
		EntityRef low = ref(2);
		EntityRef high = ref(3);
		long packId = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(alpha, 0, 0.8), obs(low, 2, 0.5), obs(high, 3, 0.9)))
				.orElseThrow().packId();
		assertEquals(high, store.snapshot(packId).orElseThrow().alpha());

		store.removeMember(high, 10);
		PackStabilityPolicy.PackIncumbent replaced = store.snapshot(packId).orElseThrow();
		assertEquals(alpha, replaced.alpha());
		assertEquals(10, replaced.alphaSinceTick());
		assertEquals(PackAlphaReason.CHANGED_ALPHA_LOST, store.why(alpha).orElseThrow().alphaReason());
		assertTrue(store.packIdOf(high).isEmpty());

		store.removeMember(low, 20);
		// high was alpha at formation; after removing alpha the remaining were alpha + low,
		// then low removal leaves a singleton pending dissolve.
		assertEquals(PackStatusReason.PENDING_DISSOLVE, store.why(alpha).orElseThrow().status());

		store.removeMember(alpha, 30);
		assertEquals(0, store.packCount());
		assertTrue(store.why(alpha).isEmpty());
	}

	@Test
	void pendingDissolveRestoresWhenCandidateRejoinsBeforeGraceExpires() {
		PackStateStore store = new PackStateStore();
		EntityRef alpha = ref(1);
		EntityRef follower = ref(2);
		long packId = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(alpha, 0, 0.8), obs(follower, 2, 0.6))).orElseThrow().packId();
		store.removeMember(follower, 10);
		assertEquals(PackStatusReason.PENDING_DISSOLVE, store.why(alpha).orElseThrow().status());

		EntityRef newcomer = ref(3);
		store.refresh(20, packId, PackRefreshTrigger.PASS, List.of(obs(newcomer, 4, 0.2)));
		PackWhy why = store.why(alpha).orElseThrow();
		assertEquals(PackStatusReason.ACTIVE, why.status());
		assertEquals(2, why.memberCount());
		assertTrue(store.packIdOf(newcomer).isPresent());
	}

	@Test
	void targetProposalsAreBoundedAndPackWhyExposesTargetAuthority() {
		PackStateStore store = new PackStateStore();
		EntityRef alpha = ref(1);
		EntityRef follower = ref(2);
		long packId = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(alpha, 0, 0.8), obs(follower, 2, 0.6))).orElseThrow().packId();

		for (int i = 1; i <= 12; i++) {
			EntityRef target = ref(100 + i);
			store.addTargetProposal(packId, new PackTargetIncumbentPolicy.PackTargetProposal(target,
					new Vec3(i, 64, 0), follower, i, false, true, true));
		}
		assertEquals(PackStateStore.MAX_PACK_TARGET_PROPOSALS, store.proposalCount(packId));

		EntityRef preyTarget = ref(50);
		PackStateStore targetStore = new PackStateStore();
		long targetPackId = targetStore.formPack(0, OVERWORLD, WOLF,
				List.of(obs(alpha, 0, 0.8), obs(follower, 2, 0.6))).orElseThrow().packId();
		targetStore.addTargetProposal(targetPackId, new PackTargetIncumbentPolicy.PackTargetProposal(
				preyTarget, new Vec3(5, 64, 0), follower, 100, false, true, true));
		PackTargetIncumbentPolicy.PackTargetDecision acquired = targetStore.resolveTarget(100,
				targetPackId, true, Optional.empty());
		assertEquals(Optional.of(preyTarget), acquired.incumbent().map(c -> c.target()));
		assertEquals(0, targetStore.proposalCount(targetPackId));
		PackWhy withTarget = targetStore.why(alpha).orElseThrow();
		assertTrue(withTarget.target().isPresent());
		assertEquals(preyTarget, withTarget.target().orElseThrow().target());
		assertEquals(PackTargetReason.PREY_NEAREST, withTarget.target().orElseThrow().reason());

		EntityRef attacker = ref(60);
		PackTargetIncumbentPolicy.PackTargetDecision attacked = targetStore.reportDirectAttacker(110,
				targetPackId, new PackTargetIncumbentPolicy.PackTargetProposal(attacker,
						new Vec3(8, 64, 0), follower, 110, true, true, true),
				Optional.of(new PackTargetIncumbentPolicy.TargetObservation(preyTarget,
						new Vec3(5, 64, 0), true, false)));
		assertEquals(Optional.of(attacker), attacked.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.DIRECT_ATTACKER,
				targetStore.why(alpha).orElseThrow().target().orElseThrow().reason());

		targetStore.resolveTarget(120, targetPackId, false,
				Optional.of(new PackTargetIncumbentPolicy.TargetObservation(attacker,
						new Vec3(8, 64, 0), true, true)));
		PackWhy lost = targetStore.why(alpha).orElseThrow();
		assertTrue(lost.target().isEmpty());
		assertEquals(2, lost.memberCount());
		assertTrue(targetStore.packIdOf(alpha).isPresent());
		assertTrue(targetStore.packIdOf(follower).isPresent());
	}

	@Test
	void invalidateTargetClearsOnlyMatchingPackAndDropsItsProposals() {
		PackStateStore store = new PackStateStore();
		EntityRef alpha = ref(1);
		EntityRef follower = ref(2);
		EntityRef otherAlpha = ref(3);
		EntityRef otherFollower = ref(4);
		EntityRef rejected = ref(50);
		EntityRef kept = ref(51);

		long packId = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(alpha, 0, 0.8), obs(follower, 2, 0.6))).orElseThrow().packId();
		long otherPackId = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(otherAlpha, 10, 0.8), obs(otherFollower, 12, 0.6))).orElseThrow().packId();

		PackTargetIncumbentPolicy.PackTargetProposal rejectedProposal =
				new PackTargetIncumbentPolicy.PackTargetProposal(rejected, new Vec3(5, 64, 0),
						follower, 100, false, true, true);
		store.addTargetProposal(packId, rejectedProposal);
		store.resolveTarget(100, packId, true, Optional.empty());
		assertEquals(Optional.of(rejected), store.why(alpha).orElseThrow().target()
				.map(target -> target.target()));

		PackTargetIncumbentPolicy.PackTargetProposal keptProposal =
				new PackTargetIncumbentPolicy.PackTargetProposal(kept, new Vec3(15, 64, 0),
						otherFollower, 100, false, true, true);
		store.addTargetProposal(otherPackId, keptProposal);
		store.resolveTarget(100, otherPackId, true, Optional.empty());

		// A stale proposal for the rejected target must not survive invalidation.
		store.addTargetProposal(packId, rejectedProposal);
		assertEquals(1, store.proposalCount(packId));

		// A member-less or mismatched invalidation leaves the pack target intact.
		store.invalidateTarget(ref(999), rejected, 110);
		store.invalidateTarget(alpha, kept, 110);
		assertTrue(store.why(alpha).orElseThrow().target().isPresent());
		assertEquals(1, store.proposalCount(packId));

		int packCountBefore = store.packCount();
		int membersBefore = store.trackedMembers();
		store.invalidateTarget(alpha, rejected, 110);

		assertTrue(store.why(alpha).orElseThrow().target().isEmpty());
		assertEquals(0, store.proposalCount(packId));
		assertEquals(packCountBefore, store.packCount());
		assertEquals(membersBefore, store.trackedMembers());
		assertTrue(store.why(alpha).isPresent());
		assertTrue(store.why(follower).isPresent());

		// The unrelated pack and its target are untouched.
		assertEquals(kept, store.why(otherAlpha).orElseThrow().target()
				.orElseThrow().target());
		assertTrue(store.why(otherAlpha).orElseThrow().target().isPresent());
	}

	@Test
	void invalidateTargetKeepsStoreStateBounded() {
		PackStateStore store = new PackStateStore();
		EntityRef alpha = ref(1);
		EntityRef follower = ref(2);
		EntityRef target = ref(50);
		long packId = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(alpha, 0, 0.8), obs(follower, 2, 0.6))).orElseThrow().packId();
		for (int i = 0; i < PackStateStore.MAX_PACK_TARGET_PROPOSALS + 4; i++) {
			store.addTargetProposal(packId, new PackTargetIncumbentPolicy.PackTargetProposal(
					target, new Vec3(i, 64, 0), follower, i, false, true, true));
		}
		assertEquals(PackStateStore.MAX_PACK_TARGET_PROPOSALS, store.proposalCount(packId));

		store.invalidateTarget(alpha, target, 100);
		assertEquals(0, store.proposalCount(packId));
		assertTrue(store.packCount() <= PackStateStore.MAX_PACKS);
		assertTrue(store.trackedMembers() <= PackStateStore.MAX_PACKS
				* PackStateStore.MAX_PACK_MEMBERS);
		assertEquals(2, store.snapshot(packId).orElseThrow().size());
	}

	@Test
	void storedProposalEvictionKeepsLegalAttackerBeforeNewerPrey() {
		PackStateStore store = new PackStateStore();
		EntityRef alpha = ref(1);
		EntityRef follower = ref(2);
		long packId = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(alpha, 0, 0.8), obs(follower, 2, 0.6))).orElseThrow().packId();
		EntityRef attackerTarget = ref(60);
		for (int i = 1; i <= PackStateStore.MAX_PACK_TARGET_PROPOSALS; i++) {
			store.addTargetProposal(packId, new PackTargetIncumbentPolicy.PackTargetProposal(
					ref(100 + i), new Vec3(10 + i, 64, 0), follower, 100 + i, false, true, true));
		}
		store.addTargetProposal(packId, new PackTargetIncumbentPolicy.PackTargetProposal(
				attackerTarget, new Vec3(5, 64, 0), follower, 1, true, true, true));
		assertEquals(PackStateStore.MAX_PACK_TARGET_PROPOSALS, store.proposalCount(packId));

		PackTargetIncumbentPolicy.PackTargetDecision decision = store.resolveTarget(200, packId, true,
				Optional.empty());
		assertEquals(Optional.of(attackerTarget), decision.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.DIRECT_ATTACKER, decision.reason());
		assertTrue(decision.changed());
	}

	@Test
	void replacedProposalRefreshesSameObserverTargetWithoutExceedingBound() {
		PackStateStore store = new PackStateStore();
		EntityRef alpha = ref(1);
		EntityRef follower = ref(2);
		long packId = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(alpha, 0, 0.8), obs(follower, 2, 0.6))).orElseThrow().packId();
		EntityRef attackerTarget = ref(60);
		for (int i = 1; i <= PackStateStore.MAX_PACK_TARGET_PROPOSALS; i++) {
			store.addTargetProposal(packId, new PackTargetIncumbentPolicy.PackTargetProposal(
					ref(100 + i), new Vec3(10 + i, 64, 0), follower, 100 + i, false, true, true));
		}
		store.addTargetProposal(packId, new PackTargetIncumbentPolicy.PackTargetProposal(
				attackerTarget, new Vec3(5, 64, 0), follower, 1, true, true, true));
		store.replaceTargetProposal(packId, new PackTargetIncumbentPolicy.PackTargetProposal(
				attackerTarget, new Vec3(9, 64, 0), follower, 200, true, true, true));
		assertEquals(PackStateStore.MAX_PACK_TARGET_PROPOSALS, store.proposalCount(packId));

		PackTargetIncumbentPolicy.PackTargetDecision decision = store.resolveTarget(300, packId, true,
				Optional.empty());
		assertEquals(Optional.of(attackerTarget), decision.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.DIRECT_ATTACKER, decision.reason());
		assertEquals(new Vec3(9, 64, 0),
				decision.incumbent().orElseThrow().lastKnownPosition());
	}

	@Test
	void failedFormationAtCapacityDoesNotEvictOldestPack() {
		PackStateStore store = new PackStateStore();
		int nextMember = 2000;
		for (int pack = 0; pack < PackStateStore.MAX_PACKS; pack++) {
			EntityRef alpha = ref(nextMember++);
			EntityRef follower = ref(nextMember++);
			store.formPack(0, OVERWORLD, WOLF,
					List.of(obs(alpha, 0, 0.8), obs(follower, 2, 0.4))).orElseThrow();
		}
		assertEquals(PackStateStore.MAX_PACKS, store.packCount());
		assertTrue(store.snapshot(1L).isPresent());

		Optional<PackStabilityPolicy.PackIncumbent> failed = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(ref(9999), 0, 0.8)));
		assertTrue(failed.isEmpty());
		assertEquals(PackStateStore.MAX_PACKS, store.packCount());
		assertTrue(store.snapshot(1L).isPresent());
		assertEquals(Optional.of(1L), store.packIdOf(ref(2000)));
	}

	@Test
	void refreshDoesNotPromoteNonMemberHighHealthObservationToAlpha() {
		PackStateStore store = new PackStateStore();
		EntityRef alpha = ref(1);
		EntityRef follower = ref(2);
		EntityRef nearbyNonMember = ref(3);
		EntityRef distantNonMember = ref(4);
		long packId = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(alpha, 0, 0.8), obs(follower, 2, 0.6))).orElseThrow().packId();

		store.refresh(40, packId, PackRefreshTrigger.HEALTH_CHANGED,
				List.of(obs(alpha, 0, 0.8), obs(follower, 2, 0.6),
						obs(nearbyNonMember, 1, 1.0), obs(distantNonMember, 100, 1.0)));
		PackStabilityPolicy.PackIncumbent snapshot = store.snapshot(packId).orElseThrow();
		assertEquals(alpha, snapshot.alpha());
		assertEquals(Optional.of(packId), store.packIdOf(alpha));
		assertFalse(snapshot.members().contains(distantNonMember));
	}

	@Test
	void nearbyPacksDoNotStealMembersAcrossRefreshOrFormation() {
		PackStateStore store = new PackStateStore();
		EntityRef a1 = ref(11);
		EntityRef a2 = ref(12);
		EntityRef b1 = ref(21);
		EntityRef b2 = ref(22);
		EntityRef newcomer = ref(31);
		long packA = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(a1, 0, 0.9), obs(a2, 2, 0.5))).orElseThrow().packId();
		long packB = store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(b1, 5, 0.8), obs(b2, 7, 0.4))).orElseThrow().packId();
		assertEquals(2, store.packCount());
		assertEquals(Optional.of(packA), store.packIdOf(a1));
		assertEquals(Optional.of(packB), store.packIdOf(b1));

		// Refreshing A while observing B's high-health members must not steal or promote them.
		store.refresh(40, packA, PackRefreshTrigger.HEALTH_CHANGED,
				List.of(obs(a1, 0, 0.9), obs(a2, 2, 0.5), obs(b1, 5, 1.0), obs(b2, 7, 1.0),
						obs(newcomer, 3, 0.4)));
		PackStabilityPolicy.PackIncumbent aSnapshot = store.snapshot(packA).orElseThrow();
		assertEquals(a1, aSnapshot.alpha());
		assertFalse(aSnapshot.members().contains(b1));
		assertFalse(aSnapshot.members().contains(b2));
		assertEquals(Optional.of(packB), store.packIdOf(b1));
		assertEquals(Optional.of(packB), store.packIdOf(b2));
		PackStabilityPolicy.PackIncumbent bSnapshot = store.snapshot(packB).orElseThrow();
		assertEquals(b1, bSnapshot.alpha());
		assertTrue(bSnapshot.members().contains(b2));

		// Forming a new pack from observations already mapped to A must exclude them.
		int packsBefore = store.packCount();
		assertTrue(store.formPack(0, OVERWORLD, WOLF,
				List.of(obs(a1, 0, 0.9), obs(a2, 2, 0.5), obs(newcomer, 3, 0.4))).isEmpty());
		assertEquals(packsBefore, store.packCount());
		assertEquals(Optional.of(packA), store.packIdOf(a1));
	}

	@Test
	void storeEvictsOldestPackWhenFull() {
		PackStateStore store = new PackStateStore();
		List<Long> ids = new ArrayList<>();
		int nextMember = 1000;
		for (int pack = 0; pack < PackStateStore.MAX_PACKS + 1; pack++) {
			EntityRef alpha = ref(nextMember++);
			EntityRef follower = ref(nextMember++);
			Optional<PackStabilityPolicy.PackIncumbent> formed = store.formPack(0, OVERWORLD, WOLF,
					List.of(obs(alpha, 0, 0.8), obs(follower, 2, 0.4)));
			ids.add(formed.orElseThrow().packId());
		}
		assertEquals(PackStateStore.MAX_PACKS, store.packCount());
		assertEquals(1L, ids.get(0));
		assertEquals(PackStateStore.MAX_PACKS + 1L, ids.get(ids.size() - 1));
		assertTrue(store.snapshot(1L).isEmpty());
		assertTrue(store.snapshot(2L).isPresent());
		assertEquals(Optional.empty(), store.packIdOf(ref(1000)));
		assertEquals(Optional.empty(), store.packIdOf(ref(1001)));
		store.clear();
		assertEquals(0, store.packCount());
		assertEquals(0, store.trackedMembers());
		assertFalse(store.snapshot(2L).isPresent());
	}
}
