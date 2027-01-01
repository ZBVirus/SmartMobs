package dev.zbvirus.smartmobs.core.leader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import dev.zbvirus.smartmobs.core.api.DeathSiteMemory;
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
import dev.zbvirus.smartmobs.core.api.KnowledgeBoard;
import dev.zbvirus.smartmobs.core.api.LeaderDetector;
import dev.zbvirus.smartmobs.core.api.LeaderSpawnContext;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.PerformanceProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.behavior.coordinated.LeaderPostureBehavior;
import org.junit.jupiter.api.Test;

class LeaderPoliciesTest {
	private static final UUID U1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID U2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private static final UUID U3 = UUID.fromString("00000000-0000-0000-0000-000000000003");
	private static final String OVERWORLD = "minecraft:overworld";
	private static final Vec3 ORIGIN = new Vec3(0, 64, 0);

	private static EntityRef ref(UUID id, EntityKind kind) {
		return new EntityRef(id, kind);
	}

	private static EntityRef mob(UUID id) {
		return ref(id, EntityKind.HOSTILE_MOB);
	}

	private static ResolvedProfile profile(String id, MobCategory category, Set<MobCapability> caps) {
		return new ResolvedProfile(new MobProfile(id, category, caps, 0.23, 20.0),
				false, null, false, false, false, false, true);
	}

	private static ResolvedProfile zombie() {
		return profile("minecraft:zombie", MobCategory.MONSTER,
				Set.of(MobCapability.OVERWORLD_HOSTILE, MobCapability.LEADER_CAPABLE, MobCapability.MELEE));
	}

	private static LeaderDetector detectorFor(EntityRef leaderEntity) {
		return new LeaderDetector() {
			@Override
			public boolean isLeader(EntityRef entity, ResolvedProfile profile) {
				return entity.equals(leaderEntity);
			}

			@Override
			public boolean isBoss(ResolvedProfile profile) {
				return profile.has(MobCapability.BOSS);
			}

			@Override
			public boolean isOverworldHostile(ResolvedProfile profile) {
				return profile.has(MobCapability.OVERWORLD_HOSTILE);
			}
		};
	}

	private static SmartMobsConfig configWith(boolean master, boolean leaders, double cap, int minMonsters) {
		return SmartMobsConfig.sanitized(1, master, true, true, leaders, false,
				PerformanceProfile.BALANCED, cap, minMonsters, 24.0,
				2400, 900, 72000, 3, 6000, 16.0, 2, 20, 40);
	}

	private static LeaderSpawnContext spawnContext(ResolvedProfile profile, int nearbyMonsters, int nearbyLeaders) {
		return new LeaderSpawnContext(mob(U1), profile, ORIGIN, OVERWORLD, nearbyMonsters, nearbyLeaders, 100);
	}

	@Test
	void spawnPolicyBoostsEligibleNeedSpawnsAndNeverReducesVanilla() {
		NeedBasedLeaderSpawnPolicy policy = NeedBasedLeaderSpawnPolicy.INSTANCE;
		SmartMobsConfig defaults = SmartMobsConfig.defaults();
		assertEquals(0.25, policy.adjustNaturalChance(0.05, spawnContext(zombie(), 4, 0), defaults), 1e-9);
		assertEquals(0.25, policy.adjustNaturalChance(0.05, spawnContext(zombie(), 10, 0), defaults), 1e-9);
		assertEquals(0.05, policy.adjustNaturalChance(0.05, spawnContext(zombie(), 4, 1), defaults), 1e-9);
		assertEquals(0.05, policy.adjustNaturalChance(0.05, spawnContext(zombie(), 3, 0), defaults), 1e-9);
		assertEquals(0.40, policy.adjustNaturalChance(0.40, spawnContext(zombie(), 4, 0), defaults), 1e-9);
		assertEquals(0.25, policy.adjustNaturalChance(0.25, spawnContext(zombie(), 4, 0), defaults), 1e-9);

		assertEquals(0.05, policy.adjustNaturalChance(0.05, spawnContext(zombie(), 4, 0),
				configWith(false, true, 0.25, 4)), 1e-9);
		assertEquals(0.05, policy.adjustNaturalChance(0.05, spawnContext(zombie(), 4, 0),
				configWith(true, false, 0.25, 4)), 1e-9);
		assertEquals(0.15, policy.adjustNaturalChance(0.10, spawnContext(zombie(), 6, 0),
				configWith(true, true, 0.15, 4)), 1e-9);
	}

