package dev.zbvirus.smartmobs.runtime;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.alert.Alert;
import dev.zbvirus.smartmobs.core.alert.AlertKind;
import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DebugEvent;
import dev.zbvirus.smartmobs.core.api.DebugSink;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DecisionModifier;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.KnowledgeBoard;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobInspection;
import dev.zbvirus.smartmobs.core.api.PathStatus;
import dev.zbvirus.smartmobs.core.api.PathingService;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.RuntimeContext;
import dev.zbvirus.smartmobs.core.api.RuntimeExtension;
import dev.zbvirus.smartmobs.core.api.RuntimeStats;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.behavior.coordinated.CoordinatedBehaviors;
import dev.zbvirus.smartmobs.core.behavior.individual.IndividualBehaviors;
import dev.zbvirus.smartmobs.core.decision.DecisionEngine;
import dev.zbvirus.smartmobs.core.decision.DecisionResult;
import dev.zbvirus.smartmobs.core.decision.DecisionState;
import dev.zbvirus.smartmobs.core.pack.PackCoordinator;
import dev.zbvirus.smartmobs.core.pack.PackTargetPolicy;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.core.target.TargetSelection;
import dev.zbvirus.smartmobs.core.target.TargetSelector;
import dev.zbvirus.smartmobs.mc.combat.RangedPositionGoal;
import dev.zbvirus.smartmobs.mc.debug.ServerDebugManager;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.mc.goals.SmartMobGoal;
import dev.zbvirus.smartmobs.mc.goals.VanillaGoalGuard;
import dev.zbvirus.smartmobs.mc.leader.LeaderSystem;
import dev.zbvirus.smartmobs.mc.pathing.McPathingService;
import dev.zbvirus.smartmobs.mc.projectile.LevelProjectileSensing;
import dev.zbvirus.smartmobs.mc.sensors.SenseBundle;
import dev.zbvirus.smartmobs.mc.sensors.SenseBuilder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * Per-level runtime: bounded sensor/decision scheduler, pathing cache, leader system, and
 * per-mob brains. Never retained after level unload or server stop.
 */
public final class LevelRuntime implements RuntimeContext {
	private static final int MAX_TRACKED_BRAINS = 4096;
	private static final int MAX_QUEUE_ITERATIONS_PER_TICK = 8192;
	private static final double LOW_HEALTH_EMERGENCY_THRESHOLD = 0.5;

	private final ServerLevel level;
	private final String levelKey;
	private final SmartMobsRuntime root;
	private final Map<UUID, Entity> loadedEntities = new HashMap<>();
	private final Map<UUID, MobBrain> brains = new HashMap<>();
	private final PriorityQueue<Scheduled> normalQueue = new PriorityQueue<>(
			Comparator.comparingLong(Scheduled::dueTick));
	private final ArrayDeque<UUID> emergencyQueue = new ArrayDeque<>();
	private final DecisionBudget budget = new DecisionBudget();
	private final List<Vec3> playerPositions = new ArrayList<>();
	private final McPathingService pathing;
	private final LeaderSystem leaderSystem;
	private final SenseBuilder senseBuilder;
	private final LevelProjectileSensing projectileSensing;

	private DecisionEngine engine;
	private TargetSelector targetSelector;
	private SmartMobsConfig activeConfig;
	private RuleSnapshot rules;
	private long currentGameTime;

	public LevelRuntime(ServerLevel level, SmartMobsRuntime root) {
		this.level = Objects.requireNonNull(level, "level");
		this.root = Objects.requireNonNull(root, "root");
		this.levelKey = EntityAdapter.levelKey(level);
		this.activeConfig = root.config();
		this.leaderSystem = new LeaderSystem(level, this::findEntity, activeConfig,
				this::purgeEvictedTombstone);
		this.pathing = new McPathingService(this::findEntity, root::config);
		this.senseBuilder = new SenseBuilder(this::findEntity, root::projectileThreatProvider);
		this.projectileSensing = new LevelProjectileSensing(level, this::brain, root::config);
		this.targetSelector = new TargetSelector(TargetSelector.DEFAULT_ATTACK_RECENCY_TICKS,
				TargetSelector.DEFAULT_SWITCH_GRACE_TICKS, TargetSelector.DEFAULT_SWITCH_MARGIN,
				activeConfig.memoryLastKnownTicks());
		for (RuntimeExtension extension : root.extensions()) {
			extension.onInitialize(this);
		}
		rebuildEngine();
	}

	public ServerLevel level() {
		return level;
	}

	public String levelKey() {
		return levelKey;
	}

	public LeaderSystem leaderSystem() {
		return leaderSystem;
	}

	/** S6 hook: bounded per-level projectile tracker and threat provider. */
	public LevelProjectileSensing projectileSensing() {
		return projectileSensing;
	}

	@Override
	public SmartMobsConfig config() {
		return root.config();
	}

	@Override
	public long gameTime() {
		return level.getGameTime();
	}

	@Override
	public RuleSnapshot rules() {
		if (rules == null) {
			rules = buildRules(level, level.getGameTime());
		}
		return rules;
	}

	@Override
	public KnowledgeBoard knowledgeBoard() {
		return leaderSystem.knowledgeBoard();
	}

	@Override
	public McPathingService pathing() {
		return pathing;
	}

	@Override
	public DebugSink debug() {
		return ServerDebugManager.get();
	}

	public Entity findEntity(UUID id) {
		return id == null ? null : loadedEntities.get(id);
	}

	public MobBrain brain(UUID id) {
		return id == null ? null : brains.get(id);
	}

	public int trackedEntities() {
		return brains.size();
	}

	public int pendingCount() {
		int count = 0;
		for (MobBrain brain : brains.values()) {
			if (brain.urgent || brain.nextDecisionTick <= level.getGameTime()) {
				count++;
			}
		}
		return count;
	}

	public int cachedPaths() {
		return pathing.cachedPaths();
	}

	private void rebuildEngine() {
		SmartMobsConfig cfg = activeConfig;
		List<Behavior> behaviors = new ArrayList<>(IndividualBehaviors.defaults().behaviors());
		behaviors.addAll(new CoordinatedBehaviors(leaderSystem.detector(), cfg).behaviors());
		List<DecisionModifier> modifiers = new ArrayList<>();
		for (RuntimeExtension extension : root.extensions()) {
			List<Behavior> extensionBehaviors = extension.behaviors();
			if (extensionBehaviors != null) {
				for (Behavior behavior : extensionBehaviors) {
					if (behavior != null) {
						behaviors.add(behavior);
					}
				}
			}
			List<DecisionModifier> extensionModifiers = extension.decisionModifiers();
			if (extensionModifiers != null) {
				for (DecisionModifier modifier : extensionModifiers) {
					if (modifier != null) {
						modifiers.add(modifier);
					}
				}
			}
		}
		this.engine = new DecisionEngine(new IndividualBehaviors(behaviors), modifiers, new java.util.Random());
	}

