package dev.zbvirus.smartmobs.core.group;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.LeaderAssignmentReason;
import org.junit.jupiter.api.Test;

class LeaderAssignmentPolicyTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final EntityRef SELF = ref(1);
	private static final EntityRef LEADER_A = ref(2);
	private static final EntityRef LEADER_B = ref(3);
	private static final EntityRef LEADER_C = ref(4);
	private static final Vec3 ORIGIN = new Vec3(0, 64, 0);

	private static EntityRef ref(int id) {
		return new EntityRef(new UUID(0L, id), EntityKind.HOSTILE_MOB);
	}

	private static LeaderAssignmentPolicy.Option option(EntityRef leader, Vec3 position, int tier,
			double radius) {
		return new LeaderAssignmentPolicy.Option(
				new LeaderCandidate(leader, OVERWORLD, position), tier, radius);
	}

	@Test
	void structuralLeaderAlwaysSelfAssignsAndNeverBecomesFollower() {
		LeaderAssignmentPolicy.Decision decision = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 100, Optional.empty(), true, 1, false,
				List.of(option(LEADER_A, new Vec3(1, 64, 0), 1, 32.0)));
		assertEquals(LeaderAssignmentReason.SELF, decision.reason());
		assertTrue(decision.changed());
		assertEquals(SELF, decision.incumbent().orElseThrow().leader());
		assertEquals(1, decision.incumbent().orElseThrow().tier());

		LeaderAssignmentPolicy.Incumbent existing = new LeaderAssignmentPolicy.Incumbent(SELF, 50, -1, 1);
		LeaderAssignmentPolicy.Decision retained = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 100, Optional.of(existing), true, 1, false, List.of());
		assertEquals(LeaderAssignmentReason.SELF, retained.reason());
		assertFalse(retained.changed());
		assertEquals(existing, retained.incumbent().orElseThrow());
		assertEquals(Optional.of(existing), LeaderAssignmentPolicy.selfAssign(SELF, 50, 1).incumbent());
	}

	@Test
	void initialAssignmentChoosesNearestWithinRadiusThenLowerUuid() {
		LeaderAssignmentPolicy.Decision nearest = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 100, Optional.empty(), false, 1, false,
				List.of(option(LEADER_A, new Vec3(10, 64, 0), 1, 32.0),
						option(LEADER_B, new Vec3(5, 64, 0), 2, 40.0),
						option(LEADER_C, new Vec3(100, 64, 0), 1, 32.0)));
		assertEquals(LeaderAssignmentReason.INITIAL, nearest.reason());
		assertTrue(nearest.changed());
		assertEquals(LEADER_B, nearest.incumbent().orElseThrow().leader());
		assertEquals(2, nearest.incumbent().orElseThrow().tier());
		assertEquals(100, nearest.incumbent().orElseThrow().sinceTick());

		LeaderAssignmentPolicy.Decision tie = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 100, Optional.empty(), false, 1, false,
				List.of(option(LEADER_B, new Vec3(4, 64, 0), 1, 32.0),
						option(LEADER_A, new Vec3(-4, 64, 0), 1, 32.0)));
		assertEquals(LEADER_A, tie.incumbent().orElseThrow().leader());

		LeaderAssignmentPolicy.Decision outOfRadius = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 100, Optional.empty(), false, 1, false,
				List.of(option(LEADER_A, new Vec3(40, 64, 0), 1, 32.0)));
		assertEquals(LeaderAssignmentReason.NONE, outOfRadius.reason());
		assertTrue(outOfRadius.incumbent().isEmpty());
		assertFalse(outOfRadius.changed());
	}

	@Test
	void incumbentRetainedThroughTenureThenSwitchesOnlyWithTwentyPercentMargin() {
		LeaderAssignmentPolicy.Incumbent incumbent = new LeaderAssignmentPolicy.Incumbent(LEADER_A, 100, -1, 1);
		List<LeaderAssignmentPolicy.Option> options = List.of(
				option(LEADER_A, new Vec3(5, 64, 0), 1, 32.0),
				option(LEADER_B, new Vec3(3, 64, 0), 1, 32.0));

		LeaderAssignmentPolicy.Decision early = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 119, Optional.of(incumbent), false, 1, false, options);
		assertEquals(LeaderAssignmentReason.RETAINED, early.reason());
		assertFalse(early.changed());
		assertEquals(LEADER_A, early.incumbent().orElseThrow().leader());

		LeaderAssignmentPolicy.Decision borderline = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 120, Optional.of(incumbent), false, 1, false,
				List.of(option(LEADER_A, new Vec3(5, 64, 0), 1, 32.0),
						option(LEADER_B, new Vec3(4.1, 64, 0), 1, 32.0)));
		assertEquals(LeaderAssignmentReason.RETAINED, borderline.reason());

		LeaderAssignmentPolicy.Decision switched = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 120, Optional.of(incumbent), false, 1, false, options);
		assertEquals(LeaderAssignmentReason.SWITCHED, switched.reason());
		assertTrue(switched.changed());
		assertEquals(LEADER_B, switched.incumbent().orElseThrow().leader());
		assertEquals(120, switched.incumbent().orElseThrow().sinceTick());
	}

	@Test
	void tierOrRadiusChangeDoesNotSwitchValidIncumbent() {
		LeaderAssignmentPolicy.Incumbent incumbent = new LeaderAssignmentPolicy.Incumbent(LEADER_A, 100, -1, 1);
		LeaderAssignmentPolicy.Decision decision = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 115, Optional.of(incumbent), false, 1, false,
				List.of(option(LEADER_A, new Vec3(10, 64, 0), 3, 48.0),
						option(LEADER_B, new Vec3(1, 64, 0), 1, 32.0)));
		assertEquals(LeaderAssignmentReason.RETAINED, decision.reason());
		assertEquals(LEADER_A, decision.incumbent().orElseThrow().leader());
		assertEquals(3, decision.incumbent().orElseThrow().tier());
		assertTrue(decision.changed());
	}

	@Test
	void outOfRangeGraceClearsWhenValidAgainAndReassignsAfterFortyTicks() {
		LeaderAssignmentPolicy.Incumbent incumbent = new LeaderAssignmentPolicy.Incumbent(LEADER_A, 0, -1, 1);
		List<LeaderAssignmentPolicy.Option> options = List.of(
				option(LEADER_A, new Vec3(40, 64, 0), 1, 32.0),
				option(LEADER_B, new Vec3(5, 64, 0), 1, 32.0));

		LeaderAssignmentPolicy.Decision grace = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 100, Optional.of(incumbent), false, 1, false, options);
		assertEquals(LeaderAssignmentReason.OUT_OF_RANGE_GRACE, grace.reason());
		assertTrue(grace.changed());
		assertEquals(LEADER_A, grace.incumbent().orElseThrow().leader());
		assertEquals(100, grace.incumbent().orElseThrow().invalidSinceTick());

		LeaderAssignmentPolicy.Decision stillGrace = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 139, grace.incumbent(), false, 1, false, options);
		assertEquals(LeaderAssignmentReason.OUT_OF_RANGE_GRACE, stillGrace.reason());
		assertFalse(stillGrace.changed());

		LeaderAssignmentPolicy.Decision cleared = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 120, grace.incumbent(), false, 1, false,
				List.of(option(LEADER_A, new Vec3(10, 64, 0), 1, 32.0)));
		assertEquals(LeaderAssignmentReason.RETAINED, cleared.reason());
		assertEquals(-1, cleared.incumbent().orElseThrow().invalidSinceTick());
		assertTrue(cleared.changed());

		LeaderAssignmentPolicy.Decision expired = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 140, grace.incumbent(), false, 1, false, options);
		assertEquals(LeaderAssignmentReason.SWITCHED, expired.reason());
		assertEquals(LEADER_B, expired.incumbent().orElseThrow().leader());
		assertTrue(expired.changed());
	}

	@Test
	void unloadedGraceThenLostWhenNoReplacement() {
		LeaderAssignmentPolicy.Incumbent incumbent = new LeaderAssignmentPolicy.Incumbent(LEADER_A, 0, -1, 1);
		LeaderAssignmentPolicy.Decision grace = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 50, Optional.of(incumbent), false, 1, false, List.of());
		assertEquals(LeaderAssignmentReason.UNLOADED_GRACE, grace.reason());
		assertEquals(50, grace.incumbent().orElseThrow().invalidSinceTick());

		LeaderAssignmentPolicy.Decision lost = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 90, grace.incumbent(), false, 1, false, List.of());
		assertEquals(LeaderAssignmentReason.LOST, lost.reason());
		assertTrue(lost.incumbent().isEmpty());
		assertTrue(lost.changed());
	}

	@Test
	void hardClearBypassesGraceImmediately() {
		LeaderAssignmentPolicy.Incumbent incumbent = new LeaderAssignmentPolicy.Incumbent(LEADER_A, 0, -1, 1);
		LeaderAssignmentPolicy.Decision immediate = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 50, Optional.of(incumbent), false, 1, true,
				List.of(option(LEADER_B, new Vec3(5, 64, 0), 1, 32.0)));
		assertEquals(LeaderAssignmentReason.SWITCHED, immediate.reason());
		assertEquals(LEADER_B, immediate.incumbent().orElseThrow().leader());
		assertTrue(immediate.changed());

		LeaderAssignmentPolicy.Decision demotedLeader = LeaderAssignmentPolicy.reconcile(SELF, ORIGIN,
				OVERWORLD, 50, Optional.of(new LeaderAssignmentPolicy.Incumbent(SELF, 0, -1, 1)),
				false, 1, false, List.of());
		assertEquals(LeaderAssignmentReason.LOST, demotedLeader.reason());
		assertTrue(demotedLeader.incumbent().isEmpty());
	}
}
