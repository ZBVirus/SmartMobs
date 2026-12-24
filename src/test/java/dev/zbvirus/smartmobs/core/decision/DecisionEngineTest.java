package dev.zbvirus.smartmobs.core.decision;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.BehaviorCatalog;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DecisionModifier;
import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import org.junit.jupiter.api.Test;

class DecisionEngineTest {
	private final MobProfileRegistry registry = MobProfileRegistry.vanillaDefaults();

	private DecisionContext context(ResolvedProfile profile, RuleSnapshot rules, long now) {
		return new DecisionContext(new EntityRef(UUID.randomUUID(), EntityKind.HOSTILE_MOB), profile,
				SenseSnapshot.empty(new Vec3(0, 64, 0), now), new MemoryView(List.of(), List.of(), List.of(), now),
				GroupView.ungrouped(), rules, now);
	}

	private ResolvedProfile wild(String id) {
		return ProtectionPolicy.wild(registry.resolve(id));
	}

	private RuleSnapshot normal() {
		return new RuleSnapshot(true, true, Difficulty.NORMAL, 0);
	}

	private RuleSnapshot peaceful() {
		return new RuleSnapshot(true, true, Difficulty.PEACEFUL, 0);
	}

	private static Behavior proposal(IntentKind kind, Urgency urgency, double score) {
		return ctx -> Optional.of(new ScoredIntent(
				new Intent(kind, urgency, null, null, null, 1.0, "test"), score));
	}

	@Test
	void deterministicSeededStochasticSelectionIsReproducible() {
		BehaviorCatalog catalog = () -> List.of(proposal(IntentKind.ENGAGE, Urgency.TACTICAL, 10.0),
				proposal(IntentKind.INVESTIGATE, Urgency.TACTICAL, 10.0));
		DecisionEngine engineA = new DecisionEngine(catalog, new Random(1234L));
		DecisionEngine engineB = new DecisionEngine(catalog, new Random(1234L));
		List<IntentKind> a = new ArrayList<>();
		List<IntentKind> b = new ArrayList<>();
		for (int i = 0; i < 40; i++) {
			DecisionContext ctx = context(wild("minecraft:zombie"), normal(), 100L + i * 100L);
			a.add(engineA.decide(ctx, DecisionState.initial()).chosen().intent().kind());
			b.add(engineB.decide(ctx, DecisionState.initial()).chosen().intent().kind());
		}
		assertEquals(a, b);
		assertTrue(a.contains(IntentKind.ENGAGE));
		assertTrue(a.contains(IntentKind.INVESTIGATE));
	}

