package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.MobWhy;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.TargetView;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DecisionState;
import dev.zbvirus.smartmobs.core.decision.DestinationCommitment;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.core.target.TargetIncumbent;
import dev.zbvirus.smartmobs.core.target.TargetSelection;
import dev.zbvirus.smartmobs.core.target.TargetSelector;
import dev.zbvirus.smartmobs.core.target.TargetSource;
import org.junit.jupiter.api.Test;

class TaskB1ReviewRegressionTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-0000000000f0");
	private static final EntityRef SELF = new EntityRef(SELF_ID, EntityKind.HOSTILE_MOB);
	private static final EntityRef TARGET = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-0000000000f1"), EntityKind.PLAYER);
	private static final EntityRef OTHER = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-0000000000f2"), EntityKind.PLAYER);
	private static final Vec3 ZERO = new Vec3(0, 0, 0);
	private final MobProfileRegistry registry = MobProfileRegistry.vanillaDefaults();

	private ResolvedProfile zombie() {
		return ProtectionPolicy.wild(registry.resolve("minecraft:zombie"));
	}

	private ResolvedProfile player() {
		return ProtectionPolicy.wild(new MobProfile("minecraft:player", MobCategory.ANIMAL,
				Set.of(), 0.1, 20.0));
	}

	private MobBrain brain() {
		return new MobBrain(SELF_ID, SELF, zombie());
	}

	private RuleSnapshot normal() {
		return new RuleSnapshot(true, true, Difficulty.NORMAL, 0);
	}

	private Intent intent(IntentKind kind, EntityRef target, Vec3 destination) {
		return new Intent(kind, Urgency.TACTICAL, target, destination, null, 1.1, "test-" + kind);
	}

	@Test
	void coordinatedSeekCoverDirectiveDestinationIsRetainedAsStaticCommitment() {
		MobBrain brain = brain();
		Vec3 directivePoint = new Vec3(5, 64, 5);
		Intent seekCover = intent(IntentKind.SEEK_COVER, null, directivePoint);
		Intent applied = LevelRuntime.reconcileDestinationCommitment(brain, seekCover, null,
				new Vec3(0, 64, 0), p -> true, DestinationKind.COVER, 100L);
		assertEquals(directivePoint, applied.destination());
		assertNotNull(brain.destinationCommitment());
		assertFalse(brain.destinationCommitment().targetRelative());
		assertNull(brain.destinationCommitment().target());
		assertEquals(1, brain.destinationRevision());
	}

	@Test
	void dodgeNullProposalHoldsExistingCommitmentAndDoesNotClearIt() {
		MobBrain brain = brain();
		Vec3 point = new Vec3(4, 64, 0);
		brain.commitDestination(point, IntentKind.DODGE, TARGET, DestinationKind.ESCAPE, false, ZERO, 50L);
		// Commit validated at tick 50; tick 60 is not yet due for revalidation.
		Intent dodgeWithNoProposal = intent(IntentKind.DODGE, TARGET, null);
		Intent applied = LevelRuntime.reconcileDestinationCommitment(brain, dodgeWithNoProposal, null,
				new Vec3(0, 64, 0), p -> false, null, 60L);
		assertEquals(point, applied.destination());
		assertNotNull(brain.destinationCommitment());
		assertEquals(1, brain.destinationRevision());
		assertTrue(brain.changeLog().isEmpty());
	}

	@Test
	void targetLossAndEvictionReleaseTiedCommitmentWithRevision() {
		MobBrain brain = brain();
		brain.commitDestination(new Vec3(1, 64, 1), IntentKind.FLEE, TARGET,
				DestinationKind.ESCAPE, false, ZERO, 10L);
		// Unrelated target loss keeps commitment.
		LevelRuntime.releaseDestinationTiedTo(brain, OTHER, 20L, "other lost");
		assertNotNull(brain.destinationCommitment());
		assertEquals(1, brain.destinationRevision());
		// Matching target loss releases and increments revision, recording DESTINATION_INVALID.
		LevelRuntime.releaseDestinationTiedTo(brain, TARGET, 30L, "target lost");
		assertNull(brain.destinationCommitment());
		assertEquals(2, brain.destinationRevision());
		assertEquals(ChangeDomain.DESTINATION, brain.changeLog().latest().orElseThrow().domain());
		assertEquals(ChangeCause.DESTINATION_INVALID, brain.changeLog().latest().orElseThrow().cause());

		MobBrain evicted = brain();
		evicted.commitDestination(new Vec3(2, 64, 2), IntentKind.HIDE, TARGET,
				DestinationKind.HIDE, false, ZERO, 10L);
		evicted.onTargetEvicted(TARGET.id(), 40L);
		assertNull(evicted.destinationCommitment());
		assertEquals(2, evicted.destinationRevision());
		assertEquals(ChangeCause.DESTINATION_INVALID, evicted.changeLog().latest().orElseThrow().cause());
	}

	@Test
	void clearTargetAuthorityReleasesTiedCommitmentAndIncrementsRevision() {
		MobBrain brain = brain();
		brain.targetRef = TARGET;
		brain.lastTargetPos = new Vec3(1, 64, 1);
		brain.commitDestination(new Vec3(4, 64, 4), IntentKind.FLEE, TARGET,
				DestinationKind.ESCAPE, false, ZERO, 10L);
		brain.clearTargetAuthority(30L);
		assertNull(brain.targetRef());
		assertNull(brain.destinationCommitment());
		assertEquals(2, brain.destinationRevision());
		assertEquals(ChangeCause.DESTINATION_INVALID, brain.changeLog().latest().orElseThrow().cause());
	}

	@Test
	void kindExitReleasesCommitmentAndRecordsInvalidation() {
		MobBrain brain = brain();
		brain.commitDestination(new Vec3(3, 64, 3), IntentKind.FLEE, TARGET,
				DestinationKind.ESCAPE, false, ZERO, 10L);
		Intent idle = intent(IntentKind.IDLE, null, null);
		Intent applied = LevelRuntime.reconcileDestinationCommitment(brain, idle, null,
				new Vec3(0, 64, 0), p -> true, null, 20L);
		assertSame(idle, applied);
		assertNull(brain.destinationCommitment());
		assertEquals(2, brain.destinationRevision());
		assertEquals(ChangeCause.DESTINATION_INVALID, brain.changeLog().latest().orElseThrow().cause());
	}

	@Test
	void validationCadenceIsBoundedAndIndependentOfLastDecisionTick() {
		MobBrain brain = brain();
		brain.lastDecisionTick = 0L;
		brain.commitDestination(new Vec3(7, 64, 7), IntentKind.FLEE, TARGET,
				DestinationKind.ESCAPE, false, ZERO, 100L);
		AtomicInteger safetyCalls = new AtomicInteger();
		Intent holdNoProposal = intent(IntentKind.FLEE, TARGET, null);
		// 19 ticks after validation: no safety query, commitment retained.
		LevelRuntime.reconcileDestinationCommitment(brain, holdNoProposal, null,
				new Vec3(0, 64, 0), p -> {
					safetyCalls.incrementAndGet();
					return false;
				}, null, 119L);
		assertEquals(0, safetyCalls.get());
		assertNotNull(brain.destinationCommitment());
		// At 20 ticks: validation runs and rejects unsafe point, releasing commitment.
		LevelRuntime.reconcileDestinationCommitment(brain, holdNoProposal, null,
				new Vec3(0, 64, 0), p -> {
					safetyCalls.incrementAndGet();
					return false;
				}, null, 120L);
		assertEquals(1, safetyCalls.get());
		assertNull(brain.destinationCommitment());
		assertEquals(2, brain.destinationRevision());

		// Goal-side bounded validation independent of decision ticks.
		brain.commitDestination(new Vec3(8, 64, 8), IntentKind.HIDE, TARGET,
				DestinationKind.HIDE, false, ZERO, 200L);
		assertFalse(brain.isDestinationValidationDue(219L));
		assertTrue(brain.isDestinationValidationDue(220L));
		brain.markDestinationValidated(220L);
		assertFalse(brain.isDestinationValidationDue(239L));
		assertTrue(brain.isDestinationValidationDue(240L));
	}

	@Test
	void targetRelativeCommitmentFallsBackToStoredPointWhenAnchorUnavailable() {
		MobBrain brain = brain();
		Vec3 anchor = new Vec3(5, 64, 0);
		Vec3 point = new Vec3(10, 64, 0);
		brain.commitDestination(point, IntentKind.KITE, TARGET, DestinationKind.KITE, true,
				point.subtract(anchor), 100L);
		Intent kite = intent(IntentKind.KITE, TARGET, new Vec3(20, 64, 0));
		Intent applied = LevelRuntime.reconcileDestinationCommitment(brain, kite, null,
				new Vec3(0, 64, 0), p -> true, DestinationKind.KITE, 110L);
		assertNotNull(applied.destination());
		assertEquals(point, applied.destination());
		assertEquals(1, brain.destinationRevision());

		// With a resolvable anchor, the committed offset follows the moving anchor.
		Intent appliedMoving = LevelRuntime.reconcileDestinationCommitment(brain, kite,
				new Vec3(7, 64, 0), new Vec3(0, 64, 0), p -> true, DestinationKind.KITE, 111L);
		assertEquals(new Vec3(12, 64, 0), appliedMoving.destination());
		assertEquals(1, brain.destinationRevision());
	}

	@Test
	void loadedIncumbentIsSeededSoGraceAppliesInsteadOfFalseLoss() {
		TargetSelector selector = new TargetSelector();
		ResolvedProfile zombie = zombie();
		EntityObservation challengerObs = new EntityObservation(OTHER, new Vec3(2, 64, 0), player(), 1.0);
		SenseSnapshot senses = new SenseSnapshot(new Vec3(0, 64, 0), 105L, List.of(), List.of(), 1.0,
				false, null, List.of(challengerObs), List.of(), List.of());
		MemoryView memory = new MemoryView(List.of(), List.of(), List.of(), 105L);
		TargetIncumbent incumbent = new TargetIncumbent(TARGET, 100L, new Vec3(30, 64, 0), true,
				TargetSource.TARGET_SELECTOR);
		DecisionContext ctx = new DecisionContext(SELF, zombie, senses, memory, GroupView.ungrouped(),
				normal(), 105L, TargetView.empty());
		TargetSelection held = selector.select(ctx, incumbent, OVERWORLD).orElseThrow();
		assertEquals(TARGET, held.target());
		assertFalse(held.switched());
		assertTrue(held.reason().contains("grace"), held.reason());

		// Once grace + margin clear, the challenger can switch normally.
		DecisionContext later = new DecisionContext(SELF, zombie, new SenseSnapshot(
				new Vec3(0, 64, 0), 130L, List.of(), List.of(), 1.0, false, null,
				List.of(challengerObs), List.of(), List.of()), memory, GroupView.ungrouped(),
				normal(), 130L, TargetView.empty());
		TargetSelection switched = selector.select(later, incumbent, OVERWORLD).orElseThrow();
		assertEquals(OTHER, switched.target());
		assertTrue(switched.switched());
	}

	@Test
	void unloadedLastKnownFactsAreFilteredAndFreshUnloadedSelectionIsRejected() {
		MemoryView memory = new MemoryView(List.of(),
				List.of(fact(TARGET, 100L), fact(OTHER, 100L)), List.of(), 110L);
		MemoryView filtered = LevelRuntime.filterUnloadedLastKnown(memory, id -> id.equals(OTHER.id()));
		assertEquals(1, filtered.lastKnownPositions().size());
		assertEquals(OTHER.id(), filtered.lastKnownPositions().get(0).target().id());
		// Unloaded fresh selection is rejected; same previous incumbent is allowed during grace.
		assertFalse(LevelRuntime.isFreshSelectionLoaded(TARGET, null, false));
		assertFalse(LevelRuntime.isFreshSelectionLoaded(TARGET, OTHER, false));
		assertTrue(LevelRuntime.isFreshSelectionLoaded(TARGET, TARGET, false));
		assertTrue(LevelRuntime.isFreshSelectionLoaded(TARGET, null, true));

		// Selector over the filtered memory cannot freshly re-acquire the unloaded target.
		TargetSelector selector = new TargetSelector();
		SenseSnapshot senses = SenseSnapshot.empty(new Vec3(0, 64, 0), 110L);
		MemoryView noLoaded = LevelRuntime.filterUnloadedLastKnown(memory, id -> false);
		assertTrue(noLoaded.lastKnownPositions().isEmpty());
		DecisionContext ctx = new DecisionContext(SELF, zombie(), senses, noLoaded,
				GroupView.ungrouped(), normal(), 110L, TargetView.empty());
		assertTrue(selector.select(ctx, null, OVERWORLD).isEmpty());
	}

	private ThreatFact fact(EntityRef target, long tick) {
		return new ThreatFact(target, new Vec3(5, 64, 0), tick,
				new EntityRef(UUID.fromString("00000000-0000-0000-0000-0000000000f9"),
						EntityKind.HOSTILE_MOB), OVERWORLD, 0.9);
	}

	@Test
	void invalidFinalIntentTargetIsRejectedWithoutMutatingAuthority() {
		MobBrain brain = brain();
		brain.targetRef = OTHER;
		brain.targetSinceTick = 10L;
		brain.lastTargetPos = new Vec3(9, 64, 9);
		ResolvedProfile deadPlayer = ProtectionPolicy.resolve(
				new MobProfile("minecraft:player", MobCategory.ANIMAL, Set.of(), 0.1, 20.0),
				false, null, false, false, false, false, false);
		Intent engage = intent(IntentKind.ENGAGE, TARGET, null);
		boolean adopted = LevelRuntime.reconcileFinalIntentTargetState(brain, engage, IntentKind.ENGAGE,
				TARGET, new Vec3(3, 64, 3), zombie(), deadPlayer, normal(), false, GroupView.ungrouped(),
				100L);
		assertFalse(adopted);
		assertEquals(OTHER, brain.targetRef);
		assertEquals(new Vec3(9, 64, 9), brain.lastTargetPos);

		// Missing live position never falls back to old lastTargetPos/self position.
		assertFalse(LevelRuntime.reconcileFinalIntentTargetState(brain, engage, IntentKind.ENGAGE,
				TARGET, null, zombie(), player(), normal(), false, GroupView.ungrouped(), 100L));
		assertEquals(OTHER, brain.targetRef);
		// Self-target is always rejected.
		assertFalse(LevelRuntime.reconcileFinalIntentTargetState(brain, engage, IntentKind.ENGAGE,
				SELF, new Vec3(0, 64, 0), zombie(), zombie(), normal(), false, GroupView.ungrouped(), 100L));
		assertEquals(OTHER, brain.targetRef);
	}

	@Test
	void directiveSelectionRequiresLiveEligibleTargetAndNeverUsesSelfPosition() {
		MobBrain brain = brain();
		ResolvedProfile deadPlayer = ProtectionPolicy.resolve(
				new MobProfile("minecraft:player", MobCategory.ANIMAL, Set.of(), 0.1, 20.0),
				false, null, false, false, false, false, false);
		// No target position -> rejected, not replaced with self position.
		assertNull(LevelRuntime.syntheticDirectiveSelection(brain, TARGET, null, zombie(), player(),
				normal(), false, 100L, TargetSource.GROUP_DIRECTIVE, "directive"));
		// Self target rejected.
		assertNull(LevelRuntime.syntheticDirectiveSelection(brain, SELF, new Vec3(0, 64, 0), zombie(),
				zombie(), normal(), false, 100L, TargetSource.GROUP_DIRECTIVE, "directive"));
		// Ineligible/dead target rejected.
		assertNull(LevelRuntime.syntheticDirectiveSelection(brain, TARGET, new Vec3(2, 64, 2), zombie(),
				deadPlayer, normal(), false, 100L, TargetSource.GROUP_DIRECTIVE, "directive"));
		// Live eligible target keeps the supplied live position.
		Vec3 livePos = new Vec3(3, 64, 3);
		TargetSelection valid = LevelRuntime.syntheticDirectiveSelection(brain, TARGET, livePos,
				zombie(), player(), normal(), false, 100L, TargetSource.GROUP_DIRECTIVE, "directive");
		assertNotNull(valid);
		assertEquals(livePos, valid.position());
		assertEquals(TargetSource.GROUP_DIRECTIVE, valid.source());
	}

	@Test
	void holdingExplanationsAreOnDemandAndCoverIntentGates() {
		MobBrain brain = brain();
		Intent engage = intent(IntentKind.ENGAGE, TARGET, null);
		brain.currentIntent = engage;
		brain.currentIntentScore = 42.0;
		brain.setEffectiveDecisionIntervalTicks(10);
		brain.decisionState = new DecisionState(new ScoredIntent(engage, 42.0), 100L, 0);
		brain.targetSelection = new TargetSelection(TARGET, new Vec3(4, 64, 0), 20.0, -1L, false,
				false, false, "keeping current target");
		for (int i = 0; i < 5; i++) {
			MobWhy why = brain.why(105L + i).orElseThrow();
			assertTrue(why.recentChanges().isEmpty());
			assertTrue(why.holdingReasons().stream()
					.anyMatch(change -> change.cause() == ChangeCause.TARGET_HELD));
		}
		assertTrue(brain.changeLog().isEmpty());

		MobWhy early = brain.why(105L).orElseThrow();
		assertTrue(early.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.COOLDOWN_HOLD));
		assertTrue(early.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.COMMITMENT_HOLD));
		MobWhy commitmentOnly = brain.why(115L).orElseThrow();
		assertTrue(commitmentOnly.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.COMMITMENT_HOLD));
		assertFalse(commitmentOnly.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.COOLDOWN_HOLD));
		MobWhy margin = brain.why(125L).orElseThrow();
		assertTrue(margin.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.BELOW_MARGIN));
	}

	@Test
	void suppressedLeaderDoesNotRecordOverriddenEngineChange() {
		ChangeExplanation choose = new ChangeExplanation(100L, ChangeDomain.INTENT,
				ChangeCause.INITIAL_CHOICE, TriggerSource.DECISION_ENGINE, "", "ENGAGE", "engage",
				Optional.empty());
		assertFalse(LevelRuntime.shouldRecordEngineChange(true, choose, IntentKind.IDLE));
		assertFalse(LevelRuntime.shouldRecordEngineChange(false, choose, IntentKind.IDLE));
		assertTrue(LevelRuntime.shouldRecordEngineChange(false, choose, IntentKind.ENGAGE));
	}

	@Test
	void unownedVanillaTargetIsNeverClearedByLeaderSuppression() {
		MobBrain brain = brain();
		brain.vanillaTargetOwned = false;
		brain.vanillaTargetRef = null;
		assertFalse(LevelRuntime.shouldClearLeaderSuppressedTarget(brain, TARGET.id()));
		brain.vanillaTargetOwned = true;
		brain.vanillaTargetRef = TARGET;
		assertTrue(LevelRuntime.shouldClearLeaderSuppressedTarget(brain, TARGET.id()));
		assertFalse(LevelRuntime.shouldClearLeaderSuppressedTarget(brain, OTHER.id()));
	}

	@Test
	void staleOwnershipClearsOnlyOwnedMatchingTarget() {
		// Rejection cleanup path routes through TargetOwnershipPolicy.shouldClear.
		assertTrue(TargetOwnershipPolicy.shouldClear(true, false, TARGET, TARGET.id()));
		assertFalse(TargetOwnershipPolicy.shouldClear(false, false, null, TARGET.id()));
		assertFalse(TargetOwnershipPolicy.shouldClear(true, false, TARGET, OTHER.id()));
	}
}