	public void onExtensionRegistered(RuntimeExtension extension) {
		if (extension != null) {
			extension.onInitialize(this);
		}
		rebuildEngine();
	}

	public void onConfigChanged() {
		SmartMobsConfig latest = root.config();
		if (latest != activeConfig) {
			activeConfig = latest;
			leaderSystem.updateConfig(latest);
			targetSelector = new TargetSelector(TargetSelector.DEFAULT_ATTACK_RECENCY_TICKS,
					TargetSelector.DEFAULT_SWITCH_GRACE_TICKS, TargetSelector.DEFAULT_SWITCH_MARGIN,
					latest.memoryLastKnownTicks());
			rebuildEngine();
		}
	}

	public void onEntityLoad(Entity entity, ServerLevel sourceLevel) {
		if (entity == null || sourceLevel != level) {
			return;
		}
		if (entity instanceof ServerPlayer player) {
			loadedEntities.put(player.getUUID(), player);
			return;
		}
		if (entity instanceof Projectile projectile) {
			loadedEntities.put(entity.getUUID(), entity);
			projectileSensing.onProjectileLoad(projectile);
			return;
		}
		if (!(entity instanceof Mob mob)) {
			return;
		}
		loadedEntities.put(mob.getUUID(), mob);
		long now = level.getGameTime();
		ensureSmartGoal(mob);
		ResolvedProfile profile = EntityAdapter.profileOf(mob);
		EntityRef ref = EntityAdapter.refOf(mob);
		leaderSystem.onEntityLoad(mob, ref, profile, now);
		if (EntityAdapter.isSmartCapable(profile)) {
			tryCreateBrain(mob.getUUID(), ref, profile, now);
		}
	}

	private static void ensureSmartGoal(Mob mob) {
		GoalSelector selector = mob.getGoalSelector();
		if (selector == null) {
			return;
		}
		boolean hasSmart = false;
		boolean hasRanged = false;
		for (WrappedGoal goal : selector.getAvailableGoals()) {
			if (goal.getGoal() instanceof SmartMobGoal) {
				hasSmart = true;
			} else if (goal.getGoal() instanceof RangedPositionGoal) {
				hasRanged = true;
			}
		}
		if (!hasSmart) {
			selector.addGoal(0, new SmartMobGoal(mob));
		}
		if (!hasRanged) {
			ResolvedProfile profile = EntityAdapter.profileOf(mob);
			if (EntityAdapter.isSmartCapable(profile) && profile.has(MobCapability.RANGED)
					&& profile.base().category() == MobCategory.MONSTER) {
				selector.addGoal(1, new RangedPositionGoal(mob));
			}
		}
	}

	private void tryCreateBrain(UUID id, EntityRef ref, ResolvedProfile profile, long now) {
		if (brains.containsKey(id)) {
			return;
		}
		if (brains.size() >= MAX_TRACKED_BRAINS) {
			purgeStaleBrains();
			if (brains.size() >= MAX_TRACKED_BRAINS) {
				return;
			}
		}
		MobBrain brain = new MobBrain(id, ref, profile);
		brains.put(id, brain);
		int interval = SchedulerPolicy.adaptiveInterval(activeConfig.performanceProfile(),
				SchedulerPolicy.Lod.NEAR, brains.size());
		brain.nextDecisionTick = SchedulerPolicy.nextDueAtOrAfter(now, id, interval);
		normalQueue.add(new Scheduled(id, brain.nextDecisionTick));
	}

	private void purgeStaleBrains() {
		List<UUID> stale = new ArrayList<>();
		for (Map.Entry<UUID, MobBrain> entry : brains.entrySet()) {
			Entity entity = loadedEntities.get(entry.getKey());
			if (!(entity instanceof Mob mob) || mob.isRemoved() || !mob.isAlive()) {
				stale.add(entry.getKey());
			}
		}
		for (UUID id : stale) {
			Entity entity = loadedEntities.get(id);
			removeBrain(id, true, entity instanceof Mob mob ? mob : null);
		}
	}

	public void onEntityUnload(Entity entity, ServerLevel sourceLevel) {
		if (entity == null || sourceLevel != level) {
			return;
		}
		UUID id = entity.getUUID();
		loadedEntities.remove(id);
		if (entity instanceof Projectile projectile) {
			projectileSensing.onProjectileUnload(projectile);
			return;
		}
		if (brains.containsKey(id) || entity instanceof Mob) {
			removeBrain(id, true, entity instanceof Mob mob ? mob : null);
		}
	}

	private void removeBrain(UUID id, boolean invalidateBoardTarget) {
		removeBrain(id, invalidateBoardTarget, null);
	}

	private void removeBrain(UUID id, boolean invalidateBoardTarget, Mob mob) {
		MobBrain brain = brains.remove(id);
		if (brain != null) {
			if (mob != null && !mob.isRemoved()) {
				clearModOwnedTarget(mob, brain);
			}
			EntityRef ref = brain.selfRef != null ? brain.selfRef
					: new EntityRef(id, EntityKind.OTHER);
			pathing.forget(ref);
		}
		leaderSystem.cleanup(id, invalidateBoardTarget);
	}

	public void onLeaderSpawned(Zombie zombie) {
		if (zombie == null) {
			return;
		}
		long now = level.getGameTime();
		ResolvedProfile profile = EntityAdapter.profileOf(zombie);
		EntityRef ref = EntityAdapter.refOf(zombie);
		leaderSystem.onLeaderSpawned(zombie, ref, profile, now);
	}

	public void markEntityUrgent(Entity entity) {
		if (!(entity instanceof Mob mob)) {
			return;
		}
		MobBrain brain = brains.get(mob.getUUID());
		if (brain != null) {
			markUrgent(brain, mob.getUUID(), true);
		}
	}

	private void markUrgent(MobBrain brain, UUID id) {
		markUrgent(brain, id, false);
	}

