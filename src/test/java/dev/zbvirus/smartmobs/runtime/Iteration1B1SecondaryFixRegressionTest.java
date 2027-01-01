package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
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
import dev.zbvirus.smartmobs.core.api.TargetView;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.behavior.coordinated.FocusTargetBehavior;
import dev.zbvirus.smartmobs.core.decision.DecisionResult;
import dev.zbvirus.smartmobs.core.decision.DecisionState;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.core.target.TargetIncumbent;
import dev.zbvirus.smartmobs.core.target.TargetSelection;
import dev.zbvirus.smartmobs.core.target.TargetSelector;
import dev.zbvirus.smartmobs.core.target.TargetSource;
import org.junit.jupiter.api.Test;

class Iteration1B1SecondaryFixRegressionTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-0000000001a0");
	private static final EntityRef SELF = new EntityRef(SELF_ID, EntityKind.HOSTILE_MOB);
	private static final EntityRef TARGET = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-0000000001a1"), EntityKind.PLAYER);
	private static final EntityRef OTHER = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-0000000001a2"), EntityKind.PLAYER);
	private static final Vec3 ZERO = new Vec3(0, 0, 0);
	private final MobProfileRegistry registry = MobProfileRegistry.vanillaDefaults();

	private ResolvedProfile zombie() {
		return ProtectionPolicy.wild(registry.resolve("minecraft:zombie"));
	}

	private ResolvedProfile player() {
		return ProtectionPolicy.wild(new MobProfile("minecraft:player", MobCategory.ANIMAL,
				Set.of(), 0.1, 20.0));
	}

	private RuleSnapshot normal() {
		return new RuleSnapshot(true, true, Difficulty.NORMAL, 0);
	}

	private MobBrain brain() {
		return new MobBrain(SELF_ID, SELF, zombie());
	}

	private ThreatFact fact(EntityRef target, Vec3 pos, long tick) {
		return new ThreatFact(target, pos, tick, SELF, OVERWORLD, 0.9);
	}

	@Test
	void relativeCommitmentPointFallbackAndRememberedAnchorHelper() {
		MobBrain brain = brain();
		Vec3 anchor = new Vec3(5, 64, 0);
		Vec3 point = new Vec3(10, 64, 0);
		brain.commitDestination(point, IntentKind.KITE, TARGET, DestinationKind.KITE, true,
				point.subtract(anchor), 100L);
		assertEquals(point, MobBrain.resolveCommittedPoint(brain.destinationCommitment(), null));
		assertEquals(new Vec3(12, 64, 0),
				MobBrain.resolveCommittedPoint(brain.destinationCommitment(), new Vec3(7, 64, 0)));

		Vec3 remembered = new Vec3(7, 64, 0);
		brain.memory.recordLastKnown(fact(TARGET, remembered, 100L));
		assertEquals(remembered, LevelRuntime.resolveRememberedAnchor(brain, TARGET, 105L,
				SmartMobsConfig.defaults()));
		assertNull(LevelRuntime.resolveRememberedAnchor(brain, TARGET, 100_000L,
				SmartMobsConfig.defaults()));
		assertNull(LevelRuntime.resolveRememberedAnchor(brain, OTHER, 105L,
				SmartMobsConfig.defaults()));
	}

	@Test
	void unloadedGrudgeAndThreatAreSkippedSoLoadedIncumbentSurvives() {
		TargetSelector selector = new TargetSelector();
		ResolvedProfile zombie = zombie();
		ThreatFact unloadedGrudge = fact(OTHER, new Vec3(1, 64, 0), 104L);
		MemoryView memory = new MemoryView(List.of(unloadedGrudge), List.of(), List.of(), 105L);
		EntityObservation currentObs = new EntityObservation(OTHER, new Vec3(1, 64, 0), player(), 1.0);
		SenseSnapshot senses = new SenseSnapshot(new Vec3(0, 64, 0), 105L,
				List.of(fact(OTHER, new Vec3(1, 64, 0), 104L)), List.of(), 1.0, false,
				currentObs, List.of(), List.of(), List.of());
		TargetIncumbent incumbent = new TargetIncumbent(TARGET, 0L, new Vec3(30, 64, 0), true,
				TargetSource.TARGET_SELECTOR);
		DecisionContext ctx = new DecisionContext(SELF, zombie, senses, memory, GroupView.ungrouped(),
				normal(), 105L, TargetView.empty());

		TargetSelection filtered = selector.select(ctx, incumbent, OVERWORLD,
				id -> id.equals(TARGET.id())).orElseThrow();
		assertEquals(TARGET, filtered.target());
		assertFalse(filtered.switched());

		// Without loaded filtering the fresh unloaded attacker wins.
		TargetSelection unfiltered = selector.select(ctx, incumbent, OVERWORLD).orElseThrow();
		assertEquals(OTHER, unfiltered.target());

		// No incumbent: a lone unloaded current observation/threat is not selected under filtering.
		DecisionContext noIncumbent = new DecisionContext(SELF, zombie, senses, memory,
				GroupView.ungrouped(), normal(), 105L, TargetView.empty());
		assertTrue(selector.select(noIncumbent, null, OVERWORLD,
				id -> id.equals(TARGET.id())).isEmpty());

		MemoryView filteredMemory = LevelRuntime.filterUnloadedMemory(memory,
				id -> id.equals(TARGET.id()));
		assertTrue(filteredMemory.attackerGrudges().isEmpty());
		assertTrue(filteredMemory.lastKnownPositions().isEmpty());

		// Rejecting a fresh-unloaded selection never clears a different valid incumbent.
		assertFalse(LevelRuntime.shouldClearIncumbentAfterSelectionRejection(true, TARGET));
		assertTrue(LevelRuntime.shouldClearIncumbentAfterSelectionRejection(false, TARGET));
		assertFalse(LevelRuntime.shouldClearIncumbentAfterSelectionRejection(false, null));
	}

	@Test
	void unloadedGraceSurvivesFinalReconciliationWithoutReleasingDestination() {
		MobBrain brain = brain();
		brain.targetRef = TARGET;
		brain.targetSinceTick = 50L;
		brain.targetUnloadedSinceTick = 100L;
		brain.lastTargetPos = new Vec3(4, 64, 0);
		TargetSelection selection = new TargetSelection(TARGET, new Vec3(4, 64, 0), 20.0, -1L,
				false, false, false, "keeping current target while temporarily unloaded");
		brain.targetSelection = selection;
		brain.commitDestination(new Vec3(6, 64, 0), IntentKind.SEEK_COVER, TARGET,
				DestinationKind.COVER, true, new Vec3(2, 0, 0), 100L);

		assertTrue(LevelRuntime.isHeldUnloadedGraceTarget(brain, TARGET));
		LevelRuntime.handleUnloadedFinalIntentTarget(brain, TARGET, 110L);
		assertEquals(TARGET, brain.targetRef());
		assertEquals(50L, brain.targetSinceTick);
		assertTrue(brain.isTargetUnloadedGraceActive());
		assertEquals(100L, brain.targetUnloadedSinceTick());
		assertEquals(new Vec3(4, 64, 0), brain.lastTargetPos());
		assertEquals(selection, brain.targetSelection());
		assertNotNull(brain.destinationCommitment());

		// Once grace is inactive the same unloaded final target is rejected as before.
		MobBrain rejected = brain();
		rejected.targetRef = TARGET;
		rejected.targetSinceTick = 50L;
		rejected.lastTargetPos = new Vec3(4, 64, 0);
		rejected.clearTargetUnloadedGrace();
		rejected.commitDestination(new Vec3(6, 64, 0), IntentKind.FLEE, TARGET,
				DestinationKind.ESCAPE, false, ZERO, 100L);
		LevelRuntime.handleUnloadedFinalIntentTarget(rejected, TARGET, 110L);
		assertNull(rejected.targetRef());
		assertNull(rejected.lastTargetPos());
		assertNull(rejected.destinationCommitment());
	}

	@Test
	void invalidDirectiveTargetIsSanitizedToAuthoritativeFallbackForCoordinatedBehaviors() {
		GroupDirective directive = new GroupDirective(DirectiveKind.FOCUS_TARGET, SELF, TARGET, null,
				Urgency.TACTICAL, 10L);
		GroupView group = new GroupView(Optional.of(SELF), List.of(OTHER), List.of(), 1,
				Optional.of(directive), 10L);
		GroupView sanitized = LevelRuntime.sanitizeDirectiveTarget(group, true, false, OTHER);
		assertEquals(Optional.of(OTHER), sanitized.directive().orElseThrow().target() == null
				? Optional.empty() : Optional.of(sanitized.directive().orElseThrow().target()));
		assertEquals(OTHER, sanitized.directive().orElseThrow().target());

		GroupView withoutFallback = LevelRuntime.sanitizeDirectiveTarget(group, true, false, null);
		assertNull(withoutFallback.directive().orElseThrow().target());

		DecisionContext ctx = new DecisionContext(SELF, zombie(), SenseSnapshot.empty(new Vec3(0, 64, 0), 20L),
				new MemoryView(List.of(), List.of(), List.of(), 20L), sanitized, normal(), 20L,
				TargetView.empty());
		ScoredIntent proposal = new FocusTargetBehavior().propose(ctx).orElseThrow();
		assertEquals(IntentKind.ENGAGE, proposal.intent().kind());
		assertEquals(OTHER, proposal.intent().target());
	}

	@Test
	void holdReasonsMatchLaneGatesAndRequireRivalMarginDecision() {
		for (Urgency urgency : List.of(Urgency.EMERGENCY, Urgency.SURVIVAL)) {
			MobBrain brain = brain();
			Intent urgent = new Intent(IntentKind.FLEE, urgency, TARGET, null, null, 1.2, "urgent");
			brain.currentIntent = urgent;
			brain.currentIntentScore = 50.0;
			brain.setEffectiveDecisionIntervalTicks(10);
			brain.decisionState = new DecisionState(new ScoredIntent(urgent, 50.0), 100L, 0);
			MobWhy why = brain.why(105L).orElseThrow();
			assertFalse(why.holdingReasons().stream()
					.anyMatch(change -> change.cause() == ChangeCause.COOLDOWN_HOLD), urgency.name());
			assertFalse(why.holdingReasons().stream()
					.anyMatch(change -> change.cause() == ChangeCause.COMMITMENT_HOLD), urgency.name());
			assertFalse(why.holdingReasons().stream()
					.anyMatch(change -> change.cause() == ChangeCause.BELOW_MARGIN), urgency.name());
		}

		MobBrain idleBrain = brain();
		Intent idle = new Intent(IntentKind.IDLE, Urgency.IDLE, null, null, null, 0.0, "idle");
		idleBrain.currentIntent = idle;
		idleBrain.currentIntentScore = 0.0;
		idleBrain.setEffectiveDecisionIntervalTicks(10);
		idleBrain.decisionState = new DecisionState(new ScoredIntent(idle, 0.0), 100L, 0);
		MobWhy earlyIdle = idleBrain.why(105L).orElseThrow();
		assertTrue(earlyIdle.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.COOLDOWN_HOLD));
		assertFalse(earlyIdle.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.COMMITMENT_HOLD));
		assertFalse(earlyIdle.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.BELOW_MARGIN));
		MobWhy marginIdle = idleBrain.why(115L).orElseThrow();
		assertTrue(marginIdle.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.BELOW_MARGIN));

		// No rival candidate in the last decision: omit false BELOW_MARGIN.
		DecisionResult noRival = new DecisionResult(new ScoredIntent(idle, 0.0),
				new DecisionState(new ScoredIntent(idle, 0.0), 100L, 0),
				List.of(new ScoredIntent(idle, 0.0)), false);
		idleBrain.updateDecisionHoldContext(noRival);
		assertFalse(idleBrain.why(130L).orElseThrow().holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.BELOW_MARGIN));

		// Absent incumbent: absence grace/proposal missing, not a rival margin hold.
		MobBrain absentBrain = brain();
		Intent engage = new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, null, 1.1, "engage");
		absentBrain.currentIntent = engage;
		absentBrain.currentIntentScore = 40.0;
		absentBrain.setEffectiveDecisionIntervalTicks(10);
		absentBrain.decisionState = new DecisionState(new ScoredIntent(engage, 40.0), 100L, 1);
		MobWhy absentWhy = absentBrain.why(130L).orElseThrow();
		assertFalse(absentWhy.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.BELOW_MARGIN));
		assertTrue(absentWhy.holdingReasons().stream()
				.anyMatch(change -> change.cause() == ChangeCause.PROPOSAL_MISSING));
	}

	@Test
	void destinationValidationDeadlineTracksCommitMarkAndRelease() {
		MobBrain brain = brain();
		brain.commitDestination(new Vec3(5, 64, 5), IntentKind.FLEE, TARGET,
				DestinationKind.ESCAPE, false, ZERO, 100L);
		assertEquals(120L, brain.destinationValidationDueTick());
		assertFalse(brain.isDestinationValidationDue(119L));
		assertTrue(brain.isDestinationValidationDue(120L));
		brain.markDestinationValidated(120L);
		assertEquals(140L, brain.destinationValidationDueTick());
		brain.markDestinationValidationQueued(140L);
		assertEquals(140L, brain.destinationValidationQueuedTick());
		brain.clearDestination();
		assertTrue(brain.destinationValidationDueTick() < 0L);
		assertTrue(brain.destinationValidationQueuedTick() < 0L);
	}
}
