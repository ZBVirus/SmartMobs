package dev.zbvirus.smartmobs.core.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.PackAlphaReason;
import dev.zbvirus.smartmobs.core.explain.PackStatusReason;
import org.junit.jupiter.api.Test;

class PackStabilityPolicyTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final String WOLF = "minecraft:wolf";
	private static final Vec3 ORIGIN = new Vec3(0, 64, 0);

	private static EntityRef ref(int id) {
		return new EntityRef(new UUID(0L, id), EntityKind.PASSIVE_MOB);
	}

	private static MobProfile wolfBase() {
		return new MobProfile(WOLF, MobCategory.ANIMAL,
				Set.of(MobCapability.PACK_HUNTER, MobCapability.TAMEABLE), 0.3, 8.0);
	}

	private static ResolvedProfile wolf() {
		return new ResolvedProfile(wolfBase(), false, null, false, false, false, false, true);
	}

	private static ResolvedProfile tamedWolf() {
		return new ResolvedProfile(wolfBase(), true, new UUID(0L, 999L), false, false, false, false, true);
	}

	private static ResolvedProfile babyWolf() {
		return new ResolvedProfile(wolfBase(), false, null, true, false, false, false, true);
	}

	private static ResolvedProfile deadWolf() {
		return new ResolvedProfile(wolfBase(), false, null, false, false, false, false, false);
	}

	private static PackStabilityPolicy.MemberObservation obs(EntityRef entity, Vec3 position,
			double health, ResolvedProfile profile, boolean loaded) {
		return new PackStabilityPolicy.MemberObservation(entity, position, health, profile,
				OVERWORLD, loaded);
	}

	private static PackStabilityPolicy.MemberObservation wolf(EntityRef entity, double x, double health) {
		return obs(entity, new Vec3(x, 64, 0), health, wolf(), true);
	}

	@Test
	void formsFromTwoEligibleLoadedWildAdultsAndExcludesTamedBaby() {
		EntityRef a = ref(1);
		EntityRef b = ref(2);
		EntityRef c = ref(3);
		EntityRef tamed = ref(4);
		EntityRef baby = ref(5);
		Optional<PackStabilityPolicy.PackIncumbent> formed = PackStabilityPolicy.form(1, 100,
				OVERWORLD, WOLF, List.of(wolf(a, 0, 0.5), wolf(b, 2, 0.9), wolf(c, 3, 0.9),
						obs(tamed, new Vec3(1, 64, 0), 1.0, tamedWolf(), true),
						obs(baby, new Vec3(1, 64, 0), 1.0, babyWolf(), true)));
		assertTrue(formed.isPresent());
		assertEquals(1, formed.get().packId());
		assertEquals(b, formed.get().alpha());
		assertEquals(100, formed.get().formedAtTick());
		assertEquals(100, formed.get().alphaSinceTick());
		assertEquals(List.of(a, c), formed.get().followers());
		assertEquals(3, formed.get().size());

		assertTrue(PackStabilityPolicy.form(1, 100, OVERWORLD, WOLF,
				List.of(wolf(a, 0, 0.5), wolf(b, 20, 0.9))).isEmpty());
		assertTrue(PackStabilityPolicy.form(1, 100, OVERWORLD, WOLF,
				List.of(wolf(a, 0, 0.5))).isEmpty());
		assertTrue(PackStabilityPolicy.shouldRefresh(20, 0, PackRefreshTrigger.PASS));
		assertFalse(PackStabilityPolicy.shouldRefresh(19, 0, PackRefreshTrigger.PASS));
		assertTrue(PackStabilityPolicy.shouldRefresh(1, 1, PackRefreshTrigger.DAMAGE));
	}

	@Test
	void packCapsAtThirtyTwoMembersAndUsesCachedObservationFields() {
		List<PackStabilityPolicy.MemberObservation> observations = new ArrayList<>();
		for (int i = 1; i <= 40; i++) {
			observations.add(obs(ref(i), new Vec3(i * 0.1, 64, 0), 1.0 - i * 0.01, wolf(), true));
		}
		PackStabilityPolicy.PackIncumbent pack = PackStabilityPolicy.form(1, 100, OVERWORLD, WOLF,
				observations).orElseThrow();
		assertEquals(PackStabilityPolicy.MAX_PACK_MEMBERS, pack.size());
		assertEquals(31, pack.followers().size());
		assertTrue(pack.alpha().equals(ref(1)));
	}

	@Test
	void membershipJoinsAtSixteenRetainsToTwentyAndLeavesAfterSixtyTickGrace() {
		EntityRef alpha = ref(1);
		EntityRef follower = ref(2);
		EntityRef joiner = ref(3);
		EntityRef tooFar = ref(4);
		PackStabilityPolicy.PackMembershipDecision joined = PackStabilityPolicy.reconcileMembership(
				100, OVERWORLD, WOLF, alpha, List.of(alpha), Map.of(), -1,
				List.of(wolf(alpha, 0, 0.8), wolf(joiner, 16.0, 0.5),
						wolf(tooFar, 16.1, 0.5)));
		assertEquals(PackStatusReason.ACTIVE, joined.status());
		assertEquals(List.of(alpha, joiner), joined.members());
		assertEquals(-1, joined.dissolveSinceTick());

		PackStabilityPolicy.PackMembershipDecision retained = PackStabilityPolicy.reconcileMembership(
				110, OVERWORLD, WOLF, alpha, List.of(alpha, follower), Map.of(), -1,
				List.of(wolf(alpha, 0, 0.8), wolf(follower, 18.0, 0.5)));
		assertEquals(List.of(alpha, follower), retained.members());
		assertTrue(retained.leaveSinceTicks().isEmpty());

		PackStabilityPolicy.PackMembershipDecision leaving = PackStabilityPolicy.reconcileMembership(
				120, OVERWORLD, WOLF, alpha, List.of(alpha, follower), retained.leaveSinceTicks(),
				-1, List.of(wolf(alpha, 0, 0.8), wolf(follower, 21.0, 0.5)));
		assertEquals(List.of(alpha, follower), leaving.members());
		assertEquals(120L, leaving.leaveSinceTicks().get(follower));

		PackStabilityPolicy.PackMembershipDecision still = PackStabilityPolicy.reconcileMembership(
				179, OVERWORLD, WOLF, alpha, leaving.members(), leaving.leaveSinceTicks(), -1,
				List.of(wolf(alpha, 0, 0.8), wolf(follower, 21.0, 0.5)));
		assertEquals(List.of(alpha, follower), still.members());
		assertEquals(120L, still.leaveSinceTicks().get(follower));

		PackStabilityPolicy.PackMembershipDecision gone = PackStabilityPolicy.reconcileMembership(
				180, OVERWORLD, WOLF, alpha, still.members(), still.leaveSinceTicks(), -1,
				List.of(wolf(alpha, 0, 0.8), wolf(follower, 21.0, 0.5)));
		assertEquals(List.of(alpha), gone.members());
		assertEquals(PackStatusReason.PENDING_DISSOLVE, gone.status());

		PackStabilityPolicy.PackMembershipDecision back = PackStabilityPolicy.reconcileMembership(
				150, OVERWORLD, WOLF, alpha, leaving.members(), leaving.leaveSinceTicks(), -1,
				List.of(wolf(alpha, 0, 0.8), wolf(follower, 10.0, 0.5)));
		assertEquals(List.of(alpha, follower), back.members());
		assertTrue(back.leaveSinceTicks().isEmpty());
	}

	@Test
	void singletonPackEntersPendingDissolveThenDissolvesOrRestores() {
		EntityRef alpha = ref(1);
		EntityRef newcomer = ref(2);
		PackStabilityPolicy.PackMembershipDecision pending = PackStabilityPolicy.reconcileMembership(
				100, OVERWORLD, WOLF, alpha, List.of(alpha), Map.of(), -1,
				List.of(wolf(alpha, 0, 0.8)));
		assertEquals(PackStatusReason.PENDING_DISSOLVE, pending.status());
		assertEquals(100, pending.dissolveSinceTick());
		assertEquals(List.of(alpha), pending.members());

		PackStabilityPolicy.PackMembershipDecision stillPending = PackStabilityPolicy.reconcileMembership(
				159, OVERWORLD, WOLF, alpha, pending.members(), pending.leaveSinceTicks(),
				pending.dissolveSinceTick(), List.of(wolf(alpha, 0, 0.8)));
		assertEquals(PackStatusReason.PENDING_DISSOLVE, stillPending.status());
		assertEquals(100, stillPending.dissolveSinceTick());

		PackStabilityPolicy.PackMembershipDecision dissolved = PackStabilityPolicy.reconcileMembership(
				160, OVERWORLD, WOLF, alpha, stillPending.members(), stillPending.leaveSinceTicks(),
				stillPending.dissolveSinceTick(), List.of(wolf(alpha, 0, 0.8)));
		assertEquals(PackStatusReason.DISSOLVED, dissolved.status());
		assertTrue(dissolved.members().isEmpty());

		PackStabilityPolicy.PackMembershipDecision restored = PackStabilityPolicy.reconcileMembership(
				130, OVERWORLD, WOLF, alpha, pending.members(), pending.leaveSinceTicks(),
				pending.dissolveSinceTick(), List.of(wolf(alpha, 0, 0.8), wolf(newcomer, 4, 0.5)));
		assertEquals(PackStatusReason.ACTIVE, restored.status());
		assertEquals(-1, restored.dissolveSinceTick());
		assertEquals(2, restored.members().size());
	}

	@Test
	void membershipNeverExceedsMaxMembers() {
		EntityRef alpha = ref(1);
		List<EntityRef> incumbents = new ArrayList<>();
		List<PackStabilityPolicy.MemberObservation> observations = new ArrayList<>();
		incumbents.add(alpha);
		observations.add(wolf(alpha, 0, 0.9));
		for (int i = 2; i <= 32; i++) {
			incumbents.add(ref(i));
			observations.add(wolf(ref(i), i * 0.1, 0.5));
		}
		for (int i = 33; i <= 40; i++) {
			observations.add(wolf(ref(i), i * 0.1, 0.5));
		}
		PackStabilityPolicy.PackMembershipDecision decision = PackStabilityPolicy.reconcileMembership(
				100, OVERWORLD, WOLF, alpha, incumbents, Map.of(), -1, observations);
		assertEquals(PackStabilityPolicy.MAX_PACK_MEMBERS, decision.members().size());
		assertEquals(31, decision.followers().size());
	}

	@Test
	void alphaRetainsForTenureThenChangesOnlyWithFifteenPercentMargin() {
		EntityRef alpha = ref(1);
		EntityRef challenger = ref(2);
		PackStabilityPolicy.PackIncumbent pack = new PackStabilityPolicy.PackIncumbent(1, OVERWORLD,
				WOLF, alpha, List.of(challenger), 0, 0, 0, -1);

		PackStabilityPolicy.PackAlphaDecision near = PackStabilityPolicy.reconcileAlpha(pack, 40, -1,
				Optional.of(wolf(alpha, 0, 0.5)), false,
				List.of(wolf(challenger, 2, 0.57)));
		assertEquals(Optional.of(alpha), near.alpha());
		assertEquals(PackAlphaReason.RETAINED_MARGIN, near.reason());
		assertFalse(near.changed());

		PackStabilityPolicy.PackAlphaDecision early = PackStabilityPolicy.reconcileAlpha(pack, 39, -1,
				Optional.of(wolf(alpha, 0, 0.5)), false,
				List.of(wolf(challenger, 2, 0.9)));
		assertEquals(Optional.of(alpha), early.alpha());
		assertEquals(PackAlphaReason.RETAINED_TENURE, early.reason());

		PackStabilityPolicy.PackAlphaDecision changed = PackStabilityPolicy.reconcileAlpha(pack, 40, -1,
				Optional.of(wolf(alpha, 0, 0.5)), false,
				List.of(wolf(challenger, 2, 0.60)));
		assertEquals(Optional.of(challenger), changed.alpha());
		assertEquals(PackAlphaReason.CHANGED_HEALTH, changed.reason());
		assertEquals(40, changed.alphaSinceTick());
		assertTrue(changed.changed());
	}

	@Test
	void alphaPromotionIgnoresNonMembersAndOutOfRangeMembers() {
		EntityRef alpha = ref(1);
		EntityRef member = ref(2);
		EntityRef farMember = ref(4);
		EntityRef nonMember = ref(3);
		PackStabilityPolicy.PackIncumbent pack = new PackStabilityPolicy.PackIncumbent(1, OVERWORLD,
				WOLF, alpha, List.of(member, farMember), 0, 0, 0, -1);

		PackStabilityPolicy.PackAlphaDecision healthy = PackStabilityPolicy.reconcileAlpha(pack, 40, -1,
				Optional.of(wolf(alpha, 0, 0.5)), false,
				List.of(wolf(member, 2, 0.6), wolf(nonMember, 1, 1.0), wolf(farMember, 100, 1.0)));
		assertEquals(Optional.of(member), healthy.alpha());
		assertEquals(PackAlphaReason.CHANGED_HEALTH, healthy.reason());
		assertTrue(healthy.changed());

		PackStabilityPolicy.PackAlphaDecision retained = PackStabilityPolicy.reconcileAlpha(pack, 40, -1,
				Optional.of(wolf(alpha, 0, 0.5)), false,
				List.of(wolf(member, 2, 0.55), wolf(nonMember, 1, 1.0), wolf(farMember, 100, 1.0)));
		assertEquals(Optional.of(alpha), retained.alpha());
		assertEquals(PackAlphaReason.RETAINED_MARGIN, retained.reason());

		PackStabilityPolicy.PackAlphaDecision lost = PackStabilityPolicy.reconcileAlpha(pack, 100, -1,
				Optional.of(wolf(alpha, 0, 0.5)), true,
				List.of(wolf(nonMember, 1, 1.0), wolf(farMember, 100, 1.0)));
		assertTrue(lost.alpha().isEmpty());
		assertEquals(PackAlphaReason.CHANGED_ALPHA_LOST, lost.reason());
	}

	@Test
	void noChallengerRetainsWithTenureReasonNotMargin() {
		EntityRef alpha = ref(1);
		EntityRef follower = ref(2);
		PackStabilityPolicy.PackIncumbent pack = new PackStabilityPolicy.PackIncumbent(1, OVERWORLD,
				WOLF, alpha, List.of(follower), 0, 0, 0, -1);
		PackStabilityPolicy.PackAlphaDecision decision = PackStabilityPolicy.reconcileAlpha(pack, 100,
				-1, Optional.of(wolf(alpha, 0, 0.5)), false, List.of());
		assertEquals(Optional.of(alpha), decision.alpha());
		assertEquals(PackAlphaReason.RETAINED_TENURE, decision.reason());
	}

	@Test
	void alphaUnavailableHoldsGraceThenReplacesAndHardInvalidationIsImmediate() {
		EntityRef alpha = ref(1);
		EntityRef challenger = ref(2);
		PackStabilityPolicy.PackIncumbent pack = new PackStabilityPolicy.PackIncumbent(1, OVERWORLD,
				WOLF, alpha, List.of(challenger), 0, 0, 0, -1);

		PackStabilityPolicy.MemberObservation unloadedAlpha = obs(alpha, ORIGIN, 0.5, wolf(), false);
		PackStabilityPolicy.PackAlphaDecision grace = PackStabilityPolicy.reconcileAlpha(pack, 100, -1,
				Optional.of(unloadedAlpha), false, List.of(wolf(challenger, 2, 0.6)));
		assertEquals(Optional.of(alpha), grace.alpha());
		assertEquals(PackAlphaReason.HELD_GRACE, grace.reason());
		assertEquals(100, grace.invalidSinceTick());

		PackStabilityPolicy.PackAlphaDecision stillGrace = PackStabilityPolicy.reconcileAlpha(pack, 139,
				grace.invalidSinceTick(), Optional.of(unloadedAlpha), false,
				List.of(wolf(challenger, 2, 0.6)));
		assertEquals(PackAlphaReason.HELD_GRACE, stillGrace.reason());
		assertEquals(Optional.of(alpha), stillGrace.alpha());

		PackStabilityPolicy.PackAlphaDecision replaced = PackStabilityPolicy.reconcileAlpha(pack, 140,
				stillGrace.invalidSinceTick(), Optional.of(unloadedAlpha), false,
				List.of(wolf(challenger, 2, 0.6)));
		assertEquals(Optional.of(challenger), replaced.alpha());
		assertEquals(PackAlphaReason.CHANGED_ALPHA_LOST, replaced.reason());
		assertTrue(replaced.changed());

		PackStabilityPolicy.PackAlphaDecision outOfRange = PackStabilityPolicy.reconcileAlpha(pack, 50, -1,
				Optional.of(wolf(alpha, 100, 0.5)), false, List.of(wolf(challenger, 2, 0.6)));
		assertEquals(PackAlphaReason.HELD_GRACE, outOfRange.reason());

		PackStabilityPolicy.PackAlphaDecision dead = PackStabilityPolicy.reconcileAlpha(pack, 1, -1,
				Optional.of(obs(alpha, ORIGIN, 0.5, deadWolf(), true)), false,
				List.of(wolf(challenger, 2, 0.6)));
		assertEquals(Optional.of(challenger), dead.alpha());
		assertEquals(PackAlphaReason.CHANGED_ALPHA_LOST, dead.reason());

		PackStabilityPolicy.PackAlphaDecision flagged = PackStabilityPolicy.reconcileAlpha(pack, 1, -1,
				Optional.of(wolf(alpha, 0, 0.5)), true, List.of(wolf(challenger, 2, 0.6)));
		assertEquals(Optional.of(challenger), flagged.alpha());
		assertEquals(PackAlphaReason.CHANGED_ALPHA_LOST, flagged.reason());
	}

	@Test
	void outOfRangeAlphaGraceExpiryPromotesLocalMember() {
		EntityRef alpha = ref(1);
		EntityRef local = ref(2);
		PackStabilityPolicy.PackIncumbent pack = new PackStabilityPolicy.PackIncumbent(1, OVERWORLD,
				WOLF, alpha, List.of(local), 0, 0, 0, -1);
		// Alpha has strayed to x=100; local member at x=2 is outside its leave radius.
		PackStabilityPolicy.PackAlphaDecision decision = PackStabilityPolicy.reconcileAlpha(pack, 90,
				50, Optional.of(wolf(alpha, 100, 0.5)), false, List.of(wolf(local, 2, 0.6)));
		assertEquals(Optional.of(local), decision.alpha());
		assertEquals(PackAlphaReason.CHANGED_ALPHA_LOST, decision.reason());
		assertEquals(90, decision.alphaSinceTick());
		assertTrue(decision.changed());
	}
}
