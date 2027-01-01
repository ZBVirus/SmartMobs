package dev.zbvirus.smartmobs.core.group;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.DirectiveChangeKind;
import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;
import org.junit.jupiter.api.Test;

class DirectivePlanPolicyTest {
	private static final EntityRef LEADER = ref(1);
	private static final EntityRef OTHER_LEADER = ref(2);
	private static final EntityRef TARGET = ref(9);
	private static final Vec3 ORIGIN = new Vec3(0, 64, 0);
	private static final OrganizationProfile TIER_1 = OrganizationProfile.forTier(1);

	private static EntityRef ref(int id) {
		return new EntityRef(new UUID(0L, id), EntityKind.HOSTILE_MOB);
	}

	private static DirectivePlanPolicy.TargetState loadedTarget() {
		return new DirectivePlanPolicy.TargetState(TARGET, true, true);
	}

	private static DirectivePlanPolicy.TargetState target(boolean valid, boolean loaded) {
		return new DirectivePlanPolicy.TargetState(TARGET, valid, loaded);
	}

	private static DirectivePlanPolicy.Request request(long now, EntityRef leader, boolean eligible,
			boolean followers, double health, boolean coverCapable, Optional<DirectivePlanPolicy.TargetState> target,
			boolean currentSafe, List<DestinationCandidate> destinations) {
		return new DirectivePlanPolicy.Request(now, leader, eligible, followers, TIER_1, health,
				coverCapable, target, currentSafe, destinations);
	}

	private static DestinationCandidate escape(double x, double quality) {
		return new DestinationCandidate(new Vec3(x, 64, 0), DestinationKind.ESCAPE, quality);
	}

	private static DestinationCandidate cover(double x, double quality) {
		return new DestinationCandidate(new Vec3(x, 64, 0), DestinationKind.COVER, quality);
	}

