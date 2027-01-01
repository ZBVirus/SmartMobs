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

import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DecisionResult;
import dev.zbvirus.smartmobs.core.decision.DecisionState;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.mc.special.CreeperDemolitionDriver;
import dev.zbvirus.smartmobs.mc.special.CreeperDemolitionPolicy;
import org.junit.jupiter.api.Test;

class FinalB2RuntimeDefectRegressionTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-0000000009a0");
	private static final UUID TARGET_ID = UUID.fromString("00000000-0000-0000-0000-0000000009a1");
	private static final UUID LEADER_ID = UUID.fromString("00000000-0000-0000-0000-0000000009a2");
	private static final UUID OBSERVER_ID = UUID.fromString("00000000-0000-0000-0000-0000000009a9");
	private static final EntityRef SELF = new EntityRef(SELF_ID, EntityKind.HOSTILE_MOB);
	private static final EntityRef TARGET = new EntityRef(TARGET_ID, EntityKind.PLAYER);
	private static final EntityRef LEADER = new EntityRef(LEADER_ID, EntityKind.HOSTILE_MOB);
	private static final EntityRef OBSERVER = new EntityRef(OBSERVER_ID, EntityKind.HOSTILE_MOB);
	private static final MobProfileRegistry REGISTRY = MobProfileRegistry.vanillaDefaults();

	private ResolvedProfile creeper() {
		return ProtectionPolicy.wild(REGISTRY.resolve("minecraft:creeper"));
	}

	private ResolvedProfile player() {
		return ProtectionPolicy.wild(new MobProfile("minecraft:player", MobCategory.ANIMAL,
				Set.of(), 0.1, 20.0));
	}

	private MobBrain brain() {
		return new MobBrain(SELF_ID, SELF, creeper());
	}

	private static SmartMobsConfig config(boolean master, boolean monsters) {
		SmartMobsConfig d = SmartMobsConfig.defaults();
		return new SmartMobsConfig(d.schemaVersion(), master, d.animalsEnabled(), monsters,
				d.leadersEnabled(), d.debugDefault(), d.performanceProfile(),
				d.leaderSpawnMaxNaturalChance(), d.leaderSpawnMinNearbyMonsters(),
				d.leaderSpawnNeedRadius(), d.memoryAttackerGrudgeTicks(), d.memoryLastKnownTicks(),
				d.memoryDeathSiteMemoryTicks(), d.memoryDeathSiteTriggerCount(),
				d.memoryDeathSiteWindowTicks(), d.memoryDeathSiteRadius(), d.debugPermissionLevel(),
				d.debugMobStateCooldownTicks(), d.debugChatCooldownTicks());
	}

	private static ThreatFact fact(Vec3 pos, long tick) {
		return new ThreatFact(TARGET, pos, tick, OBSERVER, OVERWORLD, 0.9);
	}

	private static SenseSnapshot senses(Vec3 selfPos, Vec3 targetPos, List<ThreatFact> threats,
			List<EntityObservation> nearby, long tick) {
		EntityObservation current = targetPos == null ? null
				: new EntityObservation(TARGET, targetPos,
						ProtectionPolicy.wild(new MobProfile("minecraft:player", MobCategory.ANIMAL,
								Set.of(), 0.1, 20.0)), 1.0);
		return new SenseSnapshot(selfPos, tick, threats, targetPos == null ? List.of() : List.of(TARGET),
				1.0, false, current, nearby, List.of(), List.of());
	}

	@Test
	void executorGuardRejectsLiveConfigDisableMonsterDisableAndPeaceful() {
		MobBrain brain = brain();
		brain.selfRef = SELF;
		brain.lastLeader = Optional.of(LEADER);
		RuleSnapshot griefing = new RuleSnapshot(true, true, Difficulty.NORMAL, 0);
		SmartMobsConfig defaults = SmartMobsConfig.defaults();

		assertTrue(CreeperDemolitionDriver.isExecutionAllowed(brain, creeper(), griefing, defaults,
				true, true));
		assertFalse(CreeperDemolitionDriver.isExecutionAllowed(brain, creeper(), griefing,
				config(false, true), true, true));
		assertFalse(CreeperDemolitionDriver.isExecutionAllowed(brain, creeper(), griefing,
				config(true, false), true, true));
		RuleSnapshot peaceful = new RuleSnapshot(true, true, Difficulty.PEACEFUL, 0);
		assertFalse(CreeperDemolitionDriver.isExecutionAllowed(brain, creeper(), peaceful, defaults,
				true, true));
	}

	@Test
	void demolitionDecisionSnapshotUsesBehaviorPrecedenceAndStaysStableAcrossTargetMovement() {
		MobBrain brain = brain();
		Vec3 decisionTargetPos = new Vec3(10, 64, 0);
		Vec3 movedTargetPos = new Vec3(12.5, 64, 0);
		Vec3 staleGrudgePos = new Vec3(40, 64, 0);
		Intent demolish = new Intent(IntentKind.DEMOLISH, Urgency.SURVIVAL, TARGET, decisionTargetPos,
				null, 1.0, "leader-commanded-demolish");
		ScoredIntent chosen = new ScoredIntent(demolish, 88.0);
		DecisionResult result = new DecisionResult(chosen,
				new DecisionState(chosen, 100L, 0), List.of(chosen), false, Optional.empty());
		SenseSnapshot decisionSenses = senses(new Vec3(0, 64, 0), decisionTargetPos,
				List.of(fact(new Vec3(99, 64, 0), 100L)),
				List.of(new EntityObservation(TARGET, new Vec3(50, 64, 0), player(), 1.0)), 100L);
		MemoryView memory = new MemoryView(List.of(fact(staleGrudgePos, 99L)), List.of(), List.of(),
				100L);

		LevelRuntime.updateDemolitionDecisionSnapshot(brain, demolish, IntentKind.DEMOLISH, result,
				decisionSenses, memory);
		assertEquals(decisionTargetPos, brain.demolitionDecisionTargetPos());
		// The target-position-filled destination is still recognized as non-directive after the
		// live target moves, so the stored directive key does not churn.
		assertNull(CreeperDemolitionPolicy.directiveDestination(demolish.destination(),
				brain.demolitionDecisionTargetPos(), movedTargetPos));
		// A real group directive remains distinct from the snapshot.
		Vec3 directive = new Vec3(30, 64, 5);
		assertEquals(directive,
				CreeperDemolitionPolicy.directiveDestination(directive,
						brain.demolitionDecisionTargetPos(), movedTargetPos));

		// Clearing the obstacle episode preserves the decision snapshot used for key comparison.
		brain.setDemolitionObstacle(new Vec3(9, 64, 0));
		brain.clearDemolitionEpisode(false);
		assertNotNull(brain.demolitionDecisionTargetPos());
		brain.resetAuthorityState();
		assertNull(brain.demolitionDecisionTargetPos());
	}

	@Test
	void demoSnapshotFreshestThreatAndHeldIntentBehavior() {
		MobBrain brain = brain();
		Vec3 newerThreat = new Vec3(7, 64, 0);
		Vec3 olderThreat = new Vec3(3, 64, 0);
		SenseSnapshot decisionSenses = senses(new Vec3(0, 64, 0), null,
				List.of(fact(olderThreat, 90L), fact(newerThreat, 100L)), List.of(), 100L);
		assertEquals(newerThreat,
				LevelRuntime.resolveCoordinatedTargetPosition(TARGET, decisionSenses,
						new MemoryView(List.of(), List.of(), List.of(), 100L)));

		// Held intent without a fresh DEMOLISH proposal keeps its previous snapshot.
		Vec3 prior = new Vec3(11, 64, 1);
		brain.setDemolitionDecisionTargetPos(prior);
		Intent demolish = new Intent(IntentKind.DEMOLISH, Urgency.SURVIVAL, TARGET, prior, null, 1.0,
				"held");
		ScoredIntent chosen = new ScoredIntent(demolish, 88.0);
		DecisionResult held = new DecisionResult(chosen,
				new DecisionState(chosen, 100L, 1), List.of(), false, Optional.empty());
		LevelRuntime.updateDemolitionDecisionSnapshot(brain, demolish, IntentKind.DEMOLISH, held,
				decisionSenses, new MemoryView(List.of(), List.of(), List.of(), 100L));
		assertEquals(prior, brain.demolitionDecisionTargetPos());

		// Non-DEMOLISH decision clears the snapshot.
		Intent engage = new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, null, 1.0,
				"engage");
		ScoredIntent engageChosen = new ScoredIntent(engage, 70.0);
		DecisionResult engageResult = new DecisionResult(engageChosen,
				new DecisionState(engageChosen, 110L, 0), List.of(engageChosen), true,
				Optional.empty());
		LevelRuntime.updateDemolitionDecisionSnapshot(brain, engage, IntentKind.ENGAGE, engageResult,
				decisionSenses, new MemoryView(List.of(), List.of(), List.of(), 110L));
		assertNull(brain.demolitionDecisionTargetPos());
	}

	@Test
	void obstacleLostUsesPreClearLockSnapshotAndStillDedupesPerTick() {
		MobBrain brain = brain();
		Vec3 obstacle = new Vec3(10.5, 64.5, 0.5);
		Vec3 approach = new Vec3(8.7, 64.0, 0.5);
		brain.setDemolitionObstacle(obstacle);
		brain.setDemolitionApproach(approach);
		brain.setDemolitionPriming(true);
		boolean hadLock = brain.demolitionObstacle() != null || brain.demolitionApproach() != null
				|| brain.isDemolitionPriming();
		CreeperDemolitionDriver.defusePriming(null, brain, 100L, false,
				"target or directive changed during demolition");
		assertFalse(brain.isDemolitionPriming());
		assertNull(brain.demolitionObstacle());

		// Clearing the episode first must not suppress the loss event when a lock existed.
		CreeperDemolitionDriver.logObstacleLost(brain, 100L, hadLock, "obstacle no longer found");
		assertEquals(ChangeCause.CREEPER_OBSTACLE_LOST,
				brain.changeLog().latest().orElseThrow().cause());
		int afterLoss = brain.changeLog().size();
		CreeperDemolitionDriver.logObstacleLost(brain, 100L, true, "duplicate same-tick loss");
		assertEquals(afterLoss, brain.changeLog().size());
	}
}
