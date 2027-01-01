package dev.zbvirus.smartmobs.core.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.PackTargetReason;
import org.junit.jupiter.api.Test;

class PackTargetIncumbentPolicyTest {
	private static final Vec3 ORIGIN = new Vec3(0, 64, 0);
	private static final EntityRef OBSERVER_LOW = ref(1);
	private static final EntityRef OBSERVER_HIGH = ref(2);

	private static EntityRef ref(int id) {
		return new EntityRef(new UUID(0L, id), EntityKind.PLAYER);
	}

	private static PackTargetIncumbentPolicy.PackTargetProposal prey(EntityRef target, double x,
			long tick) {
		return new PackTargetIncumbentPolicy.PackTargetProposal(target, new Vec3(x, 64, 0),
				OBSERVER_LOW, tick, false, true, true);
	}

	private static PackTargetIncumbentPolicy.PackTargetProposal attacker(EntityRef target,
			EntityRef observer, double x, long tick, boolean legal) {
		return new PackTargetIncumbentPolicy.PackTargetProposal(target, new Vec3(x, 64, 0),
				observer, tick, true, legal, true);
	}

	private static PackTargetIncumbentPolicy.PackTargetIncumbent incumbent(EntityRef target,
			double x, long since, long lease) {
		return new PackTargetIncumbentPolicy.PackTargetIncumbent(target, new Vec3(x, 64, 0),
				since, lease, -1, PackTargetReason.INCUMBENT_RETAINED);
	}

	private static PackTargetIncumbentPolicy.TargetObservation observation(EntityRef target,
			double x, boolean loaded, boolean hardInvalid) {
		return new PackTargetIncumbentPolicy.TargetObservation(target, new Vec3(x, 64, 0), loaded,
				hardInvalid);
	}

	@Test
	void directAttackerOverridesImmediatelyWithNewestThenLowerObserverAndTarget() {
		EntityRef preyTarget = ref(10);
		EntityRef attackA = ref(20);
		EntityRef attackB = ref(21);
		EntityRef attackC = ref(22);
		PackTargetIncumbentPolicy.PackTargetIncumbent current = incumbent(preyTarget, 5, 0, 400);

		PackTargetIncumbentPolicy.PackTargetDecision direct = PackTargetIncumbentPolicy.resolve(100,
				false, ORIGIN, Optional.of(current), Optional.empty(),
				List.of(attacker(attackA, OBSERVER_HIGH, 2, 100, true)));
		assertEquals(Optional.of(attackA), direct.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.DIRECT_ATTACKER, direct.reason());
		assertTrue(direct.changed());
		assertEquals(100, direct.incumbent().orElseThrow().sinceTick());
		assertEquals(420, direct.incumbent().orElseThrow().leaseExpiresAtTick());

		PackTargetIncumbentPolicy.PackTargetIncumbent firstAttacker = direct.incumbent().orElseThrow();
		PackTargetIncumbentPolicy.PackTargetDecision newer = PackTargetIncumbentPolicy.resolve(110,
				false, ORIGIN, Optional.of(firstAttacker), Optional.empty(),
				List.of(attacker(attackB, OBSERVER_LOW, 3, 110, true)));
		assertEquals(Optional.of(attackB), newer.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.NEWER_ATTACKER, newer.reason());
		assertTrue(newer.changed());

		PackTargetIncumbentPolicy.PackTargetDecision tie = PackTargetIncumbentPolicy.resolve(120,
				false, ORIGIN, Optional.empty(), Optional.empty(),
				List.of(attacker(attackB, OBSERVER_HIGH, 4, 120, true),
						attacker(attackC, OBSERVER_LOW, 9, 120, true)));
		assertEquals(Optional.of(attackC), tie.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.DIRECT_ATTACKER, tie.reason());

		PackTargetIncumbentPolicy.PackTargetDecision illegalIgnored = PackTargetIncumbentPolicy.resolve(
				120, true, ORIGIN, Optional.empty(), Optional.empty(),
				List.of(attacker(attackB, OBSERVER_LOW, 1, 120, false),
						prey(preyTarget, 5, 120)));
		assertEquals(Optional.of(preyTarget), illegalIgnored.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.PREY_NEAREST, illegalIgnored.reason());
	}

	@Test
	void preyAcquisitionChoosesNearestThenLowerUuid() {
		EntityRef far = ref(11);
		EntityRef nearLow = ref(12);
		EntityRef nearHigh = ref(13);
		PackTargetIncumbentPolicy.PackTargetDecision decision = PackTargetIncumbentPolicy.resolve(100,
				true, ORIGIN, Optional.empty(), Optional.empty(),
				List.of(prey(far, 5, 100), prey(nearHigh, 3, 100), prey(nearLow, 3, 100)));
		assertEquals(Optional.of(nearLow), decision.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.PREY_NEAREST, decision.reason());
		assertTrue(decision.changed());

		PackTargetIncumbentPolicy.PackTargetDecision noRefresh = PackTargetIncumbentPolicy.resolve(100,
				false, ORIGIN, Optional.empty(), Optional.empty(), List.of(prey(far, 5, 100)));
		assertTrue(noRefresh.incumbent().isEmpty());
		assertEquals(PackTargetReason.NONE, noRefresh.reason());
		assertFalse(noRefresh.changed());
	}

