package dev.zbvirus.smartmobs.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DebugEvent;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DecisionPolicy;
import dev.zbvirus.smartmobs.core.api.InspectionApi;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.LeaderDetector;
import dev.zbvirus.smartmobs.core.api.LeaderSpawnContext;
import dev.zbvirus.smartmobs.core.api.LeaderSpawnPolicy;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobInspection;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.MobWhy;
import dev.zbvirus.smartmobs.core.api.ProjectileThreat;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.RuntimeStats;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.TargetView;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DestinationCommitment;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.core.target.TargetSelection;
import dev.zbvirus.smartmobs.core.target.TargetSource;
import org.junit.jupiter.api.Test;

class CoreContractTest {
	private static final UUID LOW_UUID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID HIGH_UUID = UUID.fromString("00000000-0000-0000-0000-000000000002");

	@Test
	void vec3MathAndValidation() {
		Vec3 a = new Vec3(0, 0, 0);
		Vec3 b = new Vec3(3, 4, 0);
		assertEquals(5.0, a.distance(b), 1e-9);
		assertEquals(25.0, a.distanceSquared(b), 1e-9);
		assertEquals(new Vec3(3, 4, 0), a.add(b));
		assertThrows(IllegalArgumentException.class, () -> new Vec3(Double.NaN, 0, 0));
	}

	@Test
	void mobProfileIsImmutableAndSupportsCapabilities() {
		Set<MobCapability> caps = new HashSet<>(Set.of(MobCapability.MELEE, MobCapability.LEADER_CAPABLE));
		MobProfile profile = new MobProfile("minecraft:zombie", MobCategory.MONSTER, caps, 0.23, 20.0);
		caps.clear();
		assertTrue(profile.has(MobCapability.MELEE));
		assertTrue(profile.has(MobCapability.LEADER_CAPABLE));
		assertFalse(profile.has(MobCapability.BOSS));
		assertThrows(UnsupportedOperationException.class, () -> profile.capabilities().add(MobCapability.BOSS));
		assertThrows(IllegalArgumentException.class, () -> new MobProfile("", MobCategory.MONSTER, Set.of(), 1.0, 1.0));
	}

	@Test
	void resolvedProfileTracksDynamicOverlay() {
		MobProfile base = new MobProfile("minecraft:wolf", MobCategory.ANIMAL,
				Set.of(MobCapability.TAMEABLE), 0.3, 8.0);
		ResolvedProfile wild = new ResolvedProfile(base, false, null, false, false, false, false, true);
		assertTrue(wild.wild());
		ResolvedProfile tamed = new ResolvedProfile(base, true, HIGH_UUID, true, false, false, false, true);
		assertFalse(tamed.wild());
		assertThrows(IllegalArgumentException.class,
				() -> new ResolvedProfile(base, true, null, false, false, false, false, true));
	}

	@Test
	void threatFactPrefersNewestThenLowerObserverUuid() {
		EntityRef target = ref(EntityKind.PLAYER, "player");
		ThreatFact older = new ThreatFact(target, new Vec3(1, 2, 3), 100, ref(EntityKind.PLAYER, "obs1"),
				"minecraft:overworld", 0.8);
		ThreatFact newer = new ThreatFact(target, new Vec3(4, 5, 6), 120, ref(EntityKind.PLAYER, "obs2"),
				"minecraft:overworld", 0.7);
		assertEquals(newer, ThreatFact.selectMostRecent(older, newer));

		ThreatFact tieLow = new ThreatFact(target, new Vec3(1, 1, 1), 100, new EntityRef(LOW_UUID, EntityKind.PLAYER),
				"minecraft:overworld", 0.5);
		ThreatFact tieHigh = new ThreatFact(target, new Vec3(2, 2, 2), 100, new EntityRef(HIGH_UUID, EntityKind.PLAYER),
				"minecraft:overworld", 0.5);
		assertEquals(tieLow, ThreatFact.selectMostRecent(tieHigh, tieLow));
		assertThrows(IllegalArgumentException.class,
				() -> new ThreatFact(target, new Vec3(0, 0, 0), 1, target, "minecraft:overworld", 1.5));
	}

