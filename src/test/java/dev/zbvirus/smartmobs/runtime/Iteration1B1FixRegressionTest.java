package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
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
import dev.zbvirus.smartmobs.core.decision.DestinationCommitment;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.core.target.TargetIncumbent;
import dev.zbvirus.smartmobs.core.target.TargetSelection;
import dev.zbvirus.smartmobs.core.target.TargetSelector;
import dev.zbvirus.smartmobs.core.target.TargetSource;
import org.junit.jupiter.api.Test;

class Iteration1B1FixRegressionTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-0000000001a0");
	private static final EntityRef SELF = new EntityRef(SELF_ID, EntityKind.HOSTILE_MOB);
	private static final EntityRef TARGET = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-0000000001a1"), EntityKind.PLAYER);
	private static final EntityRef OTHER = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-0000000001a2"), EntityKind.PLAYER);
	private static final EntityRef OBSERVER = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-0000000001a9"), EntityKind.HOSTILE_MOB);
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

	private ThreatFact fact(EntityRef target, Vec3 pos, long tick) {
		return new ThreatFact(target, pos, tick, OBSERVER, OVERWORLD, 0.9);
	}

	private boolean hasCause(MobWhy why, ChangeCause cause) {
		return why.holdingReasons().stream().anyMatch(change -> change.cause() == cause);
	}

	@Test
	void targetRelativeCommitmentFallsBackToStoredPointWhenAnchorUnavailable() {
		MobBrain brain = brain();
		Vec3 point = new Vec3(10, 64, 0);
		DestinationCommitment commitment = brain.commitDestination(point, IntentKind.KITE, TARGET,
				DestinationKind.KITE, true, new Vec3(5, 0, 0), 100L);
		assertEquals(point, MobBrain.resolveCommittedPoint(commitment, null));
		assertEquals(new Vec3(12, 64, 0),
				MobBrain.resolveCommittedPoint(commitment, new Vec3(7, 64, 0)));
	}

	@Test
	void rememberedAnchorResolvesFromMemoryWhenUnloaded() {
		MobBrain brain = brain();
		Vec3 remembered = new Vec3(7, 64, 7);
		brain.memory().recordLastKnown(fact(TARGET, remembered, 100L));
		assertEquals(remembered, LevelRuntime.resolveRememberedAnchor(brain, TARGET, 110L,
				SmartMobsConfig.defaults()));
		assertNull(LevelRuntime.resolveRememberedAnchor(brain, OTHER, 110L,
				SmartMobsConfig.defaults()));
	}

	@Test
	void unloadedAttackerGrudgeDoesNotStarveOrClearLoadedIncumbent() {
		TargetSelector selector = new TargetSelector();
		EntityObservation challengerObs = new EntityObservation(OTHER, new Vec3(2, 64, 0), player(), 1.0);
		SenseSnapshot senses = new SenseSnapshot(new Vec3(0, 64, 0), 105L, List.of(), List.of(), 1.0,
				false, null, List.of(challengerObs), List.of(), List.of());
		MemoryView memory = new MemoryView(
				List.of(fact(OTHER, new Vec3(2, 64, 0), 100L)), List.of(), List.of(), 105L);
		TargetIncumbent incumbent = new TargetIncumbent(TARGET, 0L, new Vec3(30, 64, 0), true,
				TargetSource.TARGET_SELECTOR);
		DecisionContext ctx = new DecisionContext(SELF, zombie(), senses, memory, GroupView.ungrouped(),
				normal(), 105L, TargetView.empty());

		// Without loaded filtering the unloaded attacker would win and starve the incumbent.
		TargetSelection unfiltered = selector.select(ctx, incumbent, OVERWORLD).orElseThrow();
		assertEquals(OTHER, unfiltered.target());

		// With loaded filtering the unloaded attacker is skipped and the loaded incumbent is kept.
		TargetSelection filtered = selector.select(ctx, incumbent, OVERWORLD,
				id -> id.equals(TARGET.id())).orElseThrow();
		assertEquals(TARGET, filtered.target());
		assertFalse(filtered.switched());
	}

	@Test
	void filterUnloadedMemoryDropsUnloadedGrudgesAndLastKnownFacts() {
		MemoryView memory = new MemoryView(
				List.of(fact(TARGET, new Vec3(1, 64, 0), 100L), fact(OTHER, new Vec3(2, 64, 0), 100L)),
				List.of(fact(TARGET, new Vec3(3, 64, 0), 100L), fact(OTHER, new Vec3(4, 64, 0), 100L)),
				List.of(), 110L);
		MemoryView filtered = LevelRuntime.filterUnloadedMemory(memory, id -> id.equals(OTHER.id()));
		assertEquals(1, filtered.attackerGrudges().size());
		assertEquals(OTHER.id(), filtered.attackerGrudges().get(0).target().id());
		assertEquals(1, filtered.lastKnownPositions().size());
		assertEquals(OTHER.id(), filtered.lastKnownPositions().get(0).target().id());
		assertTrue(LevelRuntime.shouldClearIncumbentAfterSelectionRejection(false, TARGET));
		assertFalse(LevelRuntime.shouldClearIncumbentAfterSelectionRejection(true, TARGET));
	}

	@Test
	void unloadedGraceTargetSurvivesFinalIntentReconciliation() {
		MobBrain brain = brain();
		brain.targetRef = TARGET;
		brain.targetSinceTick = 50L;
		brain.lastTargetPos = new Vec3(4, 64, 4);
		brain.targetUnloadedSinceTick = 100L;
		brain.commitDestination(new Vec3(8, 64, 8), IntentKind.FLEE, TARGET,
				DestinationKind.ESCAPE, false, ZERO, 90L);

		LevelRuntime.handleUnloadedFinalIntentTarget(brain, TARGET, 110L);
		assertSame(TARGET, brain.targetRef());
		assertEquals(50L, brain.targetSinceTick);
		assertEquals(100L, brain.targetUnloadedSinceTick());
		assertNotNull(brain.lastTargetPos());
		assertNotNull(brain.destinationCommitment());
		assertTrue(LevelRuntime.isHeldUnloadedGraceTarget(brain, TARGET));

		MobBrain expired = brain();
		expired.targetRef = TARGET;
		expired.lastTargetPos = new Vec3(4, 64, 4);
		expired.clearTargetUnloadedGrace();
		expired.commitDestination(new Vec3(8, 64, 8), IntentKind.FLEE, TARGET,
				DestinationKind.ESCAPE, false, ZERO, 90L);
		LevelRuntime.handleUnloadedFinalIntentTarget(expired, TARGET, 110L);
		assertNull(expired.targetRef());
		assertNull(expired.lastTargetPos());
		assertNull(expired.destinationCommitment());
	}

	@Test
	void invalidDirectiveTargetFallsBackToValidAuthorityForCoordinatedBehaviors() {
		GroupDirective directive = new GroupDirective(DirectiveKind.FOCUS_TARGET, SELF, TARGET, null,
				Urgency.TACTICAL, 10L);
		GroupView group = new GroupView(Optional.of(SELF), List.of(OTHER), List.of(), 1,
				Optional.of(directive), 10L);
		GroupView sanitized = LevelRuntime.sanitizeDirectiveTarget(group, true, false, OTHER);
		assertEquals(OTHER, sanitized.directive().orElseThrow().target());

		DecisionContext ctx = new DecisionContext(SELF, zombie(), SenseSnapshot.empty(new Vec3(0, 64, 0), 20L),
				new MemoryView(List.of(), List.of(), List.of(), 20L), sanitized, normal(), 20L);
		Intent proposed = new FocusTargetBehavior().propose(ctx).orElseThrow().intent();
		assertEquals(IntentKind.ENGAGE, proposed.kind());
		assertEquals(OTHER, proposed.target());

		GroupView cleared = LevelRuntime.sanitizeDirectiveTarget(group, true, false, null);
		assertNull(cleared.directive().orElseThrow().target());
	}

	@Test
	void holdReasonsMatchDecisionEngineLanesAndMarginOccurrence() {
		for (Urgency urgent : List.of(Urgency.EMERGENCY, Urgency.SURVIVAL)) {
			MobBrain brain = brain();
			Intent intent = new Intent(IntentKind.FLEE, urgent, TARGET, null, null, 1.2, "urgent");
			brain.currentIntent = intent;
			brain.currentIntentScore = 10.0;
			brain.setEffectiveDecisionIntervalTicks(10);
			brain.decisionState = new DecisionState(new ScoredIntent(intent, 10.0), 100L, 0);
			MobWhy why = brain.why(105L).orElseThrow();
			assertFalse(hasCause(why, ChangeCause.COOLDOWN_HOLD));
			assertFalse(hasCause(why, ChangeCause.COMMITMENT_HOLD));
			assertFalse(hasCause(why, ChangeCause.BELOW_MARGIN));
		}

		MobBrain idleBrain = brain();
		Intent idle = new Intent(IntentKind.IDLE, Urgency.IDLE, null, null, null, 0.0, "idle");
		idleBrain.currentIntent = idle;
		idleBrain.currentIntentScore = 0.0;
		idleBrain.setEffectiveDecisionIntervalTicks(10);
		idleBrain.decisionState = new DecisionState(new ScoredIntent(idle, 0.0), 100L, 0);
		MobWhy idleEarly = idleBrain.why(105L).orElseThrow();
		assertTrue(hasCause(idleEarly, ChangeCause.COOLDOWN_HOLD));
		assertFalse(hasCause(idleEarly, ChangeCause.COMMITMENT_HOLD));
		assertFalse(hasCause(idleEarly, ChangeCause.BELOW_MARGIN));
		MobWhy idleLater = idleBrain.why(115L).orElseThrow();
		assertFalse(hasCause(idleLater, ChangeCause.COMMITMENT_HOLD));
		assertTrue(hasCause(idleLater, ChangeCause.BELOW_MARGIN));

		// No rival/margin decision occurred at the last decision: omit false BELOW_MARGIN.
		idleBrain.updateDecisionHoldContext(new DecisionResult(new ScoredIntent(idle, 0.0),
				idleBrain.decisionState, List.of(new ScoredIntent(idle, 0.0)), false));
		MobWhy noRival = idleBrain.why(125L).orElseThrow();
		assertFalse(hasCause(noRival, ChangeCause.BELOW_MARGIN));

		MobBrain absentBrain = brain();
		Intent engage = new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, null, 1.1, "engage");
		absentBrain.currentIntent = engage;
		absentBrain.currentIntentScore = 42.0;
		absentBrain.setEffectiveDecisionIntervalTicks(10);
		absentBrain.decisionState = new DecisionState(new ScoredIntent(engage, 42.0), 100L, 1);
		MobWhy absentWhy = absentBrain.why(125L).orElseThrow();
		assertFalse(hasCause(absentWhy, ChangeCause.BELOW_MARGIN));
		assertTrue(hasCause(absentWhy, ChangeCause.PROPOSAL_MISSING));
	}

	@Test
	void destinationValidationDeadlineTracksCommitMarkAndRelease() {
		MobBrain brain = brain();
		brain.commitDestination(new Vec3(2, 64, 2), IntentKind.DODGE, TARGET,
				DestinationKind.ESCAPE, false, ZERO, 100L);
		assertEquals(120L, brain.destinationValidationDueTick());
		assertEquals(Long.MIN_VALUE / 4, brain.destinationValidationQueuedTick());
		assertFalse(brain.isDestinationValidationDue(119L));
		assertTrue(brain.isDestinationValidationDue(120L));
		brain.markDestinationValidationQueued(120L);
		assertEquals(120L, brain.destinationValidationQueuedTick());
		brain.markDestinationValidated(120L);
		assertEquals(140L, brain.destinationValidationDueTick());
		assertEquals(Long.MIN_VALUE / 4, brain.destinationValidationQueuedTick());
		brain.clearDestination();
		assertEquals(Long.MIN_VALUE / 4, brain.destinationValidationDueTick());
		assertEquals(Long.MIN_VALUE / 4, brain.destinationValidationQueuedTick());
	}
}
