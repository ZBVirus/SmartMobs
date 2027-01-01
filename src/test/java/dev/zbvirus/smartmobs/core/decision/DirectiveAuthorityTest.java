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
import dev.zbvirus.smartmobs.core.api.DirectiveAuthority;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupAuthority;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.TargetView;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.DecisionMethod;
import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;
import dev.zbvirus.smartmobs.core.explain.ExplanationText;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import org.junit.jupiter.api.Test;

class DirectiveAuthorityTest {
	private static final EntityRef SELF = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-000000000010"), EntityKind.HOSTILE_MOB);
	private static final EntityRef LEADER = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-000000000001"), EntityKind.HOSTILE_MOB);
	private static final EntityRef TARGET = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-000000000020"), EntityKind.PLAYER);
	private static final Vec3 ORIGIN = new Vec3(0, 64, 0);
	private static final Vec3 ORDERED_DESTINATION = new Vec3(-4, 64, 0);
	private static final Vec3 OTHER_DESTINATION = new Vec3(9, 64, 0);
	private static final Vec3 COVER_DESTINATION = new Vec3(1, 65, 1);

	private final MobProfileRegistry registry = MobProfileRegistry.vanillaDefaults();

	private ResolvedProfile zombie() {
		return ProtectionPolicy.wild(registry.resolve("minecraft:zombie"));
	}

	private RuleSnapshot normal() {
		return new RuleSnapshot(true, true, Difficulty.NORMAL, 0);
	}

	private RuleSnapshot peaceful() {
		return new RuleSnapshot(true, true, Difficulty.PEACEFUL, 0);
	}

	private DecisionContext context(RuleSnapshot rules, long now, DirectiveAuthority authority) {
		return new DecisionContext(SELF, zombie(), SenseSnapshot.empty(ORIGIN, now),
				new MemoryView(List.of(), List.of(), List.of(), now), GroupView.ungrouped(), rules, now,
				TargetView.empty(),
				authority == null ? GroupAuthority.none()
						: new GroupAuthority(Optional.of(authority), Optional.empty()));
	}

	private DirectiveAuthority authority(DirectiveKind kind, EntityRef target, Vec3 destination,
			Urgency urgency, boolean appliesToSelf, long leaseExpiresAtTick) {
		GroupDirective directive = new GroupDirective(kind, LEADER, target, destination, urgency, 50);
		DirectiveRationale rationale = switch (kind) {
			case RETREAT -> DirectiveRationale.LOW_HEALTH;
			case SEEK_COVER -> DirectiveRationale.COVER;
			default -> DirectiveRationale.TARGET;
		};
		return new DirectiveAuthority(directive, 1, leaseExpiresAtTick, 50, 50, rationale,
				appliesToSelf);
	}

	private static Behavior proposal(IntentKind kind, Urgency urgency, double score) {
		return ctx -> Optional.of(new ScoredIntent(
				new Intent(kind, urgency, null, null, null, 1.0, "test"), score));
	}

	private static Behavior proposal(Intent intent, double score) {
		return ctx -> Optional.of(new ScoredIntent(intent, score));
	}

	private static Behavior proposal(IntentKind kind, Urgency urgency, EntityRef target,
			Vec3 destination, double score, String reason) {
		return ctx -> Optional.of(new ScoredIntent(
				new Intent(kind, urgency, target, destination, null, 1.0, reason), score));
	}

	private static DecisionState current(IntentKind kind, Urgency urgency, double score,
			long lastTransition) {
		return new DecisionState(new ScoredIntent(
				new Intent(kind, urgency, null, null, null, 1.0, "current"), score), lastTransition, 0);
	}