	@Test
	void snapshotsDefensivelyCopyCollections() {
		List<EntityRef> visible = new ArrayList<>(List.of(ref(EntityKind.PLAYER, "p")));
		List<EntityObservation> nearby = new ArrayList<>();
		List<DestinationCandidate> destinations = new ArrayList<>();
		List<ProjectileThreat> projectiles = new ArrayList<>();
		SenseSnapshot snapshot = new SenseSnapshot(new Vec3(0, 64, 0), 20, List.of(), visible, 0.75, true, null,
				nearby, destinations, projectiles);
		visible.clear();
		nearby.clear();
		destinations.clear();
		projectiles.clear();
		assertEquals(1, snapshot.visibleEntities().size());
		assertThrows(UnsupportedOperationException.class, () -> snapshot.visibleEntities().clear());
		assertTrue(snapshot.nearbyEntities().isEmpty());
		assertTrue(snapshot.destinations().isEmpty());
		assertTrue(snapshot.projectiles().isEmpty());
		assertEquals(0.75, snapshot.healthFraction());
		assertTrue(snapshot.exposedToSunBurn());
		assertEquals(null, snapshot.currentTarget());
		assertEquals(1.0, SenseSnapshot.empty(new Vec3(0, 0, 0), 0).healthFraction());
		assertThrows(IllegalArgumentException.class, () -> new SenseSnapshot(new Vec3(0, 0, 0), -1, List.of(), List.of(),
				1.0, false, null, List.of(), List.of(), List.of()));
		assertThrows(IllegalArgumentException.class, () -> new SenseSnapshot(new Vec3(0, 0, 0), 0, List.of(), List.of(),
				1.1, false, null, List.of(), List.of(), List.of()));

		Map<String, String> data = new HashMap<>();
		data.put("k", "v");
		DebugEvent event = new DebugEvent(10, "cat", null, "msg", data);
		data.put("k", "changed");
		assertEquals("v", event.data().get("k"));
		assertNotNull(event.data());
	}

	@Test
	void observationContractRecordsValidateAndExposeFacts() {
		EntityRef entity = ref(EntityKind.HOSTILE_MOB, "nearby");
		MobProfile base = new MobProfile("minecraft:cow", MobCategory.ANIMAL, Set.of(MobCapability.SMALL_PREY), 0.2, 10.0);
		ResolvedProfile profile = new ResolvedProfile(base, false, null, false, false, false, false, true);
		EntityObservation observation = new EntityObservation(entity, new Vec3(1, 2, 3), profile, 0.5);
		assertEquals(entity, observation.entity());
		assertEquals(0.5, observation.healthFraction());
		assertThrows(IllegalArgumentException.class,
				() -> new EntityObservation(entity, new Vec3(0, 0, 0), profile, -0.1));
		assertThrows(IllegalArgumentException.class,
				() -> new EntityObservation(entity, new Vec3(0, 0, 0), profile, 1.01));

		DestinationCandidate candidate = new DestinationCandidate(new Vec3(2, 64, 2), DestinationKind.SHADE, 0.8);
		assertEquals(DestinationKind.SHADE, candidate.kind());
		assertEquals(0.8, candidate.quality());
		assertEquals(9, DestinationKind.values().length);
		assertThrows(IllegalArgumentException.class,
				() -> new DestinationCandidate(new Vec3(0, 0, 0), DestinationKind.HIDE, 1.5));
		assertThrows(IllegalArgumentException.class,
				() -> new DestinationCandidate(new Vec3(0, 0, 0), DestinationKind.HIDE, -0.1));
		assertThrows(NullPointerException.class,
				() -> new DestinationCandidate(null, DestinationKind.HIDE, 0.5));

		EntityRef projectile = ref(EntityKind.PROJECTILE, "arrow");
		ProjectileThreat threat = new ProjectileThreat(projectile, entity, new Vec3(0, 1, 0),
				new Vec3(1, 0, 0), new Vec3(5, 1, 0), 5);
		assertEquals(entity, threat.owner());
		assertEquals(5, threat.ticksToImpact());
		ProjectileThreat unknownOwner = new ProjectileThreat(projectile, null, new Vec3(0, 1, 0),
				new Vec3(1, 0, 0), new Vec3(5, 1, 0), 0);
		assertEquals(null, unknownOwner.owner());
		assertThrows(IllegalArgumentException.class,
				() -> new ProjectileThreat(projectile, entity, new Vec3(0, 0, 0), new Vec3(0, 0, 0),
						new Vec3(0, 0, 0), -1));
	}