	@Test
	void hysteresisAndCooldownHoldCurrentIntentUntilLegitimatelyBeaten() {
		// The current kind stays proposed (so it is not stale) while a higher-scoring candidate
		// is below the 20% hysteresis margin, then clears it later. A deterministic draw keeps
		// the test focused on hysteresis rather than weighted selection.
		java.util.Random fixedDraw = new java.util.Random() {
			@Override
			public double nextDouble() {
				return 0.0;
			}
		};
		BehaviorCatalog catalog = () -> List.of(ctx -> {
			long t = ctx.gameTime();
			if (t == 140) {
				return Optional.of(new ScoredIntent(
						new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "b"), 23.0));
			}
			if (t == 160) {
				return Optional.of(new ScoredIntent(
						new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "b"), 25.0));
			}
			return Optional.empty();
		}, ctx -> {
			long t = ctx.gameTime();
			if (t == 140) {
				return Optional.of(new ScoredIntent(
						new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "a"), 20.0));
			}
			if (t == 160) {
				return Optional.of(new ScoredIntent(
						new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "a"), 5.0));
			}
			return Optional.of(new ScoredIntent(
					new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "a"), 20.0));
		});
		DecisionEngine engine = new DecisionEngine(catalog, fixedDraw);
		ResolvedProfile zombie = wild("minecraft:zombie");
		DecisionResult r1 = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertEquals(IntentKind.ENGAGE, r1.chosen().intent().kind());
		assertTrue(r1.transitioned());
		DecisionResult r2 = engine.decide(context(zombie, normal(), 120), r1.nextState());
		assertEquals(IntentKind.ENGAGE, r2.chosen().intent().kind());
		assertFalse(r2.transitioned());
		DecisionResult r3 = engine.decide(context(zombie, normal(), 140), r2.nextState());
		assertEquals(IntentKind.ENGAGE, r3.chosen().intent().kind());
		DecisionResult r4 = engine.decide(context(zombie, normal(), 160), r3.nextState());
		assertEquals(IntentKind.INVESTIGATE, r4.chosen().intent().kind());
		assertTrue(r4.transitioned());
	}

	@Test
	void cooldownBlocksTacticalTransitionButUrgentBypassesBothGates() {
		BehaviorCatalog catalog = () -> List.of(ctx -> {
			if (ctx.gameTime() <= 100) {
				return Optional.of(new ScoredIntent(
						new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "a"), 10.0));
			}
			return Optional.of(new ScoredIntent(
					new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "b"), 100.0));
		});
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		ResolvedProfile zombie = wild("minecraft:zombie");
		DecisionResult r1 = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertEquals(IntentKind.ENGAGE, r1.chosen().intent().kind());
		DecisionResult r2 = engine.decide(context(zombie, normal(), 105), r1.nextState());
		assertEquals(IntentKind.ENGAGE, r2.chosen().intent().kind());
		DecisionResult r3 = engine.decide(context(zombie, normal(), 110), r2.nextState());
		assertEquals(IntentKind.INVESTIGATE, r3.chosen().intent().kind());

		BehaviorCatalog urgentCatalog = () -> List.of(ctx -> {
			if (ctx.gameTime() == 100) {
				return Optional.of(new ScoredIntent(
						new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "a"), 100.0));
			}
			return Optional.of(new ScoredIntent(
					new Intent(IntentKind.FLEE, Urgency.EMERGENCY, null, null, null, 1.2, "flee"), 1.0));
		});
		DecisionEngine urgentEngine = new DecisionEngine(urgentCatalog, new Random(1L));
		DecisionResult u1 = urgentEngine.decide(context(zombie, normal(), 100), DecisionState.initial());
		DecisionResult u2 = urgentEngine.decide(context(zombie, normal(), 101), u1.nextState());
		assertEquals(IntentKind.FLEE, u2.chosen().intent().kind());
		assertTrue(u2.transitioned());
	}

	@Test
	void modifierAdjustsScoreAndCanBeAddedWithoutEditingEngine() {
		BehaviorCatalog catalog = () -> List.of(proposal(IntentKind.FLEE, Urgency.TACTICAL, 10.0));
		DecisionModifier modifier = (kind, score, ctx) -> kind == IntentKind.FLEE ? score + 15.0 : score;
		DecisionEngine engine = new DecisionEngine(catalog, List.of(), new Random(1L))
				.withAddedModifier(modifier);
		DecisionResult result = engine.decide(context(wild("minecraft:cow"), normal(), 100),
				DecisionState.initial());
		assertEquals(IntentKind.FLEE, result.chosen().intent().kind());
		assertEquals(25.0, result.candidates().get(0).score(), 1e-9);

		DecisionModifier zero = (kind, score, ctx) -> 0.0;
		DecisionEngine suppressed = engine.withAddedModifier(zero);
		DecisionResult suppressedResult = suppressed.decide(context(wild("minecraft:cow"), normal(), 100),
				DecisionState.initial());
		assertEquals(IntentKind.IDLE, suppressedResult.chosen().intent().kind());
	}

	@Test
	void bossPeacefulAndDeadProfilesSuppressHostileProposals() {
		BehaviorCatalog catalog = () -> List.of(proposal(IntentKind.ENGAGE, Urgency.TACTICAL, 100.0));
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));

		DecisionResult peacefulResult = engine.decide(context(wild("minecraft:zombie"), peaceful(), 100),
				DecisionState.initial());
		assertEquals(IntentKind.IDLE, peacefulResult.chosen().intent().kind());

		DecisionResult bossResult = engine.decide(context(wild("minecraft:wither"), normal(), 100),
				DecisionState.initial());
		assertEquals(IntentKind.IDLE, bossResult.chosen().intent().kind());

		ResolvedProfile dead = ProtectionPolicy.resolve(registry.resolve("minecraft:zombie"), false, null, false,
				false, false, false, false);
		DecisionResult deadResult = engine.decide(context(dead, normal(), 100), DecisionState.initial());
		assertEquals(IntentKind.IDLE, deadResult.chosen().intent().kind());

		DecisionResult activeResult = engine.decide(context(wild("minecraft:zombie"), normal(), 100),
				DecisionState.initial());
		assertEquals(IntentKind.ENGAGE, activeResult.chosen().intent().kind());
	}

	@Test
	void staleCurrentKindNoLongerLocksHysteresisAndTransitionsToIdleOrBest() {
		ResolvedProfile zombie = wild("minecraft:zombie");
		for (IntentKind kind : List.of(IntentKind.FLEE, IntentKind.HIDE, IntentKind.SEEK_SHADE,
				IntentKind.ENGAGE)) {
			BehaviorCatalog catalog = () -> List.of(ctx -> {
				if (ctx.gameTime() == 100) {
					return Optional.of(new ScoredIntent(
							new Intent(kind, Urgency.TACTICAL, null, null, null, 1.0, "stale"), 100.0));
				}
				return Optional.empty();
			}, ctx -> Optional.of(new ScoredIntent(
					new Intent(IntentKind.IDLE, Urgency.IDLE, null, null, null, 0.0, "idle"), 0.5)));
			DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
			DecisionResult r1 = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
			assertEquals(kind, r1.chosen().intent().kind());
			DecisionResult r2 = engine.decide(context(zombie, normal(), 110), r1.nextState());
			assertEquals(IntentKind.IDLE, r2.chosen().intent().kind());
			assertTrue(r2.transitioned());
		}
	}

	@Test
	void staleCurrentKindWithNoProposalsTransitionsToIdleAfterCooldown() {
		ResolvedProfile zombie = wild("minecraft:zombie");
		BehaviorCatalog catalog = () -> List.of(ctx -> ctx.gameTime() == 100
				? Optional.of(new ScoredIntent(
						new Intent(IntentKind.SEEK_SHADE, Urgency.TACTICAL, null, null, null, 1.0, "shade"), 90.0))
				: Optional.empty());
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionResult r1 = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertEquals(IntentKind.SEEK_SHADE, r1.chosen().intent().kind());
		// Still inside cooldown: policy keeps current until cooldown elapses.
		DecisionResult duringCooldown = engine.decide(context(zombie, normal(), 105), r1.nextState());
		assertEquals(IntentKind.SEEK_SHADE, duringCooldown.chosen().intent().kind());
		DecisionResult afterCooldown = engine.decide(context(zombie, normal(), 110), duringCooldown.nextState());
		assertEquals(IntentKind.IDLE, afterCooldown.chosen().intent().kind());
		assertTrue(afterCooldown.transitioned());
	}

	@Test
	void emergencyOverloadLetsBestNormalReplaceStaleCurrentButKeepsHysteresisOtherwise() {
		ResolvedProfile zombie = wild("minecraft:zombie");
		BehaviorCatalog catalog = () -> List.of(ctx -> ctx.gameTime() == 100
				? Optional.of(new ScoredIntent(
						new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "a"), 80.0))
				: Optional.empty(),
				ctx -> ctx.gameTime() == 105
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "low"),
								3.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() == 105
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.SEEK_COVER, Urgency.TACTICAL, null, null, null, 1.0, "high"),
								9.0))
						: Optional.empty());
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionResult r1 = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertEquals(IntentKind.ENGAGE, r1.chosen().intent().kind());

		// Non-emergency: stale current is score-0 but cooldown still blocks transition.
		DecisionResult normalWithinCooldown = engine.decide(context(zombie, normal(), 105), r1.nextState());
		assertEquals(IntentKind.ENGAGE, normalWithinCooldown.chosen().intent().kind());

		// Emergency: best normal candidate replaces missing/stale current immediately.
		DecisionResult emergency = engine.decide(context(zombie, normal(), 105), r1.nextState(), true);
		assertEquals(IntentKind.SEEK_COVER, emergency.chosen().intent().kind());
		assertTrue(emergency.transitioned());

		// Non-urgent hysteresis remains intact when the current kind is still proposed.
		BehaviorCatalog both = () -> List.of(
				ctx -> Optional.of(new ScoredIntent(
						new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "a"), 20.0)),
				ctx -> Optional.of(new ScoredIntent(
						new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "b"), 23.0)));
		DecisionEngine bothEngine = new DecisionEngine(both, new java.util.Random() {
			@Override
			public double nextDouble() {
				return 0.0;
			}
		});
		DecisionResult h1 = bothEngine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertEquals(IntentKind.ENGAGE, h1.chosen().intent().kind());
		DecisionResult h2 = bothEngine.decide(context(zombie, normal(), 130), h1.nextState(), true);
		assertEquals(IntentKind.ENGAGE, h2.chosen().intent().kind());
		assertFalse(h2.transitioned());
	}

	@Test
	void emergencyOverloadStillAllowsUrgentBypass() {
		ResolvedProfile zombie = wild("minecraft:zombie");
		BehaviorCatalog catalog = () -> List.of(ctx -> {
			if (ctx.gameTime() == 100) {
				return Optional.of(new ScoredIntent(
						new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "a"), 100.0));
			}
			return Optional.of(new ScoredIntent(
					new Intent(IntentKind.FLEE, Urgency.SURVIVAL, null, null, null, 1.2, "flee"), 1.0));
		});
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionResult r1 = engine.decide(context(zombie, normal(), 100), DecisionState.initial(), false);
		DecisionResult r2 = engine.decide(context(zombie, normal(), 101), r1.nextState(), true);
		assertEquals(IntentKind.FLEE, r2.chosen().intent().kind());
		assertTrue(r2.transitioned());
	}

	@Test
	void catalogSwapKeepsEngineBehaviorComposable() {
		BehaviorCatalog first = () -> List.of(proposal(IntentKind.INVESTIGATE, Urgency.TACTICAL, 10.0));
		BehaviorCatalog second = () -> List.of(proposal(IntentKind.ENGAGE, Urgency.TACTICAL, 10.0));
		DecisionEngine engine = new DecisionEngine(first, new Random(3L));
		assertEquals(IntentKind.INVESTIGATE,
				engine.decide(context(wild("minecraft:zombie"), normal(), 100), DecisionState.initial())
						.chosen().intent().kind());
		DecisionEngine swapped = engine.withCatalog(second);
		assertEquals(IntentKind.ENGAGE,
				swapped.decide(context(wild("minecraft:zombie"), normal(), 100), DecisionState.initial())
						.chosen().intent().kind());
	}
}