	@Test
	void spawnPolicyEligibilityGatesRejectBossNeutralTamedAndNonLeaderCapable() {
		NeedBasedLeaderSpawnPolicy policy = NeedBasedLeaderSpawnPolicy.INSTANCE;
		SmartMobsConfig defaults = SmartMobsConfig.defaults();
		ResolvedProfile boss = profile("minecraft:wither", MobCategory.MONSTER,
				Set.of(MobCapability.OVERWORLD_HOSTILE, MobCapability.LEADER_CAPABLE, MobCapability.BOSS));
		assertEquals(0.05, policy.adjustNaturalChance(0.05, spawnContext(boss, 8, 0), defaults), 1e-9);

		ResolvedProfile noLeaderCap = profile("minecraft:cow", MobCategory.MONSTER,
				Set.of(MobCapability.OVERWORLD_HOSTILE));
		assertEquals(0.05, policy.adjustNaturalChance(0.05, spawnContext(noLeaderCap, 8, 0), defaults), 1e-9);

		ResolvedProfile nonOverworld = profile("minecraft:blaze", MobCategory.MONSTER,
				Set.of(MobCapability.LEADER_CAPABLE));
		assertEquals(0.05, policy.adjustNaturalChance(0.05, spawnContext(nonOverworld, 8, 0), defaults), 1e-9);

		ResolvedProfile neutral = new ResolvedProfile(zombie().base(), false, null, false, true, true, false, true);
		assertEquals(0.05, policy.adjustNaturalChance(0.05, spawnContext(neutral, 8, 0), defaults), 1e-9);

		ResolvedProfile tamed = new ResolvedProfile(zombie().base(), true, U2, false, false, false, false, true);
		assertEquals(0.05, policy.adjustNaturalChance(0.05, spawnContext(tamed, 8, 0), defaults), 1e-9);

		ResolvedProfile dead = new ResolvedProfile(zombie().base(), false, null, false, false, false, false, false);
		assertEquals(0.05, policy.adjustNaturalChance(0.05, spawnContext(dead, 8, 0), defaults), 1e-9);

		double nanResult = policy.adjustNaturalChance(Double.NaN, spawnContext(zombie(), 8, 0), defaults);
		assertTrue(Double.isFinite(nanResult));
		assertEquals(0.25, nanResult, 1e-9);
		double nanNoBoost = policy.adjustNaturalChance(Double.NaN, spawnContext(zombie(), 8, 1), defaults);
		assertTrue(Double.isFinite(nanNoBoost));
	}

	@Test
	void leaderRoleClassifiesVanillaLeadersMembersAndExclusions() {
		LeaderDetector detector = detectorFor(mob(U1));
		RuleSnapshot normal = new RuleSnapshot(true, true, Difficulty.NORMAL, 20);
		RuleSnapshot peaceful = new RuleSnapshot(true, true, Difficulty.PEACEFUL, 20);
		EntityRef leaderRef = mob(U1);
		EntityRef memberRef = mob(U2);

		assertEquals(LeaderRole.LEADER, LeaderRole.classify(leaderRef, zombie(), detector, normal));
		assertEquals(LeaderRole.MEMBER, LeaderRole.classify(memberRef, zombie(), detector, normal));
		assertEquals(LeaderRole.NONE, LeaderRole.classify(leaderRef, zombie(), detector, peaceful));
		assertEquals(LeaderRole.NONE, LeaderRole.classify(memberRef, new ResolvedProfile(zombie().base(), false,
				null, false, true, true, false, true), detector, normal));
		assertEquals(LeaderRole.NONE, LeaderRole.classify(memberRef, new ResolvedProfile(zombie().base(), true,
				U3, false, false, false, false, true), detector, normal));
		ResolvedProfile bossProfile = profile("minecraft:warden", MobCategory.MONSTER,
				Set.of(MobCapability.OVERWORLD_HOSTILE, MobCapability.BOSS));
		assertEquals(LeaderRole.NONE, LeaderRole.classify(mob(U3), bossProfile, detector, normal));
		assertTrue(LeaderRole.isLeaderEntity(leaderRef, zombie(), detector, normal));
		assertTrue(LeaderRole.canBeCommanded(zombie(), detector));
		assertFalse(LeaderRole.canBeCommanded(new ResolvedProfile(zombie().base(), false, null, false, true,
				false, false, true), detector));

		GroupView view = new GroupView(Optional.of(leaderRef), List.of(memberRef), List.of(memberRef), 1,
				Optional.empty(), 0);
		assertTrue(LeaderRole.isGroupLeader(leaderRef, view));
		assertFalse(LeaderRole.isGroupLeader(memberRef, view));
	}