	private void markUrgent(MobBrain brain, UUID id, boolean emergencyBypass) {
		if (emergencyBypass) {
			brain.emergencyBypass = true;
		}
		if (!brain.urgent) {
			brain.urgent = true;
			emergencyQueue.addLast(id);
		}
	}

	public void onAfterDamage(LivingEntity victim, DamageSource source) {
		if (!(victim instanceof Mob mob) || victim.level() != level) {
			return;
		}
		long now = level.getGameTime();
		ResolvedProfile profile = EntityAdapter.profileOf(mob);
		if (!EntityAdapter.isSmartCapable(profile)) {
			return;
		}
		if (VanillaGoalGuard.computeProtected(mob, profile)) {
			return;
		}
		UUID id = mob.getUUID();
		EntityRef selfRef = EntityAdapter.refOf(mob);
		ensureSmartGoal(mob);
		MobBrain brain = brains.get(id);
		if (brain == null) {
			loadedEntities.putIfAbsent(id, mob);
			leaderSystem.onEntityLoad(mob, selfRef, profile, now);
			tryCreateBrain(id, selfRef, profile, now);
			brain = brains.get(id);
		}
		if (brain == null) {
			return;
		}
		brain.selfRef = selfRef;
		brain.profile = profile;

		Entity attacker = source == null ? null : source.getEntity();
		if (attacker instanceof Projectile projectile) {
			Entity owner = projectile.getOwner();
			if (owner != null) {
				attacker = owner;
			}
		}
		if (attacker == null && source != null && source.getDirectEntity() instanceof Projectile projectile) {
			Entity owner = projectile.getOwner();
			if (owner != null) {
				attacker = owner;
			}
		}
		if (attacker == mob || (attacker != null && attacker.level() != level)) {
			attacker = null;
		}
		if (attacker != null && attacker.isAlive() && !attacker.isRemoved()) {
			EntityRef attackerRef = EntityAdapter.refOf(attacker);
			Vec3 attackerPos = EntityAdapter.toVec3(attacker);
			ThreatFact fact = new ThreatFact(attackerRef, attackerPos, now, selfRef, levelKey, 1.0);
			brain.memory.recordAttacker(fact);
			brain.memory.recordLastKnown(fact);
			brain.enqueueAlert(AlertKind.ATTACKED, attackerRef, attackerPos, now);
			leaderSystem.recordBoardThreat(fact, now, activeConfig);
			if (brain.targetRef == null) {
				brain.targetRef = attackerRef;
				brain.targetSinceTick = now;
				brain.lastTargetPos = attackerPos;
			}
		}
		// Direct damage is a genuine emergency cause: mark the emergency lane and allow the
		// next decision to bypass hysteresis/cooldown via the 3-arg engine decide overload.
		markUrgent(brain, id, true);
	}

	public void onAfterDeath(LivingEntity entity, DamageSource source) {
		if (entity == null || entity.level() != level) {
			return;
		}
		long now = level.getGameTime();
		ResolvedProfile profile = EntityAdapter.profileOf(entity);
		EntityRef ref = EntityAdapter.refOf(entity);
		if (profile != null) {
			leaderSystem.knowledgeBoard().recordDeathIfWildAnimal(EntityAdapter.toVec3(entity), levelKey,
					now, profile);
		}
		leaderSystem.knowledgeBoard().invalidateTarget(ref, levelKey);
		leaderSystem.markDead(ref, now);
		UUID id = entity.getUUID();
		removeBrain(id, true, entity instanceof Mob mob ? mob : null);
		loadedEntities.remove(id);
	}

	public void onLevelTick() {
		long now = level.getGameTime();
		currentGameTime = now;
		onConfigChanged();
		rules = buildRules(level, now);
		updatePlayerPositions();
		pathing.beginTick(now);
		SmartMobsConfig cfg = activeConfig;
		budget.beginTick(SchedulerPolicy.decisionBudget(cfg.performanceProfile()),
				SchedulerPolicy.emergencyBudget(cfg.performanceProfile()));
		projectileSensing.tick(now, this::markEntityUrgent);

		int guard = 0;
		while (!emergencyQueue.isEmpty() && guard++ < MAX_QUEUE_ITERATIONS_PER_TICK) {
			UUID id = emergencyQueue.peekFirst();
			MobBrain brain = brains.get(id);
			if (brain == null || !brain.urgent) {
				emergencyQueue.pollFirst();
				continue;
			}
			if (!budget.tryConsumeEmergency()) {
				break;
			}
			emergencyQueue.pollFirst();
			brain.urgent = false;
			boolean emergency = brain.emergencyBypass;
			brain.emergencyBypass = false;
			Entity entity = loadedEntities.get(id);
			if (!(entity instanceof Mob mob) || mob.isRemoved() || !mob.isAlive()) {
				removeBrain(id, true, entity instanceof Mob deadMob ? deadMob : null);
				continue;
			}
			processBrain(brain, mob, now, emergency);
		}

		guard = 0;
		while (!normalQueue.isEmpty() && guard++ < MAX_QUEUE_ITERATIONS_PER_TICK) {
			Scheduled scheduled = normalQueue.peek();
			if (scheduled == null || scheduled.dueTick() > now) {
				break;
			}
			MobBrain brain = brains.get(scheduled.uuid());
			if (brain == null || brain.nextDecisionTick != scheduled.dueTick()) {
				normalQueue.poll();
				continue;
			}
			if (brain.urgent) {
				normalQueue.poll();
				continue;
			}
			if (!budget.tryConsumeNormal()) {
				// Leave the due entry queued: it carries over to the next tick.
				break;
			}
			normalQueue.poll();
			Entity entity = loadedEntities.get(scheduled.uuid());
			if (!(entity instanceof Mob mob) || mob.isRemoved() || !mob.isAlive()) {
				removeBrain(scheduled.uuid(), true, entity instanceof Mob deadMob ? deadMob : null);
				continue;
			}
			processBrain(brain, mob, now, false);
		}
	}

	private void updatePlayerPositions() {
		playerPositions.clear();
		for (ServerPlayer player : level.players()) {
			loadedEntities.put(player.getUUID(), player);
			if (player.isSpectator()) {
				continue;
			}
			playerPositions.add(EntityAdapter.toVec3(player));
		}
	}

	private double nearestPlayerDistanceSquared(Vec3 pos) {
		double best = Double.POSITIVE_INFINITY;
		for (Vec3 playerPos : playerPositions) {
			double d = pos.distanceSquared(playerPos);
			if (d < best) {
				best = d;
			}
		}
		return best;
	}