	@Test
	void incumbentPreyRequiresSwitchGraceAndTwentyPercentCloserMargin() {
		EntityRef currentTarget = ref(10);
		EntityRef challenger = ref(20);
		PackTargetIncumbentPolicy.PackTargetIncumbent current = incumbent(currentTarget, 10, 100, 500);

		PackTargetIncumbentPolicy.PackTargetDecision grace = PackTargetIncumbentPolicy.resolve(110,
				true, ORIGIN, Optional.of(current), Optional.of(observation(currentTarget, 10, true, false)),
				List.of(prey(challenger, 1, 110)));
		assertEquals(Optional.of(currentTarget), grace.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.INCUMBENT_RETAINED, grace.reason());
		assertFalse(grace.changed());

		PackTargetIncumbentPolicy.PackTargetDecision margin = PackTargetIncumbentPolicy.resolve(120,
				true, ORIGIN, Optional.of(current), Optional.of(observation(currentTarget, 10, true, false)),
				List.of(prey(challenger, 8.1, 120)));
		assertEquals(Optional.of(currentTarget), margin.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.RETAINED_MARGIN, margin.reason());

		PackTargetIncumbentPolicy.PackTargetDecision switched = PackTargetIncumbentPolicy.resolve(120,
				true, ORIGIN, Optional.of(current), Optional.of(observation(currentTarget, 10, true, false)),
				List.of(prey(challenger, 8, 120)));
		assertEquals(Optional.of(challenger), switched.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.PREY_NEAREST, switched.reason());
		assertTrue(switched.changed());
		assertEquals(120, switched.incumbent().orElseThrow().sinceTick());
	}

	@Test
	void unloadedGraceIsImmutableAndHardInvalidOrLeaseLossClears() {
		EntityRef target = ref(10);
		EntityRef challenger = ref(20);
		PackTargetIncumbentPolicy.PackTargetIncumbent current = incumbent(target, 10, 100, 500);

		PackTargetIncumbentPolicy.PackTargetDecision held = PackTargetIncumbentPolicy.resolve(200,
				true, ORIGIN, Optional.of(current), Optional.of(observation(target, 10, false, false)),
				List.of(prey(challenger, 1, 200)));
		assertEquals(Optional.of(target), held.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.RETAINED_GRACE, held.reason());
		assertEquals(200, held.incumbent().orElseThrow().unavailableSinceTick());
		assertEquals(100, held.incumbent().orElseThrow().sinceTick());
		assertFalse(held.changed());

		PackTargetIncumbentPolicy.PackTargetDecision still = PackTargetIncumbentPolicy.resolve(239,
				true, ORIGIN, Optional.of(held.incumbent().orElseThrow()),
				Optional.of(observation(target, 10, false, false)), List.of(prey(challenger, 1, 239)));
		assertEquals(Optional.of(target), still.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.RETAINED_GRACE, still.reason());

		PackTargetIncumbentPolicy.PackTargetDecision lost = PackTargetIncumbentPolicy.resolve(240,
				true, ORIGIN, Optional.of(held.incumbent().orElseThrow()),
				Optional.of(observation(target, 10, false, false)), List.of(prey(challenger, 1, 240)));
		assertTrue(lost.incumbent().isEmpty());
		assertEquals(PackTargetReason.LOST, lost.reason());
		assertTrue(lost.changed());

		PackTargetIncumbentPolicy.PackTargetDecision hardInvalid = PackTargetIncumbentPolicy.resolve(110,
				false, ORIGIN, Optional.of(current), Optional.of(observation(target, 10, true, true)),
				List.of());
		assertTrue(hardInvalid.incumbent().isEmpty());
		assertEquals(PackTargetReason.LOST, hardInvalid.reason());

		PackTargetIncumbentPolicy.PackTargetIncumbent shortLease = incumbent(target, 10, 0, 320);
		assertFalse(PackTargetIncumbentPolicy.resolve(320, false, ORIGIN, Optional.of(shortLease),
				Optional.empty(), List.of()).incumbent().isEmpty());
		PackTargetIncumbentPolicy.PackTargetDecision expired = PackTargetIncumbentPolicy.resolve(321,
				false, ORIGIN, Optional.of(shortLease), Optional.empty(), List.of());
		assertTrue(expired.incumbent().isEmpty());
		assertEquals(PackTargetReason.LOST, expired.reason());
		assertTrue(expired.changed());
	}