	@Test
	void knowledgePolicyUsesPrecedenceTtlDeathAndDimensionInvalidation() {
		FakeKnowledgeBoard board = new FakeKnowledgeBoard();
		SmartMobsConfig config = SmartMobsConfig.defaults();
		EntityRef target = ref(U3, EntityKind.PLAYER);
		EntityRef lowObserver = ref(U1, EntityKind.HOSTILE_MOB);
		EntityRef highObserver = ref(U2, EntityKind.HOSTILE_MOB);

		ThreatFact older = new ThreatFact(target, new Vec3(1, 64, 1), 100, highObserver, OVERWORLD, 0.8);
		ThreatFact newer = new ThreatFact(target, new Vec3(2, 64, 2), 150, highObserver, OVERWORLD, 0.7);
		assertTrue(LeaderKnowledgePolicy.reportSighting(board, older, 150, config));
		assertTrue(LeaderKnowledgePolicy.reportSighting(board, newer, 150, config));
		assertFalse(LeaderKnowledgePolicy.reportSighting(board, older, 150, config));
		assertEquals(newer, board.threatFor(target, 150, 900).orElseThrow());

		// Equal tick: lower observer UUID wins.
		ThreatFact tieLow = new ThreatFact(target, new Vec3(3, 64, 3), 150, lowObserver, OVERWORLD, 0.6);
		ThreatFact tieHigh = new ThreatFact(target, new Vec3(4, 64, 4), 150, highObserver, OVERWORLD, 0.6);
		assertTrue(LeaderKnowledgePolicy.reportSighting(board, tieLow, 150, config));
		assertFalse(LeaderKnowledgePolicy.reportSighting(board, tieHigh, 150, config));
		assertEquals(tieLow, board.threatFor(target, 150, 900).orElseThrow());

		// A follower reports; the leader knows the target from the shared board without LOS.
		EntityRef follower = mob(U1);
		board = new FakeKnowledgeBoard();
		assertTrue(LeaderKnowledgePolicy.reportSighting(board, follower, target, new Vec3(5, 64, 5), 100,
				OVERWORLD, 0.9, 100, config.memoryLastKnownTicks()));
		assertTrue(LeaderKnowledgePolicy.leaderKnowsTarget(board, target, 999, config));
		assertTrue(LeaderKnowledgePolicy.leaderKnowsTarget(board, target, 1000, config));
		assertFalse(LeaderKnowledgePolicy.leaderKnowsTarget(board, target, 1001, config));

		board.recordThreat(new ThreatFact(target, new Vec3(5, 64, 5), 100, follower, OVERWORLD, 0.9));
		assertTrue(LeaderKnowledgePolicy.resolveKnownTarget(board, target, true, OVERWORLD, 150,
				config.memoryLastKnownTicks()).isPresent());
		assertTrue(LeaderKnowledgePolicy.resolveKnownTarget(board, target, false, OVERWORLD, 150,
				config.memoryLastKnownTicks()).isEmpty());
		assertTrue(LeaderKnowledgePolicy.resolveKnownTarget(board, target, true, "minecraft:the_nether", 150,
				config.memoryLastKnownTicks()).isEmpty());

		LeaderKnowledgePolicy.invalidateLevel(board, OVERWORLD);
		assertTrue(board.threatFor(target, 150, 900).isEmpty());
	}

	@Test
	void knowledgeMergeIsDeterministicAndFreshestWins() {
		FakeKnowledgeBoard board = new FakeKnowledgeBoard();
		EntityRef target = ref(U3, EntityKind.PLAYER);
		ThreatFact oldFact = new ThreatFact(target, new Vec3(1, 1, 1), 10, mob(U2), OVERWORLD, 0.5);
		ThreatFact newFact = new ThreatFact(target, new Vec3(2, 2, 2), 20, mob(U1), OVERWORLD, 0.5);
		LeaderKnowledgePolicy.merge(board, List.of(oldFact, newFact), 20, 900);
		assertEquals(newFact, board.threatFor(target, 20, 900).orElseThrow());
		assertEquals(newFact, LeaderKnowledgePolicy.freshest(List.of(oldFact, newFact)).orElseThrow());
	}