	@Test
	void leaderSpawnPolicyAdjustsNaturalChanceShape() {
		MobProfile zombieBase = new MobProfile("minecraft:zombie", MobCategory.MONSTER,
				Set.of(MobCapability.OVERWORLD_HOSTILE, MobCapability.LEADER_CAPABLE), 0.23, 20.0);
		ResolvedProfile zombie = new ResolvedProfile(zombieBase, false, null, false, false, false, false, true);
		LeaderSpawnContext context = new LeaderSpawnContext(ref(EntityKind.HOSTILE_MOB, "z"), zombie,
				new Vec3(0, 64, 0), "minecraft:overworld", 6, 0, 100);
		assertEquals(0, context.nearbyLeaders());
		assertThrows(IllegalArgumentException.class, () -> new LeaderSpawnContext(ref(EntityKind.HOSTILE_MOB, "z"),
				zombie, new Vec3(0, 64, 0), "minecraft:overworld", 6, -1, 100));
		LeaderSpawnPolicy noBoost = (vanillaChance, ctx, config) -> vanillaChance;
		double adjusted = noBoost.adjustNaturalChance(0.1, context, SmartMobsConfig.defaults());
		assertEquals(0.1, adjusted);
		assertTrue(adjusted >= 0.1 && adjusted <= SmartMobsConfig.defaults().leaderSpawnMaxNaturalChance());
	}

	@Test
	void decisionPolicyHysteresisCooldownAndUrgentBypass() {
		assertTrue(DecisionPolicy.clearsHysteresis(10.0, 12.0));
		assertFalse(DecisionPolicy.clearsHysteresis(10.0, 11.99));
		assertTrue(DecisionPolicy.clearsHysteresis(0.0, 0.01));
		assertFalse(DecisionPolicy.clearsHysteresis(0.0, 0.0));
		assertTrue(DecisionPolicy.urgentBypass(Urgency.EMERGENCY));
		assertTrue(DecisionPolicy.urgentBypass(Urgency.SURVIVAL));
		assertFalse(DecisionPolicy.urgentBypass(Urgency.TACTICAL));

		ScoredIntent tactical = new ScoredIntent(
				new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, null, null, null, 1.0, "attack"), 20.0);
		assertFalse(DecisionPolicy.canTransition(IntentKind.IDLE, 10.0, 100, 105, tactical));
		assertTrue(DecisionPolicy.canTransition(IntentKind.IDLE, 10.0, 100, 110, tactical));

