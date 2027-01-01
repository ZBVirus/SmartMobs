package dev.zbvirus.smartmobs.mc.leader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupWhy;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.DirectiveChangeKind;
import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;
import dev.zbvirus.smartmobs.core.explain.FlankReason;
import dev.zbvirus.smartmobs.core.group.DirectivePlanPolicy;
import dev.zbvirus.smartmobs.core.group.LeaderAssignmentPolicy;
import dev.zbvirus.smartmobs.core.group.LeaderCandidate;
import dev.zbvirus.smartmobs.core.group.RosterPolicy;
import org.junit.jupiter.api.Test;

class LeaderSystemDirectiveRosterTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final Vec3 ORIGIN = new Vec3(0, 64, 0);

	private static EntityRef ref(int id) {
		return new EntityRef(new UUID(0L, id), EntityKind.HOSTILE_MOB);
	}

	private static EntityRef targetRef(int id) {
		return new EntityRef(new UUID(0L, id), EntityKind.PLAYER);
	}

	private static LeaderSystem system() {
		return new LeaderSystem(OVERWORLD, id -> null, SmartMobsConfig.defaults());
	}

	private static LeaderAssignmentPolicy.Option option(EntityRef leader, Vec3 pos, int tier, double radius) {
		return new LeaderAssignmentPolicy.Option(new LeaderCandidate(leader, OVERWORLD, pos), tier, radius);
	}

	private static RosterPolicy.MemberInput input(EntityRef member, double x, boolean eligible,
			boolean loaded) {
		return new RosterPolicy.MemberInput(member, new Vec3(x, 64, 0), eligible, loaded, false);
	}

	private static DirectivePlanPolicy.Request focusRequest(long now, EntityRef leader, EntityRef target) {
		return new DirectivePlanPolicy.Request(now, leader, true, true,
				OrganizationProfile.forTier(1), 0.9, false,
				Optional.of(new DirectivePlanPolicy.TargetState(target, true, true)), true, List.of());
	}

	private static SenseSnapshot senses(EntityRef currentTarget, List<EntityRef> visible,
			List<ThreatFact> threats) {
		EntityObservation current = currentTarget == null ? null
				: new EntityObservation(currentTarget, new Vec3(5, 64, 0),
						new ResolvedProfile(new dev.zbvirus.smartmobs.core.api.MobProfile("minecraft:player",
								dev.zbvirus.smartmobs.core.api.MobCategory.MONSTER, java.util.Set.of(),
								0.1, 20.0), false, null, false, false, false, false, true), 1.0);
		return new SenseSnapshot(ORIGIN, 100, threats, visible, 0.9, false, current, List.of(),
				List.of(), List.of());
	}

	private static ThreatFact threat(EntityRef target, long tick) {
		return new ThreatFact(target, new Vec3(6, 64, 0), tick, ref(99), OVERWORLD, 0.8);
	}

	@Test
	void directiveTargetClassifierHandlesLosGraceHardInvalidAndIncumbentRetention() {
		EntityRef incumbent = targetRef(20);
		EntityRef other = targetRef(21);
		EntityRef third = targetRef(22);
		Function<EntityRef, LeaderSystem.DirectiveTargetProbe> allLoaded = id ->
				new LeaderSystem.DirectiveTargetProbe(true, false);

		// Incumbent + sensed different target without LOS retains incumbent (unseen => grace).
		SenseSnapshot noLosOther = senses(null, List.of(), List.of(threat(other, 90)));
		Optional<DirectivePlanPolicy.TargetState> retained = LeaderSystem.classifyDirectiveTarget(
				incumbent, noLosOther, allLoaded);
		assertEquals(incumbent, retained.orElseThrow().target());
		assertTrue(retained.get().valid());
		assertFalse(retained.get().loaded());

		// Same incumbent is observed again through visibleEntities (LOS) => loaded renews.
		SenseSnapshot visibleIncumbent = senses(null, List.of(incumbent),
				List.of(threat(other, 90)));
		Optional<DirectivePlanPolicy.TargetState> observed = LeaderSystem.classifyDirectiveTarget(
				incumbent, visibleIncumbent, allLoaded);
		assertEquals(incumbent, observed.orElseThrow().target());
		assertTrue(observed.get().loaded());

		// Switches only to an actually observed different target.
		SenseSnapshot observedOther = senses(null, List.of(other), List.of(threat(other, 90)));
		Optional<DirectivePlanPolicy.TargetState> switched = LeaderSystem.classifyDirectiveTarget(
				incumbent, observedOther, allLoaded);
		assertEquals(other, switched.orElseThrow().target());
		assertTrue(switched.get().loaded());

		// Loaded hard-invalid target loses immediately.
		Optional<DirectivePlanPolicy.TargetState> hardInvalid = LeaderSystem.classifyDirectiveTarget(
				incumbent, visibleIncumbent, id -> new LeaderSystem.DirectiveTargetProbe(true, true));
		assertFalse(hardInvalid.orElseThrow().valid());

		// Unloaded/missing entity keeps valid=true, loaded=false for the 40-tick grace.
		Optional<DirectivePlanPolicy.TargetState> unloaded = LeaderSystem.classifyDirectiveTarget(
				incumbent, visibleIncumbent, id -> new LeaderSystem.DirectiveTargetProbe(false, false));
		assertTrue(unloaded.orElseThrow().valid());
		assertFalse(unloaded.get().loaded());

		// New target acquisition without incumbent preserves existing loaded/unloaded behavior.
		SenseSnapshot newTargetSenses = senses(other, List.of(other), List.of());
		Optional<DirectivePlanPolicy.TargetState> fresh = LeaderSystem.classifyDirectiveTarget(
				null, newTargetSenses, allLoaded);
		assertEquals(other, fresh.orElseThrow().target());
		assertTrue(fresh.get().loaded());
		Optional<DirectivePlanPolicy.TargetState> freshMissing = LeaderSystem.classifyDirectiveTarget(
				null, newTargetSenses, id -> new LeaderSystem.DirectiveTargetProbe(false, false));
		assertTrue(freshMissing.orElseThrow().valid());
		assertFalse(freshMissing.get().loaded());
		assertTrue(LeaderSystem.classifyDirectiveTarget(null,
				senses(null, List.of(), List.of()), allLoaded).isEmpty());

		// Dead/removal classification is hard invalid for a loaded third target.
		assertFalse(LeaderSystem.classifyDirectiveTarget(null, senses(third, List.of(third), List.of()),
				id -> new LeaderSystem.DirectiveTargetProbe(true, true)).orElseThrow().valid());
	}

	@Test
	void directiveTerminationMetadataTracksExpiryTargetLossLeaderCleanupAndClear() {
		LeaderSystem system = system();
		EntityRef leader = ref(1);
		EntityRef target = targetRef(20);
		assertTrue(system.directiveEnd(leader).isEmpty());
		system.updateDirectivePlan(leader, focusRequest(100, leader, target));
		assertTrue(system.directiveEnd(leader).isEmpty());

		DirectivePlanPolicy.Update expired = system.updateDirectivePlan(leader,
				focusRequest(421, leader, target));
		assertEquals(DirectiveChangeKind.EXPIRED, expired.changeKind());
		LeaderSystem.DirectiveEnd expiredEnd = system.directiveEnd(leader).orElseThrow();
		assertEquals(DirectiveChangeKind.EXPIRED, expiredEnd.kind());
		assertEquals(DirectiveRationale.LEASE_EXPIRED, expiredEnd.rationale());
		assertEquals(1, expiredEnd.endedEpoch());
		assertEquals(421, expiredEnd.endedTick());
		assertEquals(Optional.of(DirectiveChangeKind.EXPIRED),
				system.lastDirectiveChangeKind(leader));

		// A new active plan clears stale termination metadata for runtime change lookup.
		system.updateDirectivePlan(leader, focusRequest(500, leader, target));
		assertTrue(system.directiveEnd(leader).isEmpty());
		assertTrue(system.directivePlan(leader).isPresent());

		// Target death clears and records target-loss termination with plan epoch.
		system.markDead(target, 510);
		LeaderSystem.DirectiveEnd lostEnd = system.directiveEnd(leader).orElseThrow();
		assertEquals(DirectiveChangeKind.CLEARED, lostEnd.kind());
		assertEquals(DirectiveRationale.TARGET_LOST, lostEnd.rationale());
		assertEquals(1, lostEnd.endedEpoch());
		assertEquals(510, lostEnd.endedTick());
		assertTrue(system.directivePlan(leader).isEmpty());

		// Hard leader cleanup records leader-ineligible termination even though state is gone.
		LeaderSystem cleanup = system();
		EntityRef cleanupLeader = ref(2);
		cleanup.updateDirectivePlan(cleanupLeader, focusRequest(100, cleanupLeader, targetRef(30)));
		cleanup.cleanup(cleanupLeader.id(), LeaderSystem.CleanupReason.DEAD, false);
		LeaderSystem.DirectiveEnd cleanupEnd = cleanup.directiveEnd(cleanupLeader).orElseThrow();
		assertEquals(DirectiveChangeKind.CLEARED, cleanupEnd.kind());
		assertEquals(DirectiveRationale.LEADER_INELIGIBLE, cleanupEnd.rationale());
		assertEquals(1, cleanupEnd.endedEpoch());
		assertTrue(cleanup.directivePlan(cleanupLeader).isEmpty());

		system.clear();
		assertTrue(system.directiveEnd(leader).isEmpty());
	}

	@Test
	void rosterUnseenGracePopulatesLeaderAndFlankWhyAndCarriesReleasedRosterOffRoster() {
		LeaderSystem system = system();
		EntityRef leader = ref(1);
		EntityRef member = ref(10);
		system.reconcileAssignment(member, new Vec3(5, 64, 0), false, 1, false, 100,
				List.of(option(leader, ORIGIN, 1, 32.0)));
		system.reconcileRoster(leader, ORIGIN, 1, 100, List.of(input(member, 5.0, true, true)));
		GroupWhy joined = system.explainGroup(member, 100).orElseThrow();
		assertEquals(0, joined.leader().orElseThrow().rosterGraceUntilTick());
		assertEquals(0, joined.flank().orElseThrow().graceUntilTick());

		system.reconcileRoster(leader, ORIGIN, 1, 120, List.of());
		GroupWhy unseen = system.explainGroup(member, 120).orElseThrow();
		assertTrue(unseen.leader().orElseThrow().onCommandRoster());
		assertEquals(160, unseen.leader().orElseThrow().rosterGraceUntilTick());
		assertEquals(160, unseen.leader().orElseThrow().graceUntilTick());
		assertEquals(160, unseen.flank().orElseThrow().graceUntilTick());
		assertEquals(1, unseen.flank().orElseThrow().slot());

		system.reconcileRoster(leader, ORIGIN, 1, 159, List.of());
		assertTrue(system.explainGroup(member, 159).orElseThrow().leader().orElseThrow()
				.onCommandRoster());
		system.reconcileRoster(leader, ORIGIN, 1, 160, List.of());
		GroupWhy offRoster = system.explainGroup(member, 160).orElseThrow();
		assertFalse(offRoster.leader().orElseThrow().onCommandRoster());
		assertEquals(0, offRoster.leader().orElseThrow().rosterGraceUntilTick());
		assertEquals(0, offRoster.leader().orElseThrow().graceUntilTick());
		assertTrue(offRoster.flank().isPresent());
		assertEquals(0, offRoster.flank().orElseThrow().slot());
		assertEquals(FlankReason.RELEASED_ROSTER, offRoster.flank().orElseThrow().reason());
		assertEquals(160, offRoster.flank().orElseThrow().sinceTick());
		assertEquals(0, offRoster.flank().orElseThrow().graceUntilTick());
		// Never-on-roster assigned members have no flank explanation.
		EntityRef neverRoster = ref(11);
		system.reconcileAssignment(neverRoster, new Vec3(2, 64, 0), false, 1, false, 160,
				List.of(option(leader, ORIGIN, 1, 32.0)));
		assertTrue(system.explainGroup(neverRoster, 160).orElseThrow().flank().isEmpty());
	}

	@Test
	void rosterAssignmentIsolationAndSwitchRemovePreviousLeaderStateImmediately() {
		LeaderSystem system = system();
		EntityRef leaderA = ref(1);
		EntityRef leaderB = ref(2);
		EntityRef memberA = ref(10);
		EntityRef memberB = ref(11);
		system.reconcileAssignment(memberA, new Vec3(5, 64, 0), false, 1, false, 100,
				List.of(option(leaderA, new Vec3(2, 64, 0), 1, 32.0)));
		system.reconcileAssignment(memberB, new Vec3(5, 64, 0), false, 1, false, 100,
				List.of(option(leaderB, new Vec3(8, 64, 0), 1, 32.0)));

		// Each leader sees only its own assigned member, even when both are observed.
		List<RosterPolicy.MemberInput> both = List.of(input(memberA, 5.0, true, true),
				input(memberB, 5.0, true, true));
		system.reconcileRoster(leaderA, new Vec3(2, 64, 0), 1, 100, both);
		system.reconcileRoster(leaderB, new Vec3(8, 64, 0), 1, 100, both);
		assertEquals(List.of(memberA), system.roster(leaderA).stream()
				.map(RosterPolicy.RosterMember::member).toList());
		assertEquals(List.of(memberB), system.roster(leaderB).stream()
				.map(RosterPolicy.RosterMember::member).toList());
		assertEquals(1, system.flankSlots(leaderA).size());
		assertEquals(1, system.flankSlots(leaderB).size());

		// Switched member is removed from A's roster/flank immediately and B is marked dirty.
		LeaderAssignmentPolicy.Decision switched = system.reconcileAssignment(memberA,
				new Vec3(8, 64, 0), false, 1, true, 120,
				List.of(option(leaderB, new Vec3(8, 64, 0), 1, 32.0)));
		assertEquals(leaderB, switched.incumbent().orElseThrow().leader());
		assertTrue(system.roster(leaderA).isEmpty());
		assertTrue(system.flankSlots(leaderA).isEmpty());
		assertTrue(system.flankSlots(leaderA).stream().noneMatch(s -> s.member().equals(memberA)));
		system.reconcileRoster(leaderB, new Vec3(8, 64, 0), 1, 120,
				List.of(input(memberA, 5.0, true, true), input(memberB, 5.0, true, true)));
		assertEquals(2, system.roster(leaderB).size());
		assertTrue(system.flankSlots(leaderB).stream().noneMatch(s -> s.member().equals(memberA))
				|| system.flankSlots(leaderB).size() == 1);
		assertTrue(system.roster(leaderA).isEmpty());
	}

	@Test
	void flankCapFullAndOutOfRangeLoadedImmediateBehavior() {
		LeaderSystem system = system();
		EntityRef leader = ref(1);
		EntityRef m1 = ref(10);
		EntityRef m2 = ref(11);
		for (EntityRef member : List.of(m1, m2)) {
			system.reconcileAssignment(member, new Vec3(5, 64, 0), false, 1, false, 100,
					List.of(option(leader, ORIGIN, 1, 32.0)));
		}
		system.reconcileRoster(leader, ORIGIN, 1, 100,
				List.of(input(m1, 4.0, true, true), input(m2, 6.0, true, true)));
		GroupWhy whyM1 = system.explainGroup(m1, 100).orElseThrow();
		GroupWhy whyM2 = system.explainGroup(m2, 100).orElseThrow();
		assertEquals(1, whyM1.flank().orElseThrow().slot());
		assertEquals(FlankReason.ASSIGNED, whyM1.flank().orElseThrow().reason());
		assertEquals(0, whyM2.flank().orElseThrow().slot());
		assertEquals(FlankReason.CAP_FULL, whyM2.flank().orElseThrow().reason());
		assertEquals(100, whyM2.flank().orElseThrow().sinceTick());
		// Existing cap-full since is preserved across later reconciliations.
		system.reconcileRoster(leader, ORIGIN, 1, 110,
				List.of(input(m1, 4.0, true, true), input(m2, 6.0, true, true)));
		GroupWhy whyM2Later = system.explainGroup(m2, 110).orElseThrow();
		assertEquals(FlankReason.CAP_FULL, whyM2Later.flank().orElseThrow().reason());
		assertEquals(100, whyM2Later.flank().orElseThrow().sinceTick());

		// Loaded out-of-range member leaves immediately without unseen grace.
		LeaderSystem range = system();
		EntityRef kept = ref(20);
		range.reconcileAssignment(kept, new Vec3(15, 64, 0), false, 1, false, 100,
				List.of(option(leader, ORIGIN, 1, 32.0)));
		range.reconcileRoster(leader, ORIGIN, 1, 100, List.of(input(kept, 15.0, true, true)));
		assertTrue(RosterPolicy.isMember(range.roster(leader), kept));
		range.reconcileRoster(leader, ORIGIN, 1, 101, List.of(input(kept, 20.1, true, true)));
		assertTrue(range.roster(leader).isEmpty());
		// Loaded but invalid/structural member also leaves immediately.
		EntityRef invalid = ref(21);
		range.reconcileAssignment(invalid, new Vec3(5, 64, 0), false, 1, false, 102,
				List.of(option(leader, ORIGIN, 1, 32.0)));
		range.reconcileRoster(leader, ORIGIN, 1, 102, List.of(input(invalid, 5.0, true, true)));
		assertTrue(RosterPolicy.isMember(range.roster(leader), invalid));
		range.reconcileRoster(leader, ORIGIN, 1, 103, List.of(input(invalid, 5.0, false, true)));
		assertTrue(range.roster(leader).isEmpty());
	}
}