	@Test
	void focusIssuedThenRenewedWithoutSemanticChange() {
		DirectivePlanPolicy.Update issued = DirectivePlanPolicy.resolve(Optional.empty(),
				request(100, LEADER, true, true, 0.9, false, Optional.of(loadedTarget()), true,
						List.of()));
		assertEquals(DirectiveChangeKind.ISSUED, issued.changeKind());
		assertEquals(DirectiveRationale.TARGET, issued.rationale());
		assertTrue(issued.diff().semanticChanged());
		DirectivePlan plan = issued.plan().orElseThrow();
		assertEquals(DirectiveKind.FOCUS_TARGET, plan.directive().kind());
		assertEquals(LEADER, plan.directive().issuer());
		assertEquals(TARGET, plan.directive().target());
		assertEquals(1, plan.epoch());
		assertEquals(100, plan.directive().issuedAtTick());
		assertEquals(100, plan.adoptedAtTick());
		assertEquals(100, plan.lastRenewedAtTick());
		assertEquals(420, plan.leaseExpiresAtTick());

		DirectivePlanPolicy.Update renewed = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(110, LEADER, true, true, 0.9, false, Optional.of(loadedTarget()), true,
						List.of()));
		assertEquals(DirectiveChangeKind.RENEWED, renewed.changeKind());
		assertFalse(renewed.diff().semanticChanged());
		assertTrue(renewed.diff().renewed());
		DirectivePlan next = renewed.plan().orElseThrow();
		assertEquals(100, next.directive().issuedAtTick());
		assertEquals(1, next.epoch());
		assertEquals(100, next.adoptedAtTick());
		assertEquals(110, next.lastRenewedAtTick());
		assertEquals(430, next.leaseExpiresAtTick());
		assertEquals(plan.directive(), next.directive());
	}

	@Test
	void retreatHasPriorityAndRequiresHealthHysteresisAndDwellToLeave() {
		DirectivePlanPolicy.Update retreat = DirectivePlanPolicy.resolve(Optional.empty(),
				request(100, LEADER, true, true, 0.20, false, Optional.empty(), true,
						List.of(escape(5, 0.5))));
		assertEquals(DirectiveChangeKind.ISSUED, retreat.changeKind());
		DirectivePlan plan = retreat.plan().orElseThrow();
		assertEquals(DirectiveKind.RETREAT, plan.directive().kind());
		assertEquals(DirectiveRationale.LOW_HEALTH, plan.rationale());
		assertEquals(new Vec3(5, 64, 0), plan.directive().destination());

		DirectivePlanPolicy.Update ageDwell = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(139, LEADER, true, true, 0.36, false, Optional.empty(), true,
						List.of(escape(5, 0.5))));
		assertEquals(DirectiveChangeKind.RENEWED, ageDwell.changeKind());
		assertEquals(DirectiveKind.RETREAT, ageDwell.plan().orElseThrow().directive().kind());

		DirectivePlanPolicy.Update healthDwell = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(150, LEADER, true, true, 0.30, false, Optional.empty(), true,
						List.of(escape(5, 0.5))));
		assertEquals(DirectiveKind.RETREAT, healthDwell.plan().orElseThrow().directive().kind());

		DirectivePlanPolicy.Update left = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(140, LEADER, true, true, 0.36, false, Optional.of(loadedTarget()), true,
						List.of(escape(5, 0.5))));
		assertEquals(DirectiveChangeKind.CHANGED, left.changeKind());
		assertEquals(DirectiveKind.FOCUS_TARGET, left.plan().orElseThrow().directive().kind());
	}

	@Test
	void retreatWithoutDestinationFallsBackAndNeverEmitsNullDestinationRetreat() {
		DirectivePlanPolicy.Update downgraded = DirectivePlanPolicy.resolve(Optional.empty(),
				request(100, LEADER, true, true, 0.20, false, Optional.of(loadedTarget()), true,
						List.of()));
		assertEquals(DirectiveChangeKind.ISSUED, downgraded.changeKind());
		assertEquals(DirectiveRationale.NO_DESTINATION, downgraded.rationale());
		assertEquals(DirectiveKind.FOCUS_TARGET, downgraded.plan().orElseThrow().directive().kind());

		DirectivePlanPolicy.Update cleared = DirectivePlanPolicy.resolve(Optional.empty(),
				request(100, LEADER, true, true, 0.20, false, Optional.empty(), true, List.of()));
		assertEquals(DirectiveChangeKind.CLEARED, cleared.changeKind());
		assertEquals(DirectiveRationale.NO_DESTINATION, cleared.rationale());
		assertTrue(cleared.plan().isEmpty());
	}

	@Test
	void coverEntersBelowEnterThresholdAndExitsOnlyAtExitThresholdAndDwell() {
		DirectivePlanPolicy.Update entered = DirectivePlanPolicy.resolve(Optional.empty(),
				request(100, LEADER, true, true, 0.60, true, Optional.empty(), true,
						List.of(cover(5, 0.7))));
		assertEquals(DirectiveKind.SEEK_COVER, entered.plan().orElseThrow().directive().kind());
		assertEquals(DirectiveRationale.COVER, entered.rationale());
		DirectivePlan coverPlan = entered.plan().orElseThrow();

		DirectivePlanPolicy.Update belowExit = DirectivePlanPolicy.resolve(Optional.of(coverPlan),
				request(150, LEADER, true, true, 0.70, true, Optional.empty(), true,
						List.of(cover(5, 0.7))));
		assertEquals(DirectiveKind.SEEK_COVER, belowExit.plan().orElseThrow().directive().kind());

		DirectivePlanPolicy.Update ageDwell = DirectivePlanPolicy.resolve(Optional.of(coverPlan),
				request(139, LEADER, true, true, 0.80, true, Optional.of(loadedTarget()), true,
						List.of(cover(5, 0.7))));
		assertEquals(DirectiveKind.SEEK_COVER, ageDwell.plan().orElseThrow().directive().kind());

		DirectivePlanPolicy.Update exited = DirectivePlanPolicy.resolve(Optional.of(coverPlan),
				request(140, LEADER, true, true, 0.80, true, Optional.of(loadedTarget()), true,
						List.of(cover(5, 0.7))));
		assertEquals(DirectiveChangeKind.CHANGED, exited.changeKind());
		assertEquals(DirectiveKind.FOCUS_TARGET, exited.plan().orElseThrow().directive().kind());
	}

	@Test
	void unsafeOrMissingDestinationReplacedOrClearedImmediately() {
		DirectivePlanPolicy.Update entered = DirectivePlanPolicy.resolve(Optional.empty(),
				request(100, LEADER, true, true, 0.60, true, Optional.empty(), true,
						List.of(cover(5, 0.5))));
		DirectivePlan plan = entered.plan().orElseThrow();
		assertEquals(new Vec3(5, 64, 0), plan.directive().destination());

		DirectivePlanPolicy.Update replaced = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(110, LEADER, true, true, 0.60, true, Optional.empty(), false,
						List.of(cover(8, 0.4))));
		assertEquals(DirectiveChangeKind.CHANGED, replaced.changeKind());
		assertEquals(DirectiveRationale.DESTINATION_UNSAFE, replaced.rationale());
		assertEquals(new Vec3(8, 64, 0), replaced.plan().orElseThrow().directive().destination());
		assertEquals(110, replaced.plan().orElseThrow().destinationSinceTick());

		DirectivePlanPolicy.Update cleared = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(120, LEADER, true, true, 0.60, true, Optional.empty(), false,
						List.of()));
		assertEquals(DirectiveChangeKind.CLEARED, cleared.changeKind());
		assertEquals(DirectiveRationale.NO_DESTINATION, cleared.rationale());
		assertTrue(cleared.plan().isEmpty());
	}

	@Test
	void destinationDwellAndMarginRetainCurrentDestination() {
		DirectivePlanPolicy.Update entered = DirectivePlanPolicy.resolve(Optional.empty(),
				request(100, LEADER, true, true, 0.60, true, Optional.empty(), true,
						List.of(cover(5, 0.5))));
		DirectivePlan plan = entered.plan().orElseThrow();

		DirectivePlanPolicy.Update dwell = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(110, LEADER, true, true, 0.60, true, Optional.empty(), true,
						List.of(cover(9, 0.9))));
		assertEquals(DirectiveChangeKind.RENEWED, dwell.changeKind());
		assertEquals(new Vec3(5, 64, 0), dwell.plan().orElseThrow().directive().destination());

		DirectivePlanPolicy.Update margin = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(150, LEADER, true, true, 0.60, true, Optional.empty(), true,
						List.of(cover(9, 0.58))));
		assertEquals(DirectiveChangeKind.RENEWED, margin.changeKind());
		assertEquals(new Vec3(5, 64, 0), margin.plan().orElseThrow().directive().destination());

		DirectivePlanPolicy.Update upgraded = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(151, LEADER, true, true, 0.60, true, Optional.empty(), true,
						List.of(cover(9, 0.61))));
		assertEquals(DirectiveChangeKind.CHANGED, upgraded.changeKind());
		assertEquals(new Vec3(9, 64, 0), upgraded.plan().orElseThrow().directive().destination());
		assertEquals(151, upgraded.plan().orElseThrow().destinationSinceTick());

		DirectivePlanPolicy.Update omitted = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(110, LEADER, true, true, 0.60, true, Optional.empty(), true,
						List.of()));
		assertEquals(DirectiveChangeKind.RENEWED, omitted.changeKind());
		assertEquals(new Vec3(5, 64, 0), omitted.plan().orElseThrow().directive().destination());
	}

	@Test
	void samePointDestinationQualityUpgradeIsNotSilentlyDropped() {
		DirectivePlanPolicy.Update entered = DirectivePlanPolicy.resolve(Optional.empty(),
				request(100, LEADER, true, true, 0.60, true, Optional.empty(), true,
						List.of(cover(5, 0.5))));
		DirectivePlan plan = entered.plan().orElseThrow();

		DirectivePlanPolicy.Update upgraded = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(150, LEADER, true, true, 0.60, true, Optional.empty(), true,
						List.of(cover(5, 0.9))));
		assertEquals(DirectiveChangeKind.CHANGED, upgraded.changeKind());
		DirectivePlan next = upgraded.plan().orElseThrow();
		assertEquals(new Vec3(5, 64, 0), next.directive().destination());
		assertEquals(0.9, next.destinationQuality(), 1e-9);
		assertTrue(upgraded.diff().destinationChanged());
		assertEquals(2, next.epoch());

		DirectivePlanPolicy.Update renewed = DirectivePlanPolicy.resolve(Optional.of(next),
				request(160, LEADER, true, true, 0.60, true, Optional.empty(), true,
						List.of(cover(5, 0.9))));
		assertEquals(DirectiveChangeKind.RENEWED, renewed.changeKind());
		assertEquals(0.9, renewed.plan().orElseThrow().destinationQuality(), 1e-9);
	}

	@Test
	void leaseExpiryAndLeaderInvalidOrNoFollowersClear() {
		DirectivePlan plan = DirectivePlanPolicy.resolve(Optional.empty(),
				request(100, LEADER, true, true, 0.9, false, Optional.of(loadedTarget()), true,
						List.of())).plan().orElseThrow();

		DirectivePlanPolicy.Update expired = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(421, LEADER, true, true, 0.9, false, Optional.of(loadedTarget()), true,
						List.of()));
		assertEquals(DirectiveChangeKind.EXPIRED, expired.changeKind());
		assertEquals(DirectiveRationale.LEASE_EXPIRED, expired.rationale());
		assertTrue(expired.plan().isEmpty());

		DirectivePlanPolicy.Update noFollowers = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(110, LEADER, true, false, 0.9, false, Optional.of(loadedTarget()), true,
						List.of()));
		assertEquals(DirectiveChangeKind.CLEARED, noFollowers.changeKind());
		assertEquals(DirectiveRationale.NO_FOLLOWERS, noFollowers.rationale());

		DirectivePlanPolicy.Update ineligible = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(110, LEADER, false, true, 0.9, false, Optional.of(loadedTarget()), true,
						List.of()));
		assertEquals(DirectiveChangeKind.CLEARED, ineligible.changeKind());
		assertEquals(DirectiveRationale.LEADER_INELIGIBLE, ineligible.rationale());
	}

	@Test
	void unloadedTargetGraceRetainsThenExpiresAndHardLossClearsFocus() {
		DirectivePlan plan = DirectivePlanPolicy.resolve(Optional.empty(),
				request(100, LEADER, true, true, 0.9, false, Optional.of(loadedTarget()), true,
						List.of())).plan().orElseThrow();

		DirectivePlanPolicy.Update unloadedStart = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(200, LEADER, true, true, 0.9, false, Optional.of(target(true, false)), true,
						List.of()));
		assertEquals(DirectiveChangeKind.RENEWED, unloadedStart.changeKind());
		assertEquals(TARGET, unloadedStart.plan().orElseThrow().directive().target());
		assertEquals(200, unloadedStart.plan().orElseThrow().targetUnavailableSinceTick());

		DirectivePlanPolicy.Update stillHeld = DirectivePlanPolicy.resolve(
				Optional.of(unloadedStart.plan().orElseThrow()),
				request(239, LEADER, true, true, 0.9, false, Optional.of(target(true, false)), true,
						List.of()));
		assertEquals(DirectiveChangeKind.RENEWED, stillHeld.changeKind());
		assertEquals(TARGET, stillHeld.plan().orElseThrow().directive().target());

		DirectivePlanPolicy.Update lost = DirectivePlanPolicy.resolve(
				Optional.of(unloadedStart.plan().orElseThrow()),
				request(240, LEADER, true, true, 0.9, false, Optional.of(target(true, false)), true,
						List.of()));
		assertEquals(DirectiveChangeKind.CLEARED, lost.changeKind());
		assertEquals(DirectiveRationale.TARGET_LOST, lost.rationale());
		assertTrue(lost.plan().isEmpty());

		DirectivePlanPolicy.Update hardLost = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(110, LEADER, true, true, 0.9, false, Optional.of(target(false, false)), true,
						List.of()));
		assertEquals(DirectiveChangeKind.CLEARED, hardLost.changeKind());
		assertEquals(DirectiveRationale.TARGET_LOST, hardLost.rationale());
	}

	@Test
	void loadedButUnseenTargetUsesUnavailableGraceResetsAndExpires() {
		assertEquals(40, DirectivePlanPolicy.DIRECTIVE_TARGET_UNAVAILABLE_GRACE_TICKS);
		DirectivePlan plan = DirectivePlanPolicy.resolve(Optional.empty(),
				request(100, LEADER, true, true, 0.9, false, Optional.of(loadedTarget()), true,
						List.of())).plan().orElseThrow();

		// valid=true, loaded=false covers both unloaded and loaded-but-unseen incumbents.
		DirectivePlanPolicy.Update unseenStart = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(200, LEADER, true, true, 0.9, false, Optional.of(target(true, false)), true,
						List.of()));
		assertEquals(DirectiveChangeKind.RENEWED, unseenStart.changeKind());
		assertEquals(TARGET, unseenStart.plan().orElseThrow().directive().target());
		assertEquals(200, unseenStart.plan().orElseThrow().targetUnavailableSinceTick());

		DirectivePlanPolicy.Update held = DirectivePlanPolicy.resolve(
				Optional.of(unseenStart.plan().orElseThrow()),
				request(239, LEADER, true, true, 0.9, false, Optional.of(target(true, false)), true,
						List.of()));
		assertEquals(DirectiveChangeKind.RENEWED, held.changeKind());
		assertEquals(TARGET, held.plan().orElseThrow().directive().target());
		assertEquals(200, held.plan().orElseThrow().targetUnavailableSinceTick());

		// Seeing the incumbent again resets the unavailable grace timer.
		DirectivePlanPolicy.Update seen = DirectivePlanPolicy.resolve(
				Optional.of(held.plan().orElseThrow()),
				request(240, LEADER, true, true, 0.9, false, Optional.of(loadedTarget()), true,
						List.of()));
		assertEquals(DirectiveChangeKind.RENEWED, seen.changeKind());
		assertEquals(-1, seen.plan().orElseThrow().targetUnavailableSinceTick());

		DirectivePlanPolicy.Update unseenAgain = DirectivePlanPolicy.resolve(
				Optional.of(seen.plan().orElseThrow()),
				request(250, LEADER, true, true, 0.9, false, Optional.of(target(true, false)), true,
						List.of()));
		assertEquals(DirectiveChangeKind.RENEWED, unseenAgain.changeKind());
		assertEquals(250, unseenAgain.plan().orElseThrow().targetUnavailableSinceTick());

		DirectivePlanPolicy.Update stillHeld = DirectivePlanPolicy.resolve(
				Optional.of(unseenAgain.plan().orElseThrow()),
				request(289, LEADER, true, true, 0.9, false, Optional.of(target(true, false)), true,
						List.of()));
		assertEquals(DirectiveChangeKind.RENEWED, stillHeld.changeKind());
		assertEquals(TARGET, stillHeld.plan().orElseThrow().directive().target());

		DirectivePlanPolicy.Update expired = DirectivePlanPolicy.resolve(
				Optional.of(unseenAgain.plan().orElseThrow()),
				request(290, LEADER, true, true, 0.9, false, Optional.of(target(true, false)), true,
						List.of()));
		assertEquals(DirectiveChangeKind.CLEARED, expired.changeKind());
		assertEquals(DirectiveRationale.TARGET_LOST, expired.rationale());
		assertTrue(expired.plan().isEmpty());
	}

	@Test
	void plansAreLeaderScopedAndLeaderDoesNotSeeOwnOrder() {
		DirectivePlanPolicy.Update first = DirectivePlanPolicy.resolve(Optional.empty(),
				request(100, LEADER, true, true, 0.9, false, Optional.of(loadedTarget()), true,
						List.of()));
		DirectivePlan plan = first.plan().orElseThrow();
		DirectivePlanPolicy.Update other = DirectivePlanPolicy.resolve(Optional.of(plan),
				request(110, OTHER_LEADER, true, true, 0.9, false, Optional.of(loadedTarget()), true,
						List.of()));
		assertEquals(DirectiveChangeKind.ISSUED, other.changeKind());
		assertEquals(OTHER_LEADER, other.plan().orElseThrow().directive().issuer());
		assertEquals(1, other.plan().orElseThrow().epoch());

		assertTrue(DirectivePlanPolicy.visibleDirective(Optional.of(plan), true).isEmpty());
		assertTrue(DirectivePlanPolicy.visibleDirective(Optional.of(plan), false).isPresent());
		assertTrue(DirectivePlanPolicy.visibleDirective(Optional.empty(), false).isEmpty());
		assertEquals(ORIGIN, new Vec3(0, 64, 0));
	}
}
