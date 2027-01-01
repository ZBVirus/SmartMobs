package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DecisionPolicy;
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
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DecisionEngine;
import dev.zbvirus.smartmobs.core.decision.DecisionResult;
import dev.zbvirus.smartmobs.core.decision.DecisionState;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.core.pack.PackTargetPolicy;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.core.target.TargetSelection;
import dev.zbvirus.smartmobs.core.target.TargetSource;
import org.junit.jupiter.api.Test;

class FinalCorrectionRegressionTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-0000000007a0");
	private static final EntityRef SELF = new EntityRef(SELF_ID, EntityKind.HOSTILE_MOB);
	private static final EntityRef TARGET = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-0000000007a1"), EntityKind.PLAYER);
	private static final EntityRef OTHER = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-0000000007a2"), EntityKind.PLAYER);
	private static final EntityRef OBSERVER = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-0000000007a9"), EntityKind.HOSTILE_MOB);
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

	private Intent intent(IntentKind kind, EntityRef target, String reason) {
		return new Intent(kind, Urgency.TACTICAL, target, null, null, 1.1, reason);
	}

	private ThreatFact fact(EntityRef target, Vec3 pos, long tick) {
		return new ThreatFact(target, pos, tick, OBSERVER, OVERWORLD, 0.9);
	}

	private boolean hasCause(MobWhy why, ChangeCause cause) {
		return why.holdingReasons().stream().anyMatch(change -> change.cause() == cause);
	}

	@Test
	void filteredDecisionFactsExcludeUnloadedPackTargetsFromSensesAndMemory() {
		ThreatFact unloaded = fact(TARGET, new Vec3(3, 64, 0), 100L);
		ThreatFact loaded = fact(OTHER, new Vec3(2, 64, 0), 100L);
		MemoryView memory = new MemoryView(List.of(unloaded, loaded), List.of(unloaded, loaded), List.of(),
				105L);
		EntityObservation targetObs = new EntityObservation(TARGET, new Vec3(3, 64, 0), player(), 1.0);
		EntityObservation otherObs = new EntityObservation(OTHER, new Vec3(2, 64, 0), player(), 1.0);
		SenseSnapshot senses = new SenseSnapshot(new Vec3(0, 64, 0), 105L,
				List.of(unloaded, loaded), List.of(TARGET, OTHER), 1.0, false, targetObs,
				List.of(targetObs, otherObs), List.of(), List.of());

		MemoryView filteredMemory = LevelRuntime.filterUnloadedMemory(memory,
				id -> id.equals(OTHER.id()));
		assertEquals(1, filteredMemory.attackerGrudges().size());
		assertEquals(OTHER.id(), filteredMemory.attackerGrudges().get(0).target().id());
		assertEquals(1, filteredMemory.lastKnownPositions().size());

		SenseSnapshot filteredSenses = LevelRuntime.filterUnloadedSenses(senses,
				id -> id.equals(OTHER.id()));
		assertTrue(filteredSenses.threats().stream()
				.noneMatch(f -> f != null && f.target().id().equals(TARGET.id())));
		assertNull(filteredSenses.currentTarget());
		assertEquals(1, filteredSenses.nearbyEntities().size());
		assertEquals(OTHER.id(), filteredSenses.nearbyEntities().get(0).entity().id());
		assertEquals(List.of(OTHER), filteredSenses.visibleEntities());

		// With every unloaded fact removed, pack selection cannot propose the unloaded grudge.
		SenseSnapshot noLoadedSenses = LevelRuntime.filterUnloadedSenses(senses, id -> false);
		MemoryView noLoadedMemory = LevelRuntime.filterUnloadedMemory(memory, id -> false);
		assertTrue(noLoadedSenses.threats().isEmpty());
		assertTrue(noLoadedSenses.nearbyEntities().isEmpty());
		assertTrue(noLoadedMemory.attackerGrudges().isEmpty());
		assertTrue(PackTargetPolicy.selectTarget(new Vec3(0, 64, 0), noLoadedSenses, noLoadedMemory,
				OVERWORLD, 105L, 200).isEmpty());
		// Loaded facts survive filtering.
		assertTrue(PackTargetPolicy.selectTarget(new Vec3(0, 64, 0),
				LevelRuntime.filterUnloadedSenses(senses, id -> id.equals(TARGET.id())),
				LevelRuntime.filterUnloadedMemory(memory, id -> id.equals(TARGET.id())),
				OVERWORLD, 105L, 200).isPresent());
	}

	@Test
	void rejectedFinalIntentTargetOnlyClearsMatchingAuthorityAndPreservesIncumbent() {
		MobBrain brain = brain();
		brain.targetRef = OTHER;
		brain.targetSinceTick = 10L;
		brain.lastTargetPos = new Vec3(9, 64, 9);
		brain.targetSelection = new TargetSelection(OTHER, new Vec3(9, 64, 9), 20.0, -1L,
				false, false, false, "keeping current target");
		brain.commitDestination(new Vec3(4, 64, 4), IntentKind.FLEE, OTHER,
				DestinationKind.ESCAPE, false, ZERO, 90L);

		LevelRuntime.rejectFinalIntentTarget(brain, TARGET, 110L);
		assertSame(OTHER, brain.targetRef());
		assertEquals(new Vec3(9, 64, 9), brain.lastTargetPos());
		assertNotNull(brain.destinationCommitment());
		assertTrue(brain.changeLog().snapshot().stream()
				.noneMatch(change -> change.cause() == ChangeCause.TARGET_LOST));

		// Rejecting the incumbent itself clears it and records TARGET_LOST (before destination invalid).
		LevelRuntime.rejectFinalIntentTarget(brain, OTHER, 120L);
		assertNull(brain.targetRef());
		assertNull(brain.lastTargetPos());
		assertNull(brain.destinationCommitment());
		List<ChangeExplanation> changes = brain.changeLog().snapshot();
		assertTrue(changes.stream().anyMatch(change -> change.cause() == ChangeCause.TARGET_LOST
				&& change.domain() == ChangeDomain.TARGET));
		assertEquals(ChangeCause.DESTINATION_INVALID, brain.changeLog().latest().orElseThrow().cause());
		assertTrue(LevelRuntime.shouldEmitChangeDebug(changes.stream()
				.filter(change -> change.cause() == ChangeCause.TARGET_LOST).findFirst().orElse(null)));

		// Owned-vanilla cleanup only runs when the failed target matches the owned target.
		assertTrue(LevelRuntime.shouldClearOwnedTargetForFailedTarget(true, OTHER, OTHER));
		assertFalse(LevelRuntime.shouldClearOwnedTargetForFailedTarget(true, OTHER, TARGET));
		assertFalse(LevelRuntime.shouldClearOwnedTargetForFailedTarget(false, OTHER, OTHER));
	}

	@Test
	void heldUnloadedGraceSurvivesFinalReconciliationAndKeepsCommitment() {
		MobBrain brain = brain();
		brain.targetRef = TARGET;
		brain.targetSinceTick = 50L;
		brain.targetUnloadedSinceTick = 100L;
		brain.lastTargetPos = new Vec3(4, 64, 0);
		brain.commitDestination(new Vec3(6, 64, 0), IntentKind.SEEK_COVER, TARGET,
				DestinationKind.COVER, true, new Vec3(2, 0, 0), 100L);

		assertEquals(LevelRuntime.FinalIntentTargetResult.HELD,
				LevelRuntime.handleUnloadedFinalIntentTarget(brain, TARGET, 110L));
		assertSame(TARGET, brain.targetRef());
		assertTrue(brain.isTargetUnloadedGraceActive());

		Intent engage = intent(IntentKind.ENGAGE, TARGET, "engage");
		Intent packHunt = intent(IntentKind.PACK_HUNT, TARGET, "wild-pack-hunt");
		assertFalse(LevelRuntime.shouldReleaseDestinationOnIntentExit(brain, engage, IntentKind.ENGAGE));
		assertFalse(LevelRuntime.shouldReleaseDestinationOnIntentExit(brain, packHunt,
				IntentKind.PACK_HUNT));
		assertTrue(LevelRuntime.shouldReleaseDestinationOnIntentExit(brain,
				intent(IntentKind.IDLE, null, "idle"), IntentKind.IDLE));
		LevelRuntime.reconcileDestinationCommitment(brain, engage, null, new Vec3(0, 64, 0),
				p -> true, null, 110L);
		assertNotNull(brain.destinationCommitment());
		assertEquals(1, brain.destinationRevision());

		MobBrain expired = brain();
		expired.targetRef = TARGET;
		expired.lastTargetPos = new Vec3(4, 64, 0);
		expired.clearTargetUnloadedGrace();
		assertEquals(LevelRuntime.FinalIntentTargetResult.REJECTED,
				LevelRuntime.handleUnloadedFinalIntentTarget(expired, TARGET, 110L));
		assertNull(expired.targetRef());
	}

	@Test
	void packHuntReconciliationRecordsMatchingSelectionAndTargetChangeOnce() {
		MobBrain brain = brain();
		Intent packHunt = intent(IntentKind.PACK_HUNT, TARGET, "wild-pack-hunt");
		assertTrue(LevelRuntime.reconcileFinalIntentTargetState(brain, packHunt, IntentKind.PACK_HUNT,
				TARGET, new Vec3(3, 64, 0), zombie(), player(), normal(), false,
				GroupView.ungrouped(), 100L));
		assertEquals(TARGET, brain.targetRef());
		assertNotNull(brain.targetSelection());
		assertEquals(TARGET, brain.targetSelection().target());
		assertEquals(TargetSource.PACK, brain.targetSelection().source());
		assertEquals("wild-pack-hunt", brain.targetSelection().reason());
		assertEquals(ChangeCause.TARGET_ACQUIRED, brain.changeLog().latest().orElseThrow().cause());

		Intent switchPack = intent(IntentKind.PACK_HUNT, OTHER, "wild-pack-hunt");
		assertTrue(LevelRuntime.reconcileFinalIntentTargetState(brain, switchPack, IntentKind.PACK_HUNT,
				OTHER, new Vec3(2, 64, 0), zombie(), player(), normal(), false,
				GroupView.ungrouped(), 110L));
		assertEquals(OTHER, brain.targetRef());
		assertEquals(OTHER, brain.targetSelection().target());
		assertEquals(TargetSource.PACK, brain.targetSelection().source());
		assertEquals(ChangeCause.TARGET_SWITCHED, brain.changeLog().latest().orElseThrow().cause());
	}

	@Test
	void holdGatesDistinguishAbsenceGraceStaleAndPresentStates() {
		assertTrue(DecisionEngine.HoldGates.cooldownHoldApplies(IntentKind.ENGAGE, Urgency.TACTICAL, 0));
		assertTrue(DecisionEngine.HoldGates.commitmentHoldApplies(IntentKind.ENGAGE, Urgency.TACTICAL, 0));
		// During absence grace neither cooldown nor commitment holds a normal incumbent.
		assertFalse(DecisionEngine.HoldGates.cooldownHoldApplies(IntentKind.ENGAGE, Urgency.TACTICAL, 1));
		assertFalse(DecisionEngine.HoldGates.commitmentHoldApplies(IntentKind.ENGAGE, Urgency.TACTICAL, 1));
		// Stale absence restores only cooldown; commitment never applies while absent.
		int stale = DecisionPolicy.ABSENCE_GRACE_DECISIONS + 1;
		assertTrue(DecisionEngine.HoldGates.cooldownHoldApplies(IntentKind.ENGAGE, Urgency.TACTICAL, stale));
		assertFalse(DecisionEngine.HoldGates.commitmentHoldApplies(IntentKind.ENGAGE, Urgency.TACTICAL, stale));
		// IDLE keeps cooldown but never commitment.
		assertTrue(DecisionEngine.HoldGates.cooldownHoldApplies(IntentKind.IDLE, Urgency.IDLE, 1));
		assertFalse(DecisionEngine.HoldGates.commitmentHoldApplies(IntentKind.IDLE, Urgency.IDLE, 1));
		// Urgent gates bypass everything.
		assertFalse(DecisionEngine.HoldGates.cooldownHoldApplies(IntentKind.FLEE, Urgency.EMERGENCY, 0));
		assertFalse(DecisionEngine.HoldGates.commitmentHoldApplies(IntentKind.FLEE, Urgency.SURVIVAL, 0));
	}

	@Test
	void whyReportsAbsenceGraceWithoutFalseCooldownCommitmentOrMarginHolds() {
		MobBrain absentBrain = brain();
		Intent engage = intent(IntentKind.ENGAGE, TARGET, "engage");
		absentBrain.currentIntent = engage;
		absentBrain.currentIntentScore = 42.0;
		absentBrain.setEffectiveDecisionIntervalTicks(10);
		absentBrain.decisionState = new DecisionState(new ScoredIntent(engage, 42.0), 100L, 1);
		MobWhy grace = absentBrain.why(105L).orElseThrow();
		assertFalse(hasCause(grace, ChangeCause.COMMITMENT_HOLD));
		assertFalse(hasCause(grace, ChangeCause.COOLDOWN_HOLD));
		assertTrue(hasCause(grace, ChangeCause.PROPOSAL_MISSING));

		MobBrain staleBrain = brain();
		staleBrain.currentIntent = engage;
		staleBrain.currentIntentScore = 42.0;
		staleBrain.setEffectiveDecisionIntervalTicks(10);
		staleBrain.decisionState = new DecisionState(new ScoredIntent(engage, 42.0), 100L,
				DecisionPolicy.ABSENCE_GRACE_DECISIONS + 1);
		MobWhy stale = staleBrain.why(105L).orElseThrow();
		assertTrue(hasCause(stale, ChangeCause.COOLDOWN_HOLD));
		assertFalse(hasCause(stale, ChangeCause.COMMITMENT_HOLD));
		assertFalse(hasCause(stale, ChangeCause.BELOW_MARGIN));

		// A transition that actually selected a new intent clears margin evaluation.
		MobBrain transitionBrain = brain();
		transitionBrain.currentIntent = engage;
		transitionBrain.currentIntentScore = 20.0;
		transitionBrain.setEffectiveDecisionIntervalTicks(10);
		DecisionState state = new DecisionState(new ScoredIntent(engage, 20.0), 100L, 0);
		transitionBrain.decisionState = state;
		ScoredIntent rival = new ScoredIntent(intent(IntentKind.INVESTIGATE, TARGET, "rival"), 30.0);
		ChangeExplanation transition = new ChangeExplanation(100L, ChangeDomain.INTENT,
				ChangeCause.STRONGER_OPTION, TriggerSource.DECISION_ENGINE, "ENGAGE", "ENGAGE", "kept",
				Optional.empty());
		transitionBrain.updateDecisionHoldContext(new DecisionResult(
				new ScoredIntent(engage, 20.0), state, List.of(new ScoredIntent(engage, 20.0), rival),
				true, Optional.of(transition)));
		assertFalse(hasCause(transitionBrain.why(125L).orElseThrow(), ChangeCause.BELOW_MARGIN));

		transitionBrain.updateDecisionHoldContext(new DecisionResult(
				new ScoredIntent(engage, 20.0), state, List.of(new ScoredIntent(engage, 20.0), rival),
				false));
		assertTrue(hasCause(transitionBrain.why(126L).orElseThrow(), ChangeCause.BELOW_MARGIN));
	}

	@Test
	void whySelectionMatchesTargetAuthorityAndFallsBackWhenMissingOrStale() {
		MobBrain brain = brain();
		brain.targetRef = TARGET;
		brain.targetSource = TargetSource.PACK;
		brain.lastTargetPos = new Vec3(4, 64, 4);
		brain.targetSelection = null;
		TargetSelection synthesized = brain.why(20L).orElseThrow().target().orElseThrow();
		assertEquals(TARGET, synthesized.target());
		assertEquals(TargetSource.PACK, synthesized.source());
		assertEquals(new Vec3(4, 64, 4), synthesized.position());
		assertFalse(synthesized.reason().isBlank());

		brain.targetSelection = new TargetSelection(OTHER, new Vec3(2, 64, 0), 20.0, -1L, false,
				false, false, "stale selection");
		TargetSelection matched = brain.why(21L).orElseThrow().target().orElseThrow();
		assertEquals(TARGET, matched.target());

		brain.targetSelection = new TargetSelection(TARGET, new Vec3(5, 64, 0), 20.0, -1L, false,
				false, false, "matching selection");
		assertSame(brain.targetSelection, brain.why(22L).orElseThrow().target().orElseThrow());

		brain.targetRef = null;
		brain.targetSelection = null;
		assertTrue(brain.why(23L).orElseThrow().target().isEmpty());
	}

	@Test
	void debugTargetReasonFallsBackToLatestChangeThenIntent() {
		MobBrain brain = brain();
		Intent engage = intent(IntentKind.ENGAGE, TARGET, "visible intent reason");
		TargetSelection stale = new TargetSelection(OTHER, new Vec3(1, 64, 0), 0.0, -1L, false, false,
				false, "stale reason");
		brain.recordChange(new ChangeExplanation(10L, ChangeDomain.TARGET, ChangeCause.TARGET_ACQUIRED,
				TriggerSource.SENSOR, "", "PLAYER", "damaged by attacker", Optional.empty()));
		assertEquals("damaged by attacker",
				LevelRuntime.resolveDebugTargetReason(brain, stale, TARGET, engage));
		assertEquals("visible intent reason",
				LevelRuntime.resolveDebugTargetReason(brain(), null, TARGET, engage));

		TargetSelection matching = new TargetSelection(TARGET, new Vec3(1, 64, 0), 0.0, -1L, false,
				false, false, "matching reason");
		assertEquals("matching reason",
				LevelRuntime.resolveDebugTargetReason(brain, matching, TARGET, engage));
	}

	@Test
	void evictionAndRejectionRecordAndEmitTargetLossBeforeDestinationInvalid() {
		List<ChangeExplanation> listened = new ArrayList<>();
		MobBrain evicted = brain();
		evicted.setChangeListener(listened::add);
		evicted.targetRef = TARGET;
		evicted.lastTargetPos = new Vec3(1, 64, 1);
		evicted.commitDestination(new Vec3(4, 64, 4), IntentKind.FLEE, TARGET,
				DestinationKind.ESCAPE, false, ZERO, 10L);
		evicted.onTargetEvicted(TARGET.id(), 40L);
		assertNull(evicted.targetRef());
		assertNull(evicted.destinationCommitment());
		List<ChangeExplanation> changes = evicted.changeLog().snapshot();
		assertTrue(changes.stream().anyMatch(c -> c.domain() == ChangeDomain.TARGET
				&& c.cause() == ChangeCause.TARGET_LOST));
		assertTrue(changes.stream().anyMatch(c -> c.cause() == ChangeCause.TARGET_LOST
				&& LevelRuntime.shouldEmitChangeDebug(c)));
		assertEquals(ChangeCause.DESTINATION_INVALID, changes.get(0).cause());
		assertEquals(ChangeCause.TARGET_LOST, changes.get(1).cause());
		assertTrue(listened.stream().anyMatch(c -> c.cause() == ChangeCause.TARGET_LOST));

		List<ChangeExplanation> rejectionListened = new ArrayList<>();
		MobBrain rejected = brain();
		rejected.setChangeListener(rejectionListened::add);
		rejected.targetRef = TARGET;
		rejected.lastTargetPos = new Vec3(1, 64, 1);
		rejected.commitDestination(new Vec3(4, 64, 4), IntentKind.FLEE, TARGET,
				DestinationKind.ESCAPE, false, ZERO, 10L);
		LevelRuntime.rejectFinalIntentTarget(rejected, TARGET, 50L);
		assertNull(rejected.targetRef());
		List<ChangeExplanation> rejectedChanges = rejected.changeLog().snapshot();
		assertEquals(ChangeCause.DESTINATION_INVALID, rejectedChanges.get(0).cause());
		assertEquals(ChangeCause.TARGET_LOST, rejectedChanges.get(1).cause());
		assertTrue(rejectionListened.stream().anyMatch(c -> c.cause() == ChangeCause.TARGET_LOST));
	}
}
