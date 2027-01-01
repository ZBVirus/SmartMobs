package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DecisionPolicy;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobWhy;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DecisionResult;
import dev.zbvirus.smartmobs.core.decision.DecisionState;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.core.target.TargetSelection;
import dev.zbvirus.smartmobs.core.target.TargetSource;
import org.junit.jupiter.api.Test;

class MobExplanationTest {
	private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
	private static final EntityRef TARGET = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-0000000000e1"), EntityKind.PLAYER);

	private static MobBrain brain() {
		ResolvedProfile profile = ProtectionPolicy.wild(
				MobProfileRegistry.vanillaDefaults().resolve("minecraft:zombie"));
		EntityRef self = new EntityRef(SELF_ID, EntityKind.HOSTILE_MOB);
		return new MobBrain(SELF_ID, self, profile);
	}

	@Test
	void whyIncludesStateAndComputesHoldingReasonsWithoutLoggingThem() {
		MobBrain brain = brain();
		Intent intent = new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, null, 1.15,
				"engaging target");
		brain.currentIntent = intent;
		brain.currentIntentScore = 42.5;
		brain.lastDecisionTick = 100L;
		TargetSelection holdingSelection = new TargetSelection(TARGET, new Vec3(4, 64, 0), 30.0, -1L,
				false, false, false, "switch grace not elapsed", Optional.of(TARGET), 45.0, 36.0,
				TargetSource.TARGET_SELECTOR);
		brain.targetRef = TARGET;
		brain.targetSelection = holdingSelection;
		brain.targetSource = TargetSource.TARGET_SELECTOR;
		brain.commitDestination(new Vec3(8, 64, 0), IntentKind.FLEE, TARGET, DestinationKind.ESCAPE,
				false, new Vec3(0, 0, 0), 100L);

