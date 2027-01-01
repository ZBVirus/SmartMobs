package dev.zbvirus.smartmobs.mc.leader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupWhy;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.DirectiveChangeKind;
import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;
import dev.zbvirus.smartmobs.core.explain.FlankReason;
import dev.zbvirus.smartmobs.core.explain.LeaderAssignmentReason;
import dev.zbvirus.smartmobs.core.group.DirectivePlan;
import dev.zbvirus.smartmobs.core.group.DirectivePlanPolicy;
import dev.zbvirus.smartmobs.core.group.FlankSlotPolicy;
import dev.zbvirus.smartmobs.core.group.LeaderAssignmentPolicy;
import dev.zbvirus.smartmobs.core.group.LeaderCandidate;
import dev.zbvirus.smartmobs.core.group.LeaderCluster;
import dev.zbvirus.smartmobs.core.group.RosterPolicy;
import org.junit.jupiter.api.Test;

class LeaderSystemGroupTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final Vec3 ORIGIN = new Vec3(0, 64, 0);

	private static EntityRef ref(int id) {
		return new EntityRef(new UUID(0L, id), EntityKind.HOSTILE_MOB);
	}

	private static LeaderSystem system() {
		return new LeaderSystem(OVERWORLD, id -> null, SmartMobsConfig.defaults());
	}

	private static LeaderAssignmentPolicy.Option option(EntityRef leader, Vec3 pos, int tier, double radius) {
		return new LeaderAssignmentPolicy.Option(new LeaderCandidate(leader, OVERWORLD, pos), tier, radius);
	}

	private static RosterPolicy.MemberInput input(EntityRef member, double x) {
		return new RosterPolicy.MemberInput(member, new Vec3(x, 64, 0), true, true, false);
	}

	private static DirectivePlanPolicy.Request focusRequest(long now, EntityRef leader, EntityRef target) {
		return new DirectivePlanPolicy.Request(now, leader, true, true,
				OrganizationProfile.forTier(1), 0.9, false,
				Optional.of(new DirectivePlanPolicy.TargetState(target, true, true)), true, List.of());
	}

	private static DirectivePlanPolicy.Request retreatRequest(long now, EntityRef leader) {
		return new DirectivePlanPolicy.Request(now, leader, true, true,
				OrganizationProfile.forTier(1), 0.2, false, Optional.empty(), true,
				List.of(new DestinationCandidate(new Vec3(6, 64, 0), DestinationKind.ESCAPE, 0.7)));
	}

	@Test
	void assignmentRetainsSwitchesWithMarginGraceAndHardClear() {
		LeaderSystem system = system();
		EntityRef self = ref(10);
		EntityRef leaderA = ref(1);
		EntityRef leaderB = ref(2);

		LeaderAssignmentPolicy.Decision initial = system.reconcileAssignment(self, ORIGIN, false, 1, false,
				100, List.of(option(leaderA, new Vec3(10, 64, 0), 1, 32.0),
						option(leaderB, new Vec3(5, 64, 0), 2, 40.0)));
		assertEquals(LeaderAssignmentReason.INITIAL, initial.reason());
		assertEquals(leaderB, initial.incumbent().orElseThrow().leader());
		assertEquals(2, initial.incumbent().orElseThrow().tier());
		GroupWhy why = system.explainGroup(self, 100).orElseThrow();
		assertEquals(leaderB, why.leader().orElseThrow().leader());
		assertEquals(2, why.leader().orElseThrow().tier());
		assertEquals(LeaderAssignmentReason.INITIAL, why.leader().orElseThrow().reason());
		assertEquals(100, why.leader().orElseThrow().sinceTick());
		assertEquals(0, why.leader().orElseThrow().graceUntilTick());

		// Tenure < 20 retains even against a much closer leader.
		LeaderAssignmentPolicy.Decision early = system.reconcileAssignment(self, ORIGIN, false, 1, false,
				110, List.of(option(leaderA, new Vec3(1, 64, 0), 1, 32.0),
						option(leaderB, new Vec3(5, 64, 0), 2, 40.0)));
		assertEquals(LeaderAssignmentReason.RETAINED, early.reason());
		assertEquals(leaderB, early.incumbent().orElseThrow().leader());

		// At 20 ticks tenure, 4.1 against incumbent distance 5 fails the 20% margin.
		LeaderAssignmentPolicy.Decision borderline = system.reconcileAssignment(self, ORIGIN, false,
				1, false, 120, List.of(option(leaderA, new Vec3(4.1, 64, 0), 1, 32.0),
						option(leaderB, new Vec3(5, 64, 0), 2, 40.0)));
		assertEquals(LeaderAssignmentReason.RETAINED, borderline.reason());
		assertEquals(leaderB, borderline.incumbent().orElseThrow().leader());

		LeaderAssignmentPolicy.Decision switched = system.reconcileAssignment(self, ORIGIN, false, 1,
				false, 120, List.of(option(leaderA, new Vec3(3, 64, 0), 1, 32.0),
						option(leaderB, new Vec3(5, 64, 0), 2, 40.0)));
		assertEquals(LeaderAssignmentReason.SWITCHED, switched.reason());
		assertEquals(leaderA, switched.incumbent().orElseThrow().leader());
		assertEquals(120, switched.incumbent().orElseThrow().sinceTick());

		// Out-of-range grace keeps the incumbent for 40 ticks then reassigns.
		LeaderSystem graceSystem = system();
		EntityRef graceSelf = ref(11);
		graceSystem.reconcileAssignment(graceSelf, ORIGIN, false, 1, false, 0,
				List.of(option(leaderA, new Vec3(5, 64, 0), 1, 32.0)));
		LeaderAssignmentPolicy.Decision grace = graceSystem.reconcileAssignment(graceSelf, ORIGIN, false,
				1, false, 100, List.of(option(leaderA, new Vec3(40, 64, 0), 1, 32.0),
						option(leaderB, new Vec3(5, 64, 0), 1, 32.0)));
		assertEquals(LeaderAssignmentReason.OUT_OF_RANGE_GRACE, grace.reason());
		assertEquals(100, grace.incumbent().orElseThrow().invalidSinceTick());
		assertEquals(140, graceSystem.explainGroup(graceSelf, 100).orElseThrow().leader().orElseThrow()
				.graceUntilTick());
		LeaderAssignmentPolicy.Decision expired = graceSystem.reconcileAssignment(graceSelf, ORIGIN, false,
				1, false, 140, List.of(option(leaderA, new Vec3(40, 64, 0), 1, 32.0),
						option(leaderB, new Vec3(5, 64, 0), 1, 32.0)));
		assertEquals(LeaderAssignmentReason.SWITCHED, expired.reason());
		assertEquals(leaderB, expired.incumbent().orElseThrow().leader());

		// Hard invalid clears immediately and reports LOST when no option exists.
		LeaderAssignmentPolicy.Decision lost = graceSystem.reconcileAssignment(graceSelf, ORIGIN, false,
				1, true, 141, List.of());
		assertEquals(LeaderAssignmentReason.LOST, lost.reason());
		assertTrue(lost.incumbent().isEmpty());
		assertTrue(graceSystem.assignment(graceSelf).isEmpty());
	}

	@Test
	void structuralLeaderSelfAssignsAndOtherStructuralLeadersAreExcludedFromAllies() {
		LeaderSystem system = system();
		EntityRef leader = ref(1);
		EntityRef otherLeader = ref(2);
		LeaderAssignmentPolicy.Decision self = system.reconcileAssignment(leader, ORIGIN, true, 2, false,
				100, List.of(option(otherLeader, new Vec3(1, 64, 0), 1, 32.0)));
		assertEquals(LeaderAssignmentReason.SELF, self.reason());
		assertEquals(leader, self.incumbent().orElseThrow().leader());
		assertEquals(2, self.incumbent().orElseThrow().tier());
		GroupWhy why = system.explainGroup(leader, 100).orElseThrow();
		assertTrue(why.leader().orElseThrow().selfLeader());
		assertFalse(why.leader().orElseThrow().onCommandRoster());
		assertEquals(LeaderAssignmentReason.SELF, why.leader().orElseThrow().reason());
	}

	@Test
	void rosterJoinHysteresisCapIncumbentAndFlankSlots() {
		LeaderSystem system = system();
		EntityRef leader = ref(1);
		EntityRef m1 = ref(10);
		EntityRef m2 = ref(11);
		system.reconcileAssignment(m1, new Vec3(8, 64, 0), false, 1, false, 100,
				List.of(option(leader, ORIGIN, 1, 32.0)));
		system.reconcileAssignment(m2, new Vec3(12, 64, 0), false, 1, false, 100,
				List.of(option(leader, ORIGIN, 1, 32.0)));
		List<RosterPolicy.MemberInput> two = List.of(input(m1, 8.0), input(m2, 12.0));
		RosterPolicy.RosterResult joined = system.reconcileRoster(leader, ORIGIN, 1, 100, two);
		assertEquals(2, joined.members().size());
		assertEquals(List.of(m1, m2), joined.joined());
		GroupWhy whyM1 = system.explainGroup(m1, 100).orElseThrow();
		assertTrue(whyM1.leader().orElseThrow().onCommandRoster());
		assertEquals(1, whyM1.flank().orElseThrow().slot());
		assertEquals(1, whyM1.flank().orElseThrow().maxSlots());
		assertEquals(FlankReason.ASSIGNED, whyM1.flank().orElseThrow().reason());
		assertEquals(100, whyM1.flank().orElseThrow().sinceTick());

		// Within commandRadius + 4 hysteresis keeps both; flank incumbent keeps slot/since.
		RosterPolicy.RosterResult retained = system.reconcileRoster(leader, ORIGIN, 1, 110,
				List.of(input(m1, 19.5), input(m2, 12.0)));
		assertEquals(2, retained.members().size());
		assertFalse(retained.changed());
		GroupWhy retainedWhy = system.explainGroup(m1, 110).orElseThrow();
		assertEquals(1, retainedWhy.flank().orElseThrow().slot());
		assertEquals(FlankReason.RETAINED, retainedWhy.flank().orElseThrow().reason());
		assertEquals(100, retainedWhy.flank().orElseThrow().sinceTick());

		// Beyond hysteresis the member leaves roster and its flank slot.
		RosterPolicy.RosterResult left = system.reconcileRoster(leader, ORIGIN, 1, 120,
				List.of(input(m1, 21.0), input(m2, 12.0)));
		assertEquals(List.of(m2), left.members().stream().map(RosterPolicy.RosterMember::member).toList());
		assertTrue(system.flankSlots(leader).stream().allMatch(slot -> !slot.member().equals(m1)));

		// Cap preserves incumbents and fills deterministic nearest/lower-UUID order.
		LeaderSystem capSystem = system();
		List<RosterPolicy.MemberInput> many = new ArrayList<>();
		for (int i = 1; i <= RosterPolicy.ROSTER_MAX_MEMBERS + 3; i++) {
			EntityRef member = ref(100 + i);
			capSystem.reconcileAssignment(member, new Vec3(i, 64, 0), false, 1, false, 100,
					List.of(option(leader, ORIGIN, 1, 32.0)));
			many.add(input(member, i));
		}
		RosterPolicy.RosterResult capped = capSystem.reconcileRoster(leader, ORIGIN, 1, 100, many);
		assertEquals(RosterPolicy.ROSTER_MAX_MEMBERS, capped.members().size());
		List<EntityRef> incumbents = capped.members().stream().map(RosterPolicy.RosterMember::member)
				.toList();
		EntityRef newcomer = ref(999);
		capSystem.reconcileAssignment(newcomer, new Vec3(0.5, 64, 0), false, 1, false, 110,
				List.of(option(leader, ORIGIN, 1, 32.0)));
		RosterPolicy.RosterResult filled = capSystem.reconcileRoster(leader, ORIGIN, 1, 110,
				List.of(input(newcomer, 0.5)));
		assertEquals(RosterPolicy.ROSTER_MAX_MEMBERS, filled.members().size());
		for (EntityRef incumbent : incumbents) {
			assertTrue(RosterPolicy.isMember(filled.members(), incumbent));
		}
		assertFalse(RosterPolicy.isMember(filled.members(), newcomer));
	}

	@Test
	void flankTierShrinkReleasesHighestSlotAndReportsCapReason() {
		LeaderSystem system = system();
		EntityRef leader = ref(1);
		EntityRef m1 = ref(10);
		EntityRef m2 = ref(11);
		EntityRef m3 = ref(12);
		List<RosterPolicy.MemberInput> inputs = List.of(input(m1, 4.0), input(m2, 6.0), input(m3, 8.0));
		for (EntityRef member : List.of(m1, m2, m3)) {
			system.reconcileAssignment(member, new Vec3(5, 64, 0), false, 3, false, 100,
					List.of(option(leader, ORIGIN, 3, 48.0)));
		}
		system.reconcileRoster(leader, ORIGIN, 3, 100, inputs);
		assertEquals(3, system.flankSlots(leader).size());
		assertEquals(3, system.explainGroup(m3, 100).orElseThrow().flank().orElseThrow().slot());
		assertEquals(3, system.explainGroup(m3, 100).orElseThrow().flank().orElseThrow().maxSlots());

		system.reconcileRoster(leader, ORIGIN, 2, 110, inputs);
		List<FlankSlotPolicy.FlankSlot> slots = system.flankSlots(leader);
		assertEquals(2, slots.size());
		assertTrue(slots.stream().noneMatch(slot -> slot.member().equals(m3)));
		GroupWhy whyM3 = system.explainGroup(m3, 110).orElseThrow();
		assertEquals(0, whyM3.flank().orElseThrow().slot());
		assertEquals(2, whyM3.flank().orElseThrow().maxSlots());
		assertEquals(FlankReason.RELEASED_CAP, whyM3.flank().orElseThrow().reason());
		assertEquals(110, whyM3.flank().orElseThrow().sinceTick());
		// Incumbents keep their slots on tier shrink.
		assertEquals(m1, slots.get(0).member());
		assertEquals(m2, slots.get(1).member());
	}

	@Test
	void directiveRenewalVsChangeAndLazyLeaseExpiry() {
		LeaderSystem system = system();
		EntityRef leader = ref(1);
		EntityRef target = ref(20);
		DirectivePlanPolicy.Update issued = system.updateDirectivePlan(leader,
				focusRequest(100, leader, target));
		assertEquals(DirectiveChangeKind.ISSUED, issued.changeKind());
		DirectivePlan plan = system.directivePlan(leader).orElseThrow();
		assertEquals(100, plan.directive().issuedAtTick());
		assertEquals(1, plan.epoch());
		assertEquals(420, plan.leaseExpiresAtTick());
		assertEquals(100, plan.adoptedAtTick());
		assertEquals(100, plan.lastRenewedAtTick());
		assertEquals(DirectiveRationale.TARGET, plan.rationale());
		assertEquals(Optional.of(DirectiveChangeKind.ISSUED),
				system.lastDirectiveChangeKind(leader));

		DirectivePlanPolicy.Update renewed = system.updateDirectivePlan(leader,
				focusRequest(200, leader, target));
		assertEquals(DirectiveChangeKind.RENEWED, renewed.changeKind());
		DirectivePlan renewedPlan = system.directivePlan(leader).orElseThrow();
		assertEquals(100, renewedPlan.directive().issuedAtTick());
		assertEquals(1, renewedPlan.epoch());
		assertEquals(100, renewedPlan.adoptedAtTick());
		assertEquals(200, renewedPlan.lastRenewedAtTick());
		assertEquals(520, renewedPlan.leaseExpiresAtTick());
		assertEquals(DirectiveRationale.TARGET, renewedPlan.rationale());
		// Renewal never records a semantic change.
		assertEquals(Optional.of(DirectiveChangeKind.ISSUED),
				system.lastDirectiveChangeKind(leader));
		GroupWhy leaderWhy = system.explainGroup(leader, 200).orElseThrow();
		assertTrue(leaderWhy.leader().orElseThrow().selfLeader());
		assertTrue(leaderWhy.directive().isPresent());
		assertFalse(leaderWhy.directive().orElseThrow().appliesToSelf());
		assertEquals(1, leaderWhy.directive().orElseThrow().epoch());

		DirectivePlanPolicy.Update changed = system.updateDirectivePlan(leader,
				retreatRequest(210, leader));
		assertEquals(DirectiveChangeKind.CHANGED, changed.changeKind());
		DirectivePlan changedPlan = system.directivePlan(leader).orElseThrow();
		assertEquals(2, changedPlan.epoch());
		assertEquals(210, changedPlan.directive().issuedAtTick());
		assertEquals(DirectiveKind.RETREAT, changedPlan.directive().kind());
		assertEquals(new Vec3(6, 64, 0), changedPlan.directive().destination());
		assertEquals(530, changedPlan.leaseExpiresAtTick());
		assertEquals(Optional.of(DirectiveChangeKind.CHANGED),
				system.lastDirectiveChangeKind(leader));

		// Lease is 320 ticks (> max decision interval); lazy expiry clears at now > lease.
		assertTrue(system.directivePlan(leader).isPresent());
		GroupWhy expiredWhy = system.explainGroup(leader, 531).orElseThrow();
		assertTrue(expiredWhy.directive().isEmpty());
		assertTrue(system.directivePlan(leader).isEmpty());
		assertEquals(Optional.of(DirectiveChangeKind.EXPIRED),
				system.lastDirectiveChangeKind(leader));
		assertEquals(Optional.of(DirectiveRationale.LEASE_EXPIRED),
				system.lastDirectiveRationale(leader));
	}

	@Test
	void multiLeaderIsolationKeepsLeaderScopedDirectivesAndRosterAuthority() {
		LeaderSystem system = system();
		EntityRef leaderA = ref(1);
		EntityRef leaderB = ref(2);
		EntityRef follower = ref(10);
		EntityRef target = ref(20);
		system.reconcileAssignment(follower, new Vec3(5, 64, 0), false, 1, false, 100,
				List.of(option(leaderA, new Vec3(5, 64, 0), 1, 32.0),
						option(leaderB, new Vec3(30, 64, 0), 1, 32.0)));
		assertEquals(leaderA, system.assignment(follower).orElseThrow().leader());

		// Assigned to A but outside A's command roster: leader/tier visible, no directive.
		system.updateDirectivePlan(leaderA, focusRequest(100, leaderA, target));
		system.updateDirectivePlan(leaderB, retreatRequest(100, leaderB));
		GroupWhy offRoster = system.explainGroup(follower, 100).orElseThrow();
		assertEquals(leaderA, offRoster.leader().orElseThrow().leader());
		assertFalse(offRoster.leader().orElseThrow().onCommandRoster());
		assertTrue(offRoster.directive().isEmpty());
		assertTrue(offRoster.flank().isEmpty());

		// Joining A's roster grants only A's plan, never B's (leader-scoped, no alternation).
		system.reconcileRoster(leaderA, new Vec3(5, 64, 0), 1, 100, List.of(input(follower, 5.0)));
		GroupWhy onRoster = system.explainGroup(follower, 100).orElseThrow();
		assertTrue(onRoster.leader().orElseThrow().onCommandRoster());
		assertTrue(onRoster.directive().isPresent());
		assertEquals(leaderA, onRoster.directive().orElseThrow().directive().issuer());
		assertEquals(DirectiveKind.FOCUS_TARGET, onRoster.directive().orElseThrow().directive().kind());
		assertTrue(onRoster.directive().orElseThrow().appliesToSelf());
		assertEquals(1, onRoster.flank().orElseThrow().slot());
		// B's newer/different plan never overrides A's directive for A's follower.
		assertEquals(leaderA, system.explainGroup(follower, 105).orElseThrow()
				.directive().orElseThrow().directive().issuer());

		// Before switch grace B being closer does not switch the incumbent.
		LeaderAssignmentPolicy.Decision retained = system.reconcileAssignment(follower,
				ORIGIN, false, 1, false, 110,
				List.of(option(leaderA, new Vec3(5, 64, 0), 1, 32.0),
						option(leaderB, new Vec3(1, 64, 0), 1, 32.0)));
		assertEquals(LeaderAssignmentReason.RETAINED, retained.reason());
		assertEquals(leaderA, retained.incumbent().orElseThrow().leader());

		// After switch B owns the assignment; follower is not on B's roster, so no A or B order.
		LeaderAssignmentPolicy.Decision switched = system.reconcileAssignment(follower,
				ORIGIN, false, 1, false, 120,
				List.of(option(leaderA, new Vec3(5, 64, 0), 1, 32.0),
						option(leaderB, new Vec3(1, 64, 0), 1, 32.0)));
		assertEquals(LeaderAssignmentReason.SWITCHED, switched.reason());
		assertEquals(leaderB, switched.incumbent().orElseThrow().leader());
		// Switching removes the member from the previous leader's roster/flank immediately.
		assertFalse(RosterPolicy.isMember(system.roster(leaderA), follower));
		assertTrue(system.flankSlots(leaderA).isEmpty());
		assertTrue(system.roster(leaderB).isEmpty());
		GroupWhy afterSwitch = system.explainGroup(follower, 120).orElseThrow();
		assertEquals(leaderB, afterSwitch.leader().orElseThrow().leader());
		assertFalse(afterSwitch.leader().orElseThrow().onCommandRoster());
		assertTrue(afterSwitch.directive().isEmpty());
	}

	@Test
	void cleanupUnloadRetainsRosterGraceWhileHardClearAndClearResetState() {
		LeaderSystem system = system();
		EntityRef leader = ref(1);
		EntityRef member = ref(10);
		system.reconcileAssignment(member, new Vec3(5, 64, 0), false, 1, false, 100,
				List.of(option(leader, ORIGIN, 1, 32.0)));
		system.reconcileRoster(leader, ORIGIN, 1, 100, List.of(input(member, 5.0)));
		assertTrue(RosterPolicy.isMember(system.roster(leader), member));
		assertEquals(1, system.flankSlots(leader).size());

		// Unload retains roster/flank/assignment lazily; unseen grace starts on next refresh.
		system.cleanup(member.id(), LeaderSystem.CleanupReason.UNLOAD, false);
		assertTrue(RosterPolicy.isMember(system.roster(leader), member));
		assertTrue(system.assignment(member).isPresent());
		system.reconcileRoster(leader, ORIGIN, 1, 120, List.of());
		assertTrue(RosterPolicy.isMember(system.roster(leader), member));
		system.reconcileRoster(leader, ORIGIN, 1, 160, List.of());
		assertFalse(RosterPolicy.isMember(system.roster(leader), member));
		assertTrue(system.flankSlots(leader).isEmpty());
		// Leaving the roster does not end the leader assignment; the flank status carries
		// RELEASED_ROSTER while the member remains assigned off-roster.
		assertTrue(system.assignment(member).isPresent());
		GroupWhy offRosterWhy = system.explainGroup(member, 160).orElseThrow();
		assertFalse(offRosterWhy.leader().orElseThrow().onCommandRoster());
		assertEquals(FlankReason.RELEASED_ROSTER, offRosterWhy.flank().orElseThrow().reason());
		assertEquals(0, offRosterWhy.flank().orElseThrow().slot());
		assertEquals(0, offRosterWhy.flank().orElseThrow().graceUntilTick());

		// Hard clear removes assignment/roster/flank immediately.
		LeaderSystem hard = system();
		hard.reconcileAssignment(member, new Vec3(5, 64, 0), false, 1, false, 100,
				List.of(option(leader, ORIGIN, 1, 32.0)));
		hard.reconcileRoster(leader, ORIGIN, 1, 100, List.of(input(member, 5.0)));
		hard.cleanup(member.id(), LeaderSystem.CleanupReason.DEAD, false);
		assertTrue(hard.assignment(member).isEmpty());
		assertTrue(hard.roster(leader).isEmpty());
		assertTrue(hard.flankSlots(leader).isEmpty());
		assertTrue(hard.explainGroup(member, 110).isEmpty());

		// RUNTIME_CLEAR hard clears as well; clear() removes every store.
		LeaderSystem runtime = system();
		runtime.reconcileAssignment(member, new Vec3(5, 64, 0), false, 1, false, 100,
				List.of(option(leader, ORIGIN, 1, 32.0)));
		runtime.reconcileRoster(leader, ORIGIN, 1, 100, List.of(input(member, 5.0)));
		runtime.updateDirectivePlan(leader, focusRequest(100, leader, ref(20)));
		runtime.cleanup(member.id(), LeaderSystem.CleanupReason.RUNTIME_CLEAR, false);
		assertTrue(runtime.assignment(member).isEmpty());
		assertTrue(runtime.roster(leader).isEmpty());
		runtime.clear();
		assertTrue(runtime.roster(leader).isEmpty());
		assertTrue(runtime.directivePlan(leader).isEmpty());
		assertTrue(runtime.flankSlots(leader).isEmpty());
		assertTrue(runtime.explainGroup(leader, 100).isEmpty());
	}

	@Test
	void clusterCacheValidatesPositionVersionForOutsiderMovement() {
		LeaderIndex index = new LeaderIndex();
		EntityRef seed = ref(1);
		EntityRef outsider = ref(2);
		Vec3 seedPos = new Vec3(0, 64, 0);
		assertTrue(index.put(seed, seedPos, 0));
		assertTrue(index.put(outsider, new Vec3(100, 64, 0), 0));
		LeaderCluster cluster = LeaderCluster.of(OVERWORLD, List.of(seed));
		LeaderSystem.CachedCluster cached = new LeaderSystem.CachedCluster(cluster,
				Map.of(seed, seedPos), 100, index.structuralVersion(), index.positionVersion());
		assertTrue(cached.isValid(100, index));
		assertTrue(cached.isValid(119, index));
		assertFalse(cached.isValid(121, index));

		// Outsider movement not present in the cached cluster snapshot still invalidates.
		assertTrue(index.updatePosition(outsider, new Vec3(10, 64, 0), 105));
		assertFalse(cached.isValid(105, index));

		LeaderSystem.CachedCluster fresh = new LeaderSystem.CachedCluster(cluster,
				Map.of(seed, seedPos), 105, index.structuralVersion(), index.positionVersion());
		assertTrue(fresh.isValid(105, index));
		// Structural removal also invalidates.
		assertTrue(index.remove(outsider));
		assertFalse(fresh.isValid(106, index));
	}

	@Test
	void instancesKeepIndependentStateWithoutStaticLeakage() {
		LeaderSystem first = system();
		LeaderSystem second = system();
		EntityRef leader = ref(1);
		EntityRef member = ref(10);
		first.reconcileAssignment(member, new Vec3(5, 64, 0), false, 1, false, 100,
				List.of(option(leader, ORIGIN, 1, 32.0)));
		first.reconcileRoster(leader, ORIGIN, 1, 100, List.of(input(member, 5.0)));
		assertTrue(first.explainGroup(member, 100).isPresent());
		assertTrue(second.explainGroup(member, 100).isEmpty());
		assertTrue(second.roster(leader).isEmpty());
		assertTrue(second.flankSlots(leader).isEmpty());
	}
}
