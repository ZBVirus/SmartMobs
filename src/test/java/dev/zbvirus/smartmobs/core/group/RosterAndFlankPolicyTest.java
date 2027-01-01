package dev.zbvirus.smartmobs.core.group;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class RosterAndFlankPolicyTest {
	private static final EntityRef LEADER = ref(100);
	private static final Vec3 ORIGIN = new Vec3(0, 64, 0);

	private static EntityRef ref(int id) {
		return new EntityRef(new UUID(0L, id), EntityKind.HOSTILE_MOB);
	}

	private static RosterPolicy.MemberInput input(EntityRef member, double x, boolean eligible,
			boolean loaded) {
		return new RosterPolicy.MemberInput(member, new Vec3(x, 64, 0), eligible, loaded, false);
	}

	@Test
	void rosterJoinsNearestWithinCommandRadiusAndFillsDeterministically() {
		EntityRef a = ref(1);
		EntityRef b = ref(2);
		EntityRef c = ref(3);
		EntityRef far = ref(4);
		RosterPolicy.RosterResult result = RosterPolicy.reconcile(LEADER, ORIGIN, 16.0, 100,
				List.of(),
				List.of(input(far, 30.0, true, true), input(b, 5.0, true, true),
						input(a, 5.0, true, true), input(c, 3.0, true, true)));
		assertEquals(3, result.members().size());
		assertEquals(c, result.members().get(0).member());
		assertEquals(a, result.members().get(1).member());
		assertEquals(b, result.members().get(2).member());
		assertEquals(List.of(c, a, b), result.joined());
		assertTrue(result.changed());
		assertTrue(RosterPolicy.isMember(result.members(), a));
		assertFalse(RosterPolicy.isMember(result.members(), far));
		assertTrue(RosterPolicy.receivesOrders(a, LEADER, LEADER, result.members()));
		assertFalse(RosterPolicy.receivesOrders(a, LEADER, ref(99), result.members()));
	}

	@Test
	void rosterRetainsWithHysteresisAndGraceButHardClearsIneligible() {
		EntityRef incumbent = ref(1);
		List<RosterPolicy.RosterMember> incumbents = List.of(
				new RosterPolicy.RosterMember(incumbent, 10, -1));

		RosterPolicy.RosterResult hysteresis = RosterPolicy.reconcile(LEADER, ORIGIN, 16.0, 100,
				incumbents, List.of(input(incumbent, 19.5, true, true)));
		assertEquals(1, hysteresis.members().size());
		assertFalse(hysteresis.changed());

		RosterPolicy.RosterResult hardClear = RosterPolicy.reconcile(LEADER, ORIGIN, 16.0, 100,
				incumbents, List.of(input(incumbent, 5.0, false, true)));
		assertTrue(hardClear.members().isEmpty());
		assertTrue(hardClear.changed());

		RosterPolicy.RosterResult unseenStart = RosterPolicy.reconcile(LEADER, ORIGIN, 16.0, 100,
				incumbents, List.of());
		assertEquals(1, unseenStart.members().size());
		assertEquals(100, unseenStart.members().get(0).unseenSinceTick());

		RosterPolicy.RosterResult unseenKept = RosterPolicy.reconcile(LEADER, ORIGIN, 16.0, 139,
				unseenStart.members(), List.of());
		assertEquals(1, unseenKept.members().size());
		assertFalse(unseenKept.changed());

		RosterPolicy.RosterResult unseenDropped = RosterPolicy.reconcile(LEADER, ORIGIN, 16.0, 140,
				unseenStart.members(), List.of());
		assertTrue(unseenDropped.members().isEmpty());

		RosterPolicy.RosterResult returned = RosterPolicy.reconcile(LEADER, ORIGIN, 16.0, 120,
				unseenStart.members(), List.of(input(incumbent, 4.0, true, true)));
		assertEquals(1, returned.members().size());
		assertEquals(-1, returned.members().get(0).unseenSinceTick());
	}

	@Test
	void rosterNeverDisplacesIncumbentsAndExcludesLeaderAndStructuralLeaders() {
		List<RosterPolicy.RosterMember> incumbents = new ArrayList<>();
		List<RosterPolicy.MemberInput> observed = new ArrayList<>();
		for (int i = 1; i <= RosterPolicy.ROSTER_MAX_MEMBERS + 2; i++) {
			EntityRef member = ref(i);
			observed.add(input(member, i, true, true));
		}
		RosterPolicy.RosterResult filled = RosterPolicy.reconcile(LEADER, ORIGIN, 16.0, 100,
				List.of(), observed);
		assertEquals(RosterPolicy.ROSTER_MAX_MEMBERS, filled.members().size());
		incumbents.addAll(filled.members());

		EntityRef newcomer = ref(1); // closer? already occupant; use fresh low-uuid entity at 0.5
		EntityRef veryClose = new EntityRef(new UUID(0L, 0L), EntityKind.HOSTILE_MOB);
		RosterPolicy.RosterResult noDisplace = RosterPolicy.reconcile(LEADER, ORIGIN, 16.0, 120,
				incumbents, List.of(input(veryClose, 0.5, true, true)));
		assertEquals(RosterPolicy.ROSTER_MAX_MEMBERS, noDisplace.members().size());
		assertFalse(noDisplace.joined().contains(veryClose));

		EntityRef structural = ref(50);
		RosterPolicy.MemberInput structuralInput = new RosterPolicy.MemberInput(structural,
				new Vec3(1, 64, 0), true, true, true);
		RosterPolicy.MemberInput leaderInput = input(LEADER, 0.0, true, true);
		RosterPolicy.RosterResult excluded = RosterPolicy.reconcile(LEADER, ORIGIN, 16.0, 100,
				List.of(), List.of(structuralInput, leaderInput));
		assertTrue(excluded.members().isEmpty());
		assertFalse(newcomer.equals(structural));
	}

	@Test
	void flankSlotsUseAscendingNumbersUuidOrderAndRetainIncumbents() {
		EntityRef u1 = ref(1);
		EntityRef u2 = ref(2);
		EntityRef u3 = ref(3);
		List<FlankSlotPolicy.FlankSlot> initial = FlankSlotPolicy.reconcile(100, 2, List.of(),
				List.of(u3, u2, u1));
		assertEquals(2, initial.size());
		assertEquals(new FlankSlotPolicy.FlankSlot(1, u1, 100), initial.get(0));
		assertEquals(new FlankSlotPolicy.FlankSlot(2, u2, 100), initial.get(1));

		List<FlankSlotPolicy.FlankSlot> incumbents = List.of(
				new FlankSlotPolicy.FlankSlot(1, u3, 10),
				new FlankSlotPolicy.FlankSlot(2, u2, 20));
		List<FlankSlotPolicy.FlankSlot> kept = FlankSlotPolicy.reconcile(110, 2, incumbents,
				List.of(u1, u2, u3));
		assertEquals(2, kept.size());
		assertEquals(new FlankSlotPolicy.FlankSlot(1, u3, 10), kept.get(0));
		assertEquals(new FlankSlotPolicy.FlankSlot(2, u2, 20), kept.get(1));

		List<FlankSlotPolicy.FlankSlot> refilled = FlankSlotPolicy.reconcile(130, 2, incumbents,
				List.of(u1, u2));
		assertEquals(new FlankSlotPolicy.FlankSlot(1, u1, 130), refilled.get(0));
		assertEquals(new FlankSlotPolicy.FlankSlot(2, u2, 20), refilled.get(1));
	}

	@Test
	void flankTierShrinkKeepsLowestOccupiedSlotsAndReleaseHelperWorks() {
		EntityRef u1 = ref(1);
		EntityRef u2 = ref(2);
		EntityRef u3 = ref(3);
		EntityRef u4 = ref(4);
		List<FlankSlotPolicy.FlankSlot> incumbents = List.of(
				new FlankSlotPolicy.FlankSlot(3, u3, 10),
				new FlankSlotPolicy.FlankSlot(1, u1, 10),
				new FlankSlotPolicy.FlankSlot(2, u2, 10));
		List<FlankSlotPolicy.FlankSlot> shrunk = FlankSlotPolicy.reconcile(100, 2, incumbents,
				List.of(u1, u2, u3, u4));
		assertEquals(2, shrunk.size());
		assertEquals(1, shrunk.get(0).slot());
		assertEquals(2, shrunk.get(1).slot());
		assertEquals(u1, shrunk.get(0).member());
		assertEquals(u2, shrunk.get(1).member());
		assertFalse(shrunk.stream().anyMatch(slot -> slot.member().equals(u3)));

		List<FlankSlotPolicy.FlankSlot> released = FlankSlotPolicy.release(incumbents, u2);
		assertEquals(2, released.size());
		assertTrue(released.stream().noneMatch(slot -> slot.member().equals(u2)));
		assertNull(shrunk.stream().filter(slot -> slot.slot() == 3).findFirst().orElse(null));
	}
}