	@Test
	void retreatOrderBeatsWaitAndDemolishAndBypassesCooldownCommitmentAndHysteresis() {
		BehaviorCatalog catalog = () -> List.of(
				proposal(IntentKind.RETREAT, Urgency.SURVIVAL, null, ORDERED_DESTINATION, 3.0,
						"ordered retreat"),
				proposal(IntentKind.WAIT_FOR_BACKUP, Urgency.SURVIVAL, 90.0),
				proposal(IntentKind.DEMOLISH, Urgency.SURVIVAL, 95.0),
				proposal(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, 200.0, "engage"));
		DirectiveAuthority retreat = authority(DirectiveKind.RETREAT, null, ORDERED_DESTINATION,
				Urgency.SURVIVAL, true, 500);
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));

		DecisionResult initial = engine.decide(context(normal(), 100, retreat), DecisionState.initial());
		assertEquals(IntentKind.RETREAT, initial.chosen().intent().kind());
		assertEquals(ORDERED_DESTINATION, initial.chosen().intent().destination());
		assertTrue(initial.transitioned());

		// Held inside cooldown/commitment/hysteresis with a much higher wait/demolish score.
		DecisionState incumbentWait = current(IntentKind.WAIT_FOR_BACKUP, Urgency.SURVIVAL, 90.0, 100);
		DecisionResult bypass = engine.decide(context(normal(), 105, retreat), incumbentWait);
		assertEquals(IntentKind.RETREAT, bypass.chosen().intent().kind());
		assertTrue(bypass.transitioned());
		assertEquals(105, bypass.nextState().lastTransitionTick());
		assertEquals(0, bypass.nextState().absentDecisions());

		// A tactical incumbent cannot hold the ordered retreat either.
		DecisionState incumbentWaitTactical = current(IntentKind.INVESTIGATE, Urgency.TACTICAL, 200.0, 104);
		DecisionResult tactical = engine.decide(context(normal(), 105, retreat), incumbentWaitTactical);
		assertEquals(IntentKind.RETREAT, tactical.chosen().intent().kind());
	}

	@Test
	void seekCoverAndFocusOrdersWinAheadOfNormalAndSustainedAndBypassGates() {
		DirectiveAuthority cover = authority(DirectiveKind.SEEK_COVER, null, COVER_DESTINATION,
				Urgency.SURVIVAL, true, 500);
		BehaviorCatalog coverCatalog = () -> List.of(
				proposal(IntentKind.SEEK_COVER, Urgency.SURVIVAL, null, COVER_DESTINATION, 2.0,
						"ordered cover"),
				proposal(IntentKind.FLEE, Urgency.SURVIVAL, 100.0),
				proposal(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, 200.0, "engage"));
		DecisionEngine coverEngine = new DecisionEngine(coverCatalog, new Random(1L));
		DecisionResult coverResult = coverEngine.decide(context(normal(), 105, cover),
				current(IntentKind.FLEE, Urgency.SURVIVAL, 100.0, 104));
		assertEquals(IntentKind.SEEK_COVER, coverResult.chosen().intent().kind());
		assertEquals(COVER_DESTINATION, coverResult.chosen().intent().destination());
		assertTrue(coverResult.transitioned());

		DirectiveAuthority focus = authority(DirectiveKind.FOCUS_TARGET, TARGET, null,
				Urgency.TACTICAL, true, 500);
		BehaviorCatalog focusCatalog = () -> List.of(
				proposal(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, 1.0, "ordered focus"),
				proposal(IntentKind.WAIT_FOR_BACKUP, Urgency.SURVIVAL, 90.0),
				proposal(IntentKind.DEMOLISH, Urgency.SURVIVAL, 95.0),
				proposal(IntentKind.INVESTIGATE, Urgency.TACTICAL, 200.0));
		DecisionEngine focusEngine = new DecisionEngine(focusCatalog, new Random(1L));
		DecisionResult focusResult = focusEngine.decide(context(normal(), 105, focus),
				current(IntentKind.INVESTIGATE, Urgency.TACTICAL, 200.0, 104));
		assertEquals(IntentKind.ENGAGE, focusResult.chosen().intent().kind());
		assertEquals(TARGET, focusResult.chosen().intent().target());
		assertTrue(focusResult.transitioned());
	}

	@Test
	void leaseIsInclusiveAndExpiredFallsBackToLegacyGates() {
		BehaviorCatalog catalog = () -> List.of(
				proposal(IntentKind.RETREAT, Urgency.TACTICAL, null, ORDERED_DESTINATION, 10.0,
						"ordered retreat"),
				proposal(IntentKind.INVESTIGATE, Urgency.TACTICAL, 100.0));
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionState current = current(IntentKind.INVESTIGATE, Urgency.TACTICAL, 100.0, 100);

		// Lease is inclusive: active when now == leaseExpiresAtTick.
		DirectiveAuthority active = authority(DirectiveKind.RETREAT, null, ORDERED_DESTINATION,
				Urgency.TACTICAL, true, 105);
		assertEquals(IntentKind.RETREAT,
				engine.decide(context(normal(), 105, active), current).chosen().intent().kind());

		// Expired at now == leaseExpiresAtTick + 1: legacy cooldown/gates hold INVESTIGATE.
		DirectiveAuthority expired = authority(DirectiveKind.RETREAT, null, ORDERED_DESTINATION,
				Urgency.TACTICAL, true, 104);
		DecisionResult legacy = engine.decide(context(normal(), 105, expired), current);
		assertEquals(IntentKind.INVESTIGATE, legacy.chosen().intent().kind());
		assertFalse(legacy.transitioned());
	}

	@Test
	void appliesToSelfFalseIsIgnored() {
		BehaviorCatalog catalog = () -> List.of(
				proposal(IntentKind.RETREAT, Urgency.TACTICAL, null, ORDERED_DESTINATION, 10.0,
						"ordered retreat"),
				proposal(IntentKind.INVESTIGATE, Urgency.TACTICAL, 100.0));
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DirectiveAuthority notForSelf = authority(DirectiveKind.RETREAT, null, ORDERED_DESTINATION,
				Urgency.TACTICAL, false, 500);
		DecisionResult result = engine.decide(context(normal(), 105, notForSelf),
				current(IntentKind.INVESTIGATE, Urgency.TACTICAL, 100.0, 104));
		assertEquals(IntentKind.INVESTIGATE, result.chosen().intent().kind());
		assertFalse(result.transitioned());
	}

	@Test
	void dodgeAndEmergencyStillWinOverDirectiveOrders() {
		DirectiveAuthority retreat = authority(DirectiveKind.RETREAT, null, ORDERED_DESTINATION,
				Urgency.SURVIVAL, true, 500);
		BehaviorCatalog emergencyCatalog = () -> List.of(
				proposal(IntentKind.DODGE, Urgency.EMERGENCY, 1.0),
				proposal(IntentKind.RETREAT, Urgency.SURVIVAL, null, ORDERED_DESTINATION, 500.0,
						"ordered retreat"));
		DecisionEngine emergencyEngine = new DecisionEngine(emergencyCatalog, new Random(1L));
		DecisionResult emergency = emergencyEngine.decide(context(normal(), 100, retreat),
				DecisionState.initial());
		assertEquals(IntentKind.DODGE, emergency.chosen().intent().kind());

		// A SURVIVAL dodge stays ahead of a SEEK_COVER directive order as well.
		DirectiveAuthority cover = authority(DirectiveKind.SEEK_COVER, null, COVER_DESTINATION,
				Urgency.SURVIVAL, true, 500);
		BehaviorCatalog dodgeCatalog = () -> List.of(
				proposal(IntentKind.DODGE, Urgency.SURVIVAL, 1.0),
				proposal(IntentKind.SEEK_COVER, Urgency.SURVIVAL, null, COVER_DESTINATION, 500.0,
						"ordered cover"));
		DecisionEngine dodgeEngine = new DecisionEngine(dodgeCatalog, new Random(1L));
		DecisionResult dodge = dodgeEngine.decide(context(normal(), 100, cover),
				DecisionState.initial());
		assertEquals(IntentKind.DODGE, dodge.chosen().intent().kind());

		BehaviorCatalog fleeCatalog = () -> List.of(
				proposal(IntentKind.FLEE, Urgency.EMERGENCY, 1.0),
				proposal(IntentKind.RETREAT, Urgency.SURVIVAL, null, ORDERED_DESTINATION, 500.0,
						"ordered retreat"));
		DecisionEngine fleeEngine = new DecisionEngine(fleeCatalog, new Random(1L));
		DecisionResult flee = fleeEngine.decide(context(normal(), 100, retreat),
				DecisionState.initial());
		assertEquals(IntentKind.FLEE, flee.chosen().intent().kind());
	}

	@Test
	void personalRetreatSurvivalOverridesFocusAndCoverButRetreatOrderForcesOrderedPayload() {
		DirectiveAuthority focus = authority(DirectiveKind.FOCUS_TARGET, TARGET, null,
				Urgency.TACTICAL, true, 500);
		BehaviorCatalog focusCatalog = () -> List.of(
				proposal(IntentKind.RETREAT, Urgency.SURVIVAL, null, ORDERED_DESTINATION, 5.0,
						"personal retreat"),
				proposal(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, 100.0, "ordered focus"));
		DecisionEngine focusEngine = new DecisionEngine(focusCatalog, new Random(1L));
		DecisionResult focusResult = focusEngine.decide(context(normal(), 100, focus),
				DecisionState.initial());
		assertEquals(IntentKind.RETREAT, focusResult.chosen().intent().kind());
		assertEquals(ORDERED_DESTINATION, focusResult.chosen().intent().destination());

		DirectiveAuthority cover = authority(DirectiveKind.SEEK_COVER, null, COVER_DESTINATION,
				Urgency.SURVIVAL, true, 500);
		BehaviorCatalog coverCatalog = () -> List.of(
				proposal(IntentKind.RETREAT, Urgency.SURVIVAL, null, ORDERED_DESTINATION, 5.0,
						"personal retreat"),
				proposal(IntentKind.SEEK_COVER, Urgency.SURVIVAL, null, COVER_DESTINATION, 100.0,
						"ordered cover"));
		DecisionEngine coverEngine = new DecisionEngine(coverCatalog, new Random(1L));
		DecisionResult coverResult = coverEngine.decide(context(normal(), 100, cover),
				DecisionState.initial());
		assertEquals(IntentKind.RETREAT, coverResult.chosen().intent().kind());

		// Under a RETREAT order the ordered destination wins over a higher-scored stray retreat.
		DirectiveAuthority retreat = authority(DirectiveKind.RETREAT, null, ORDERED_DESTINATION,
				Urgency.SURVIVAL, true, 500);
		BehaviorCatalog retreatCatalog = () -> List.of(
				proposal(IntentKind.RETREAT, Urgency.SURVIVAL, null, ORDERED_DESTINATION, 5.0,
						"ordered retreat"),
				proposal(IntentKind.RETREAT, Urgency.SURVIVAL, null, OTHER_DESTINATION, 100.0,
						"stray retreat"));
		DecisionEngine retreatEngine = new DecisionEngine(retreatCatalog, new Random(1L));
		DecisionResult retreatResult = retreatEngine.decide(context(normal(), 100, retreat),
				DecisionState.initial());
		assertEquals(IntentKind.RETREAT, retreatResult.chosen().intent().kind());
		assertEquals(ORDERED_DESTINATION, retreatResult.chosen().intent().destination());
		assertEquals("ordered retreat", retreatResult.chosen().intent().reason());
	}

	@Test
	void sameKindDirectivePayloadChangeRefreshesPayloadWithoutKindTransition() {
		Vec3 newDestination = new Vec3(-8, 64, 0);
		DirectiveAuthority retreat = authority(DirectiveKind.RETREAT, null, newDestination,
				Urgency.SURVIVAL, true, 500);
		BehaviorCatalog catalog = () -> List.of(
				proposal(IntentKind.RETREAT, Urgency.SURVIVAL, null, newDestination, 5.0,
						"ordered retreat"));
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionState currentRetreat = new DecisionState(new ScoredIntent(
				new Intent(IntentKind.RETREAT, Urgency.SURVIVAL, null, ORDERED_DESTINATION, null,
						1.1, "old retreat"), 80.0), 50, 0);
		DecisionResult result = engine.decide(context(normal(), 100, retreat), currentRetreat);
		assertEquals(IntentKind.RETREAT, result.chosen().intent().kind());
		assertEquals(newDestination, result.chosen().intent().destination());
		assertFalse(result.transitioned());
		assertTrue(result.change().isEmpty());
		assertEquals(50, result.nextState().lastTransitionTick());
	}

	@Test
	void suppressedMatchingOrderFallsBackToLegacyLanes() {
		DirectiveAuthority focus = authority(DirectiveKind.FOCUS_TARGET, TARGET, null,
				Urgency.TACTICAL, true, 500);
		BehaviorCatalog catalog = () -> List.of(
				proposal(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, 100.0, "ordered focus"));
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionResult result = engine.decide(context(peaceful(), 100, focus),
				DecisionState.initial());
		assertEquals(IntentKind.IDLE, result.chosen().intent().kind());
	}

	@Test
	void directiveTransitionsExplainDirectiveOrderWithStateMethodAndNoBestWording() {
		DirectiveAuthority retreat = authority(DirectiveKind.RETREAT, null, ORDERED_DESTINATION,
				Urgency.SURVIVAL, true, 500);
		BehaviorCatalog catalog = () -> List.of(
				proposal(IntentKind.RETREAT, Urgency.SURVIVAL, null, ORDERED_DESTINATION, 3.0,
						"ordered retreat"),
				proposal(IntentKind.INVESTIGATE, Urgency.TACTICAL, 100.0));
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionResult transition = engine.decide(context(normal(), 100, retreat),
				current(IntentKind.INVESTIGATE, Urgency.TACTICAL, 100.0, 90));
		assertTrue(transition.change().isPresent());
		var change = transition.change().get();
		assertEquals(100, change.tick());
		assertEquals(ChangeDomain.INTENT, change.domain());
		assertEquals(ChangeCause.DIRECTIVE_ORDER, change.cause());
		assertEquals(TriggerSource.DECISION_ENGINE, change.source());
		assertEquals("INVESTIGATE", change.before());
		assertEquals("RETREAT", change.after());
		assertFalse(change.detail().isBlank());
		assertTrue(change.detail().contains("leader order"));
		assertTrue(change.comparison().isPresent());
		assertEquals(DecisionMethod.STATE, change.comparison().get().method());
		String described = ExplanationText.describe(change);
		assertTrue(described.contains("group directive order"));
		assertTrue(described.contains("follows leader order"));
		assertFalse(described.toLowerCase().contains("best"));
		assertFalse(described.toLowerCase().contains("strongest"));
		assertFalse(described.toLowerCase().contains("weighted"));
		// Directive-lane lane metadata is exposed even on a transition so runtime
		// explanations never fall back to legacy cooldown/commitment inference.
		assertEquals(DecisionResult.HoldKind.DIRECTIVE, transition.holdKind().orElseThrow());
		assertFalse(transition.marginEvaluated());

		// Same-kind hold emits no change explanation.
		DecisionState heldState = transition.nextState();
		DecisionResult hold = engine.decide(context(normal(), 105, retreat), heldState);
		assertEquals(IntentKind.RETREAT, hold.chosen().intent().kind());
		assertTrue(hold.change().isEmpty());
		assertFalse(hold.transitioned());
		assertEquals(DecisionResult.HoldKind.DIRECTIVE, hold.holdKind().orElseThrow());
	}

	@Test
	void directiveHeldTacticalEngageWithRivalReportsDirectiveNonNullMarginHold() {
		DirectiveAuthority focus = authority(DirectiveKind.FOCUS_TARGET, TARGET, null,
				Urgency.TACTICAL, true, 500);
		BehaviorCatalog catalog = () -> List.of(
				proposal(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, 50.0, "ordered focus"),
				proposal(IntentKind.INVESTIGATE, Urgency.TACTICAL, 200.0));
		DecisionEngine engine = new DecisionEngine(catalog, new Random(1L));
		DecisionState incumbent = new DecisionState(new ScoredIntent(
				new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, null, 1.0, "current"),
				50.0), 90, 0);
		DecisionResult result = engine.decide(context(normal(), 100, focus), incumbent);
		assertEquals(IntentKind.ENGAGE, result.chosen().intent().kind());
		assertFalse(result.transitioned());
		assertTrue(result.change().isEmpty());
		assertTrue(result.candidates().stream()
				.anyMatch(candidate -> candidate.intent().kind() == IntentKind.INVESTIGATE));
		assertEquals(DecisionResult.HoldKind.DIRECTIVE, result.holdKind().orElseThrow());
		assertFalse(result.marginEvaluated());
	}

	@Test
	void weightedChoiceWithoutAuthorityStillUsesWeightedWordingNotBest() {
		BehaviorCatalog catalog = () -> List.of(
				proposal(IntentKind.ENGAGE, Urgency.TACTICAL, 10.0),
				proposal(IntentKind.INVESTIGATE, Urgency.TACTICAL, 20.0));
		DecisionEngine engine = new DecisionEngine(catalog, new Random() {
			@Override
			public double nextDouble() {
				return 0.0;
			}
		});
		DecisionResult result = engine.decide(context(normal(), 100, null), DecisionState.initial());
		assertTrue(result.change().isPresent());
		assertEquals(DecisionMethod.WEIGHTED, result.change().get().comparison().orElseThrow().method());
		String text = ExplanationText.describe(result.change().get());
		assertTrue(text.contains("picked by weighted choice"));
		assertFalse(text.toLowerCase().contains("best"));
		assertFalse(text.toLowerCase().contains("strongest"));
	}
}