	private void processBrain(MobBrain brain, Mob mob, long now, boolean emergencyRequested) {
		brain.selfRef = EntityAdapter.refOf(mob);
		brain.profile = EntityAdapter.profileOf(mob);
		EntityRef selfRef = brain.selfRef;
		ResolvedProfile profile = brain.profile;
		SmartMobsConfig config = activeConfig;

		if (mob.isRemoved() || !mob.isAlive() || !profile.alive()) {
			removeBrain(brain.entityId, true, mob);
			return;
		}
		if (profile.tamed() || profile.has(MobCapability.BOSS) || !EntityAdapter.isSmartCapable(profile)) {
			removeBrain(brain.entityId, true, mob);
			return;
		}

		// Cached cheap protected-state gate: protected vanilla mobs (spawner/raid/leashed/
		// passenger/no-AI/in-love/tamed/sitting/trading/running protected goals) are left
		// completely untouched by decisions, targets, directives, sightings, alerts and
		// board writes.
		if (isRuntimeProtected(brain, mob, profile, now)) {
			brain.emergencyBypass = false;
			brain.pendingAlerts().clear();
			brain.targetRef = null;
			brain.lastTargetPos = null;
			clearIntent(mob, brain, selfRef);
			leaderSystem.cleanup(brain.entityId, false);
			scheduleNext(brain, mob, now);
			return;
		}

		boolean categoryEnabled = profile.base().category() == MobCategory.ANIMAL
				? config.animalsEnabled() : config.monstersEnabled();
		boolean peacefulMonster = rules.peaceful() && profile.base().category() == MobCategory.MONSTER;
		if (!config.masterEnabled() || !categoryEnabled || peacefulMonster) {
			brain.emergencyBypass = false;
			clearIntent(mob, brain, selfRef);
			scheduleNext(brain, mob, now);
			return;
		}

		leaderSystem.refreshLeader(mob, selfRef, profile, now);
		dropInvalidTarget(brain, mob, now, selfRef);

		SenseBundle bundle = senseBuilder.build(mob, level, selfRef, profile, brain, now, rules, config,
				leaderSystem);
		SenseSnapshot senses = bundle.senses();
		GroupView groupView = bundle.group();
		boolean selfIsLeader = groupView.leader().map(leader -> leader.equals(selfRef)).orElse(false);

		boolean emergency = emergencyRequested || brain.emergencyBypass
				|| detectEmergencyCrossing(brain, mob, senses);
		brain.emergencyBypass = false;

		processPendingAlerts(brain, selfRef, profile, bundle, now, config);

		EntityRef previousTarget = brain.targetRef;
		boolean targetChanged = false;
		if (profile.base().category() == MobCategory.MONSTER
				&& ProtectionPolicy.hostileBehaviorsAllowed(profile, rules)) {
			TargetSelection selection = targetSelector.select(selfRef, profile, senses, bundle.memory(), rules,
					now, brain.targetRef, brain.targetSinceTick, levelKey).orElse(null);
			if (selection != null) {
				if (brain.targetRef == null || !brain.targetRef.id().equals(selection.target().id())) {
					brain.targetRef = selection.target();
					brain.targetSinceTick = now;
					targetChanged = true;
				}
				brain.lastTargetPos = selection.position();
				boolean visible = isTargetVisible(senses, selection.target());
				if (visible) {
					brain.memory.recordLastKnown(new ThreatFact(selection.target(), selection.position(), now,
							selfRef, levelKey, 0.9));
				}
				if (!selfIsLeader) {
					applyVanillaTarget(mob, brain, selfRef, profile, selection.target(), rules,
							selection.directAttacker());
				}
			} else {
				if (brain.targetRef != null) {
					brain.targetRef = null;
					brain.targetSinceTick = now;
					brain.lastTargetPos = null;
					targetChanged = true;
				}
				LivingEntity current = mob.getTarget();
				if (current != null && (!current.isAlive() || current.isRemoved()
						|| current.level() != level)) {
					mob.setTarget(null);
				}
			}
		} else {
			EntityObservation current = senses.currentTarget();
			if (current != null) {
				if (brain.targetRef == null || !brain.targetRef.id().equals(current.entity().id())) {
					brain.targetRef = current.entity();
					brain.targetSinceTick = now;
					targetChanged = true;
				}
				brain.lastTargetPos = current.position();
			}
		}

		DecisionContext ctx = new DecisionContext(selfRef, profile, senses, bundle.memory(), groupView, rules,
				now);
		Intent previousIntent = brain.currentIntent;
		IntentKind previousKind = previousIntent == null ? IntentKind.IDLE : previousIntent.kind();
		DecisionResult result = engine.decide(ctx, brain.decisionState, emergency);
		brain.decisionState = result.nextState();
		brain.currentIntent = result.chosen().intent();
		brain.currentIntentScore = result.chosen().score();
		brain.lastDecisionTick = now;
		Intent intent = brain.currentIntent;
		IntentKind kind = intent.kind();
		brain.lastLeader = groupView.leader();
		brain.lastOrganizationTier = groupView.organizationTier();

		EntityRef suppressedTarget = null;
		if (selfIsLeader && senses.currentTarget() == null && kind == IntentKind.ENGAGE) {
			// Leader posture without line of sight never auto-engages or chases.
			suppressedTarget = intent.target();
			Intent command = new Intent(IntentKind.IDLE, Urgency.IDLE, null, null, null, 0.0,
					"leader-command");
			ScoredIntent commandScore = new ScoredIntent(command, 0.0);
			brain.decisionState = new DecisionState(commandScore, brain.decisionState.lastTransitionTick());
			brain.currentIntent = command;
			brain.currentIntentScore = 0.0;
			intent = command;
			kind = IntentKind.IDLE;
		}

		if (kind == IntentKind.PACK_HUNT && intent.target() != null) {
			handlePackHuntTarget(brain, mob, selfRef, profile, intent, senses, bundle.memory(), groupView,
					rules, now, config);
		}

		if (intent.target() != null) {
			brain.lastTargetPos = resolveTargetPosition(intent.target(), senses, bundle.memory(),
					brain.lastTargetPos);
		} else if (senses.currentTarget() != null) {
			brain.lastTargetPos = senses.currentTarget().position();
		}

		if (previousKind != kind) {
			pathing.cancelPath(selfRef);
			if (previousTarget != null && brain.targetRef == null) {
				targetChanged = true;
			}
		}

		if (kind == IntentKind.ENGAGE && intent.target() != null) {
			boolean directAttacker = isDirectThreatTarget(intent.target(), senses, bundle.memory(), now, config);
			applyVanillaTarget(mob, brain, selfRef, profile, intent.target(), rules, directAttacker);
		}
		boolean retainsTarget = intent.target() != null
				&& (kind == IntentKind.ENGAGE || kind == IntentKind.PACK_HUNT);
		if (!retainsTarget) {
			if (selfIsLeader) {
				EntityRef suppressed = suppressedTarget != null ? suppressedTarget : brain.targetRef;
				clearLeaderSuppressedTarget(mob, brain, suppressed);
			} else {
				clearModOwnedTarget(mob, brain);
			}
		}

		if (selfIsLeader) {
			leaderSystem.updateDirective(mob, selfRef, profile, senses, groupView, rules, now, config);
		}

		reportSightingAndPanic(brain, selfRef, profile, senses, bundle.memory(), groupView, rules, intent,
				previousTarget, previousKind, kind, now, config);

		emitDebug(brain, selfRef, profile, groupView, intent, previousKind, targetChanged, previousTarget, now);

		scheduleNext(brain, mob, now);
	}