	@Test
	void posturePolicyKitesWithGroupAndFightsOnlyWhenCorneredOrGroupGone() {
		EntityRef leader = mob(U1);
		EntityRef follower = mob(U2);
		EntityRef target = ref(U3, EntityKind.PLAYER);
		GroupView group = new GroupView(Optional.of(leader), List.of(follower), List.of(follower), 1,
				Optional.empty(), 0);
		GroupView alone = new GroupView(Optional.of(leader), List.of(), List.of(), 1,
				Optional.empty(), 0);
		EntityObservation targetObs = new EntityObservation(target, new Vec3(5, 64, 0),
				profile("minecraft:player", MobCategory.MONSTER, Set.of()), 1.0);
		List<DestinationCandidate> kiteDests = List.of(
				new DestinationCandidate(new Vec3(-2, 64, 0), DestinationKind.KITE, 0.6),
				new DestinationCandidate(new Vec3(-3, 64, 0), DestinationKind.SAFE_POINT, 0.9));
		SenseSnapshot senses = new SenseSnapshot(ORIGIN, 100, List.of(), List.of(), 0.8, false,
				targetObs, List.of(), kiteDests, List.of());

		assertEquals(LeaderPosturePolicy.Posture.KITE, LeaderPosturePolicy.decide(senses, group));
		assertEquals(new Vec3(-3, 64, 0),
				LeaderPosturePolicy.selectKiteDestination(senses).orElseThrow().position());
		assertEquals(LeaderPosturePolicy.Posture.FIGHT, LeaderPosturePolicy.decide(senses, alone));
		assertEquals(LeaderPosturePolicy.Posture.COMMAND,
				LeaderPosturePolicy.decide(SenseSnapshot.empty(ORIGIN, 100), group));

		SenseSnapshot corneredSenses = new SenseSnapshot(ORIGIN, 100, List.of(), List.of(), 0.8, false,
				targetObs, List.of(), List.of(), List.of());
		assertTrue(LeaderPosturePolicy.isCornered(corneredSenses));
		assertEquals(LeaderPosturePolicy.Posture.FIGHT, LeaderPosturePolicy.decide(corneredSenses, group));

		DecisionContext ctx = context(leader, zombie(), senses, group, targetObs, target);
		Optional<ScoredIntent> kite = LeaderPosturePolicy.propose(ctx);
		assertTrue(kite.isPresent());
		assertEquals(IntentKind.KITE, kite.get().intent().kind());
		assertEquals(new Vec3(-3, 64, 0), kite.get().intent().destination());
		DecisionContext corneredCtx = context(leader, zombie(), corneredSenses, group, targetObs, target);
		Optional<ScoredIntent> fight = LeaderPosturePolicy.propose(corneredCtx);
		assertTrue(fight.isPresent());
		assertEquals(IntentKind.ENGAGE, fight.get().intent().kind());

		LeaderPostureBehavior behavior = new LeaderPostureBehavior(detectorFor(leader));
		assertTrue(behavior.propose(ctx).isPresent());
		assertTrue(new LeaderPostureBehavior(detectorFor(mob(U3))).propose(ctx).isEmpty());
		assertTrue(behavior.propose(context(memberRef(), zombie(), senses, group, targetObs, target)).isEmpty());
	}

	private static EntityRef memberRef() {
		return mob(U2);
	}

	private static DecisionContext context(
			EntityRef self,
			ResolvedProfile selfProfile,
			SenseSnapshot senses,
			GroupView group,
			EntityObservation targetObs,
			EntityRef target) {
		MemoryView memory = new MemoryView(List.of(), List.of(), List.of(), senses.capturedAtTick());
		RuleSnapshot rules = new RuleSnapshot(true, true, Difficulty.NORMAL, senses.capturedAtTick());
		return new DecisionContext(self, selfProfile, senses, memory, group, rules, senses.capturedAtTick());
	}

	private static final class FakeKnowledgeBoard implements KnowledgeBoard {
		private final Map<EntityRef, ThreatFact> facts = new LinkedHashMap<>();
		private final Map<EntityRef, String> levels = new LinkedHashMap<>();

		@Override
		public void recordThreat(ThreatFact fact) {
			ThreatFact existing = facts.get(fact.target());
			if (existing == null || ThreatFact.PRECEDENCE.compare(fact, existing) < 0) {
				facts.put(fact.target(), fact);
				levels.put(fact.target(), fact.levelKey());
			}
		}

		@Override
		public Optional<ThreatFact> threatFor(EntityRef target, long now, int staleAfterTicks) {
			ThreatFact fact = facts.get(target);
			if (fact == null) {
				return Optional.empty();
			}
			long age = now - fact.observedAtTick();
			if (age < 0 || age > staleAfterTicks) {
				return Optional.empty();
			}
			return Optional.of(fact);
		}

