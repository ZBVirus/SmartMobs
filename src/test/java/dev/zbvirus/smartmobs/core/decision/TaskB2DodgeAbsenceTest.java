package dev.zbvirus.smartmobs.core.decision;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.BehaviorCatalog;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import org.junit.jupiter.api.Test;

class TaskB2DodgeAbsenceTest {
	private final MobProfileRegistry registry = MobProfileRegistry.vanillaDefaults();

	private DecisionContext context(long now) {
		ResolvedProfile zombie = ProtectionPolicy.wild(registry.resolve("minecraft:zombie"));
		return new DecisionContext(new EntityRef(UUID.randomUUID(), EntityKind.HOSTILE_MOB), zombie,
				SenseSnapshot.empty(new Vec3(0, 64, 0), now),
				new MemoryView(List.of(), List.of(), List.of(), now), GroupView.ungrouped(),
				new RuleSnapshot(true, true, Difficulty.NORMAL, 0), now);
	}

	private static Behavior proposal(IntentKind kind, Urgency urgency, double score) {
		return ctx -> Optional.of(new ScoredIntent(
				new Intent(kind, urgency, null, null, null, 1.0, "test-" + kind), score));
	}

	@Test
	void absentSurvivalDodgeIsReleasedNextDecisionWithoutGraceAndTransitions() {
		BehaviorCatalog catalog = () -> List.of(ctx -> {
			if (ctx.gameTime() == 100) {
				return Optional.of(new ScoredIntent(
						new Intent(IntentKind.DODGE, Urgency.SURVIVAL, null, null, null, 1.4, "dodge"), 80.0));
			}
			return Optional.of(new ScoredIntent(
					new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "inv"), 10.0));
		});
		DecisionEngine engine = new DecisionEngine(catalog, new Random(7L));
		DecisionResult first = engine.decide(context(100), DecisionState.initial());
		assertEquals(IntentKind.DODGE, first.chosen().intent().kind());

		DecisionResult next = engine.decide(context(101), first.nextState());
		assertEquals(IntentKind.INVESTIGATE, next.chosen().intent().kind());
		assertTrue(next.transitioned());
		assertEquals(0, next.nextState().absentDecisions());
	}

	@Test
	void absentDodgeWithNoProposalsEndsInIdleEvenBeforeCooldown() {
		BehaviorCatalog catalog = () -> List.of(ctx -> ctx.gameTime() == 100
				? Optional.of(new ScoredIntent(
						new Intent(IntentKind.DODGE, Urgency.SURVIVAL, null, null, null, 1.4, "dodge"), 80.0))
				: Optional.empty());
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionResult first = engine.decide(context(100), DecisionState.initial());
		assertEquals(IntentKind.DODGE, first.chosen().intent().kind());

		DecisionResult next = engine.decide(context(101), first.nextState());
		assertEquals(IntentKind.IDLE, next.chosen().intent().kind());
		assertTrue(next.transitioned());
		assertFalse(next.chosen().intent().kind() == IntentKind.DODGE);
	}

	@Test
	void absentTacticalDodgeAlsoSkipsAbsenceGraceInNormalLane() {
		BehaviorCatalog catalog = () -> List.of(
				ctx -> ctx.gameTime() == 100
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.DODGE, Urgency.TACTICAL, null, null, null, 1.4, "dodge"),
								80.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() >= 101
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "inv"),
								10.0))
						: Optional.empty());
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionResult first = engine.decide(context(100), DecisionState.initial());
		assertEquals(IntentKind.DODGE, first.chosen().intent().kind());
		DecisionResult next = engine.decide(context(101), first.nextState());
		assertEquals(IntentKind.INVESTIGATE, next.chosen().intent().kind());
		assertTrue(next.transitioned());
	}

	@Test
	void presentDodgeStillHoldsAsIncumbent() {
		BehaviorCatalog catalog = () -> List.of(
				proposal(IntentKind.DODGE, Urgency.SURVIVAL, 80.0),
				proposal(IntentKind.INVESTIGATE, Urgency.TACTICAL, 10.0));
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionResult first = engine.decide(context(100), DecisionState.initial());
		DecisionResult next = engine.decide(context(110), first.nextState());
		// DODGE remains proposed, so it is retained under the normal incumbent rules.
		assertEquals(IntentKind.DODGE, next.chosen().intent().kind());
	}
}
