package dev.zbvirus.smartmobs.core.behavior.individual;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DecisionPolicy;
import dev.zbvirus.smartmobs.core.api.DeathSiteMemory;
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
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.ProjectileThreat;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DecisionEngine;
import dev.zbvirus.smartmobs.core.decision.DecisionResult;
import dev.zbvirus.smartmobs.core.decision.DecisionState;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import org.junit.jupiter.api.Test;

class IndividualBehaviorsTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
	private static final UUID OBS_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private final MobProfileRegistry registry = MobProfileRegistry.vanillaDefaults();

	private static EntityRef selfRef(EntityKind kind) {
		return new EntityRef(SELF_ID, kind);
	}

	private static EntityRef ref(String seed, EntityKind kind) {
		return new EntityRef(UUID.nameUUIDFromBytes(seed.getBytes()), kind);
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

	private ThreatFact threatFact(EntityRef target, Vec3 pos, long tick) {
		return new ThreatFact(target, pos, tick, new EntityRef(OBS_ID, EntityKind.HOSTILE_MOB), OVERWORLD, 0.9);
	}

	private DecisionContext context(ResolvedProfile profile, SenseSnapshot senses, MemoryView memory,
			RuleSnapshot rules, long now) {
		EntityKind kind = profile.base().category() == MobCategory.MONSTER
				? EntityKind.HOSTILE_MOB : EntityKind.PASSIVE_MOB;
		if (profile.has(MobCapability.VILLAGER)) {
			kind = EntityKind.VILLAGER;
		}
		return new DecisionContext(selfRef(kind), profile, senses, memory, GroupView.ungrouped(), rules, now);
	}

	private SenseSnapshot senses(long now, Vec3 selfPos, double health, boolean sun, EntityObservation current,
			List<EntityObservation> nearby, List<DestinationCandidate> destinations,
			List<ProjectileThreat> projectiles, List<ThreatFact> threats) {
		return new SenseSnapshot(selfPos, now, threats, List.of(), health, sun, current, nearby, destinations,
				projectiles);
	}

	private MemoryView memory(long now, List<ThreatFact> grudges, List<ThreatFact> lastKnown,
			List<DeathSiteMemory> sites) {
		return new MemoryView(grudges, lastKnown, sites, now);
	}

	private static EntityObservation playerObs(EntityRef player, Vec3 pos) {
		ResolvedProfile profile = ProtectionPolicy.wild(
				new MobProfile("minecraft:player", MobCategory.ANIMAL, Set.of(), 0.1, 20.0));
		return new EntityObservation(player, pos, profile, 1.0);
	}

	private ScoredIntent propose(Behavior behavior, DecisionContext ctx) {
		Optional<ScoredIntent> result = behavior.propose(ctx);
		assertTrue(result.isPresent());
		return result.get();
	}

	private boolean empty(Behavior behavior, DecisionContext ctx) {
		return behavior.propose(ctx).isEmpty();
	}

	@Test
	void fleeBehaviorCapabilityHealthAndDestinationRules() {
		FleeBehavior flee = new FleeBehavior();
		EntityRef attacker = ref("attacker", EntityKind.PLAYER);
		List<DestinationCandidate> destinations = List.of(
				new DestinationCandidate(new Vec3(10, 64, 0), DestinationKind.ESCAPE, 0.8));
		List<ThreatFact> grudges = List.of(threatFact(attacker, new Vec3(4, 64, 0), 100));

		SenseSnapshot high = senses(100, new Vec3(0, 64, 0), 0.9, false, null, List.of(), destinations, List.of(),
				List.of());
		SenseSnapshot low = senses(100, new Vec3(0, 64, 0), 0.3, false, null, List.of(), destinations, List.of(),
				List.of());
		DecisionContext highCtx = context(wild("minecraft:cow"), high, memory(100, grudges, List.of(), List.of()),
				normal(), 100);
		DecisionContext lowCtx = context(wild("minecraft:cow"), low, memory(100, grudges, List.of(), List.of()),
				normal(), 100);
		ScoredIntent highIntent = propose(flee, highCtx);
		ScoredIntent lowIntent = propose(flee, lowCtx);
		assertEquals(IntentKind.FLEE, lowIntent.intent().kind());
		assertEquals(Urgency.SURVIVAL, lowIntent.intent().urgency());
		assertTrue(lowIntent.score() > highIntent.score());
		assertEquals(1.3, lowIntent.intent().speed(), 1e-9);

		// Gating: tamed pets, non-flee capability, no destination, owner-only threat.
		DecisionContext tamed = context(ProtectionPolicy.tame(registry.resolve("minecraft:cow"), UUID.randomUUID()),
				high, memory(100, grudges, List.of(), List.of()), normal(), 100);
		assertTrue(empty(flee, tamed));
		assertTrue(empty(flee, context(wild("minecraft:zombie"), high,
				memory(100, grudges, List.of(), List.of()), normal(), 100)));
		SenseSnapshot noDestination = senses(100, new Vec3(0, 64, 0), 0.3, false, null, List.of(), List.of(),
				List.of(), List.of());
		assertTrue(empty(flee, context(wild("minecraft:cow"), noDestination,
				memory(100, grudges, List.of(), List.of()), normal(), 100)));
		assertTrue(empty(flee, context(ProtectionPolicy.wild(registry.resolve("minecraft:wither")), high,
				memory(100, grudges, List.of(), List.of()), normal(), 100)));
		EntityRef owner = ref("owner", EntityKind.PLAYER);
		DecisionContext ownerCtx = context(ProtectionPolicy.tame(registry.resolve("minecraft:cow"), owner.id()),
				high, memory(100, List.of(threatFact(owner, new Vec3(4, 64, 0), 100)), List.of(), List.of()),
				normal(), 100);
		assertTrue(empty(flee, ownerCtx));
	}

	@Test
	void hideBehaviorUsesHideDestinationAndScalesWithLowHealth() {
		HideBehavior hide = new HideBehavior();
		EntityRef attacker = ref("attacker", EntityKind.PLAYER);
		List<ThreatFact> grudges = List.of(threatFact(attacker, new Vec3(4, 64, 0), 100));
		List<DestinationCandidate> hideDests = List.of(
				new DestinationCandidate(new Vec3(8, 64, 0), DestinationKind.HIDE, 0.8));
		SenseSnapshot high = senses(100, new Vec3(0, 64, 0), 0.8, false, null, List.of(), hideDests, List.of(),
				List.of());
		SenseSnapshot low = senses(100, new Vec3(0, 64, 0), 0.2, false, null, List.of(), hideDests, List.of(),
				List.of());
		ScoredIntent highIntent = propose(hide,
				context(wild("minecraft:cow"), high, memory(100, grudges, List.of(), List.of()), normal(), 100));
		ScoredIntent lowIntent = propose(hide,
				context(wild("minecraft:cow"), low, memory(100, grudges, List.of(), List.of()), normal(), 100));
		assertEquals(IntentKind.HIDE, lowIntent.intent().kind());
		assertTrue(lowIntent.score() > highIntent.score());
		assertEquals(Urgency.SURVIVAL, lowIntent.intent().urgency());

		assertTrue(empty(hide, context(ProtectionPolicy.tame(registry.resolve("minecraft:cow"), UUID.randomUUID()),
				high, memory(100, grudges, List.of(), List.of()), normal(), 100)));
		SenseSnapshot noThreatFullHealth = senses(100, new Vec3(0, 64, 0), 1.0, false, null, List.of(), hideDests,
				List.of(), List.of());
		assertTrue(empty(hide, context(wild("minecraft:cow"), noThreatFullHealth,
				memory(100, List.of(), List.of(), List.of()), normal(), 100)));
		assertTrue(empty(hide, context(wild("minecraft:zombie"), high,
				memory(100, grudges, List.of(), List.of()), peaceful(), 100)));
	}

	@Test
	void retreatBehaviorIsLowHealthMonsterOnlyAndScalesWithLowHealth() {
		RetreatBehavior retreat = new RetreatBehavior();
		EntityRef attacker = ref("attacker", EntityKind.PLAYER);
		List<ThreatFact> grudges = List.of(threatFact(attacker, new Vec3(4, 64, 0), 100));
		List<DestinationCandidate> escapes = List.of(
				new DestinationCandidate(new Vec3(8, 64, 0), DestinationKind.ESCAPE, 0.7));
		SenseSnapshot mid = senses(100, new Vec3(0, 64, 0), 0.45, false, null, List.of(), escapes, List.of(),
				List.of());
		SenseSnapshot low = senses(100, new Vec3(0, 64, 0), 0.15, false, null, List.of(), escapes, List.of(),
				List.of());
		ScoredIntent midIntent = propose(retreat,
				context(wild("minecraft:zombie"), mid, memory(100, grudges, List.of(), List.of()), normal(), 100));
		ScoredIntent lowIntent = propose(retreat,
				context(wild("minecraft:zombie"), low, memory(100, grudges, List.of(), List.of()), normal(), 100));
		assertEquals(IntentKind.RETREAT, lowIntent.intent().kind());
		assertTrue(lowIntent.score() > midIntent.score());
		assertEquals(Urgency.SURVIVAL, lowIntent.intent().urgency());

		SenseSnapshot full = senses(100, new Vec3(0, 64, 0), 0.9, false, null, List.of(), escapes, List.of(),
				List.of());
		assertTrue(empty(retreat, context(wild("minecraft:zombie"), full,
				memory(100, grudges, List.of(), List.of()), normal(), 100)));
		assertTrue(empty(retreat, context(wild("minecraft:zombie"), low,
				memory(100, grudges, List.of(), List.of()), peaceful(), 100)));
		assertTrue(empty(retreat, context(ProtectionPolicy.neutral(registry.resolve("minecraft:zombie")), low,
				memory(100, grudges, List.of(), List.of()), normal(), 100)));
		assertTrue(empty(retreat, context(wild("minecraft:wither"), low,
				memory(100, grudges, List.of(), List.of()), normal(), 100)));
	}

	@Test
	void seekShadeRequiresSunBurnAndShadeCapability() {
		SeekShadeBehavior shade = new SeekShadeBehavior();
		List<DestinationCandidate> shadeDests = List.of(
				new DestinationCandidate(new Vec3(5, 64, 5), DestinationKind.SHADE, 0.9));
		MemoryView memory = memory(100, List.of(), List.of(), List.of());
		SenseSnapshot burning = senses(100, new Vec3(0, 64, 0), 0.6, true, null, List.of(), shadeDests,
				List.of(), List.of());
		SenseSnapshot notBurning = senses(100, new Vec3(0, 64, 0), 0.6, false, null, List.of(), shadeDests,
				List.of(), List.of());
		ScoredIntent intent = propose(shade, context(wild("minecraft:zombie"), burning, memory, normal(), 100));
		assertEquals(IntentKind.SEEK_SHADE, intent.intent().kind());
		assertTrue(empty(shade, context(wild("minecraft:zombie"), notBurning, memory, normal(), 100)));
		assertTrue(empty(shade, context(wild("minecraft:husk"), burning, memory, normal(), 100)));
		SenseSnapshot noShade = senses(100, new Vec3(0, 64, 0), 0.6, true, null, List.of(), List.of(), List.of(),
				List.of());
		assertTrue(empty(shade, context(wild("minecraft:zombie"), noShade, memory, normal(), 100)));
	}

	@Test
	void investigateUsesLastKnownPositionsAndRespectsHostileRules() {
		InvestigateBehavior investigate = new InvestigateBehavior();
		EntityRef player = ref("player", EntityKind.PLAYER);
		Vec3 lastPos = new Vec3(12, 64, 4);
		List<ThreatFact> lastKnown = List.of(threatFact(player, lastPos, 90));
		MemoryView memory = memory(100, List.of(), lastKnown, List.of());
		SenseSnapshot senses = senses(100, new Vec3(0, 64, 0), 1.0, false, null, List.of(), List.of(), List.of(),
				List.of());
		ScoredIntent intent = propose(investigate,
				context(wild("minecraft:zombie"), senses, memory, normal(), 100));
		assertEquals(IntentKind.INVESTIGATE, intent.intent().kind());
		assertEquals(player, intent.intent().target());
		assertEquals(lastPos, intent.intent().destination());

		assertTrue(empty(investigate, context(wild("minecraft:zombie"), senses,
				memory(100, List.of(), List.of(), List.of()), normal(), 100)));
		assertTrue(empty(investigate, context(wild("minecraft:zombie"), senses, memory, peaceful(), 100)));
		assertTrue(empty(investigate, context(ProtectionPolicy.neutral(registry.resolve("minecraft:zombie")),
				senses, memory, normal(), 100)));
		assertTrue(empty(investigate, context(wild("minecraft:cow"), senses, memory, normal(), 100)));
	}

	@Test
	void seekGolemSelectsNearestGolemDestinationForVillagers() {
		SeekGolemBehavior seekGolem = new SeekGolemBehavior();
		List<DestinationCandidate> golems = List.of(
				new DestinationCandidate(new Vec3(10, 64, 0), DestinationKind.GOLEM, 0.9),
				new DestinationCandidate(new Vec3(2, 64, 0), DestinationKind.GOLEM, 0.4));
		SenseSnapshot senses = senses(100, new Vec3(0, 64, 0), 0.8, false, null, List.of(), golems, List.of(),
				List.of());
		MemoryView memory = memory(100, List.of(), List.of(), List.of());
		ScoredIntent intent = propose(seekGolem,
				context(wild("minecraft:villager"), senses, memory, normal(), 100));
		assertEquals(IntentKind.SEEK_GOLEM, intent.intent().kind());
		assertEquals(new Vec3(2, 64, 0), intent.intent().destination());

		assertTrue(empty(seekGolem, context(wild("minecraft:cow"), senses, memory, normal(), 100)));
		SenseSnapshot noGolem = senses(100, new Vec3(0, 64, 0), 0.8, false, null, List.of(), List.of(),
				List.of(), List.of());
		assertTrue(empty(seekGolem, context(wild("minecraft:villager"), noGolem, memory, normal(), 100)));
	}

	@Test
	void protectYoungFindsNearbyWildBabyAndGatesTamedAdults() {
		ProtectYoungBehavior protect = new ProtectYoungBehavior();
		ResolvedProfile babyCow = ProtectionPolicy.baby(registry.resolve("minecraft:cow"));
		EntityRef babyRef = ref("baby-cow", EntityKind.PASSIVE_MOB);
		EntityObservation baby = new EntityObservation(babyRef, new Vec3(2, 64, 0), babyCow, 0.8);
		SenseSnapshot senses = senses(100, new Vec3(0, 64, 0), 0.9, false, null, List.of(baby), List.of(),
				List.of(), List.of());
		EntityRef attacker = ref("attacker", EntityKind.PLAYER);
		MemoryView memory = memory(100, List.of(threatFact(attacker, new Vec3(3, 64, 0), 100)), List.of(),
				List.of());
		ScoredIntent intent = propose(protect,
				context(wild("minecraft:cow"), senses, memory, normal(), 100));
		assertEquals(IntentKind.PROTECT_YOUNG, intent.intent().kind());
		assertEquals(babyRef, intent.intent().protectee());
		assertEquals(attacker, intent.intent().target());

		assertTrue(empty(protect, context(ProtectionPolicy.baby(registry.resolve("minecraft:cow")), senses, memory,
				normal(), 100)));
		assertTrue(empty(protect, context(ProtectionPolicy.tame(registry.resolve("minecraft:cow"), UUID.randomUUID()),
				senses, memory, normal(), 100)));
		assertTrue(empty(protect, context(wild("minecraft:rabbit"), senses, memory, normal(), 100)));
		SenseSnapshot noYoung = senses(100, new Vec3(0, 64, 0), 0.9, false, null, List.of(), List.of(), List.of(),
				List.of());
		assertTrue(empty(protect, context(wild("minecraft:cow"), noYoung, memory, normal(), 100)));
	}

	@Test
	void dodgeOnlyReactsToProjectilesFromCurrentTargetOrAttacker() {
		DodgeBehavior dodge = new DodgeBehavior();
		EntityRef player = ref("player", EntityKind.PLAYER);
		EntityRef other = ref("other", EntityKind.PLAYER);
		EntityObservation current = playerObs(player, new Vec3(8, 64, 0));
		DestinationCandidate escape = new DestinationCandidate(new Vec3(4, 64, 0), DestinationKind.ESCAPE, 0.9);
		List<DestinationCandidate> destinations = List.of(escape);
		ProjectileThreat fromTarget = new ProjectileThreat(ref("arrow", EntityKind.PROJECTILE), player,
				new Vec3(5, 64, 0), new Vec3(-1, 0, 0), new Vec3(0, 64, 0), 5);
		ProjectileThreat fromOther = new ProjectileThreat(ref("arrow2", EntityKind.PROJECTILE), other,
				new Vec3(5, 64, 0), new Vec3(-1, 0, 0), new Vec3(0, 64, 0), 5);
		SenseSnapshot senses = senses(100, new Vec3(0, 64, 0), 1.0, false, current, List.of(), destinations,
				List.of(fromTarget), List.of());
		MemoryView memory = memory(100, List.of(), List.of(), List.of());
		ScoredIntent intent = propose(dodge,
				context(wild("minecraft:skeleton"), senses, memory, normal(), 100));
		assertEquals(IntentKind.DODGE, intent.intent().kind());
		assertEquals(Urgency.EMERGENCY, intent.intent().urgency());
		assertEquals(player, intent.intent().target());
		assertEquals(escape.position(), intent.intent().destination());

		SenseSnapshot onlyOther = senses(100, new Vec3(0, 64, 0), 1.0, false, current, List.of(), destinations,
				List.of(fromOther), List.of());
		assertTrue(empty(dodge, context(wild("minecraft:skeleton"), onlyOther, memory, normal(), 100)));
		SenseSnapshot noCapability = senses(100, new Vec3(0, 64, 0), 1.0, false, current, List.of(), destinations,
				List.of(fromTarget), List.of());
		assertTrue(empty(dodge, context(wild("minecraft:cow"), noCapability, memory, normal(), 100)));

		// Tamed pet does not dodge owner projectiles.
		UUID ownerId = player.id();
		ResolvedProfile tamedSkeleton = ProtectionPolicy.tame(registry.resolve("minecraft:skeleton"), ownerId);
		assertTrue(empty(dodge, context(tamedSkeleton, senses, memory, normal(), 100)));
	}

	@Test
	void seekCoverAndEngageRespectHostileGatesAndLowHealthScaling() {
		SeekCoverBehavior cover = new SeekCoverBehavior();
		EngageBehavior engage = new EngageBehavior();
		EntityRef player = ref("player", EntityKind.PLAYER);
		EntityObservation current = playerObs(player, new Vec3(4, 64, 0));
		List<DestinationCandidate> coverDests = List.of(
				new DestinationCandidate(new Vec3(2, 64, 2), DestinationKind.COVER, 0.8));
		SenseSnapshot senses = senses(100, new Vec3(0, 64, 0), 0.9, false, current, List.of(), coverDests,
				List.of(), List.of());
		MemoryView memory = memory(100, List.of(), List.of(), List.of());

		ScoredIntent coverIntent = propose(cover,
				context(wild("minecraft:zombie"), senses, memory, normal(), 100));
		assertEquals(IntentKind.SEEK_COVER, coverIntent.intent().kind());
		assertEquals(player, coverIntent.intent().target());
		assertTrue(empty(cover, context(wild("minecraft:zombie"), senses, memory, peaceful(), 100)));

		ScoredIntent engageIntent = propose(engage,
				context(wild("minecraft:zombie"), senses, memory, normal(), 100));
		assertEquals(IntentKind.ENGAGE, engageIntent.intent().kind());
		assertEquals(player, engageIntent.intent().target());

		SenseSnapshot lowSenses = senses(100, new Vec3(0, 64, 0), 0.2, false, current, List.of(), coverDests,
				List.of(), List.of());
		ScoredIntent lowEngage = propose(engage,
				context(wild("minecraft:zombie"), lowSenses, memory, normal(), 100));
		assertTrue(lowEngage.score() < engageIntent.score());

		assertTrue(empty(engage, context(wild("minecraft:zombie"), senses, memory, peaceful(), 100)));
		assertTrue(empty(engage, context(ProtectionPolicy.neutral(registry.resolve("minecraft:zombie")), senses,
				memory, normal(), 100)));
		assertTrue(empty(engage, context(wild("minecraft:wither"), senses, memory, normal(), 100)));
		SenseSnapshot noTarget = senses(100, new Vec3(0, 64, 0), 1.0, false, null, List.of(), List.of(),
				List.of(), List.of());
		assertTrue(empty(engage, context(wild("minecraft:zombie"), noTarget, memory, normal(), 100)));
	}

	@Test
	void deathSitePenaltyPrefersSaferDestinationButNeverBlocks() {
		FleeBehavior flee = new FleeBehavior();
		EntityRef attacker = ref("attacker", EntityKind.PLAYER);
		List<DestinationCandidate> destinations = List.of(
				new DestinationCandidate(new Vec3(10, 64, 0), DestinationKind.ESCAPE, 0.8),
				new DestinationCandidate(new Vec3(2, 64, 0), DestinationKind.ESCAPE, 0.9));
		DeathSiteMemory site = new DeathSiteMemory(new Vec3(2, 64, 0), OVERWORLD, 80, 100, 3);
		MemoryView memory = memory(100, List.of(threatFact(attacker, new Vec3(30, 64, 0), 100)), List.of(),
				List.of(site));
		SenseSnapshot senses = senses(100, new Vec3(0, 64, 0), 0.9, false, null, List.of(), destinations,
				List.of(), List.of());
		ScoredIntent intent = propose(flee,
				context(wild("minecraft:cow"), senses, memory, normal(), 100));
		assertEquals(new Vec3(10, 64, 0), intent.intent().destination());

		List<DestinationCandidate> onlyCursed = List.of(
				new DestinationCandidate(new Vec3(2, 64, 0), DestinationKind.ESCAPE, 0.9));
		SenseSnapshot cursedSenses = senses(100, new Vec3(0, 64, 0), 0.9, false, null, List.of(), onlyCursed,
				List.of(), List.of());
		ScoredIntent stillProposes = propose(flee,
				context(wild("minecraft:cow"), cursedSenses, memory, normal(), 100));
		assertEquals(new Vec3(2, 64, 0), stillProposes.intent().destination());
	}

	@Test
	void idleAndIndividualBehaviorsCatalogCoverRequiredBehaviors() {
		IdleBehavior idle = new IdleBehavior();
		List<Behavior> defaults = IndividualBehaviors.defaults().behaviors();
		assertEquals(11, defaults.size());
		assertTrue(defaults.stream().anyMatch(FleeBehavior.class::isInstance));
		assertTrue(defaults.stream().anyMatch(HideBehavior.class::isInstance));
		assertTrue(defaults.stream().anyMatch(RetreatBehavior.class::isInstance));
		assertTrue(defaults.stream().anyMatch(SeekShadeBehavior.class::isInstance));
		assertTrue(defaults.stream().anyMatch(InvestigateBehavior.class::isInstance));
		assertTrue(defaults.stream().anyMatch(SeekGolemBehavior.class::isInstance));
		assertTrue(defaults.stream().anyMatch(ProtectYoungBehavior.class::isInstance));
		assertTrue(defaults.stream().anyMatch(DodgeBehavior.class::isInstance));
		assertTrue(defaults.stream().anyMatch(SeekCoverBehavior.class::isInstance));
		assertTrue(defaults.stream().anyMatch(EngageBehavior.class::isInstance));
		assertTrue(defaults.stream().anyMatch(IdleBehavior.class::isInstance));

		MobProfile unknownBase = registry.resolve("unknown:mob");
		SenseSnapshot senses = senses(100, new Vec3(0, 64, 0), 0.2, true, null,
				List.of(new EntityObservation(ref("baby", EntityKind.PASSIVE_MOB),
						new Vec3(1, 64, 0), ProtectionPolicy.baby(registry.resolve("minecraft:cow")), 1.0)),
				List.of(new DestinationCandidate(new Vec3(1, 64, 0), DestinationKind.ESCAPE, 0.9),
						new DestinationCandidate(new Vec3(2, 64, 0), DestinationKind.SHADE, 0.9),
						new DestinationCandidate(new Vec3(3, 64, 0), DestinationKind.GOLEM, 0.9)),
				List.of(), List.of(threatFact(ref("p", EntityKind.PLAYER), new Vec3(1, 64, 0), 100)));
		MemoryView memory = memory(100, List.of(threatFact(ref("p", EntityKind.PLAYER), new Vec3(1, 64, 0), 100)),
				List.of(threatFact(ref("p", EntityKind.PLAYER), new Vec3(1, 64, 0), 100)), List.of());
		DecisionContext unknownCtx = context(ProtectionPolicy.wild(unknownBase), senses, memory, normal(), 100);
		for (Behavior behavior : defaults) {
			if (behavior instanceof IdleBehavior) {
				continue;
			}
			assertFalse(behavior.propose(unknownCtx).isPresent());
		}
		ScoredIntent idleIntent = propose(idle, unknownCtx);
		assertEquals(IntentKind.IDLE, idleIntent.intent().kind());
		assertEquals(Urgency.IDLE, idleIntent.intent().urgency());
	}
	@Test
	void nearbyPlayersDoNotTriggerAnimalFearButMonstersAndAttackersDo() {
		FleeBehavior flee = new FleeBehavior();
		HideBehavior hide = new HideBehavior();
		EntityRef player = ref("innocent-player", EntityKind.PLAYER);
		List<DestinationCandidate> dests = List.of(
				new DestinationCandidate(new Vec3(8, 64, 0), DestinationKind.ESCAPE, 0.8),
				new DestinationCandidate(new Vec3(9, 64, 0), DestinationKind.HIDE, 0.8));
		SenseSnapshot playerNearby = senses(100, new Vec3(0, 64, 0), 0.9, false, null,
				List.of(playerObs(player, new Vec3(2, 64, 0))), dests, List.of(), List.of());
		MemoryView emptyMemory = memory(100, List.of(), List.of(), List.of());
		DecisionContext cowLonePlayer = context(wild("minecraft:cow"), playerNearby, emptyMemory, normal(), 100);
		assertTrue(empty(flee, cowLonePlayer));
		assertTrue(empty(hide, cowLonePlayer));
		DecisionContext villagerLonePlayer = context(wild("minecraft:villager"), playerNearby, emptyMemory,
				normal(), 100);
		assertTrue(empty(flee, villagerLonePlayer));

		// An actual Overworld monster nearby still triggers fear.
		EntityRef zombieRef = ref("nearby-zombie", EntityKind.HOSTILE_MOB);
		EntityObservation zombieObs = new EntityObservation(zombieRef, new Vec3(2, 64, 0),
				wild("minecraft:zombie"), 1.0);
		SenseSnapshot zombieNearby = senses(100, new Vec3(0, 64, 0), 0.9, false, null,
				List.of(zombieObs), dests, List.of(), List.of());
		ScoredIntent cowFlee = propose(flee,
				context(wild("minecraft:cow"), zombieNearby, emptyMemory, normal(), 100));
		assertEquals(zombieRef, cowFlee.intent().target());
		ScoredIntent villagerFlee = propose(flee,
				context(wild("minecraft:villager"), zombieNearby, emptyMemory, normal(), 100));
		assertEquals(zombieRef, villagerFlee.intent().target());

		// Neutral monsters are not treated as active dangers.
		EntityObservation neutralZombie = new EntityObservation(zombieRef, new Vec3(2, 64, 0),
				ProtectionPolicy.neutral(registry.resolve("minecraft:zombie")), 1.0);
		SenseSnapshot neutralNearby = senses(100, new Vec3(0, 64, 0), 0.9, false, null,
				List.of(neutralZombie), dests, List.of(), List.of());
		assertTrue(empty(flee, context(wild("minecraft:cow"), neutralNearby, emptyMemory, normal(), 100)));
	}

	@Test
	void protectYoungRequiresSameSpeciesBabyAndRealDirectThreat() {
		ProtectYoungBehavior protect = new ProtectYoungBehavior();
		EntityRef attacker = ref("attacker", EntityKind.PLAYER);
		MemoryView grudge = memory(100, List.of(threatFact(attacker, new Vec3(1, 64, 0), 100)),
				List.of(), List.of());
		ResolvedProfile babyCow = ProtectionPolicy.baby(registry.resolve("minecraft:cow"));
		ResolvedProfile babyPig = ProtectionPolicy.baby(registry.resolve("minecraft:pig"));
		EntityObservation cowBaby = new EntityObservation(ref("baby-cow", EntityKind.PASSIVE_MOB),
				new Vec3(2, 64, 0), babyCow, 0.2);
		EntityObservation pigBaby = new EntityObservation(ref("baby-pig", EntityKind.PASSIVE_MOB),
				new Vec3(2, 64, 0), babyPig, 0.2);
		SenseSnapshot cowSenses = senses(100, new Vec3(0, 64, 0), 0.9, false, null, List.of(cowBaby),
				List.of(), List.of(), List.of());
		ScoredIntent intent = propose(protect,
				context(wild("minecraft:cow"), cowSenses, grudge, normal(), 100));
		assertEquals(IntentKind.PROTECT_YOUNG, intent.intent().kind());
		assertEquals(Urgency.EMERGENCY, intent.intent().urgency());
		assertEquals(attacker, intent.intent().target());

		// Different-species baby does not qualify, even with an attacker.
		SenseSnapshot pigOnly = senses(100, new Vec3(0, 64, 0), 0.9, false, null, List.of(pigBaby),
				List.of(), List.of(), List.of());
		assertTrue(empty(protect, context(wild("minecraft:cow"), pigOnly, grudge, normal(), 100)));

		// No real threat/attacker: never triggered (and never targets an innocent nearby player).
		EntityRef innocent = ref("innocent", EntityKind.PLAYER);
		SenseSnapshot withInnocent = senses(100, new Vec3(0, 64, 0), 0.9, false, null,
				List.of(cowBaby, playerObs(innocent, new Vec3(1, 64, 0))), List.of(), List.of(), List.of());
		assertTrue(empty(protect, context(wild("minecraft:cow"), withInnocent,
				memory(100, List.of(), List.of(), List.of()), normal(), 100)));

		// Iron golems are not animal parents and profile no longer carries PROTECTS_YOUNG.
		assertFalse(ProtectionPolicy.canProtectYoung(wild("minecraft:iron_golem")));
		assertTrue(ProtectionPolicy.canProtectYoung(wild("minecraft:cow")));
		assertTrue(empty(protect, context(wild("minecraft:iron_golem"), cowSenses, grudge, normal(), 100)));
	}

	@Test
	void urgentBehaviorsEmitSurvivalOrEmergencyUrgency() {
		List<DestinationCandidate> shadeDests = List.of(
				new DestinationCandidate(new Vec3(5, 64, 5), DestinationKind.SHADE, 0.9));
		MemoryView emptyMemory = memory(100, List.of(), List.of(), List.of());
		ScoredIntent shadeHigh = propose(new SeekShadeBehavior(),
				context(wild("minecraft:zombie"),
						senses(100, new Vec3(0, 64, 0), 0.8, true, null, List.of(), shadeDests, List.of(),
								List.of()), emptyMemory, normal(), 100));
		assertEquals(Urgency.SURVIVAL, shadeHigh.intent().urgency());
		ScoredIntent shadeLow = propose(new SeekShadeBehavior(),
				context(wild("minecraft:zombie"),
						senses(100, new Vec3(0, 64, 0), 0.3, true, null, List.of(), shadeDests, List.of(),
								List.of()), emptyMemory, normal(), 100));
		assertEquals(Urgency.SURVIVAL, shadeLow.intent().urgency());

		EntityRef attacker = ref("attacker", EntityKind.PLAYER);
		MemoryView grudge = memory(100, List.of(threatFact(attacker, new Vec3(4, 64, 0), 100)),
				List.of(), List.of());
		List<DestinationCandidate> hideDests = List.of(
				new DestinationCandidate(new Vec3(8, 64, 0), DestinationKind.HIDE, 0.8));
		ScoredIntent hide = propose(new HideBehavior(),
				context(wild("minecraft:cow"),
						senses(100, new Vec3(0, 64, 0), 0.8, false, null, List.of(), hideDests, List.of(),
								List.of()), grudge, normal(), 100));
		assertEquals(Urgency.SURVIVAL, hide.intent().urgency());

		List<DestinationCandidate> escapes = List.of(
				new DestinationCandidate(new Vec3(8, 64, 0), DestinationKind.ESCAPE, 0.7));
		ScoredIntent retreat = propose(new RetreatBehavior(),
				context(wild("minecraft:zombie"),
						senses(100, new Vec3(0, 64, 0), 0.45, false, null, List.of(), escapes, List.of(),
								List.of()), grudge, normal(), 100));
		assertEquals(Urgency.SURVIVAL, retreat.intent().urgency());

		// Low health alone is SURVIVAL for flee/seek-golem; immediate proximity is EMERGENCY.
		List<DestinationCandidate> golems = List.of(
				new DestinationCandidate(new Vec3(10, 64, 0), DestinationKind.GOLEM, 0.9));
		ScoredIntent golemLow = propose(new SeekGolemBehavior(),
				context(wild("minecraft:villager"),
						senses(100, new Vec3(0, 64, 0), 0.2, false, null, List.of(), golems, List.of(),
								List.of()), grudge, normal(), 100));
		assertEquals(Urgency.SURVIVAL, golemLow.intent().urgency());

		ScoredIntent fleeLow = propose(new FleeBehavior(),
				context(wild("minecraft:cow"),
						senses(100, new Vec3(0, 64, 0), 0.2, false, null, List.of(), escapes, List.of(),
								List.of()), grudge, normal(), 100));
		assertEquals(Urgency.SURVIVAL, fleeLow.intent().urgency());
		MemoryView adjacent = memory(100, List.of(threatFact(attacker, new Vec3(1, 64, 0), 100)),
				List.of(), List.of());
		ScoredIntent fleeImmediate = propose(new FleeBehavior(),
				context(wild("minecraft:cow"),
						senses(100, new Vec3(0, 64, 0), 0.9, false, null, List.of(), escapes, List.of(),
								List.of()), adjacent, normal(), 100));
		assertEquals(Urgency.EMERGENCY, fleeImmediate.intent().urgency());
	}

	@Test
	void villagersYieldFleeToGolemRefugeAndChooseSeekGolem() {
		EntityRef attacker = ref("villager-attacker", EntityKind.PLAYER);
		EntityRef golemRef = ref("golem", EntityKind.GOLEM);
		List<DestinationCandidate> dests = List.of(
				new DestinationCandidate(new Vec3(10, 64, 0), DestinationKind.GOLEM, 0.9),
				new DestinationCandidate(new Vec3(-5, 64, 0), DestinationKind.ESCAPE, 0.9),
				new DestinationCandidate(new Vec3(-4, 64, 0), DestinationKind.HIDE, 0.9));
		SenseSnapshot senses = senses(100, new Vec3(0, 64, 0), 0.4, false,
				null, List.of(), dests, List.of(), List.of());
		MemoryView grudge = memory(100, List.of(threatFact(attacker, new Vec3(4, 64, 0), 100)),
				List.of(), List.of());
		DecisionContext villagerCtx = context(wild("minecraft:villager"), senses, grudge, normal(), 100);
		assertTrue(empty(new FleeBehavior(), villagerCtx));
		ScoredIntent seek = propose(new SeekGolemBehavior(), villagerCtx);
		assertEquals(IntentKind.SEEK_GOLEM, seek.intent().kind());
		assertEquals(Urgency.SURVIVAL, seek.intent().urgency());
		assertEquals(new Vec3(10, 64, 0), seek.intent().destination());

		DecisionEngine engine = new DecisionEngine(() -> List.of(new FleeBehavior(), new HideBehavior(),
				new SeekGolemBehavior(), new IdleBehavior()), new java.util.Random(1L));
		DecisionResult result = engine.decide(villagerCtx, DecisionState.initial());
		assertEquals(IntentKind.SEEK_GOLEM, result.chosen().intent().kind());
	}

	@Test
	void crossSpeciesPanicUsesLastKnownPlayerFactWithoutGrudgeOrThreats() {
		FleeBehavior flee = new FleeBehavior();
		HideBehavior hide = new HideBehavior();
		EntityRef player = ref("panic-player", EntityKind.PLAYER);
		Vec3 threatPos = new Vec3(6, 64, 0);
		MemoryView panicMemory = memory(100, List.of(), List.of(threatFact(player, threatPos, 99)), List.of());
		List<DestinationCandidate> dests = List.of(
				new DestinationCandidate(new Vec3(-6, 64, 0), DestinationKind.ESCAPE, 0.8),
				new DestinationCandidate(new Vec3(-5, 64, 0), DestinationKind.HIDE, 0.8));
		// Player is not in nearby/current/threats/grudges: only the panic last-known fact exists.
		SenseSnapshot senses = senses(100, new Vec3(0, 64, 0), 0.9, false, null, List.of(), dests,
				List.of(), List.of());
		for (String species : List.of("minecraft:pig", "minecraft:sheep")) {
			DecisionContext ctx = context(wild(species), senses, panicMemory, normal(), 100);
			ScoredIntent fleeIntent = propose(flee, ctx);
			assertEquals(IntentKind.FLEE, fleeIntent.intent().kind());
			assertEquals(player, fleeIntent.intent().target());
			ScoredIntent hideIntent = propose(hide, ctx);
			assertEquals(IntentKind.HIDE, hideIntent.intent().kind());
			assertEquals(player, hideIntent.intent().target());
		}
		// Owner of a tamed animal is still never treated as a threat through last-known.
		EntityRef owner = ref("owner-panic", EntityKind.PLAYER);
		DecisionContext tamed = context(ProtectionPolicy.tame(registry.resolve("minecraft:pig"), owner.id()),
				senses, memory(100, List.of(), List.of(threatFact(owner, threatPos, 99)), List.of()),
				normal(), 100);
		assertTrue(empty(flee, tamed));
		assertTrue(empty(hide, tamed));
	}

	@Test
	void monstersDoNotHideAtFullHealthForVisibleTargetButDoAtLowHealth() {
		HideBehavior hide = new HideBehavior();
		EntityRef player = ref("monster-target", EntityKind.PLAYER);
		EntityObservation current = playerObs(player, new Vec3(4, 64, 0));
		List<DestinationCandidate> hideDests = List.of(
				new DestinationCandidate(new Vec3(8, 64, 0), DestinationKind.HIDE, 0.8));
		SenseSnapshot full = senses(100, new Vec3(0, 64, 0), 0.9, false, current, List.of(), hideDests,
				List.of(), List.of());
		MemoryView grudgeAndLastKnown = memory(100,
				List.of(threatFact(player, new Vec3(4, 64, 0), 100)),
				List.of(threatFact(player, new Vec3(4, 64, 0), 99)), List.of());
		// A visible player/current target is not a threat that makes a healthy monster hide.
		assertTrue(empty(hide, context(wild("minecraft:zombie"), full, memory(100, List.of(), List.of(),
				List.of()), normal(), 100)));
		assertTrue(empty(hide, context(wild("minecraft:zombie"), full, grudgeAndLastKnown, normal(), 100)));
		assertTrue(empty(hide, context(wild("minecraft:skeleton"), full, grudgeAndLastKnown, normal(), 100)));

		SenseSnapshot low = senses(100, new Vec3(0, 64, 0), 0.4, false, current, List.of(), hideDests,
				List.of(), List.of());
		ScoredIntent lowIntent = propose(hide, context(wild("minecraft:zombie"), low, grudgeAndLastKnown,
				normal(), 100));
		assertEquals(IntentKind.HIDE, lowIntent.intent().kind());
		assertEquals(Urgency.SURVIVAL, lowIntent.intent().urgency());
		assertEquals(player, lowIntent.intent().target());

		SenseSnapshot critical = senses(100, new Vec3(0, 64, 0), 0.1, false, current, List.of(), hideDests,
				List.of(), List.of());
		ScoredIntent criticalIntent = propose(hide, context(wild("minecraft:skeleton"), critical,
				grudgeAndLastKnown, normal(), 100));
		assertEquals(Urgency.SURVIVAL, criticalIntent.intent().urgency());

		// Immediate proximity remains an EMERGENCY even without critical health.
		SenseSnapshot immediate = senses(100, new Vec3(0, 64, 0), 0.4, false, current, List.of(), hideDests,
				List.of(), List.of());
		MemoryView adjacentThreat = memory(100,
				List.of(threatFact(player, new Vec3(1, 64, 0), 100)), List.of(), List.of());
		ScoredIntent immediateIntent = propose(hide, context(wild("minecraft:zombie"), immediate,
				adjacentThreat, normal(), 100));
		assertEquals(Urgency.EMERGENCY, immediateIntent.intent().urgency());

		// Animals still hide from a real attacker at high health.
		SenseSnapshot animal = senses(100, new Vec3(0, 64, 0), 0.9, false, null, List.of(), hideDests,
				List.of(), List.of());
		ScoredIntent animalIntent = propose(hide, context(wild("minecraft:cow"), animal,
				memory(100, List.of(threatFact(player, new Vec3(4, 64, 0), 100)), List.of(), List.of()),
				normal(), 100));
		assertEquals(IntentKind.HIDE, animalIntent.intent().kind());
	}

	@Test
	void monstersDoNotInvestigateVisibleCurrentTargetButInvestigateLostTarget() {
		InvestigateBehavior investigate = new InvestigateBehavior();
		EntityRef player = ref("investigate-target", EntityKind.PLAYER);
		Vec3 lastPos = new Vec3(12, 64, 4);
		MemoryView lastKnown = memory(100, List.of(), List.of(threatFact(player, lastPos, 90)), List.of());
		SenseSnapshot visible = senses(100, new Vec3(0, 64, 0), 1.0, false,
				playerObs(player, new Vec3(4, 64, 0)), List.of(), List.of(), List.of(), List.of());
		assertTrue(empty(investigate, context(wild("minecraft:zombie"), visible, lastKnown, normal(), 100)));
		DecisionContext visibleAlsoGrudge = context(wild("minecraft:skeleton"), visible,
				memory(100, List.of(threatFact(player, lastPos, 90)), List.of(threatFact(player, lastPos, 90)),
						List.of()), normal(), 100);
		assertTrue(empty(investigate, visibleAlsoGrudge));

		SenseSnapshot lost = senses(100, new Vec3(0, 64, 0), 1.0, false, null, List.of(), List.of(), List.of(),
				List.of());
		ScoredIntent intent = propose(investigate,
				context(wild("minecraft:zombie"), lost, lastKnown, normal(), 100));
		assertEquals(IntentKind.INVESTIGATE, intent.intent().kind());
		assertEquals(player, intent.intent().target());
		assertEquals(lastPos, intent.intent().destination());
	}

	@Test
	void healthyMonsterEngageDominatesCoverAndClearsHysteresis() {
		SeekCoverBehavior cover = new SeekCoverBehavior();
		EngageBehavior engage = new EngageBehavior();
		EntityRef player = ref("engage-target", EntityKind.PLAYER);
		EntityObservation current = playerObs(player, new Vec3(4, 64, 0));
		List<DestinationCandidate> coverDests = List.of(
				new DestinationCandidate(new Vec3(2, 64, 2), DestinationKind.COVER, 0.9),
				new DestinationCandidate(new Vec3(3, 64, 1), DestinationKind.HIDE, 0.85));
		SenseSnapshot healthy = senses(100, new Vec3(0, 64, 0), 0.9, false, current, List.of(), coverDests,
				List.of(), List.of());
		MemoryView memory = memory(100, List.of(), List.of(threatFact(player, new Vec3(4, 64, 0), 99)),
				List.of());
		DecisionContext ctx = context(wild("minecraft:zombie"), healthy, memory, normal(), 100);
		ScoredIntent coverIntent = propose(cover, ctx);
		ScoredIntent engageIntent = propose(engage, ctx);
		assertEquals(Urgency.TACTICAL, coverIntent.intent().urgency());
		assertTrue(engageIntent.score() > coverIntent.score());
		assertTrue(DecisionPolicy.clearsHysteresis(coverIntent.score(), engageIntent.score()));

		// Low-health cover remains an urgent response and scales above healthy cover.
		SenseSnapshot low = senses(100, new Vec3(0, 64, 0), 0.2, false, current, List.of(), coverDests,
				List.of(), List.of());
		ScoredIntent lowCover = propose(cover, context(wild("minecraft:zombie"), low, memory, normal(), 100));
		assertEquals(Urgency.SURVIVAL, lowCover.intent().urgency());
		assertTrue(lowCover.score() > coverIntent.score());

		// Full default catalog with a deterministic draw picks ENGAGE, not HIDE/INVESTIGATE.
		DecisionEngine engine = new DecisionEngine(IndividualBehaviors.defaults(), new java.util.Random() {
			@Override
			public double nextDouble() {
				return 0.5;
			}
		});
		DecisionResult result = engine.decide(ctx, DecisionState.initial());
		assertEquals(IntentKind.ENGAGE, result.chosen().intent().kind());
		assertTrue(result.candidates().stream().noneMatch(c -> c.intent().kind() == IntentKind.HIDE
				|| c.intent().kind() == IntentKind.INVESTIGATE));
	}

	@Test
	void seekGolemLowHealthWithoutThreatIsSurvivalAndScoreUnchanged() {
		SeekGolemBehavior seekGolem = new SeekGolemBehavior();
		EntityRef golemRef = ref("golem-low", EntityKind.GOLEM);
		List<DestinationCandidate> golems = List.of(
				new DestinationCandidate(new Vec3(10, 64, 0), DestinationKind.GOLEM, 0.9));
		SenseSnapshot low = senses(100, new Vec3(0, 64, 0), 0.2, false, null, List.of(), golems,
				List.of(), List.of());
		MemoryView emptyMemory = memory(100, List.of(), List.of(), List.of());
		ScoredIntent intent = propose(seekGolem,
				context(wild("minecraft:villager"), low, emptyMemory, normal(), 100));
		assertEquals(IntentKind.SEEK_GOLEM, intent.intent().kind());
		assertEquals(Urgency.SURVIVAL, intent.intent().urgency());
		assertEquals(20.0 + 15.0 * 0.9, intent.score(), 1e-9);
		assertNull(intent.intent().target());
		assertNotNull(golemRef);
		assertEquals(new Vec3(10, 64, 0), intent.intent().destination());
	}
}