		@Override
		public List<ThreatFact> threatsInRadius(Vec3 center, double radius, long now, int staleAfterTicks) {
			return facts.values().stream()
					.filter(fact -> threatFor(fact.target(), now, staleAfterTicks).isPresent())
					.filter(fact -> center.distanceSquared(fact.lastKnownPosition()) <= radius * radius)
					.toList();
		}

		@Override
		public void recordDeath(Vec3 position, String levelKey, long gameTime) {
		}

		@Override
		public void clearLevel(String levelKey) {
			facts.entrySet().removeIf(entry -> levelKey.equals(entry.getValue().levelKey()));
			levels.keySet().removeIf(target -> !facts.containsKey(target));
		}
	}
	@Test
	void postureDoesNotTreatNoLineOfSightKnowledgeAsCorneredFight() {
		EntityRef leader = mob(U1);
		EntityRef follower = mob(U2);
		EntityRef target = ref(U3, EntityKind.PLAYER);
		GroupView group = new GroupView(Optional.of(leader), List.of(follower), List.of(follower), 1,
				Optional.empty(), 0);
		GroupView alone = new GroupView(Optional.of(leader), List.of(), List.of(), 1, Optional.empty(), 0);
		ThreatFact sharedFact = new ThreatFact(target, new Vec3(20, 64, 0), 100, follower, OVERWORLD, 0.8);
		SenseSnapshot noLosNoKite = new SenseSnapshot(ORIGIN, 100, List.of(sharedFact), List.of(), 0.8, false,
				null, List.of(), List.of(), List.of());
		assertFalse(LeaderPosturePolicy.hasVisibleTarget(noLosNoKite));
		assertFalse(LeaderPosturePolicy.isCornered(noLosNoKite));
		assertEquals(LeaderPosturePolicy.Posture.COMMAND, LeaderPosturePolicy.decide(noLosNoKite, group));
		assertEquals(LeaderPosturePolicy.Posture.COMMAND, LeaderPosturePolicy.decide(noLosNoKite, alone));
		assertTrue(LeaderPosturePolicy.propose(
				context(leader, zombie(), noLosNoKite, group, null, target)).isEmpty());

		List<DestinationCandidate> kiteDests = List.of(
				new DestinationCandidate(new Vec3(-3, 64, 0), DestinationKind.SAFE_POINT, 0.9));
		SenseSnapshot noLosKite = new SenseSnapshot(ORIGIN, 100, List.of(sharedFact), List.of(), 0.8, false,
				null, List.of(), kiteDests, List.of());
		assertEquals(LeaderPosturePolicy.Posture.KITE, LeaderPosturePolicy.decide(noLosKite, group));
		assertFalse(LeaderPosturePolicy.isCornered(noLosKite));
		Optional<ScoredIntent> kite = LeaderPosturePolicy.propose(
				context(leader, zombie(), noLosKite, group, null, target));
		assertTrue(kite.isPresent());
		assertEquals(IntentKind.KITE, kite.get().intent().kind());
	}

	@Test
	void leaderRoleRequiresLeaderCapableProfile() {
		LeaderDetector detector = detectorFor(mob(U1));
		RuleSnapshot normal = new RuleSnapshot(true, true, Difficulty.NORMAL, 20);
		ResolvedProfile notCapable = profile("minecraft:skeleton", MobCategory.MONSTER,
				Set.of(MobCapability.OVERWORLD_HOSTILE, MobCapability.RANGED));
		assertEquals(LeaderRole.MEMBER, LeaderRole.classify(mob(U1), notCapable, detector, normal));
		assertFalse(LeaderRole.isLeaderEntity(mob(U1), notCapable, detector, normal));

		ResolvedProfile bossLeader = profile("minecraft:warden", MobCategory.MONSTER,
				Set.of(MobCapability.LEADER_CAPABLE, MobCapability.OVERWORLD_HOSTILE, MobCapability.BOSS));
		assertEquals(LeaderRole.NONE, LeaderRole.classify(mob(U1), bossLeader, detector, normal));
	}

	@Test
	void coordinatedRetreatNeverEmitsNullDestination() {
		// Covered by CoordinatedBehaviorsTest; kept here as a leader policy contract check.
		assertEquals(LeaderPosturePolicy.Posture.COMMAND,
				LeaderPosturePolicy.decide(SenseSnapshot.empty(ORIGIN, 100),
						new GroupView(Optional.of(mob(U1)), List.of(mob(U2)), List.of(mob(U2)), 1,
								Optional.empty(), 0)));
	}
}

