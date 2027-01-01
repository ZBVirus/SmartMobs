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
import dev.zbvirus.smartmobs.core.api.DecisionPolicy;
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
			// First absence is absorbed by the one-decision grace.
			DecisionResult grace = engine.decide(context(zombie, normal(), 110), r1.nextState());
			assertEquals(kind, grace.chosen().intent().kind());
			assertFalse(grace.transitioned());
			assertEquals(1, grace.nextState().absentDecisions());
			// Second consecutive absence is stale; best normal (IDLE here) is chosen.
			DecisionResult r2 = engine.decide(context(zombie, normal(), 120), grace.nextState());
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

	@Test
	void duplicateKindProposalsAggregateToRepresentativeScoreNotSum() {
		BehaviorCatalog catalog = () -> List.of(
				proposal(IntentKind.ENGAGE, Urgency.TACTICAL, 10.0),
				proposal(IntentKind.ENGAGE, Urgency.TACTICAL, 30.0));
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionResult result = engine.decide(context(wild("minecraft:zombie"), normal(), 100),
				DecisionState.initial());
		assertEquals(IntentKind.ENGAGE, result.chosen().intent().kind());
		assertEquals(30.0, result.chosen().score(), 1e-9);

		// Highest urgency wins the representative slot even when its score is lower.
		BehaviorCatalog mixedUrgency = () -> List.of(
				proposal(IntentKind.ENGAGE, Urgency.TACTICAL, 50.0),
				proposal(IntentKind.ENGAGE, Urgency.SURVIVAL, 5.0));
		DecisionEngine urgentEngine = new DecisionEngine(mixedUrgency, new Random(1L));
		DecisionResult urgent = urgentEngine.decide(context(wild("minecraft:zombie"), normal(), 100),
				DecisionState.initial());
		assertEquals(IntentKind.ENGAGE, urgent.chosen().intent().kind());
		assertEquals(Urgency.SURVIVAL, urgent.chosen().intent().urgency());
		assertEquals(5.0, urgent.chosen().score(), 1e-9);
	}

	@Test
	void sameKindHoldAdoptsLiveIncumbentScoreAndUrgencyEscalationKeepsTransitionTick() {
		BehaviorCatalog catalog = () -> List.of(ctx -> {
			long t = ctx.gameTime();
			if (t == 100) {
				return Optional.of(new ScoredIntent(
						new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "engage"), 100.0));
			}
			if (t == 120) {
				return Optional.of(new ScoredIntent(
						new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "engage"), 10.0));
			}
			return Optional.of(new ScoredIntent(
					new Intent(IntentKind.ENGAGE, Urgency.SURVIVAL, null, null, null, 1.0, "engage survival"),
					12.0));
		}, ctx -> ctx.gameTime() == 120
				? Optional.of(new ScoredIntent(
						new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "low"), 11.0))
				: Optional.empty());
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		ResolvedProfile zombie = wild("minecraft:zombie");
		DecisionResult r1 = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertEquals(100, r1.nextState().lastTransitionTick());
		DecisionResult r2 = engine.decide(context(zombie, normal(), 120), r1.nextState());
		assertEquals(IntentKind.ENGAGE, r2.chosen().intent().kind());
		// Live incumbent score is 10, so 11 does not clear 1.20 * 10 = 12.
		assertEquals(10.0, r2.chosen().score(), 1e-9);
		assertEquals(100, r2.nextState().lastTransitionTick());
		DecisionResult r3 = engine.decide(context(zombie, normal(), 140), r2.nextState());
		assertEquals(IntentKind.ENGAGE, r3.chosen().intent().kind());
		assertEquals(Urgency.SURVIVAL, r3.chosen().intent().urgency());
		assertEquals(100, r3.nextState().lastTransitionTick());
		assertFalse(r3.transitioned());
	}

	@Test
	void normalGateUsesCommitmentThenChoosesHighestEligibleDeterministically() {
		BehaviorCatalog catalog = () -> List.of(
				ctx -> ctx.gameTime() == 100
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "a"), 10.0))
						: Optional.of(new ScoredIntent(
								new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "a"), 10.0)),
				ctx -> ctx.gameTime() > 100
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "b"), 20.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() > 100
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.SEEK_COVER, Urgency.TACTICAL, null, null, null, 1.0, "c"), 30.0))
						: Optional.empty());
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		ResolvedProfile zombie = wild("minecraft:zombie");
		DecisionResult r1 = engine.decide(context(zombie, normal(), 100), DecisionState.initial(), false, 20);
		assertEquals(IntentKind.ENGAGE, r1.chosen().intent().kind());
		// commitmentTicks(20) = clamp(40, 20, 40) = 40; 30 ticks is still inside commitment.
		DecisionResult gated = engine.decide(context(zombie, normal(), 130), r1.nextState(), false, 20);
		assertEquals(IntentKind.ENGAGE, gated.chosen().intent().kind());
		// At 40 ticks both challengers are eligible; strongest (30) wins deterministically.
		DecisionResult switched = engine.decide(context(zombie, normal(), 140), gated.nextState(), false, 20);
		assertEquals(IntentKind.SEEK_COVER, switched.chosen().intent().kind());
		assertTrue(switched.transitioned());

		// default interval gives commitmentTicks(10) = 20
		assertEquals(20, dev.zbvirus.smartmobs.core.api.DecisionPolicy.commitmentTicks(10));
		assertEquals(40, dev.zbvirus.smartmobs.core.api.DecisionPolicy.commitmentTicks(100));
	}

	@Test
	void normalAbsenceGraceHoldsThenStaleSwitchesAfterCooldown() {
		BehaviorCatalog catalog = () -> List.of(ctx -> {
			if (ctx.gameTime() == 100) {
				return Optional.of(new ScoredIntent(
						new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "a"), 80.0));
			}
			return Optional.of(new ScoredIntent(
					new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "b"), 5.0));
		});
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		ResolvedProfile zombie = wild("minecraft:zombie");
		DecisionResult r1 = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertEquals(IntentKind.ENGAGE, r1.chosen().intent().kind());
		// First absence: grace holds incumbent.
		DecisionResult grace = engine.decide(context(zombie, normal(), 105), r1.nextState());
		assertEquals(IntentKind.ENGAGE, grace.chosen().intent().kind());
		assertEquals(1, grace.nextState().absentDecisions());
		// Second absence: stale ignores commitment/hysteresis, keeps 10-tick cooldown.
		DecisionResult stale = engine.decide(context(zombie, normal(), 110), grace.nextState());
		assertEquals(IntentKind.INVESTIGATE, stale.chosen().intent().kind());
		assertTrue(stale.transitioned());
		assertEquals(0, stale.nextState().absentDecisions());
	}

	@Test
	void immediateIncumbentIsReleasedWithoutGrace() {
		BehaviorCatalog catalog = () -> List.of(ctx -> ctx.gameTime() == 100
				? Optional.of(new ScoredIntent(
						new Intent(IntentKind.FLEE, Urgency.EMERGENCY, null, null, null, 1.2, "flee"), 10.0))
				: Optional.of(new ScoredIntent(
						new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "inv"), 5.0)));
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		ResolvedProfile zombie = wild("minecraft:zombie");
		DecisionResult r1 = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertEquals(IntentKind.FLEE, r1.chosen().intent().kind());
		DecisionResult r2 = engine.decide(context(zombie, normal(), 101), r1.nextState());
		assertEquals(IntentKind.INVESTIGATE, r2.chosen().intent().kind());
		assertTrue(r2.transitioned());
		assertEquals(0, r2.nextState().absentDecisions());
	}

	@Test
	void immediateIncumbentSwitchesOnlyWhenChallengerClearsUrgentMargin() {
		BehaviorCatalog catalog = () -> List.of(ctx -> {
			long t = ctx.gameTime();
			if (t == 101) {
				return Optional.of(new ScoredIntent(
						new Intent(IntentKind.HIDE, Urgency.EMERGENCY, null, null, null, 1.0, "hide"), 11.0));
			}
			if (t == 102) {
				return Optional.of(new ScoredIntent(
						new Intent(IntentKind.HIDE, Urgency.EMERGENCY, null, null, null, 1.0, "hide"), 12.0));
			}
			return Optional.empty();
		}, ctx -> Optional.of(new ScoredIntent(
				new Intent(IntentKind.FLEE, Urgency.EMERGENCY, null, null, null, 1.2, "flee"), 10.0)));
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		ResolvedProfile zombie = wild("minecraft:zombie");
		DecisionResult r1 = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertEquals(IntentKind.FLEE, r1.chosen().intent().kind());
		DecisionResult held = engine.decide(context(zombie, normal(), 101), r1.nextState());
		assertEquals(IntentKind.FLEE, held.chosen().intent().kind());
		DecisionResult switched = engine.decide(context(zombie, normal(), 102), held.nextState());
		assertEquals(IntentKind.HIDE, switched.chosen().intent().kind());
		assertTrue(switched.transitioned());
	}

	@Test
	void sustainedLaneEntersImmediatelyAndRespectsDwellAndUrgentMargin() {
		BehaviorCatalog catalog = () -> List.of(
				ctx -> ctx.gameTime() == 100
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "a"), 20.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() >= 105
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.FLEE, Urgency.SURVIVAL, null, null, null, 1.2, "flee"), 10.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() >= 110
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.HIDE, Urgency.SURVIVAL, null, null, null, 1.0, "hide"), 20.0))
						: Optional.empty());
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		ResolvedProfile zombie = wild("minecraft:zombie");
		DecisionResult r1 = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertEquals(IntentKind.ENGAGE, r1.chosen().intent().kind());
		DecisionResult sustained = engine.decide(context(zombie, normal(), 105), r1.nextState());
		assertEquals(IntentKind.FLEE, sustained.chosen().intent().kind());
		assertTrue(sustained.transitioned());
		assertEquals(105, sustained.nextState().lastTransitionTick());
		// Only 5 ticks of dwell elapsed: even a large challenger waits.
		DecisionResult dwellBlocked = engine.decide(context(zombie, normal(), 110), sustained.nextState());
		assertEquals(IntentKind.FLEE, dwellBlocked.chosen().intent().kind());
		// At 10 ticks dwell elapsed and 20 >= 1.15 * 10, deterministic switch.
		DecisionResult switched = engine.decide(context(zombie, normal(), 115), dwellBlocked.nextState());
		assertEquals(IntentKind.HIDE, switched.chosen().intent().kind());
		assertTrue(switched.transitioned());
	}

	@Test
	void immediateLaneTakesPriorityOverSustainedAndNormal() {
		BehaviorCatalog catalog = () -> List.of(
				proposal(IntentKind.FLEE, Urgency.SURVIVAL, 100.0),
				proposal(IntentKind.HIDE, Urgency.EMERGENCY, 1.0),
				proposal(IntentKind.INVESTIGATE, Urgency.TACTICAL, 200.0));
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionResult result = engine.decide(context(wild("minecraft:zombie"), normal(), 100),
				DecisionState.initial());
		assertEquals(IntentKind.HIDE, result.chosen().intent().kind());
	}

	@Test
	void staleSustainedWithoutReplacementReleasesDeterministicallyAfterCooldown() {
		BehaviorCatalog catalog = () -> List.of(
				ctx -> ctx.gameTime() == 100
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "engage"), 20.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() == 105
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.FLEE, Urgency.SURVIVAL, null, null, null, 1.2, "flee"), 10.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() >= 110
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "weak"), 5.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() >= 110
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.SEEK_COVER, Urgency.TACTICAL, null, null, null, 1.0, "strong"), 30.0))
						: Optional.empty());
		// Fixed draw 0.0 would pick the first normal option (INVESTIGATE) if weighted selection ran.
		DecisionEngine engine = new DecisionEngine(catalog, new java.util.Random() {
			@Override
			public double nextDouble() {
				return 0.0;
			}
		});
		ResolvedProfile zombie = wild("minecraft:zombie");
		DecisionResult r1 = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		DecisionResult sustained = engine.decide(context(zombie, normal(), 105), r1.nextState());
		assertEquals(IntentKind.FLEE, sustained.chosen().intent().kind());
		assertEquals(105, sustained.nextState().lastTransitionTick());
		// First absence: grace hold.
		DecisionResult grace = engine.decide(context(zombie, normal(), 110), sustained.nextState());
		assertEquals(IntentKind.FLEE, grace.chosen().intent().kind());
		assertEquals(1, grace.nextState().absentDecisions());
		// Second absence is stale, but 7 ticks < 10-tick stale cooldown still holds.
		DecisionResult cooling = engine.decide(context(zombie, normal(), 112), grace.nextState());
		assertEquals(IntentKind.FLEE, cooling.chosen().intent().kind());
		assertEquals(2, cooling.nextState().absentDecisions());
		assertEquals(DecisionResult.HoldKind.STALE_COOLDOWN, cooling.holdKind().orElseThrow());
		assertFalse(cooling.marginEvaluated());
		// Stale sustained incumbents still honor cooldown even though present SURVIVAL bypasses it.
		assertTrue(DecisionEngine.HoldGates.cooldownHoldApplies(IntentKind.FLEE, Urgency.SURVIVAL,
				DecisionPolicy.ABSENCE_GRACE_DECISIONS + 1));
		assertFalse(DecisionEngine.HoldGates.cooldownHoldApplies(IntentKind.FLEE, Urgency.SURVIVAL, 0));
		// Cooldown elapsed: deterministic best normal (SEEK_COVER), never weighted INVESTIGATE.
		DecisionResult released = engine.decide(context(zombie, normal(), 115), cooling.nextState());
		assertEquals(IntentKind.SEEK_COVER, released.chosen().intent().kind());
		assertTrue(released.transitioned());
		assertEquals(115, released.nextState().lastTransitionTick());
	}

	@Test
	void synthesizedIdleLeavingRequiresCooldownAndHysteresisWithoutGraceDelay() {
		BehaviorCatalog catalog = () -> List.of(ctx -> {
			long t = ctx.gameTime();
			if (t == 100) {
				return Optional.of(new ScoredIntent(
						new Intent(IntentKind.IDLE, Urgency.IDLE, null, null, null, 0.0, "idle"), 10.0));
			}
			double score = t >= 115 ? 15.0 : 11.0;
			return Optional.of(new ScoredIntent(
					new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "engage"), score));
		});
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		ResolvedProfile zombie = wild("minecraft:zombie");
		DecisionResult idle = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertEquals(IntentKind.IDLE, idle.chosen().intent().kind());
		// IDLE is no longer proposed; 11 does not clear 1.20 * 10 and must not bypass via stale rules.
		DecisionResult belowMargin = engine.decide(context(zombie, normal(), 105), idle.nextState());
		assertEquals(IntentKind.IDLE, belowMargin.chosen().intent().kind());
		DecisionResult stillBelow = engine.decide(context(zombie, normal(), 110), belowMargin.nextState());
		assertEquals(IntentKind.IDLE, stillBelow.chosen().intent().kind());
		assertEquals(0, stillBelow.nextState().absentDecisions());
		// 15 >= 12 clears hysteresis; no absence grace delays leaving IDLE.
		DecisionResult left = engine.decide(context(zombie, normal(), 115), stillBelow.nextState());
		assertEquals(IntentKind.ENGAGE, left.chosen().intent().kind());
		assertTrue(left.transitioned());
		assertEquals(115, left.nextState().lastTransitionTick());
	}

	@Test
	void enteringIdleFromNonIdleUpdatesTransitionTick() {
		ResolvedProfile zombie = wild("minecraft:zombie");
		// Weighted current-null path after immediate release chooses IDLE.
		BehaviorCatalog weightedIdle = () -> List.of(
				ctx -> ctx.gameTime() == 100
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.FLEE, Urgency.EMERGENCY, null, null, null, 1.2, "flee"), 10.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() == 101
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.IDLE, Urgency.IDLE, null, null, null, 0.0, "idle"), 5.0))
						: Optional.empty());
		DecisionEngine weightedEngine = new DecisionEngine(weightedIdle, new Random(1L));
		DecisionResult r1 = weightedEngine.decide(context(zombie, normal(), 100), DecisionState.initial());
		DecisionResult toIdle = weightedEngine.decide(context(zombie, normal(), 101), r1.nextState());
		assertEquals(IntentKind.IDLE, toIdle.chosen().intent().kind());
		assertTrue(toIdle.transitioned());
		assertEquals(101, toIdle.nextState().lastTransitionTick());

		// Emergency-stale path with no normal proposals transitions to IDLE at now.
		BehaviorCatalog emergencyIdle = () -> List.of(ctx -> ctx.gameTime() == 100
				? Optional.of(new ScoredIntent(
						new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "engage"), 10.0))
				: Optional.empty());
		DecisionEngine emergencyEngine = new DecisionEngine(emergencyIdle, new Random(1L));
		DecisionResult e1 = emergencyEngine.decide(context(zombie, normal(), 100), DecisionState.initial());
		DecisionResult emergencyToIdle = emergencyEngine.decide(context(zombie, normal(), 101), e1.nextState(),
				true);
		assertEquals(IntentKind.IDLE, emergencyToIdle.chosen().intent().kind());
		assertTrue(emergencyToIdle.transitioned());
		assertEquals(101, emergencyToIdle.nextState().lastTransitionTick());
	}

	@Test
	void emergencyOverloadBypassesAbsentSustainedGraceDeterministically() {
		BehaviorCatalog catalog = () -> List.of(
				ctx -> ctx.gameTime() == 100
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.FLEE, Urgency.SURVIVAL, null, null, null, 1.2, "flee"), 10.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() >= 101
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "weak"), 5.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() >= 101
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.SEEK_COVER, Urgency.TACTICAL, null, null, null, 1.0, "strong"), 9.0))
						: Optional.empty());
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		ResolvedProfile zombie = wild("minecraft:zombie");
		DecisionResult r1 = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertEquals(IntentKind.FLEE, r1.chosen().intent().kind());
		DecisionResult grace = engine.decide(context(zombie, normal(), 101), r1.nextState(), false);
		assertEquals(IntentKind.FLEE, grace.chosen().intent().kind());
		DecisionResult emergency = engine.decide(context(zombie, normal(), 101), r1.nextState(), true);
		assertEquals(IntentKind.SEEK_COVER, emergency.chosen().intent().kind());
		assertTrue(emergency.transitioned());
	}

	@Test
	void emergencyOverloadUsesDeterministicNormalAfterAbsentImmediateIncumbent() {
		BehaviorCatalog catalog = () -> List.of(
				ctx -> ctx.gameTime() == 100
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.FLEE, Urgency.EMERGENCY, null, null, null, 1.2, "flee"), 10.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() >= 101
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "weak"), 5.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() >= 101
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.SEEK_COVER, Urgency.TACTICAL, null, null, null, 1.0, "strong"), 9.0))
						: Optional.empty());
		DecisionEngine engine = new DecisionEngine(catalog, new java.util.Random() {
			@Override
			public double nextDouble() {
				return 0.0;
			}
		});
		ResolvedProfile zombie = wild("minecraft:zombie");
		DecisionResult r1 = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertEquals(IntentKind.FLEE, r1.chosen().intent().kind());
		// Non-emergency release falls to weighted normal (fixed draw 0.0 -> INVESTIGATE).
		DecisionResult released = engine.decide(context(zombie, normal(), 101), r1.nextState(), false);
		assertEquals(IntentKind.INVESTIGATE, released.chosen().intent().kind());
		// Emergency bypasses the weighted path and takes the deterministic best normal.
		DecisionResult emergency = engine.decide(context(zombie, normal(), 101), r1.nextState(), true);
		assertEquals(IntentKind.SEEK_COVER, emergency.chosen().intent().kind());
	}

	@Test
	void representativeTieOrderUsesCatalogBeforeProtecteeAndMatchesSpeedPayload() {
		EntityRef protecteeHigh = new EntityRef(
				UUID.fromString("00000000-0000-0000-0000-000000000002"), EntityKind.PLAYER);
		EntityRef protecteeLow = new EntityRef(
				UUID.fromString("00000000-0000-0000-0000-000000000001"), EntityKind.PLAYER);
		BehaviorCatalog tieCatalog = () -> List.of(
				ctx -> Optional.of(new ScoredIntent(
						new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, protecteeHigh, 1.0, "first"),
						10.0)),
				ctx -> Optional.of(new ScoredIntent(
						new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, protecteeLow, 1.0, "second"),
						10.0)));
		DecisionEngine tieEngine = new DecisionEngine(tieCatalog, new Random(1L));
		DecisionResult tie = tieEngine.decide(context(wild("minecraft:zombie"), normal(), 100),
				DecisionState.initial());
		assertEquals(protecteeHigh, tie.chosen().intent().protectee());

		BehaviorCatalog payloadCatalog = () -> List.of(
				ctx -> ctx.gameTime() == 100
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 2.0, "incumbent"),
								20.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() == 110
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "other"), 20.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() == 110
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 2.0, "matching"),
								20.0))
						: Optional.empty());
		DecisionEngine payloadEngine = new DecisionEngine(payloadCatalog, new Random(1L));
		DecisionResult p1 = payloadEngine.decide(context(wild("minecraft:zombie"), normal(), 100),
				DecisionState.initial());
		DecisionResult p2 = payloadEngine.decide(context(wild("minecraft:zombie"), normal(), 110),
				p1.nextState());
		assertEquals(IntentKind.ENGAGE, p2.chosen().intent().kind());
		assertEquals(2.0, p2.chosen().intent().speed(), 1e-9);
	}

	@Test
	void emitsChangeExplanationOnlyForInitialChoiceAndActualKindTransitions() {
		BehaviorCatalog catalog = () -> List.of(
				ctx -> ctx.gameTime() == 100
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "engage"),
								20.0))
						: Optional.of(new ScoredIntent(
								new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "engage"),
								20.0)),
				ctx -> ctx.gameTime() >= 120
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "inv"),
								30.0))
						: Optional.empty());
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		ResolvedProfile zombie = wild("minecraft:zombie");
		DecisionResult initial = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertTrue(initial.change().isPresent());
		var initialChange = initial.change().get();
		assertEquals(100, initialChange.tick());
		assertEquals(dev.zbvirus.smartmobs.core.explain.ChangeDomain.INTENT, initialChange.domain());
		assertEquals(dev.zbvirus.smartmobs.core.explain.ChangeCause.INITIAL_CHOICE, initialChange.cause());
		assertEquals(dev.zbvirus.smartmobs.core.explain.TriggerSource.DECISION_ENGINE, initialChange.source());
		assertEquals("", initialChange.before());
		assertEquals("ENGAGE", initialChange.after());
		assertTrue(initialChange.comparison().isPresent());
		String initialText = dev.zbvirus.smartmobs.core.explain.ExplanationText.describe(initialChange);
		assertFalse(initialText.toLowerCase().contains("best"));
		assertFalse(initialText.toLowerCase().contains("strongest"));

		// Ordinary hold emits no change explanation.
		DecisionResult hold = engine.decide(context(zombie, normal(), 105), initial.nextState());
		assertEquals(IntentKind.ENGAGE, hold.chosen().intent().kind());
		assertTrue(hold.change().isEmpty());

		// Actual kind transition emits an explanation with before/after and deterministic evidence.
		DecisionResult transition = engine.decide(context(zombie, normal(), 130), hold.nextState());
		assertEquals(IntentKind.INVESTIGATE, transition.chosen().intent().kind());
		assertTrue(transition.change().isPresent());
		var change = transition.change().get();
		assertEquals(130, change.tick());
		assertEquals("ENGAGE", change.before());
		assertEquals("INVESTIGATE", change.after());
		assertEquals(dev.zbvirus.smartmobs.core.explain.ChangeDomain.INTENT, change.domain());
		assertTrue(change.comparison().isPresent());
		assertEquals(dev.zbvirus.smartmobs.core.explain.DecisionMethod.DETERMINISTIC,
				change.comparison().get().method());
	}

	@Test
	void initialIdleStartsCooldownAtNowAndHoldsStrongChallengerUntilCooldownPermits() {
		ResolvedProfile zombie = wild("minecraft:zombie");
		BehaviorCatalog catalog = () -> List.of(ctx -> ctx.gameTime() >= 105
				? Optional.of(new ScoredIntent(
						new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "strong"),
						100.0))
				: Optional.empty());
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionResult idle = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertEquals(IntentKind.IDLE, idle.chosen().intent().kind());
		assertEquals(100, idle.nextState().lastTransitionTick());

		DecisionResult cooling = engine.decide(context(zombie, normal(), 105), idle.nextState());
		assertEquals(IntentKind.IDLE, cooling.chosen().intent().kind());
		assertFalse(cooling.transitioned());
		assertTrue(cooling.change().isEmpty());
		assertEquals(100, cooling.nextState().lastTransitionTick());
		assertEquals(DecisionResult.HoldKind.COOLDOWN, cooling.holdKind().orElseThrow());
		assertFalse(cooling.marginEvaluated());

		DecisionResult left = engine.decide(context(zombie, normal(), 110), cooling.nextState());
		assertEquals(IntentKind.ENGAGE, left.chosen().intent().kind());
		assertTrue(left.transitioned());
		assertTrue(left.holdOutcome().isEmpty());
	}

	@Test
	void holdOutcomesDistinguishDwellCommitmentMarginAndAbsentGrace() {
		ResolvedProfile zombie = wild("minecraft:zombie");
		BehaviorCatalog catalog = () -> List.of(
				ctx -> ctx.gameTime() >= 100
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "a"),
								20.0))
						: Optional.empty(),
				ctx -> ctx.gameTime() >= 120
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "b"),
								23.0))
						: Optional.empty());
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionResult initial = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		assertEquals(IntentKind.ENGAGE, initial.chosen().intent().kind());

		DecisionResult cooldown = engine.decide(context(zombie, normal(), 105), initial.nextState());
		assertEquals(IntentKind.ENGAGE, cooldown.chosen().intent().kind());
		assertEquals(DecisionResult.HoldKind.COOLDOWN, cooldown.holdKind().orElseThrow());
		assertFalse(cooldown.marginEvaluated());

		DecisionResult commitment = engine.decide(context(zombie, normal(), 115), initial.nextState());
		assertEquals(IntentKind.ENGAGE, commitment.chosen().intent().kind());
		assertEquals(DecisionResult.HoldKind.COMMITMENT, commitment.holdKind().orElseThrow());
		assertFalse(commitment.marginEvaluated());

		DecisionResult belowMargin = engine.decide(context(zombie, normal(), 120), initial.nextState());
		assertEquals(IntentKind.ENGAGE, belowMargin.chosen().intent().kind());
		assertEquals(DecisionResult.HoldKind.BELOW_MARGIN, belowMargin.holdKind().orElseThrow());
		assertTrue(belowMargin.marginEvaluated());

		BehaviorCatalog absentCatalog = () -> List.of(ctx -> ctx.gameTime() == 100
				? Optional.of(new ScoredIntent(
						new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "a"), 20.0))
				: ctx.gameTime() == 105
						? Optional.of(new ScoredIntent(
								new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, null, null, null, 1.0, "b"),
								80.0))
						: Optional.empty());
		DecisionEngine absentEngine = new DecisionEngine(absentCatalog, new Random(1L));
		DecisionResult first = absentEngine.decide(context(zombie, normal(), 100), DecisionState.initial());
		DecisionResult absent = absentEngine.decide(context(zombie, normal(), 105), first.nextState());
		assertEquals(IntentKind.ENGAGE, absent.chosen().intent().kind());
		assertEquals(DecisionResult.HoldKind.ABSENT_GRACE, absent.holdKind().orElseThrow());
		assertFalse(absent.marginEvaluated());
	}

	@Test
	void idleHoldReportsBelowMarginOnlyWhenRivalEvaluated() {
		ResolvedProfile zombie = wild("minecraft:zombie");
		BehaviorCatalog catalog = () -> List.of(ctx -> {
			long t = ctx.gameTime();
			if (t == 100) {
				return Optional.of(new ScoredIntent(
						new Intent(IntentKind.IDLE, Urgency.IDLE, null, null, null, 0.0, "idle"), 10.0));
			}
			return Optional.of(new ScoredIntent(
					new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "engage"), 11.0));
		});
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionResult idle = engine.decide(context(zombie, normal(), 100), DecisionState.initial());
		DecisionResult below = engine.decide(context(zombie, normal(), 110), idle.nextState());
		assertEquals(IntentKind.IDLE, below.chosen().intent().kind());
		assertEquals(DecisionResult.HoldKind.BELOW_MARGIN, below.holdKind().orElseThrow());
		assertTrue(below.marginEvaluated());
	}

	@Test
	void weightedInitialChoiceUsesWeightedComparisonWording() {
		BehaviorCatalog catalog = () -> List.of(
				proposal(IntentKind.ENGAGE, Urgency.TACTICAL, 10.0),
				proposal(IntentKind.INVESTIGATE, Urgency.TACTICAL, 20.0));
		DecisionEngine engine = new DecisionEngine(catalog, new java.util.Random() {
			@Override
			public double nextDouble() {
				return 0.0;
			}
		});
		DecisionResult result = engine.decide(context(wild("minecraft:zombie"), normal(), 100),
				DecisionState.initial());
		assertTrue(result.change().isPresent());
		var change = result.change().get();
		assertEquals(dev.zbvirus.smartmobs.core.explain.ChangeCause.INITIAL_CHOICE, change.cause());
		assertTrue(change.comparison().isPresent());
		assertEquals(dev.zbvirus.smartmobs.core.explain.DecisionMethod.WEIGHTED,
				change.comparison().get().method());
		assertEquals(2, change.comparison().get().optionCount());
		String text = dev.zbvirus.smartmobs.core.explain.ExplanationText.describe(change);
		assertTrue(text.contains("picked by weighted choice"));
		assertFalse(text.toLowerCase().contains("best"));
		assertFalse(text.toLowerCase().contains("strongest"));
	}
}