	@Test
	void activeAttackerIncumbentIsNotReplacedByCloserPreyAfterGrace() {
		EntityRef attackerTarget = ref(30);
		EntityRef preyTarget = ref(40);
		PackTargetIncumbentPolicy.PackTargetIncumbent attackerIncumbent =
				new PackTargetIncumbentPolicy.PackTargetIncumbent(attackerTarget, new Vec3(10, 64, 0),
						100, 900, -1, PackTargetReason.DIRECT_ATTACKER);

		PackTargetIncumbentPolicy.PackTargetDecision held = PackTargetIncumbentPolicy.resolve(130,
				true, ORIGIN, Optional.of(attackerIncumbent),
				Optional.of(observation(attackerTarget, 10, true, false)),
				List.of(prey(preyTarget, 1, 130)));
		assertEquals(Optional.of(attackerTarget), held.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.DIRECT_ATTACKER, held.reason());
		assertFalse(held.changed());

		PackTargetIncumbentPolicy.PackTargetDecision refreshed = PackTargetIncumbentPolicy.resolve(160,
				true, ORIGIN, held.incumbent(),
				Optional.of(observation(attackerTarget, 10, true, false)),
				List.of(prey(preyTarget, 1, 160)));
		assertEquals(Optional.of(attackerTarget), refreshed.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.DIRECT_ATTACKER, refreshed.reason());
		assertFalse(refreshed.changed());
	}

	@Test
	void expiredOrHardInvalidIncumbentStillAdoptsLegalAttackerInSameResolve() {
		EntityRef expiredTarget = ref(10);
		EntityRef attackerLease = ref(50);
		PackTargetIncumbentPolicy.PackTargetIncumbent expired = incumbent(expiredTarget, 10, 0, 320);
		PackTargetIncumbentPolicy.PackTargetDecision onLeaseExpiry = PackTargetIncumbentPolicy.resolve(
				321, false, ORIGIN, Optional.of(expired), Optional.empty(),
				List.of(attacker(attackerLease, OBSERVER_LOW, 5, 321, true)));
		assertEquals(Optional.of(attackerLease), onLeaseExpiry.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.DIRECT_ATTACKER, onLeaseExpiry.reason());
		assertTrue(onLeaseExpiry.changed());
		assertEquals(321, onLeaseExpiry.incumbent().orElseThrow().sinceTick());

		EntityRef attackerHard = ref(51);
		PackTargetIncumbentPolicy.PackTargetIncumbent active = incumbent(expiredTarget, 10, 100, 500);
		PackTargetIncumbentPolicy.PackTargetDecision onHardInvalid = PackTargetIncumbentPolicy.resolve(
				110, false, ORIGIN, Optional.of(active),
				Optional.of(observation(expiredTarget, 10, true, true)),
				List.of(attacker(attackerHard, OBSERVER_LOW, 5, 110, true)));
		assertEquals(Optional.of(attackerHard), onHardInvalid.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.DIRECT_ATTACKER, onHardInvalid.reason());
		assertTrue(onHardInvalid.changed());
	}

	@Test
	void boundedProposalsRetainLegalAttackerBeforeNewerPrey() {
		List<PackTargetIncumbentPolicy.PackTargetProposal> proposals = new ArrayList<>();
		EntityRef attackerTarget = ref(300);
		proposals.add(attacker(attackerTarget, OBSERVER_LOW, 5, 1, true));
		for (int i = 1; i <= 8; i++) {
			proposals.add(prey(ref(400 + i), 10 + i, 100 + i));
		}
		PackTargetIncumbentPolicy.PackTargetDecision decision = PackTargetIncumbentPolicy.resolve(200,
				true, ORIGIN, Optional.empty(), Optional.empty(), proposals);
		assertEquals(Optional.of(attackerTarget), decision.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.DIRECT_ATTACKER, decision.reason());
		assertTrue(decision.changed());
	}

	@Test
	void proposalsAreBoundedToEightPerResolution() {
		List<PackTargetIncumbentPolicy.PackTargetProposal> proposals = new ArrayList<>();
		EntityRef oldNearest = ref(100);
		proposals.add(prey(oldNearest, 0.5, 1));
		for (int i = 1; i <= 8; i++) {
			proposals.add(new PackTargetIncumbentPolicy.PackTargetProposal(
					ref(100 + i), new Vec3(10 + i, 64, 0), OBSERVER_LOW, 100 + i, false, true, true));
		}
		PackTargetIncumbentPolicy.PackTargetDecision decision = PackTargetIncumbentPolicy.resolve(200,
				true, ORIGIN, Optional.empty(), Optional.empty(), proposals);
		assertEquals(Optional.of(ref(101)), decision.incumbent().map(c -> c.target()));
		assertEquals(PackTargetReason.PREY_NEAREST, decision.reason());
		assertEquals(PackTargetIncumbentPolicy.MAX_PACK_TARGET_PROPOSALS, 8);
	}
}