	private boolean detectEmergencyCrossing(MobBrain brain, Mob mob, SenseSnapshot senses) {
		boolean emergency = false;
		double health = senses.healthFraction();
		if (brain.lastHealthFraction > LOW_HEALTH_EMERGENCY_THRESHOLD
				&& health <= LOW_HEALTH_EMERGENCY_THRESHOLD) {
			emergency = true;
		}
		brain.lastHealthFraction = health;
		boolean burning = mob.isOnFire() || senses.exposedToSunBurn();
		if (burning && !brain.lastBurning) {
			emergency = true;
		}
		brain.lastBurning = burning;
		return emergency;
	}

	private void dropInvalidTarget(MobBrain brain, Mob mob, long now, EntityRef selfRef) {
		EntityRef currentRef = brain.targetRef;
		if (currentRef != null) {
			Entity entity = loadedEntities.get(currentRef.id());
			if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()
					|| living.level() != level || (living instanceof ServerPlayer player && player.isSpectator())
					|| leaderSystem.isRecentlyDead(currentRef.id(), now)) {
				brain.targetRef = null;
				brain.targetSinceTick = now;
				brain.lastTargetPos = null;
			}
		}
		LivingEntity vanilla = mob.getTarget();
		if (vanilla != null && (!vanilla.isAlive() || vanilla.isRemoved() || vanilla.level() != level
				|| (vanilla instanceof ServerPlayer player && player.isSpectator()))) {
			mob.setTarget(null);
			if (brain.vanillaTargetOwned
					&& TargetOwnershipPolicy.matchesOwned(brain.vanillaTargetRef, vanilla.getUUID())) {
				brain.vanillaTargetOwned = false;
				brain.vanillaTargetRef = null;
			}
		}
	}

	private boolean isDirectThreatTarget(EntityRef target, SenseSnapshot senses,
			dev.zbvirus.smartmobs.core.api.MemoryView memory, long now, SmartMobsConfig config) {
		if (target == null) {
			return false;
		}
		for (ThreatFact fact : senses.threats()) {
			if (fact != null && fact.target().id().equals(target.id())) {
				return true;
			}
		}
		for (ThreatFact fact : memory.attackerGrudges()) {
			if (fact != null && fact.target().id().equals(target.id())) {
				return true;
			}
		}
		return false;
	}

	private void handlePackHuntTarget(MobBrain brain, Mob mob, EntityRef selfRef, ResolvedProfile profile,
			Intent intent, SenseSnapshot senses, dev.zbvirus.smartmobs.core.api.MemoryView memory,
			GroupView groupView, RuleSnapshot rules, long now, SmartMobsConfig config) {
		Entity targetEntity = loadedEntities.get(intent.target().id());
		if (!(targetEntity instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()
				|| living.level() != level) {
			clearModOwnedTarget(mob, brain);
			return;
		}
		EntityRef targetRef = EntityAdapter.refOf(living);
		ResolvedProfile targetProfile = EntityAdapter.profileOf(living);
		boolean directAttacker = PackTargetPolicy.isDirectAttacker(targetRef, memory, levelKey, now,
				config.memoryAttackerGrudgeTicks());
		if (!PackTargetPolicy.canTarget(targetRef, targetProfile, directAttacker)) {
			clearModOwnedTarget(mob, brain);
			return;
		}
		Vec3 position = EntityAdapter.toVec3(living);
		if (brain.targetRef == null || !brain.targetRef.id().equals(targetRef.id())) {
			brain.targetRef = targetRef;
			brain.targetSinceTick = now;
		}
		brain.lastTargetPos = position;
		brain.memory.recordLastKnown(new ThreatFact(targetRef, position, now, selfRef, levelKey, 0.9));
		if (groupView.leader().isPresent() && !groupView.leader().get().equals(selfRef)) {
			PackCoordinator.reportFollowerSighting(leaderSystem.knowledgeBoard(), selfRef, targetRef, position,
					now, levelKey, 0.9, now, config);
		} else {
			leaderSystem.reportSighting(selfRef, targetRef, position, now, now, config);
		}
		setModOwnedTarget(mob, brain, living, targetRef);
	}

	private void clearIntent(Mob mob, MobBrain brain, EntityRef selfRef) {
		if (mob != null) {
			clearModOwnedTarget(mob, brain);
		}
		brain.currentIntent = null;
		brain.currentIntentScore = 0.0;
		brain.decisionState = DecisionState.initial();
		brain.lastLeader = Optional.empty();
		brain.lastOrganizationTier = 0;
		brain.emergencyBypass = false;
		pathing.cancelPath(selfRef);
	}

	private boolean isRuntimeProtected(MobBrain brain, Mob mob, ResolvedProfile profile, long now) {
		if (brain.protectionCached && now >= brain.protectionCheckedTick
				&& now - brain.protectionCheckedTick < VanillaGoalGuard.CACHE_TICKS) {
			return brain.protectedCachedValue;
		}
		boolean protectedState = VanillaGoalGuard.computeRuntimeProtected(mob, profile);
		brain.protectionCached = true;
		brain.protectedCachedValue = protectedState;
		brain.protectionCheckedTick = now;
		return protectedState;
	}

	private void scheduleNext(MobBrain brain, Mob mob, long now) {
		Vec3 pos = EntityAdapter.toVec3(mob);
		double nearestSq = nearestPlayerDistanceSquared(pos);
		double nearest = Double.isInfinite(nearestSq) ? Double.POSITIVE_INFINITY : Math.sqrt(nearestSq);
		SchedulerPolicy.Lod lod = SchedulerPolicy.lodFor(nearest);
		int interval = SchedulerPolicy.adaptiveInterval(activeConfig.performanceProfile(), lod,
				Math.max(1, brains.size()));
		brain.nextDecisionTick = SchedulerPolicy.nextDueAfter(now, brain.entityId, interval);
		normalQueue.add(new Scheduled(brain.entityId, brain.nextDecisionTick));
	}

	private void processPendingAlerts(MobBrain brain, EntityRef selfRef, ResolvedProfile profile,
			SenseBundle bundle, long now, SmartMobsConfig config) {
		if (brain.pendingAlerts.isEmpty()) {
			return;
		}
		SenseSnapshot senses = bundle.senses();
		GroupView group = bundle.group();
		while (!brain.pendingAlerts.isEmpty()) {
			MobBrain.PendingAlert pending = brain.pendingAlerts.pollFirst();
			List<Alert> alerts = pending.incoming() != null
					? leaderSystem.relayAlert(pending.incoming(), selfRef, profile, pending.position(), now,
							senses.nearbyEntities(), group, rules)
					: leaderSystem.routeAlert(pending.kind(), selfRef, profile, pending.target(),
							pending.position(), now, senses.nearbyEntities(), group, rules);
			applyAlerts(alerts, now, config);
		}
	}

	private void applyAlerts(List<Alert> alerts, long now, SmartMobsConfig config) {
		if (alerts == null || alerts.isEmpty()) {
			return;
		}
		for (Alert alert : alerts) {
			if (alert == null || alert.recipient() == null) {
				continue;
			}
			Entity recipientEntity = loadedEntities.get(alert.recipient().id());
			if (!(recipientEntity instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()
					|| living.level() != level) {
				continue;
			}
			ResolvedProfile recipientProfile = EntityAdapter.profileOf(living);
			if (!AlertRecipientPolicy.recipientAllowed(EntityAdapter.isSmartCapable(recipientProfile),
					recipientProfile.tamed(), recipientProfile.has(MobCapability.BOSS),
					recipientProfile.neutral())) {
				continue;
			}
			if (!AlertRecipientPolicy.categoryActive(config.masterEnabled(), config.animalsEnabled(),
					config.monstersEnabled(), recipientProfile.base().category(), rules.peaceful())) {
				continue;
			}
			if (!(living instanceof Mob recipientMob)) {
				continue;
			}
			// Protected/neutral recipients must be skipped before any brain creation, memory
			// fact, board write, relay enqueue, or urgency/emergency side effect.
			if (VanillaGoalGuard.computeRuntimeProtected(recipientMob, recipientProfile)) {
				continue;
			}
			UUID recipientId = living.getUUID();
			MobBrain recipientBrain = brains.get(recipientId);
			if (recipientBrain == null) {
				ensureSmartGoal(recipientMob);
				EntityRef recipientRef = EntityAdapter.refOf(recipientMob);
				tryCreateBrain(recipientId, recipientRef, recipientProfile, now);
				recipientBrain = brains.get(recipientId);
			}
			if (recipientBrain == null) {
				continue;
			}
			if (alert.target() != null) {
				if (leaderSystem.isRecentlyDead(alert.target().id(), now)) {
					continue;
				}
				Entity alertTargetEntity = loadedEntities.get(alert.target().id());
				if (alertTargetEntity instanceof LivingEntity alertTarget
						&& (!alertTarget.isAlive() || alertTarget.isRemoved()
								|| (alertTarget instanceof ServerPlayer p && p.isSpectator()))) {
					continue;
				}
				Vec3 position = alert.position() != null ? alert.position() : EntityAdapter.toVec3(living);
				ThreatFact fact = new ThreatFact(alert.target(), position, alert.createdAtTick(),
						alert.source(), levelKey, 0.9);
				if (alert.kind() == AlertKind.ATTACKED) {
					recipientBrain.memory.recordAttacker(fact);
				}
				recipientBrain.memory.recordLastKnown(fact);
				leaderSystem.recordBoardThreat(fact, now, config);
			}
			if (alert.hop() < leaderSystem.alertRouter().maxHops()) {
				recipientBrain.enqueueRelay(alert);
			}
			// Sightings/alerts make a decision due soon, but do not emergency-bypass hysteresis.
			markUrgent(recipientBrain, recipientId, false);
		}
	}

	/**
	 * Purges alert-visible state for a tombstone evicted by LeaderSystem's bounded cap so
	 * the evicted dead target cannot re-enter memory, pending alerts, or target slots.
	 */
	private void purgeEvictedTombstone(UUID evictedId) {
		if (evictedId == null) {
			return;
		}
		for (MobBrain brain : brains.values()) {
			brain.memory.removeTarget(evictedId);
			brain.pendingAlerts().removeIf(pending -> pending != null && pending.target() != null
					&& pending.target().id().equals(evictedId));
			if (brain.targetRef != null && brain.targetRef.id().equals(evictedId)) {
				brain.targetRef = null;
				brain.targetSinceTick = currentGameTime;
				brain.lastTargetPos = null;
			}
			if (evictedId.equals(brain.lastSightingTarget)) {
				brain.lastSightingTarget = null;
			}
			if (evictedId.equals(brain.lastPanicTarget)) {
				brain.lastPanicTarget = null;
			}
		}
	}

	private void applyVanillaTarget(Mob mob, MobBrain brain, EntityRef selfRef, ResolvedProfile selfProfile,
			EntityRef targetRef, RuleSnapshot rules, boolean directAttacker) {
		if (targetRef == null) {
			return;
		}
		Entity targetEntity = loadedEntities.get(targetRef.id());
		if (!(targetEntity instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()
				|| living.level() != level) {
			return;
		}
		ResolvedProfile targetProfile = EntityAdapter.profileOf(living);
		if (!ProtectionPolicy.canTarget(selfRef, selfProfile, targetRef, targetProfile, rules, directAttacker)) {
			return;
		}
		setModOwnedTarget(mob, brain, living, targetRef);
	}

	private void setModOwnedTarget(Mob mob, MobBrain brain, LivingEntity living, EntityRef targetRef) {
		LivingEntity current = mob.getTarget();
		boolean alreadySame = current == living;
		if (!alreadySame) {
			mob.setTarget(living);
		}
		if (mob.getTarget() == living) {
			if (!alreadySame || (brain.vanillaTargetOwned && TargetOwnershipPolicy.matchesOwned(
					brain.vanillaTargetRef, living.getUUID()))) {
				brain.vanillaTargetOwned = true;
				brain.vanillaTargetRef = targetRef;
			}
		}
	}

	private void clearModOwnedTarget(Mob mob, MobBrain brain) {
		if (mob == null || brain == null) {
			return;
		}
		if (!brain.vanillaTargetOwned) {
			brain.vanillaTargetRef = null;
			return;
		}
		LivingEntity current = mob.getTarget();
		UUID currentId = current == null ? null : current.getUUID();
		if (TargetOwnershipPolicy.shouldClear(true, false, brain.vanillaTargetRef, currentId)) {
			mob.setTarget(null);
		}
		brain.vanillaTargetOwned = false;
		brain.vanillaTargetRef = null;
	}

	private void clearLeaderSuppressedTarget(Mob mob, MobBrain brain, EntityRef suppressed) {
		if (mob == null || brain == null) {
			return;
		}
		LivingEntity current = mob.getTarget();
		if (current == null) {
			if (brain.vanillaTargetOwned) {
				brain.vanillaTargetOwned = false;
				brain.vanillaTargetRef = null;
			}
			return;
		}
		UUID currentId = current.getUUID();
		boolean matchesSuppressed = suppressed != null && suppressed.id().equals(currentId);
		boolean matchesOwned = brain.vanillaTargetOwned
				&& TargetOwnershipPolicy.matchesOwned(brain.vanillaTargetRef, currentId);
		if (matchesSuppressed || matchesOwned) {
			mob.setTarget(null);
		}
		if (brain.vanillaTargetOwned) {
			brain.vanillaTargetOwned = false;
			brain.vanillaTargetRef = null;
		}
	}

	private boolean isTargetVisible(SenseSnapshot senses, EntityRef target) {
		if (senses.currentTarget() != null && senses.currentTarget().entity().id().equals(target.id())) {
			return true;
		}
		for (EntityRef visible : senses.visibleEntities()) {
			if (visible.id().equals(target.id())) {
				return true;
			}
		}
		return false;
	}

	private Vec3 resolveTargetPosition(EntityRef target, SenseSnapshot senses,
			dev.zbvirus.smartmobs.core.api.MemoryView memory, Vec3 fallback) {
		if (senses.currentTarget() != null && senses.currentTarget().entity().id().equals(target.id())) {
			return senses.currentTarget().position();
		}
		for (EntityObservation obs : senses.nearbyEntities()) {
			if (obs.entity().id().equals(target.id())) {
				return obs.position();
			}
		}
		for (ThreatFact fact : senses.threats()) {
			if (fact.target().id().equals(target.id())) {
				return fact.lastKnownPosition();
			}
		}
		for (ThreatFact fact : memory.attackerGrudges()) {
			if (fact.target().id().equals(target.id())) {
				return fact.lastKnownPosition();
			}
		}
		for (ThreatFact fact : memory.lastKnownPositions()) {
			if (fact.target().id().equals(target.id())) {
				return fact.lastKnownPosition();
			}
		}
		return fallback;
	}

	private void reportSightingAndPanic(MobBrain brain, EntityRef selfRef, ResolvedProfile profile,
			SenseSnapshot senses, dev.zbvirus.smartmobs.core.api.MemoryView memory, GroupView groupView,
			RuleSnapshot rules, Intent intent, EntityRef previousTarget, IntentKind previousKind,
			IntentKind newKind, long now, SmartMobsConfig config) {
		if (profile == null || profile.tamed() || profile.neutral() || profile.has(MobCapability.BOSS)
				|| ProtectionPolicy.isUnknownFallback(profile)) {
			return;
		}
		EntityRef observed = null;
		Vec3 observedPos = null;
		EntityObservation current = senses.currentTarget();
		if (current != null) {
			observed = current.entity();
			observedPos = current.position();
		} else if (intent != null && intent.target() != null) {
			observed = intent.target();
			observedPos = resolveTargetPosition(observed, senses, memory, brain.lastTargetPos);
		} else if (!senses.threats().isEmpty()) {
			ThreatFact fact = senses.threats().get(0);
			observed = fact.target();
			observedPos = fact.lastKnownPosition();
		} else if (profile.base().category() == MobCategory.ANIMAL
				&& (newKind == IntentKind.FLEE || newKind == IntentKind.HIDE || newKind == IntentKind.SEEK_GOLEM)) {
			EntityObservation nearbyDanger = nearestDangerousObservation(selfRef, profile, senses.nearbyEntities(),
					senses.selfPosition());
			if (nearbyDanger != null) {
				observed = nearbyDanger.entity();
				observedPos = nearbyDanger.position();
			}
		}
		if (observed == null || observed.id().equals(selfRef.id())) {
			return;
		}
		Entity targetEntity = loadedEntities.get(observed.id());
		if (!(targetEntity instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()
				|| living.level() != level || (living instanceof ServerPlayer player && player.isSpectator())) {
			return;
		}
		ResolvedProfile targetProfile = EntityAdapter.profileOf(living);
		if (ProtectionPolicy.isUnknownFallback(targetProfile) || targetProfile.tamed() || targetProfile.neutral()
				|| targetProfile.has(MobCapability.BOSS)) {
			return;
		}
		if (observedPos == null) {
			observedPos = EntityAdapter.toVec3(living);
		}
		EntityRef observedRef = EntityAdapter.refOf(living);
		boolean changed = brain.lastSightingTarget == null
				|| !brain.lastSightingTarget.equals(observedRef.id());
		boolean due = changed || now < brain.lastSightingTick || now - brain.lastSightingTick >= 20L;
		if (due) {
			leaderSystem.reportSighting(selfRef, observedRef, observedPos, now, now, config);
			brain.lastSightingTarget = observedRef.id();
			brain.lastSightingTick = now;
			if (changed) {
				List<Alert> alerts = leaderSystem.routeAlert(AlertKind.SIGHTING, selfRef, profile, observedRef,
						observedPos, now, senses.nearbyEntities(), groupView, rules);
				applyAlerts(alerts, now, config);
			}
		}
		boolean wildAnimal = profile.base().category() == MobCategory.ANIMAL && !profile.tamed()
				&& !profile.has(MobCapability.VILLAGER);
		boolean panicDue = brain.lastPanicTarget == null
				|| !brain.lastPanicTarget.equals(observedRef.id()) || now < brain.lastPanicTick
				|| now - brain.lastPanicTick >= 20L;
		if (newKind == IntentKind.FLEE && wildAnimal
				&& (previousKind != IntentKind.FLEE || (changed && panicDue))) {
			List<Alert> panic = leaderSystem.routeAlert(AlertKind.FLEEING, selfRef, profile, observedRef,
					observedPos, now, senses.nearbyEntities(), groupView, rules);
			applyAlerts(panic, now, config);
			brain.lastPanicTarget = observedRef.id();
			brain.lastPanicTick = now;
		}
	}

	private EntityObservation nearestDangerousObservation(EntityRef selfRef, ResolvedProfile selfProfile,
			List<EntityObservation> nearby, Vec3 selfPos) {
		EntityObservation best = null;
		double bestDistanceSq = Double.POSITIVE_INFINITY;
		for (EntityObservation obs : nearby) {
			if (obs == null || obs.entity().id().equals(selfRef.id())) {
				continue;
			}
			ResolvedProfile p = obs.profile();
			if (!p.alive() || p.tamed() || p.neutral() || p.has(MobCapability.BOSS)
					|| ProtectionPolicy.isUnknownFallback(p)) {
				continue;
			}
			boolean dangerous = p.base().category() == MobCategory.MONSTER
					|| (p.has(MobCapability.PACK_HUNTER)
							&& !p.base().id().equals(selfProfile.base().id()));
			if (!dangerous) {
				continue;
			}
			double d = selfPos.distanceSquared(obs.position());
			if (d < bestDistanceSq) {
				bestDistanceSq = d;
				best = obs;
			}
		}
		return best;
	}

	private void emitDebug(MobBrain brain, EntityRef selfRef, ResolvedProfile profile, GroupView groupView,
			Intent intent, IntentKind previousKind, boolean targetChanged, EntityRef previousTarget, long now) {
		DebugSink debug = ServerDebugManager.get();
		if (!debug.isEnabled()) {
			return;
		}
		IntentKind kind = intent.kind();
		if (!brain.debugInitialized || previousKind != kind) {
			Map<String, String> data = new HashMap<>();
			data.put("intent", kind.name());
			data.put("reason", intent.reason());
			if (intent.target() != null) {
				data.put("target", intent.target().id().toString());
			}
			debug.emit(new DebugEvent(now, "intent", selfRef,
					profile.base().id() + " -> " + kind.name() + " (" + intent.reason() + ")", data));
			brain.lastDebugIntent = kind;
		}
		if (targetChanged && brain.targetRef != null
				&& (previousTarget == null || !previousTarget.id().equals(brain.targetRef.id()))) {
			Map<String, String> data = new HashMap<>();
			data.put("target", brain.targetRef.id().toString());
			debug.emit(new DebugEvent(now, "target", selfRef,
					profile.base().id() + " target " + brain.targetRef.kind(), data));
			brain.lastDebugTarget = brain.targetRef.id();
		}
		UUID leaderId = groupView.leader().map(EntityRef::id).orElse(null);
		if (brain.debugInitialized && !Objects.equals(brain.lastDebugLeader, leaderId) && leaderId != null) {
			Map<String, String> data = new HashMap<>();
			data.put("leader", leaderId.toString());
			debug.emit(new DebugEvent(now, "leader", selfRef,
					profile.base().id() + " joined leader organization tier " + groupView.organizationTier(),
					data));
		}
		brain.lastDebugLeader = leaderId;
		brain.debugInitialized = true;
	}

	public Optional<MobInspection> inspect(EntityRef entity) {
		if (entity == null) {
			return Optional.empty();
		}
		MobBrain brain = brains.get(entity.id());
		if (brain == null || brain.profile == null) {
			return Optional.empty();
		}
		Intent intent = brain.currentIntent;
		StringBuilder summary = new StringBuilder();
		summary.append(brain.profile.base().id());
		if (intent != null) {
			summary.append(": ").append(intent.kind().name());
			summary.append(" (").append(Math.round(brain.currentIntentScore)).append(')');
			if (intent.target() != null) {
				summary.append(" target=").append(intent.target().kind());
			}
		} else {
			summary.append(": no intent");
		}
		if (brain.lastLeader.isPresent()) {
			summary.append(" leader=").append(brain.lastLeader.get().id());
			summary.append(" tier=").append(brain.lastOrganizationTier);
		}
		return Optional.of(new MobInspection(brain.selfRef, brain.profile, intent, brain.currentIntentScore,
				brain.lastDecisionTick, brain.lastLeader, brain.lastOrganizationTier, summary.toString()));
	}

	public void clear() {
		for (RuntimeExtension extension : root.extensions()) {
			try {
				extension.onShutdown(this);
			} catch (RuntimeException ignored) {
				// Extension cleanup must never break runtime teardown.
			}
		}
		for (Map.Entry<UUID, MobBrain> entry : brains.entrySet()) {
			Entity entity = loadedEntities.get(entry.getKey());
			if (entity instanceof Mob mob && !mob.isRemoved()) {
				clearModOwnedTarget(mob, entry.getValue());
			}
		}
		brains.clear();
		normalQueue.clear();
		emergencyQueue.clear();
		loadedEntities.clear();
		playerPositions.clear();
		projectileSensing.clear();
		pathing.clear();
		leaderSystem.clear();
		rules = null;
	}

	private static RuleSnapshot buildRules(ServerLevel level, long now) {
		GameRules gamerules = level.getGameRules();
		boolean mobGriefing = Boolean.TRUE.equals(gamerules.get(GameRules.MOB_GRIEFING));
		boolean doMobSpawning = Boolean.TRUE.equals(gamerules.get(GameRules.SPAWN_MOBS));
		dev.zbvirus.smartmobs.core.api.Difficulty difficulty = switch (level.getDifficulty()) {
			case PEACEFUL -> dev.zbvirus.smartmobs.core.api.Difficulty.PEACEFUL;
			case EASY -> dev.zbvirus.smartmobs.core.api.Difficulty.EASY;
			case NORMAL -> dev.zbvirus.smartmobs.core.api.Difficulty.NORMAL;
			case HARD -> dev.zbvirus.smartmobs.core.api.Difficulty.HARD;
		};
		return new RuleSnapshot(mobGriefing, doMobSpawning, difficulty, now);
	}

	private record Scheduled(UUID uuid, long dueTick) {
	}
}