		ScoredIntent emergency = new ScoredIntent(
				new Intent(IntentKind.FLEE, Urgency.EMERGENCY, null, null, null, 1.2, "flee"), 1.0);
		assertTrue(DecisionPolicy.canTransition(IntentKind.IDLE, 10.0, 100, 101, emergency));
		assertFalse(DecisionPolicy.canTransition(IntentKind.FLEE, 10.0, 100, 200, emergency));
	}

	@Test
	void organizationTiersFollowFrozenTable() {
		assertEquals(OrganizationProfile.MAX_TIER, 4);
		OrganizationProfile t1 = OrganizationProfile.forTier(1);
		assertEquals(16.0, t1.commandRadius());
		assertEquals(32.0, t1.sharedKnowledgeRadius());
		assertEquals(10, t1.alertCooldownTicks());
		assertEquals(0.25, t1.retreatHealthThreshold());
		assertEquals(1, t1.maxFlankers());

		OrganizationProfile t4 = OrganizationProfile.forTier(4);
		assertEquals(28.0, t4.commandRadius());
		assertEquals(56.0, t4.sharedKnowledgeRadius());
		assertEquals(0, t4.alertCooldownTicks());
		assertEquals(0.40, t4.retreatHealthThreshold());
		assertEquals(4, t4.maxFlankers());
		assertThrows(IllegalArgumentException.class, () -> OrganizationProfile.forTier(0));
		assertThrows(IllegalArgumentException.class, () -> OrganizationProfile.forTier(5));
	}

	@Test
	void groupViewAndLeaderDetectorEnforceCoordinationBoundaries() {
		assertEquals(0, GroupView.ungrouped().organizationTier());
		assertThrows(IllegalArgumentException.class,
				() -> new GroupView(Optional.empty(), List.of(), List.of(), 5, Optional.empty(), 0));

		MobProfile zombieBase = new MobProfile("minecraft:zombie", MobCategory.MONSTER,
				Set.of(MobCapability.OVERWORLD_HOSTILE, MobCapability.LEADER_CAPABLE), 0.23, 20.0);
		ResolvedProfile zombie = new ResolvedProfile(zombieBase, false, null, false, false, false, false, true);
		EntityRef zombieRef = ref(EntityKind.HOSTILE_MOB, "z");
		RuleSnapshot normal = new RuleSnapshot(true, true, Difficulty.NORMAL, 20);
		RuleSnapshot peaceful = new RuleSnapshot(true, true, Difficulty.PEACEFUL, 20);

		LeaderDetector detector = new LeaderDetector() {
			@Override
			public boolean isLeader(EntityRef entity, ResolvedProfile profile) {
				return true;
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
		assertTrue(detector.canLead(zombieRef, zombie, normal));
		assertFalse(detector.canLead(zombieRef, zombie, peaceful));

		ResolvedProfile neutral = new ResolvedProfile(zombieBase, false, null, false, true, true, false, true);
		assertFalse(detector.canLead(zombieRef, neutral, normal));
	}

	@Test
	void behaviorAndExtensionDefaultsAreUsable() {
		Behavior behavior = ctx -> Optional.empty();
		assertTrue(behavior.propose(null).isEmpty());
		dev.zbvirus.smartmobs.core.api.RuntimeExtension ext = () -> "test";
		assertEquals("test", ext.id());
		assertTrue(ext.decisionModifiers().isEmpty());
		assertTrue(ext.behaviors().isEmpty());
		assertThrows(IllegalArgumentException.class,
				() -> new Intent(IntentKind.IDLE, Urgency.IDLE, null, null, null, -1.0, "bad"));
		assertEquals(SmartMobsConfig.defaults(), SmartMobsConfig.defaults());
	}

	@Test
	void decisionStabilityConstantsAndCommitmentClamp() {
		assertEquals(0.20, DecisionPolicy.HYSTERESIS_FRACTION, 1e-9);
		assertEquals(10, DecisionPolicy.TRANSITION_COOLDOWN_TICKS);
		assertEquals(1, DecisionPolicy.ABSENCE_GRACE_DECISIONS);
		assertEquals(20, DecisionPolicy.TACTICAL_COMMITMENT_MIN_TICKS);
		assertEquals(40, DecisionPolicy.TACTICAL_COMMITMENT_MAX_TICKS);
		assertEquals(2, DecisionPolicy.TACTICAL_COMMITMENT_INTERVALS);
		assertEquals(0.15, DecisionPolicy.URGENT_SWITCH_MARGIN, 1e-9);
		assertEquals(10, DecisionPolicy.SURVIVAL_SWITCH_DWELL_TICKS);
		assertEquals(20, DecisionPolicy.commitmentTicks(1));
		assertEquals(20, DecisionPolicy.commitmentTicks(10));
		assertEquals(40, DecisionPolicy.commitmentTicks(20));
		assertEquals(40, DecisionPolicy.commitmentTicks(100));
		assertThrows(IllegalArgumentException.class, () -> DecisionPolicy.commitmentTicks(0));
		assertTrue(DecisionPolicy.urgentBypass(Urgency.EMERGENCY));
		assertTrue(DecisionPolicy.urgentBypass(Urgency.SURVIVAL));
		assertFalse(DecisionPolicy.urgentBypass(Urgency.TACTICAL));
	}

	@Test
	void targetViewAndMobWhyExposeAdditiveExplanationContracts() {
		EntityRef entity = ref(EntityKind.HOSTILE_MOB, "why-target");
		TargetSelection selection = new TargetSelection(entity, new Vec3(1, 64, 1), 12.0, -1L, false, false,
				false, "initial target selection");
		assertTrue(selection.rival().isEmpty());
		assertEquals(0.0, selection.rivalScore(), 1e-9);
		assertEquals(0.0, selection.requiredScore(), 1e-9);
		assertEquals(TargetSource.TARGET_SELECTOR, selection.source());

		TargetView view = TargetView.of(selection);
		assertTrue(view.resolved());
		assertEquals(selection, view.selection().orElseThrow());
		assertTrue(TargetView.empty().selection().isEmpty());

		MobProfile base = new MobProfile("minecraft:zombie", MobCategory.MONSTER,
				Set.of(MobCapability.OVERWORLD_HOSTILE), 0.23, 20.0);
		ResolvedProfile profile = new ResolvedProfile(base, false, null, false, false, false, false, true);
		RuleSnapshot rules = new RuleSnapshot(true, true, Difficulty.NORMAL, 0);
		DecisionContext legacy = new DecisionContext(entity, profile, SenseSnapshot.empty(new Vec3(0, 64, 0), 5),
				new MemoryView(List.of(), List.of(), List.of(), 5), GroupView.ungrouped(), rules, 5);
		assertTrue(legacy.targetView().selection().isEmpty());
		DecisionContext resolved = new DecisionContext(entity, profile,
				SenseSnapshot.empty(new Vec3(0, 64, 0), 5), new MemoryView(List.of(), List.of(), List.of(), 5),
				GroupView.ungrouped(), rules, 5, view);
		assertEquals(selection, resolved.targetView().selection().orElseThrow());

		DestinationCommitment commitment = new DestinationCommitment(new Vec3(2, 64, 2), IntentKind.ENGAGE,
				entity, DestinationKind.FLANK, true, new Vec3(1, 0, 1), 100, 2);
		assertEquals(IntentKind.ENGAGE, commitment.kind());
		assertEquals(2, commitment.revision());
		assertThrows(IllegalArgumentException.class,
				() -> new DestinationCommitment(new Vec3(0, 0, 0), IntentKind.ENGAGE, null, null, false,
						new Vec3(0, 0, 0), -1, 0));

		ChangeExplanation change = new ChangeExplanation(10, ChangeDomain.TARGET, ChangeCause.TARGET_ACQUIRED,
				TriggerSource.TARGET_SELECTOR, "", "selector", "detail", Optional.empty());
		List<ChangeExplanation> recent = new ArrayList<>(List.of(change));
		List<ChangeExplanation> holding = new ArrayList<>(List.of(change));
		MobWhy why = new MobWhy(entity, 10, null, 0.0, 10, Optional.of(selection), Optional.of(commitment),
				Optional.of(change), recent, holding);
		recent.clear();
		holding.clear();
		assertEquals(1, why.recentChanges().size());
		assertEquals(1, why.holdingReasons().size());
		assertThrows(UnsupportedOperationException.class,
				() -> why.recentChanges().add(change));

		InspectionApi api = new InspectionApi() {
			@Override
			public Optional<MobInspection> inspect(EntityRef ignored) {
				return Optional.empty();
			}

			@Override
			public RuntimeStats stats() {
				return null;
			}
		};
		assertTrue(api.explain(entity).isEmpty());
	}

	private static EntityRef ref(EntityKind kind, String seed) {
		return new EntityRef(UUID.nameUUIDFromBytes(seed.getBytes()), kind);
	}
}