		assertTrue(brain.changeLog().isEmpty());
		MobWhy why = brain.why(105L).orElseThrow();
		assertEquals(SELF_ID, why.entity().id());
		assertEquals(105L, why.tick());
		assertEquals(intent, why.intent());
		assertEquals(42.5, why.intentScore(), 1e-9);
		assertEquals(100L, why.lastDecisionTick());
		assertEquals(holdingSelection, why.target().orElseThrow());
		assertTrue(why.destination().isPresent());
		assertTrue(why.lastChange().isEmpty());
		assertTrue(why.recentChanges().isEmpty());
		assertTrue(why.holdingReasons().size() >= 2);
		assertTrue(why.holdingReasons().stream()
				.anyMatch(change -> change.domain() == ChangeDomain.TARGET
						&& change.cause() == ChangeCause.TARGET_HELD));
		assertTrue(why.holdingReasons().stream()
				.anyMatch(change -> change.domain() == ChangeDomain.DESTINATION
						&& change.cause() == ChangeCause.DESTINATION_HELD));
		// Holding reasons are computed on demand and never written to the change log.
		assertTrue(brain.changeLog().isEmpty());
	}

	@Test
	void recordedChangesAreNewestFirstAndBounded() {
		MobBrain brain = brain();
		for (int i = 1; i <= 12; i++) {
			brain.recordChange(new ChangeExplanation(i, ChangeDomain.TARGET,
					ChangeCause.TARGET_ACQUIRED, TriggerSource.TARGET_SELECTOR, "", "T" + i,
					"detail " + i, Optional.empty()));
		}
		MobWhy why = brain.why(20L).orElseThrow();
		assertTrue(why.lastChange().isPresent());
		assertEquals(12L, why.lastChange().get().tick());
		assertEquals(8, why.recentChanges().size());
		assertEquals(12L, why.recentChanges().get(0).tick());
		assertEquals(5L, why.recentChanges().get(7).tick());

		brain.recordChange(new ChangeExplanation(12, ChangeDomain.TARGET, ChangeCause.TARGET_ACQUIRED,
				TriggerSource.TARGET_SELECTOR, "other", "T12", "updated", Optional.empty()));
		assertEquals(8, brain.changeLog().size());
		assertEquals("updated", brain.changeLog().latest().orElseThrow().detail());
	}

	@Test
	void directiveHoldDoesNotReportFalseCooldownCommitmentOrMarginHolds() {
		MobBrain brain = brain();
		Intent engage = new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, null, 1.1,
				"group directive target");
		brain.currentIntent = engage;
		brain.currentIntentScore = 30.0;
		brain.setEffectiveDecisionIntervalTicks(10);
		brain.decisionState = new DecisionState(new ScoredIntent(engage, 30.0), 100L, 0);
		ScoredIntent rival = new ScoredIntent(new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL,
				TARGET, null, null, 0.9, "rival proposal"), 40.0);
		DecisionResult directiveHold = new DecisionResult(new ScoredIntent(engage, 30.0),
				brain.decisionState, List.of(new ScoredIntent(engage, 30.0), rival), false,
				Optional.empty(),
				Optional.of(new DecisionResult.HoldOutcome(DecisionResult.HoldKind.DIRECTIVE, false)));
		brain.updateDecisionHoldContext(directiveHold);

		for (long tick : List.of(105L, 125L)) {
			MobWhy why = brain.why(tick).orElseThrow();
			assertFalse(why.holdingReasons().stream()
					.anyMatch(change -> change.cause() == ChangeCause.COOLDOWN_HOLD), "tick " + tick);
			assertFalse(why.holdingReasons().stream()
					.anyMatch(change -> change.cause() == ChangeCause.COMMITMENT_HOLD), "tick " + tick);
			assertFalse(why.holdingReasons().stream()
					.anyMatch(change -> change.cause() == ChangeCause.BELOW_MARGIN), "tick " + tick);
		}

		// Overriding the applied intent to IDLE clears stale hold context from the decision,
		// including absence/proposal-missing state carried by the decision state.
		brain.decisionState = brain.decisionState.with(new ScoredIntent(engage, 30.0), 100L, 2);
		MobWhy beforeOverride = brain.why(106L).orElseThrow();
		assertTrue(beforeOverride.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.PROPOSAL_MISSING));
		LevelRuntime.neutralizeRejectedFinalTarget(brain, 106L);
		assertEquals(IntentKind.IDLE, brain.currentIntent().kind());
		MobWhy overridden = brain.why(107L).orElseThrow();
		assertFalse(overridden.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.COOLDOWN_HOLD));
		assertFalse(overridden.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.COMMITMENT_HOLD));
		assertFalse(overridden.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.BELOW_MARGIN));
		assertFalse(overridden.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.PROPOSAL_MISSING));
	}

	@Test
	void directiveTransitionDoesNotReportFalseNormalHolds() {
		Intent engage = new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, null, 1.1,
				"group directive target");
		ScoredIntent chosen = new ScoredIntent(engage, 30.0);
		DecisionState state = new DecisionState(chosen, 100L, 0);
		ChangeExplanation transition = new ChangeExplanation(100L, ChangeDomain.INTENT,
				ChangeCause.DIRECTIVE_ORDER, TriggerSource.DECISION_ENGINE, "INVESTIGATE", "ENGAGE",
				"follows leader order: focus target", Optional.empty());
		for (Optional<DecisionResult.HoldOutcome> outcome : List.<Optional<DecisionResult.HoldOutcome>>of(
				Optional.of(new DecisionResult.HoldOutcome(DecisionResult.HoldKind.DIRECTIVE, false)),
				Optional.empty())) {
			MobBrain brain = brain();
			brain.currentIntent = engage;
			brain.currentIntentScore = 30.0;
			brain.setEffectiveDecisionIntervalTicks(10);
			brain.decisionState = state;
			brain.updateDecisionHoldContext(new DecisionResult(chosen, state, List.of(chosen), true,
					Optional.of(transition), outcome));
			MobWhy why = brain.why(105L).orElseThrow();
			assertFalse(why.holdingReasons().stream()
					.anyMatch(change -> change.cause() == ChangeCause.COOLDOWN_HOLD));
			assertFalse(why.holdingReasons().stream()
					.anyMatch(change -> change.cause() == ChangeCause.COMMITMENT_HOLD));
			assertFalse(why.holdingReasons().stream()
					.anyMatch(change -> change.cause() == ChangeCause.BELOW_MARGIN));
		}
	}

	@Test
	void staleSustainedCooldownIsExplainedDespiteUrgentBypass() {
		MobBrain brain = brain();
		Intent flee = new Intent(IntentKind.FLEE, Urgency.SURVIVAL, TARGET, null, null, 1.2, "flee");
		ScoredIntent chosen = new ScoredIntent(flee, 10.0);
		brain.currentIntent = flee;
		brain.currentIntentScore = 10.0;
		brain.setEffectiveDecisionIntervalTicks(10);
		brain.decisionState = new DecisionState(chosen, 100L,
				DecisionPolicy.ABSENCE_GRACE_DECISIONS + 1);
		brain.updateDecisionHoldContext(new DecisionResult(chosen, brain.decisionState, List.of(chosen),
				false, Optional.empty(), Optional.of(new DecisionResult.HoldOutcome(
						DecisionResult.HoldKind.STALE_COOLDOWN, false))));
		MobWhy why = brain.why(105L).orElseThrow();
		assertTrue(why.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.COOLDOWN_HOLD));
		assertFalse(why.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.COMMITMENT_HOLD));
		assertFalse(why.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.BELOW_MARGIN));
	}

	@Test
	void visibleAuthoritativeTargetSightingPopulatesBoundedLastKnownMemory() {
		MobBrain brain = brain();
		ResolvedProfile targetProfile = ProtectionPolicy.wild(
				MobProfileRegistry.vanillaDefaults().resolve("minecraft:zombie"));
		EntityObservation authoritative = new EntityObservation(TARGET, new Vec3(4, 64, 0),
				targetProfile, 1.0);
		SenseSnapshot visibleSenses = new SenseSnapshot(new Vec3(0, 64, 0), 100L, List.of(),
				List.of(TARGET), 1.0, false, authoritative, List.of(authoritative), List.of(),
				List.of());
		assertTrue(LevelRuntime.recordOwnTargetSighting(brain, brain.selfRef(), TARGET, authoritative,
				visibleSenses, "minecraft:overworld", 100L));
		SmartMobsConfig config = SmartMobsConfig.defaults();
		ThreatFact remembered = brain.memory().lastKnownOf(TARGET, 105L, config).orElseThrow();
		assertEquals(new Vec3(4, 64, 0), remembered.lastKnownPosition());
		assertEquals(100L, remembered.observedAtTick());
		assertEquals(brain.selfRef(), remembered.observer());

		// An invisible target is never recorded, and a missing authoritative observation is ignored.
		SenseSnapshot invisible = new SenseSnapshot(new Vec3(0, 64, 0), 110L, List.of(), List.of(),
				1.0, false, null, List.of(), List.of(), List.of());
		assertFalse(LevelRuntime.recordOwnTargetSighting(brain, brain.selfRef(), TARGET, null,
				invisible, "minecraft:overworld", 110L));
		assertFalse(LevelRuntime.recordOwnTargetSighting(brain, brain.selfRef(), TARGET, authoritative,
				invisible, "minecraft:overworld", 110L));
		assertEquals(100L, brain.memory().lastKnownOf(TARGET, 110L, config).orElseThrow()
				.observedAtTick());
	}

	@Test
	void holdsAreNotLoggedBySelectionReconciliation() {
		MobBrain brain = brain();
		brain.targetRef = TARGET;
		brain.targetSelection = new TargetSelection(TARGET, new Vec3(3, 64, 0), 20.0, -1L, false,
				false, false, "keeping current target");
		MobWhy why = brain.why(1L).orElseThrow();
		assertFalse(why.holdingReasons().isEmpty());
		assertTrue(brain.changeLog().isEmpty());
	}
}
