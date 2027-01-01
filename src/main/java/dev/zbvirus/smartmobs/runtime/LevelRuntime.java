package dev.zbvirus.smartmobs.runtime;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.function.Predicate;

import dev.zbvirus.smartmobs.core.alert.Alert;
import dev.zbvirus.smartmobs.core.alert.AlertKind;
import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DebugEvent;
import dev.zbvirus.smartmobs.core.api.DebugSink;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DecisionModifier;
import dev.zbvirus.smartmobs.core.api.DirectiveAuthority;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupAuthority;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.GroupWhy;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.KnowledgeBoard;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.MobInspection;
import dev.zbvirus.smartmobs.core.api.MobWhy;
import dev.zbvirus.smartmobs.core.api.PackTargetAuthority;
import dev.zbvirus.smartmobs.core.api.PackWhy;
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
import dev.zbvirus.smartmobs.core.api.TargetView;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.behavior.coordinated.CoordinatedBehaviors;
import dev.zbvirus.smartmobs.core.behavior.individual.IndividualBehaviors;
import dev.zbvirus.smartmobs.core.decision.DecisionEngine;
import dev.zbvirus.smartmobs.core.decision.DecisionResult;
import dev.zbvirus.smartmobs.core.decision.DecisionState;
import dev.zbvirus.smartmobs.core.decision.DestinationCommitment;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.DecisionMethod;
import dev.zbvirus.smartmobs.core.explain.DirectiveChangeKind;
import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;
import dev.zbvirus.smartmobs.core.explain.ExplanationText;
import dev.zbvirus.smartmobs.core.explain.FlankReason;
import dev.zbvirus.smartmobs.core.explain.ScoreComparison;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.core.pack.PackCoordinator;
import dev.zbvirus.smartmobs.core.pack.PackTargetPolicy;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.core.target.TargetIncumbent;
import dev.zbvirus.smartmobs.core.target.TargetSelection;
import dev.zbvirus.smartmobs.core.target.TargetSelector;
import dev.zbvirus.smartmobs.core.target.TargetSource;
import dev.zbvirus.smartmobs.mc.combat.RangedCombatSafety;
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
import dev.zbvirus.smartmobs.mc.special.CreeperDemolitionDriver;
import dev.zbvirus.smartmobs.mc.special.CreeperDemolitionPolicy;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.core.BlockPos;
import dev.zbvirus.smartmobs.mc.sensors.WorldSafety;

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
	private final PriorityQueue<DestinationValidation> validationQueue = new PriorityQueue<>(
			Comparator.comparingLong(DestinationValidation::dueTick));
	private final ArrayDeque<UUID> emergencyQueue = new ArrayDeque<>();
	private final DecisionBudget budget = new DecisionBudget();
	private final List<Vec3> playerPositions = new ArrayList<>();
	private final McPathingService pathing;
	private final LeaderSystem leaderSystem;
	private final SenseBuilder senseBuilder;
	private final LevelProjectileSensing projectileSensing;
	private final Set<UUID> smartDemolitionSwells = new HashSet<>();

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

	/** Transient ownership marker for a smart-controlled creeper swell direction. */
	public void markSmartDemolitionSwell(UUID id) {
		if (id != null) {
			smartDemolitionSwells.add(id);
		}
	}

	public void clearSmartDemolitionSwell(UUID id) {
		if (id != null) {
			smartDemolitionSwells.remove(id);
		}
	}

	public boolean isSmartDemolitionSwellOwned(UUID id) {
		return id != null && smartDemolitionSwells.contains(id);
	}

	/**
	 * Single protected-state evaluation shared by the creeper guard and smart goal within a
	 * game tick, preventing duplicate per-tick protected scans.
	 */
	public boolean computeProtectedShared(Mob mob, MobBrain brain, ResolvedProfile profile, long now) {
		if (brain != null && brain.sharedProtectionEvalTick == now) {
			return brain.sharedProtectionValue;
		}
		boolean protectedState = VanillaGoalGuard.computeProtected(mob, profile);
		if (brain != null) {
			brain.sharedProtectionEvalTick = now;
			brain.sharedProtectionValue = protectedState;
		}
		return protectedState;
	}

	private void defuseSwellOnLifecycle(Entity entity, MobBrain brain, long now, String detail,
			boolean record) {
		if (entity == null) {
			return;
		}
		UUID id = entity.getUUID();
		if (!(entity instanceof Creeper creeper)) {
			smartDemolitionSwells.remove(id);
			return;
		}
		boolean priming = brain != null && brain.isDemolitionPriming();
		boolean markerOwned = smartDemolitionSwells.contains(id);
		boolean ignited = creeper.isIgnited();
		boolean removed = creeper.isRemoved();
		if (CreeperDemolitionPolicy.shouldDefuseOwnedSwell(ignited, removed, priming, markerOwned)) {
			if (brain != null) {
				CreeperDemolitionDriver.defusePriming(creeper, brain, now, false, detail);
			} else {
				creeper.setSwellDir(-1);
			}
		} else if (brain != null && record && priming) {
			brain.clearDemolitionEpisode(false);
		}
		smartDemolitionSwells.remove(id);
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
		brain.setChangeListener(change -> emitChangeDebug(brain, change));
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
			removeBrain(id, true, entity instanceof Mob mob ? mob : null,
					LeaderSystem.CleanupReason.DEAD);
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
			removeBrain(id, true, entity instanceof Mob mob ? mob : null,
					LeaderSystem.CleanupReason.UNLOAD);
		}
	}

	private void removeBrain(UUID id, boolean invalidateBoardTarget) {
		removeBrain(id, invalidateBoardTarget, null, LeaderSystem.CleanupReason.PROTECTED);
	}

	private void removeBrain(UUID id, boolean invalidateBoardTarget, Mob mob) {
		removeBrain(id, invalidateBoardTarget, mob, LeaderSystem.CleanupReason.PROTECTED);
	}

	private void removeBrain(UUID id, boolean invalidateBoardTarget, Mob mob,
			LeaderSystem.CleanupReason reason) {
		MobBrain brain = brains.get(id);
		Entity lifecycleEntity = mob != null ? mob : loadedEntities.get(id);
		defuseSwellOnLifecycle(lifecycleEntity, brain, level.getGameTime(), "brain removed", false);
		smartDemolitionSwells.remove(id);
		brains.remove(id);
		if (brain != null) {
			if (mob != null && !mob.isRemoved()) {
				clearModOwnedTarget(mob, brain);
			}
			EntityRef ref = brain.selfRef != null ? brain.selfRef
					: new EntityRef(id, EntityKind.OTHER);
			pathing.forget(ref);
		}
		leaderSystem.cleanup(id, reason, invalidateBoardTarget);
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
		EntityRef packAttackerRef = attacker != null ? EntityAdapter.refOf(attacker) : null;
		leaderSystem.recordPackDamage(selfRef, EntityAdapter.healthFraction(mob), packAttackerRef, now);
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
				brain.targetSource = TargetSource.SENSOR;
				brain.clearTargetUnloadedGrace();
				TargetSelection selection = syntheticSelection(attackerRef, attackerPos, TargetSource.SENSOR,
						"damaged by attacker", false);
				brain.targetSelection = selection;
				recordTargetChange(brain, now, ChangeCause.TARGET_ACQUIRED, TriggerSource.SENSOR,
						null, attackerRef, "damaged by attacker", selection);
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
		removeBrain(id, true, entity instanceof Mob mob ? mob : null,
				LeaderSystem.CleanupReason.DEAD);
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
		runDueDestinationValidations(now);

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
				removeBrain(id, true, entity instanceof Mob deadMob ? deadMob : null,
						LeaderSystem.CleanupReason.DEAD);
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
				removeBrain(scheduled.uuid(), true, entity instanceof Mob deadMob ? deadMob : null,
						LeaderSystem.CleanupReason.DEAD);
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
			removeBrain(brain.entityId, true, mob, LeaderSystem.CleanupReason.DEAD);
			return;
		}
		if (profile.tamed() || profile.has(MobCapability.BOSS) || !EntityAdapter.isSmartCapable(profile)) {
			removeBrain(brain.entityId, true, mob, LeaderSystem.CleanupReason.PROTECTED);
			return;
		}

		// Cached cheap protected-state gate: protected vanilla mobs (spawner/raid/leashed/
		// passenger/no-AI/in-love/tamed/sitting/trading/running protected goals) are left
		// completely untouched by decisions, targets, directives, sightings, alerts and
		// board writes.
		if (isRuntimeProtected(brain, mob, profile, now)) {
			brain.emergencyBypass = false;
			brain.pendingAlerts().clear();
			defuseSwellOnLifecycle(mob, brain, now, "creeper became protected", true);
			brain.resetAuthorityState();
			clearIntent(mob, brain, selfRef);
			leaderSystem.cleanup(brain.entityId, LeaderSystem.CleanupReason.PROTECTED, false);
			scheduleNext(brain, mob, now);
			return;
		}

		boolean categoryEnabled = profile.base().category() == MobCategory.ANIMAL
				? config.animalsEnabled() : config.monstersEnabled();
		boolean peacefulMonster = rules.peaceful() && profile.base().category() == MobCategory.MONSTER;
		if (!config.masterEnabled() || !categoryEnabled || peacefulMonster) {
			brain.emergencyBypass = false;
			defuseSwellOnLifecycle(mob, brain, now, "runtime pause or config reset", true);
			brain.resetAuthorityState();
			clearIntent(mob, brain, selfRef);
			leaderSystem.cleanup(brain.entityId, LeaderSystem.CleanupReason.PROTECTED, false);
			scheduleNext(brain, mob, now);
			return;
		}

		leaderSystem.refreshLeader(mob, selfRef, profile, now);
		boolean wasUnloadedGraceBeforeValidation = brain.isTargetUnloadedGraceActive();
		validateTargetState(brain, mob, now, selfRef, profile, rules, config);

		// Two-stage sensing: build raw senses first, then reconcile target authority, then
		// complete destinations from the reconciled target position.
		SenseBuilder.BaseSenses base = senseBuilder.buildBase(mob, level, selfRef, profile, brain, now, rules,
				config, leaderSystem);
		SenseSnapshot rawSenses = senseBuilder.toRawSenseSnapshot(base);
		LeaderSystem.CoordinationResult coordination = base.coordination();
		GroupView groupView = base.group();
		boolean leaderGroupLane = coordination.kind() == LeaderSystem.CoordinationKind.LEADER;
		// Only the leader lane may enter leader suppression/directive paths; a pack alpha is
		// never treated as a structural leader.
		boolean selfIsLeader = leaderGroupLane
				&& groupView.leader().map(leader -> leader.equals(selfRef)).orElse(false);

		boolean emergency = emergencyRequested || brain.emergencyBypass
				|| detectEmergencyCrossing(brain, mob, rawSenses);
		brain.emergencyBypass = false;

		SenseBundle rawBundle = new SenseBundle(rawSenses, base.memoryView(), groupView, coordination);
		processPendingAlerts(brain, selfRef, profile, rawBundle, now, config);

		EntityRef previousTarget = brain.targetRef;
		boolean wasUnloadedGrace = wasUnloadedGraceBeforeValidation;
		EntityRef externalVanilla = externalVanillaTarget(brain, mob, selfRef);
		TargetSelection selection = null;
		EntityRef directiveTarget = groupView.directive().map(GroupDirective::target).orElse(null);
		boolean directiveEvaluated = false;
		boolean directiveAccepted = false;
		if (profile.base().category() == MobCategory.MONSTER
				&& ProtectionPolicy.hostileBehaviorsAllowed(profile, rules)) {
			directiveEvaluated = true;
			if (directiveTarget != null) {
				selection = tryDirectiveSelection(brain, mob, selfRef, profile, rules, directiveTarget,
						rawSenses, base.memoryView(), now);
				if (selection != null) {
					reconcileSelection(brain, selection, previousTarget, now, wasUnloadedGrace, true);
					directiveAccepted = true;
				}
			}
			if (!directiveAccepted) {
				TargetIncumbent incumbent = buildIncumbent(brain, rawSenses, now, config);
				SenseSnapshot selectorSenses = withExternalVanillaCandidate(rawSenses, externalVanilla);
				Predicate<UUID> selectorLoaded = id -> loadedEntities.get(id) != null;
				MemoryView selectorMemory = filterUnloadedMemory(base.memoryView(), selectorLoaded);
				DecisionContext selectorCtx = new DecisionContext(selfRef, profile, selectorSenses,
						selectorMemory, groupView, rules, now, TargetView.empty());
				selection = targetSelector.select(selectorCtx, incumbent, levelKey,
						selectorLoaded).orElse(null);
				boolean rejectedFreshUnloaded = false;
				if (selection != null && !isFreshSelectionLoaded(selection.target(), previousTarget,
						loadedEntities.get(selection.target().id()) != null)) {
					selection = null;
					rejectedFreshUnloaded = true;
				}
				if (selection != null) {
					reconcileSelection(brain, selection, previousTarget, now, wasUnloadedGrace, false);
				} else if (shouldClearIncumbentAfterSelectionRejection(rejectedFreshUnloaded,
						previousTarget)) {
					brain.clearTargetAuthority(now);
					releaseDestinationTiedTo(brain, previousTarget, now, "target lost");
					recordTargetChange(brain, now, ChangeCause.TARGET_LOST,
							TriggerSource.TARGET_SELECTOR, previousTarget, null,
							"selector found no eligible target", null);
				}
			}
		} else {
			EntityObservation current = rawSenses.currentTarget();
			if (current != null) {
				EntityRef old = brain.targetRef;
				boolean changed = old == null || !old.id().equals(current.entity().id());
				if (changed) {
					brain.targetRef = current.entity();
					brain.targetSinceTick = now;
					brain.targetUnloadedSinceTick = Long.MIN_VALUE / 4;
					brain.targetSource = TargetSource.SENSOR;
					TargetSelection sensorSelection = syntheticSelection(current.entity(), current.position(),
							TargetSource.SENSOR, "visible vanilla target", old != null);
					brain.targetSelection = sensorSelection;
					recordTargetChange(brain, now,
							old == null ? ChangeCause.TARGET_ACQUIRED : ChangeCause.TARGET_SWITCHED,
							TriggerSource.SENSOR, old, current.entity(), "visible vanilla target",
							sensorSelection);
				}
				brain.lastTargetPos = current.position();
			}
		}

		EntityObservation authoritativeObservation = senseBuilder.authoritativeObservation(mob, level, selfRef,
				profile, brain.targetRef, base);
		Vec3 authoritativeTargetPos = resolveAuthoritativeTargetPos(brain, authoritativeObservation, rawSenses);
		SenseBundle bundle = senseBuilder.finish(mob, level, selfRef, profile, base, authoritativeObservation,
				authoritativeTargetPos, brain, now, config);
		SenseSnapshot senses = bundle.senses();
		if (authoritativeObservation != null) {
			recordOwnTargetSighting(brain, selfRef, brain.targetRef, authoritativeObservation, senses,
					levelKey, now);
		}
		Predicate<UUID> loadedPredicate = id -> loadedEntities.get(id) != null;
		MemoryView decisionMemory = filterUnloadedMemory(bundle.memory(), loadedPredicate);
		SenseSnapshot decisionSenses = filterUnloadedSenses(senses, loadedPredicate);

		TargetView targetView = new TargetView(Optional.ofNullable(selection));
		GroupView decisionGroupView = sanitizeDirectiveTarget(groupView, directiveEvaluated,
				directiveAccepted, selection != null ? selection.target() : null);
		GroupAuthority decisionAuthority = sanitizeDirectiveAuthority(decisionGroupView,
				coordination.authority(), now);
		DecisionContext ctx = new DecisionContext(selfRef, profile, decisionSenses, decisionMemory,
				decisionGroupView, rules, now, targetView, decisionAuthority);
		Intent previousIntent = brain.currentIntent;
		IntentKind previousKind = previousIntent == null ? IntentKind.IDLE : previousIntent.kind();
		DecisionState stateBeforeDecision = brain.decisionState;
		int effectiveInterval = computeDecisionInterval(mob);
		brain.setEffectiveDecisionIntervalTicks(effectiveInterval);
		DecisionResult result = engine.decide(ctx, brain.decisionState, emergency, effectiveInterval);
		Optional<ChangeExplanation> engineChange = result.change();
		brain.decisionState = result.nextState();
		brain.currentIntent = result.chosen().intent();
		brain.currentIntentScore = result.chosen().score();
		brain.lastDecisionTick = now;
		brain.updateDecisionHoldContext(result);
		Intent intent = brain.currentIntent;
		IntentKind kind = intent.kind();
		// In B1 leader inspection/state comes only from the leader group lane, never pack alpha.
		brain.lastLeader = leaderGroupLane ? groupView.leader() : Optional.empty();
		brain.lastOrganizationTier = leaderGroupLane ? groupView.organizationTier() : 0;

		EntityRef suppressedTarget = null;
		boolean leaderSuppressed = false;
		if (selfIsLeader && senses.currentTarget() == null && kind == IntentKind.ENGAGE) {
			// Leader posture without line of sight never auto-engages or chases.
			suppressedTarget = intent.target();
			Intent command = new Intent(IntentKind.IDLE, Urgency.IDLE, null, null, null, 0.0,
					"leader-command");
			ScoredIntent commandScore = new ScoredIntent(command, 0.0);
			brain.decisionState = new DecisionState(commandScore, stateBeforeDecision.lastTransitionTick(), 0);
			brain.currentIntent = command;
			brain.currentIntentScore = 0.0;
			brain.clearDecisionHoldContext();
			intent = command;
			kind = IntentKind.IDLE;
			leaderSuppressed = true;
		}

		// Reconcile brain target authority with the final applied intent after leader/pack overrides.
		// Pack target side effects run only after the final loaded/spectator/protection validation.
		FinalIntentTargetResult finalTargetResult = null;
		EntityRef rejectedFinalTarget = null;
		if ((kind == IntentKind.ENGAGE || kind == IntentKind.PACK_HUNT) && intent.target() != null) {
			if (kind == IntentKind.PACK_HUNT
					&& shouldRejectPackHuntFinalTarget(brain, intent.target(),
							isPackHuntTargetValid(intent.target(), mob, decisionMemory, now, config))) {
				leaderSystem.invalidatePackTarget(selfRef, intent.target(), now);
				rejectFinalIntentTarget(brain, intent.target(), now);
				finalTargetResult = FinalIntentTargetResult.REJECTED;
			} else {
				finalTargetResult = reconcileFinalIntentTarget(brain, mob, selfRef, profile, rules, intent, kind,
						senses, decisionMemory, groupView, now, config);
			}
			if (finalTargetResult == FinalIntentTargetResult.REJECTED) {
				rejectedFinalTarget = intent.target();
				neutralizeRejectedFinalTarget(brain, now);
				intent = brain.currentIntent;
				kind = intent.kind();
			} else if (finalTargetResult == FinalIntentTargetResult.ACCEPTED
					&& kind == IntentKind.PACK_HUNT) {
				handlePackHuntTarget(brain, mob, selfRef, profile, intent, senses, decisionMemory, groupView,
						rules, now, config);
			}
		}

		// Destination commitment policy for individual destination intents.
		Intent appliedIntent = applyDestinationCommitment(brain, mob, intent, senses, bundle.memory(), now);
		if (appliedIntent != intent) {
			brain.currentIntent = appliedIntent;
			ScoredIntent appliedScore = new ScoredIntent(appliedIntent, brain.currentIntentScore);
			DecisionState ds = brain.decisionState;
			brain.decisionState = ds.with(appliedScore, ds.lastTransitionTick(), ds.absentDecisions());
			if (appliedIntent.kind() == IntentKind.IDLE) {
				brain.clearDecisionHoldContext();
			}
			intent = appliedIntent;
			kind = intent.kind();
		}

		// Capture the exact decision-time target position used by CreeperDemolishBehavior so
		// directive-key comparison stays stable as the live target moves.
		updateDemolitionDecisionSnapshot(brain, intent, kind, result, decisionSenses, decisionMemory);

		// Record engine intent changes only after leader suppression/final kind is known.
		if (shouldRecordEngineChange(leaderSuppressed, engineChange.orElse(null), kind)) {
			brain.recordChange(engineChange.get());
		}

		if (previousKind != kind || rejectedFinalTarget != null) {
			pathing.cancelPath(selfRef);
		}

		boolean retainsTarget = rejectedFinalTarget == null && intent.target() != null
				&& (kind == IntentKind.ENGAGE || kind == IntentKind.PACK_HUNT);
		if (rejectedFinalTarget != null) {
			clearModOwnedTargetForFailedTarget(mob, brain, rejectedFinalTarget);
		} else if (retainsTarget) {
			boolean directAttacker = computeDirectAttacker(brain, mob, intent.target(), senses,
					decisionMemory, now, config);
			applyVanillaTarget(mob, brain, selfRef, profile, intent.target(), rules, directAttacker);
		} else if (selfIsLeader) {
			EntityRef suppressed = suppressedTarget != null ? suppressedTarget : brain.targetRef;
			clearLeaderSuppressedTarget(mob, brain, suppressed);
		} else {
			clearModOwnedTarget(mob, brain);
		}

		if (selfIsLeader) {
			leaderSystem.updateDirective(mob, selfRef, profile, senses, groupView, rules, now, config);
		}

		// Record semantic group/directive/flank/pack changes after final resolution.
		GroupWhy finalGroupWhy = leaderSystem.explainGroup(selfRef, now).orElse(coordination.why());
		Optional<LeaderSystem.DirectiveEnd> directiveEnd = directiveEndFor(brain, finalGroupWhy);
		recordGroupSemanticChanges(brain, groupView, finalGroupWhy, Optional.empty(), directiveEnd, now);

		boolean targetChanged = previousTarget == null ? brain.targetRef != null
				: (brain.targetRef == null || !previousTarget.id().equals(brain.targetRef.id()));
		reportSightingAndPanic(brain, selfRef, profile, senses, bundle.memory(), groupView, rules, intent,
				previousTarget, previousKind, kind, now, config);

		emitDebug(brain, selfRef, profile, groupView, intent, previousKind, targetChanged, previousTarget, now);

		syncDestinationValidationSchedule(brain);
		scheduleNext(brain, mob, now, effectiveInterval);
	}

	private Optional<LeaderSystem.DirectiveEnd> directiveEndFor(MobBrain brain, GroupWhy finalGroupWhy) {
		Optional<UUID> previousLeaderId = brain.lastGroupSemantic().leaderId();
		Optional<EntityRef> leaderRef = previousLeaderId.isPresent()
				? Optional.of(new EntityRef(previousLeaderId.get(), EntityKind.OTHER))
				: finalGroupWhy.leader().map(dev.zbvirus.smartmobs.core.api.LeaderWhy::leader);
		return leaderRef.flatMap(leaderSystem::directiveEnd);
	}

	private int computeDecisionInterval(Mob mob) {
		Vec3 pos = EntityAdapter.toVec3(mob);
		double nearestSq = nearestPlayerDistanceSquared(pos);
		double nearest = Double.isInfinite(nearestSq) ? Double.POSITIVE_INFINITY : Math.sqrt(nearestSq);
		SchedulerPolicy.Lod lod = SchedulerPolicy.lodFor(nearest);
		return SchedulerPolicy.adaptiveInterval(activeConfig.performanceProfile(), lod,
				Math.max(1, brains.size()));
	}

	private void validateTargetState(MobBrain brain, Mob mob, long now, EntityRef selfRef,
			ResolvedProfile profile, RuleSnapshot rules, SmartMobsConfig config) {
		EntityRef currentRef = brain.targetRef;
		if (currentRef != null) {
			if (leaderSystem.isRecentlyDead(currentRef.id(), now)) {
				brain.clearTargetAuthority(now);
				releaseDestinationTiedTo(brain, currentRef, now, "target died");
				recordTargetChange(brain, now, ChangeCause.TARGET_LOST, TriggerSource.RUNTIME,
						currentRef, null, "target died", null);
			} else {
				Entity entity = loadedEntities.get(currentRef.id());
				if (entity == null) {
					if (!brain.isTargetUnloadedGraceActive()) {
						brain.targetUnloadedSinceTick = now;
					}
					if (now - brain.targetUnloadedSinceTick > MobBrain.TARGET_UNLOADED_GRACE_TICKS) {
						brain.clearTargetAuthority(now);
						releaseDestinationTiedTo(brain, currentRef, now, "unloaded target grace expired");
						recordTargetChange(brain, now, ChangeCause.TARGET_LOST, TriggerSource.RUNTIME,
								currentRef, null, "unloaded target grace expired", null);
					} else {
						Vec3 lastKnown = lastKnownFromMemory(brain, currentRef, now, config);
						if (lastKnown != null) {
							brain.lastTargetPos = lastKnown;
						}
					}
				} else if (!(entity instanceof LivingEntity living)) {
					brain.clearTargetAuthority(now);
					releaseDestinationTiedTo(brain, currentRef, now, "target is no longer living");
					recordTargetChange(brain, now, ChangeCause.TARGET_LOST, TriggerSource.RUNTIME,
							currentRef, null, "target is no longer living", null);
				} else {
					boolean invalid = !living.isAlive() || living.isRemoved() || living.level() != level
							|| (living instanceof ServerPlayer player && player.isSpectator());
					if (!invalid) {
						ResolvedProfile targetProfile = EntityAdapter.profileOf(living);
						EntityRef liveRef = EntityAdapter.refOf(living);
						boolean direct = isKnownDirectAttacker(brain, liveRef, mob, now);
						if (!ProtectionPolicy.canTarget(selfRef, profile, liveRef, targetProfile, rules,
								direct)) {
							invalid = true;
						}
					}
					if (invalid) {
						brain.clearTargetAuthority(now);
						releaseDestinationTiedTo(brain, currentRef, now,
								"target invalid, dead, removed, or protected");
						recordTargetChange(brain, now, ChangeCause.TARGET_LOST, TriggerSource.RUNTIME,
								currentRef, null, "target invalid, dead, removed, or protected", null);
					} else {
						brain.clearTargetUnloadedGrace();
						brain.targetRef = EntityAdapter.refOf(living);
					}
				}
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

	private boolean isKnownDirectAttacker(MobBrain brain, EntityRef ref, Mob mob, long now) {
		if (ref == null) {
			return false;
		}
		LivingEntity vanilla = mob.getTarget();
		if (vanilla != null && vanilla.getUUID().equals(ref.id())) {
			return true;
		}
		LivingEntity hurtBy = mob.getLastHurtByMob();
		if (hurtBy != null && hurtBy.getUUID().equals(ref.id())) {
			return true;
		}
		return brain.memory().attackerOf(ref, now, activeConfig).isPresent();
	}

	private Vec3 lastKnownFromMemory(MobBrain brain, EntityRef ref, long now, SmartMobsConfig config) {
		if (ref == null) {
			return null;
		}
		return brain.memory().lastKnownOf(ref, now, config)
				.map(ThreatFact::lastKnownPosition).orElse(null);
	}

	private TargetIncumbent buildIncumbent(MobBrain brain, SenseSnapshot rawSenses, long now,
			SmartMobsConfig config) {
		if (brain.targetRef == null) {
			return null;
		}
		EntityRef ref = brain.targetRef;
		Entity entity = loadedEntities.get(ref.id());
		LivingEntity loadedLiving = null;
		if (entity instanceof LivingEntity living && living.isAlive() && !living.isRemoved()
				&& living.level() == level
				&& !(living instanceof ServerPlayer player && player.isSpectator())
				&& !leaderSystem.isRecentlyDead(ref.id(), now)) {
			loadedLiving = living;
		}
		boolean loaded = loadedLiving != null;
		Vec3 lastKnown = loaded ? EntityAdapter.toVec3(loadedLiving) : brain.lastTargetPos;
		if (lastKnown == null) {
			lastKnown = lastKnownFromMemory(brain, ref, now, config);
		}
		return new TargetIncumbent(ref, brain.targetSinceTick, lastKnown, loaded, brain.targetSource);
	}

	private SenseSnapshot withExternalVanillaCandidate(SenseSnapshot rawSenses, EntityRef externalVanilla) {
		if (externalVanilla == null) {
			return rawSenses;
		}
		if (rawSenses.currentTarget() != null
				&& rawSenses.currentTarget().entity().id().equals(externalVanilla.id())) {
			return rawSenses;
		}
		Entity entity = loadedEntities.get(externalVanilla.id());
		if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()
				|| living.level() != level
				|| (living instanceof ServerPlayer player && player.isSpectator())) {
			return rawSenses;
		}
		EntityObservation observation = new EntityObservation(EntityAdapter.refOf(living),
				EntityAdapter.toVec3(living), EntityAdapter.profileOf(living),
				EntityAdapter.healthFraction(living));
		return new SenseSnapshot(rawSenses.selfPosition(), rawSenses.capturedAtTick(),
				rawSenses.threats(), rawSenses.visibleEntities(), rawSenses.healthFraction(),
				rawSenses.exposedToSunBurn(), observation, rawSenses.nearbyEntities(),
				rawSenses.destinations(), rawSenses.projectiles());
	}

	private EntityRef externalVanillaTarget(MobBrain brain, Mob mob, EntityRef selfRef) {
		LivingEntity vanilla = mob.getTarget();
		if (vanilla == null || vanilla.getUUID().equals(selfRef.id())) {
			return null;
		}
		UUID id = vanilla.getUUID();
		if (brain.targetRef != null && brain.targetRef.id().equals(id)) {
			return null;
		}
		if (brain.vanillaTargetOwned && TargetOwnershipPolicy.matchesOwned(brain.vanillaTargetRef, id)) {
			return null;
		}
		return EntityAdapter.refOf(vanilla);
	}

	private TargetSelection tryDirectiveSelection(MobBrain brain, Mob mob, EntityRef selfRef,
			ResolvedProfile profile, RuleSnapshot rules, EntityRef target, SenseSnapshot rawSenses,
			MemoryView memory, long now) {
		if (target == null) {
			return null;
		}
		Entity entity = loadedEntities.get(target.id());
		if (!(entity instanceof LivingEntity living) || living == mob || !living.isAlive()
				|| living.isRemoved() || living.level() != level
				|| (living instanceof ServerPlayer player && player.isSpectator())) {
			return null;
		}
		ResolvedProfile targetProfile = EntityAdapter.profileOf(living);
		boolean direct = isKnownDirectAttacker(brain, target, mob, now)
				|| isDirectThreatTarget(target, rawSenses, memory, now, activeConfig);
		return syntheticDirectiveSelection(brain, target, EntityAdapter.toVec3(living), profile,
				targetProfile, rules, direct, now, TargetSource.GROUP_DIRECTIVE, "group directive target");
	}

	static TargetSelection syntheticDirectiveSelection(MobBrain brain, EntityRef target,
			Vec3 targetPosition, ResolvedProfile selfProfile, ResolvedProfile targetProfile,
			RuleSnapshot rules, boolean directAttacker, long now, TargetSource source, String reason) {
		if (brain == null || brain.selfRef() == null || target == null || targetPosition == null
				|| selfProfile == null || targetProfile == null || rules == null) {
			return null;
		}
		if (target.id().equals(brain.selfRef().id())) {
			return null;
		}
		if (!ProtectionPolicy.canTarget(brain.selfRef(), selfProfile, target, targetProfile, rules,
				directAttacker)) {
			return null;
		}
		boolean switched = brain.targetRef() != null && !brain.targetRef().id().equals(target.id());
		return new TargetSelection(target, targetPosition, 0.0, -1L, false, false, switched, reason,
				Optional.empty(), 0.0, 0.0, source);
	}

	private void reconcileSelection(MobBrain brain, TargetSelection selection, EntityRef previousTarget,
			long now, boolean wasUnloadedGrace, boolean synthetic) {
		EntityRef newTarget = selection.target();
		String detail = selection.reason() + targetEvidence(selection);
		TriggerSource trigger = selectionTriggerSource(selection.source());
		boolean unloaded = selection.reason().contains("temporarily unloaded");
		if (previousTarget == null) {
			brain.targetRef = newTarget;
			brain.targetSinceTick = now;
			brain.lastTargetPos = selection.position();
			brain.targetSelection = selection;
			brain.targetSource = selection.source();
			if (!unloaded) {
				brain.clearTargetUnloadedGrace();
			}
			recordTargetChange(brain, now, ChangeCause.TARGET_ACQUIRED, trigger, null, newTarget, detail,
					selection);
		} else if (!previousTarget.id().equals(newTarget.id())) {
			brain.targetRef = newTarget;
			brain.targetSinceTick = now;
			brain.lastTargetPos = selection.position();
			brain.targetSelection = selection;
			brain.targetSource = selection.source();
			if (!unloaded) {
				brain.clearTargetUnloadedGrace();
			}
			recordTargetChange(brain, now, ChangeCause.TARGET_SWITCHED, trigger, previousTarget, newTarget,
					detail, selection);
		} else {
			brain.targetRef = newTarget;
			brain.targetSelection = selection;
			brain.targetSource = selection.source();
			brain.lastTargetPos = selection.position();
			if (unloaded && !wasUnloadedGrace) {
				recordTargetChange(brain, now, ChangeCause.TARGET_TEMPORARILY_UNAVAILABLE, trigger,
						newTarget, newTarget, detail, selection);
			}
		}
	}

	private FinalIntentTargetResult reconcileFinalIntentTarget(MobBrain brain, Mob mob, EntityRef selfRef,
			ResolvedProfile profile, RuleSnapshot rules, Intent intent, IntentKind kind,
			SenseSnapshot senses, MemoryView memory, GroupView groupView, long now,
			SmartMobsConfig config) {
		EntityRef target = intent.target();
		if (target == null) {
			return FinalIntentTargetResult.ACCEPTED;
		}
		Entity entity = loadedEntities.get(target.id());
		if (entity == null) {
			return handleUnloadedFinalIntentTarget(brain, target, now);
		}
		if (!(entity instanceof LivingEntity living) || living == mob || !living.isAlive()
				|| living.isRemoved() || living.level() != level
				|| (living instanceof ServerPlayer player && player.isSpectator())) {
			rejectFinalIntentTarget(brain, target, now);
			return FinalIntentTargetResult.REJECTED;
		}
		ResolvedProfile targetProfile = EntityAdapter.profileOf(living);
		boolean direct = computeDirectAttacker(brain, mob, target, senses, memory, now, config);
		boolean adopted = reconcileFinalIntentTargetState(brain, intent, kind, target,
				EntityAdapter.toVec3(living), profile, targetProfile, rules, direct, groupView, now);
		if (!adopted) {
			rejectFinalIntentTarget(brain, target, now);
			return FinalIntentTargetResult.REJECTED;
		}
		brain.clearTargetUnloadedGrace();
		return FinalIntentTargetResult.ACCEPTED;
	}

	static boolean isHeldUnloadedGraceTarget(MobBrain brain, EntityRef target) {
		if (brain == null || target == null) {
			return false;
		}
		EntityRef held = brain.targetRef();
		return held != null && held.id().equals(target.id()) && brain.isTargetUnloadedGraceActive();
	}

	/**
	 * PACK_HUNT final-target rejection gate. A held unloaded-grace target is never rejected
	 * here so reconciliation can return HELD and preserve authority/destination; loaded or
	 * non-held targets still require pack-target validity.
	 */
	static boolean shouldRejectPackHuntFinalTarget(MobBrain brain, EntityRef target,
			boolean packHuntTargetValid) {
		if (isHeldUnloadedGraceTarget(brain, target)) {
			return false;
		}
		return !packHuntTargetValid;
	}

	/**
	 * Handles a final-intent target that is not present in the loaded entity map. During
	 * active unloaded grace the held target authority/tenure/grace is preserved; vanilla
	 * target application later refuses to point at an unloaded entity.
	 */
	static FinalIntentTargetResult handleUnloadedFinalIntentTarget(MobBrain brain, EntityRef target, long now) {
		if (isHeldUnloadedGraceTarget(brain, target)) {
			return FinalIntentTargetResult.HELD;
		}
		rejectFinalIntentTarget(brain, target, now);
		return FinalIntentTargetResult.REJECTED;
	}

	static void rejectFinalIntentTarget(MobBrain brain, EntityRef target, long now) {
		if (target == null) {
			return;
		}
		if (brain.targetRef != null && brain.targetRef.id().equals(target.id())) {
			recordTargetChange(brain, now, ChangeCause.TARGET_LOST, TriggerSource.RUNTIME,
					brain.targetRef, null, "final intent target rejected", null);
			brain.clearTargetAuthority(now);
		}
		releaseDestinationTiedTo(brain, target, now, "final intent target rejected");
	}

	static boolean reconcileFinalIntentTargetState(MobBrain brain, Intent intent, IntentKind kind,
			EntityRef target, Vec3 liveTargetPos, ResolvedProfile selfProfile,
			ResolvedProfile targetProfile, RuleSnapshot rules, boolean directAttacker,
			GroupView groupView, long now) {
		if (brain == null || brain.selfRef() == null || target == null || liveTargetPos == null
				|| selfProfile == null || targetProfile == null || rules == null) {
			return false;
		}
		if (target.id().equals(brain.selfRef().id())) {
			return false;
		}
		if (!ProtectionPolicy.canTarget(brain.selfRef(), selfProfile, target, targetProfile, rules,
				directAttacker)) {
			return false;
		}
		EntityRef previous = brain.targetRef;
		boolean changed = previous == null || !previous.id().equals(target.id());
		brain.targetRef = target;
		if (changed) {
			brain.targetSinceTick = now;
		}
		brain.lastTargetPos = liveTargetPos;
		EntityRef directiveTarget = groupView == null ? null
				: groupView.directive().map(GroupDirective::target).orElse(null);
		TargetSource source;
		if (kind == IntentKind.PACK_HUNT) {
			source = TargetSource.PACK;
		} else if (directiveTarget != null && directiveTarget.id().equals(target.id())) {
			source = TargetSource.GROUP_DIRECTIVE;
		} else {
			source = TargetSource.BEHAVIOR_INTENT;
		}
		TargetSelection synthetic = new TargetSelection(target, liveTargetPos, 0.0, -1L, false, false,
				changed && previous != null, intent.reason(), Optional.empty(), 0.0, 0.0, source);
		if (changed) {
			brain.targetSelection = synthetic;
			brain.targetSource = source;
			recordTargetChange(brain, now,
					previous == null ? ChangeCause.TARGET_ACQUIRED : ChangeCause.TARGET_SWITCHED,
					selectionTriggerSource(source), previous, target,
					"applied intent target: " + intent.reason(), synthetic);
		} else {
			if (brain.targetSelection == null || brain.targetSelection.target() == null
					|| !brain.targetSelection.target().id().equals(target.id())) {
				brain.targetSelection = synthetic;
			}
			if (kind == IntentKind.PACK_HUNT || source == TargetSource.GROUP_DIRECTIVE) {
				brain.targetSource = source;
			}
		}
		return true;
	}

	/** Partial outcome of reconciling a final ENGAGE/PACK_HUNT intent target. */
	enum FinalIntentTargetResult {
		ACCEPTED, HELD, REJECTED
	}

	static void neutralizeRejectedFinalTarget(MobBrain brain, long now) {
		if (brain == null) {
			return;
		}
		Intent idle = new Intent(IntentKind.IDLE, Urgency.IDLE, null, null, null, 0.0, "target rejected");
		ScoredIntent scored = new ScoredIntent(idle, 0.0);
		DecisionState ds = brain.decisionState;
		brain.currentIntent = idle;
		brain.currentIntentScore = 0.0;
		brain.decisionState = ds.with(scored, ds.lastTransitionTick(), ds.absentDecisions());
		brain.clearDecisionHoldContext();
	}

	private EntityRef directiveTargetFor(GroupView groupView) {
		return groupView == null ? null
				: groupView.directive().map(GroupDirective::target).orElse(null);
	}

	private static TriggerSource selectionTriggerSource(TargetSource source) {
		if (source == null) {
			return TriggerSource.TARGET_SELECTOR;
		}
		return switch (source) {
			case TARGET_SELECTOR -> TriggerSource.TARGET_SELECTOR;
			case GROUP_DIRECTIVE -> TriggerSource.GROUP_DIRECTIVE;
			case PACK -> TriggerSource.RUNTIME;
			case VANILLA -> TriggerSource.RUNTIME;
			case SENSOR -> TriggerSource.SENSOR;
			case BEHAVIOR_INTENT -> TriggerSource.BEHAVIOR;
		};
	}

	private static void recordTargetChange(MobBrain brain, long now, ChangeCause cause, TriggerSource source,
			EntityRef before, EntityRef after, String detail, TargetSelection selection) {
		Optional<ScoreComparison> comparison = selection == null ? Optional.empty()
				: Optional.of(new ScoreComparison(selection.score(), selection.rivalScore(),
						selection.requiredScore(), DecisionMethod.THRESHOLD, 0));
		brain.recordChange(new ChangeExplanation(Math.max(0L, now), ChangeDomain.TARGET, cause, source,
				before == null ? "" : targetLabel(before), after == null ? "" : targetLabel(after),
				detail == null ? "" : detail, comparison));
	}

	private static String targetLabel(EntityRef ref) {
		return ref == null ? "" : ref.kind().name() + ":" + ref.id();
	}

	private static String targetEvidence(TargetSelection selection) {
		StringBuilder builder = new StringBuilder();
		builder.append(" source=").append(selection.source().name());
		if (selection.rival().isPresent()) {
			EntityRef rival = selection.rival().get();
			builder.append(" rival=").append(rival.kind().name()).append(':').append(rival.id());
		}
		builder.append(" rivalScore=").append(formatScore(selection.rivalScore()));
		builder.append(" required=").append(formatScore(selection.requiredScore()));
		return builder.toString();
	}

	private static String formatScore(double score) {
		return String.format(java.util.Locale.ROOT, "%.2f", score);
	}

	private Vec3 resolveAuthoritativeTargetPos(MobBrain brain, EntityObservation authoritativeObservation,
			SenseSnapshot rawSenses) {
		if (authoritativeObservation != null) {
			return authoritativeObservation.position();
		}
		if (brain.targetRef != null && brain.lastTargetPos != null) {
			return brain.lastTargetPos;
		}
		return null;
	}

	private Intent applyDestinationCommitment(MobBrain brain, Mob mob, Intent intent, SenseSnapshot senses,
			MemoryView memory, long now) {
		IntentKind kind = intent.kind();
		EntityRef anchorRefBase = MobBrain.isTargetRelativeDestination(kind)
				? (kind == IntentKind.PROTECT_YOUNG && intent.protectee() != null
						? intent.protectee() : intent.target())
				: intent.target();
		Vec3 anchorPos = null;
		if (MobBrain.isTargetRelativeDestination(kind) && anchorRefBase != null) {
			anchorPos = resolveDestinationAnchor(anchorRefBase, kind, senses, memory, brain, now);
		}
		return reconcileDestinationCommitment(brain, intent, anchorPos, EntityAdapter.toVec3(mob),
				point -> isCommittedPointSafe(mob, point),
				findCandidateKind(senses, intent.destination()), now);
	}

	static Intent reconcileDestinationCommitment(MobBrain brain, Intent intent, Vec3 anchorPos,
			Vec3 selfPosition, java.util.function.Predicate<Vec3> safetyCheck,
			dev.zbvirus.smartmobs.core.api.DestinationKind proposedCandidateKind, long now) {
		IntentKind kind = intent.kind();
		DestinationCommitment existing = brain.destinationCommitment();
		if (!MobBrain.usesDestinationCommitment(kind)) {
			if (existing != null && shouldReleaseDestinationOnIntentExit(brain, intent, kind)) {
				releaseDestination(brain, now, "intent left destination commitment set: " + kind);
			}
			return intent;
		}
		if (existing != null && existing.kind() != kind) {
			releaseDestination(brain, now, "intent kind changed to " + kind);
			existing = null;
		}
		EntityRef anchorRefBase = MobBrain.isTargetRelativeDestination(kind)
				? (kind == IntentKind.PROTECT_YOUNG && intent.protectee() != null
						? intent.protectee() : intent.target())
				: intent.target();
		boolean wantsRelative = MobBrain.isTargetRelativeDestination(kind) && anchorRefBase != null;
		boolean anchorAvailable = wantsRelative && anchorPos != null;
		Vec3 proposed = intent.destination();
		DestinationCommitment commit = existing;
		boolean invalid = false;
		String invalidDetail = null;
		if (commit != null) {
			if (!sameTargetRef(commit.target(), anchorRefBase)) {
				invalid = true;
				invalidDetail = commit.targetRelative()
						? "target-relative anchor changed" : "target identity changed";
			} else if (brain.isDestinationValidationDue(now)) {
				Vec3 point = commit.targetRelative() && anchorAvailable
						? anchorPos.add(commit.targetOffset()) : commit.point();
				if (safetyCheck != null && !safetyCheck.test(point)) {
					invalid = true;
					invalidDetail = "committed destination became unsafe";
				} else {
					brain.markDestinationValidated(now);
				}
			}
		}
		if (invalid) {
			releaseDestination(brain, now, invalidDetail);
			commit = null;
			existing = null;
		}
		if (commit != null) {
			Vec3 applied = commit.targetRelative() && anchorAvailable
					? anchorPos.add(commit.targetOffset()) : commit.point();
			return finishDestination(brain, intent, commit, applied, selfPosition, now);
		}
		if (proposed == null) {
			// Missing proposal holds an existing commitment; with none there is nothing to commit.
			return intent;
		}
		boolean effectiveRelative = wantsRelative && anchorAvailable;
		Vec3 offset = effectiveRelative ? proposed.subtract(anchorPos) : new Vec3(0.0, 0.0, 0.0);
		DestinationCommitment next = brain.commitDestination(proposed, kind, anchorRefBase,
				proposedCandidateKind, effectiveRelative, offset, now);
		recordDestinationChange(brain, now, ChangeCause.DESTINATION_COMMITTED, existing, next,
				"committed destination for " + kind);
		return finishDestination(brain, intent, next, proposed, selfPosition, now);
	}

	private static Intent finishDestination(MobBrain brain, Intent intent,
			DestinationCommitment commitment, Vec3 applied, Vec3 selfPosition, long now) {
		if (applied != null && selfPosition != null && !brain.isDestinationSatisfied()
				&& selfPosition.distanceSquared(applied) <= 4.0) {
			if (brain.markDestinationReached()) {
				recordDestinationChange(brain, now, ChangeCause.DESTINATION_REACHED, commitment,
						commitment, "reached committed destination");
			}
		}
		return withDestination(intent, applied);
	}

	/**
	 * ENGAGE/PACK_HUNT normally leave the destination commitment set, but while a held
	 * unloaded-grace target remains active the existing commitment must be preserved.
	 */
	static boolean shouldReleaseDestinationOnIntentExit(MobBrain brain, Intent intent, IntentKind kind) {
		if ((kind == IntentKind.ENGAGE || kind == IntentKind.PACK_HUNT)
				&& isHeldUnloadedGraceTarget(brain, intent == null ? null : intent.target())) {
			return false;
		}
		return true;
	}

	static void releaseDestination(MobBrain brain, long now, String detail) {
		DestinationCommitment existing = brain.destinationCommitment();
		if (existing == null) {
			return;
		}
		brain.clearDestination();
		recordDestinationChange(brain, now, ChangeCause.DESTINATION_INVALID, existing, null, detail);
	}

	static void releaseDestinationTiedTo(MobBrain brain, EntityRef lostTarget, long now,
			String detail) {
		if (brain == null || lostTarget == null) {
			return;
		}
		DestinationCommitment commitment = brain.destinationCommitment();
		if (commitment == null) {
			return;
		}
		if (commitment.target() != null && commitment.target().id().equals(lostTarget.id())) {
			releaseDestination(brain, now, detail);
		}
	}

	public boolean revalidateCommittedDestination(Mob mob, MobBrain brain, long now) {
		DestinationCommitment commitment = brain == null ? null : brain.destinationCommitment();
		if (commitment == null) {
			return false;
		}
		if (!brain.isDestinationValidationDue(now)) {
			syncDestinationValidationSchedule(brain);
			return true;
		}
		Vec3 anchorPos = commitment.targetRelative() && commitment.target() != null
				? resolveCommitmentAnchor(commitment.target(), brain, now) : null;
		Vec3 point = MobBrain.resolveCommittedPoint(commitment, anchorPos);
		if (point == null) {
			point = commitment.point();
		}
		if (!isCommittedPointSafe(mob, point)) {
			releaseDestination(brain, now, "committed destination became unsafe during bounded revalidation");
			syncDestinationValidationSchedule(brain);
			return false;
		}
		brain.markDestinationValidated(now);
		syncDestinationValidationSchedule(brain);
		return true;
	}

	/**
	 * Shared committed-destination anchor resolver: loaded world entity, then brain's stored
	 * last target position, then remembered last-known memory for an unloaded anchor.
	 */
	public Vec3 resolveCommitmentAnchor(EntityRef anchorRef, MobBrain brain, long now) {
		if (anchorRef == null) {
			return null;
		}
		Vec3 fromWorld = resolveDestinationAnchorFromWorld(anchorRef, brain);
		if (fromWorld != null) {
			return fromWorld;
		}
		return resolveRememberedAnchor(brain, anchorRef, now, activeConfig);
	}

	static Vec3 resolveRememberedAnchor(MobBrain brain, EntityRef anchorRef, long now,
			SmartMobsConfig config) {
		if (brain == null || anchorRef == null || config == null) {
			return null;
		}
		return brain.memory().lastKnownOf(anchorRef, now, config)
				.map(ThreatFact::lastKnownPosition).orElse(null);
	}

	private void runDueDestinationValidations(long now) {
		int guard = 0;
		while (!validationQueue.isEmpty() && guard++ < MAX_QUEUE_ITERATIONS_PER_TICK) {
			DestinationValidation scheduled = validationQueue.peek();
			if (scheduled == null || scheduled.dueTick() > now) {
				break;
			}
			validationQueue.poll();
			MobBrain brain = brains.get(scheduled.uuid());
			if (brain == null || brain.destinationCommitment() == null) {
				continue;
			}
			if (brain.destinationValidationDueTick() != scheduled.dueTick()) {
				continue;
			}
			Entity entity = loadedEntities.get(scheduled.uuid());
			if (!(entity instanceof Mob mob) || mob.isRemoved() || !mob.isAlive()) {
				continue;
			}
			revalidateCommittedDestination(mob, brain, now);
			syncDestinationValidationSchedule(brain);
		}
	}

	private void syncDestinationValidationSchedule(MobBrain brain) {
		if (brain == null) {
			return;
		}
		if (brain.destinationCommitment() == null) {
			return;
		}
		long due = brain.destinationValidationDueTick();
		if (brain.destinationValidationQueuedTick() == due) {
			return;
		}
		brain.markDestinationValidationQueued(due);
		validationQueue.add(new DestinationValidation(brain.entityId, due));
	}

	private Vec3 resolveDestinationAnchor(EntityRef anchorRef, IntentKind kind, SenseSnapshot senses,
			MemoryView memory, MobBrain brain, long now) {
		if (anchorRef == null) {
			return null;
		}
		Vec3 fromWorld = resolveCommitmentAnchor(anchorRef, brain, now);
		if (fromWorld != null) {
			return fromWorld;
		}
		return resolveTargetPosition(anchorRef, senses, memory, null);
	}

	private Vec3 resolveDestinationAnchorFromWorld(EntityRef anchorRef, MobBrain brain) {
		if (anchorRef == null) {
			return null;
		}
		Entity entity = loadedEntities.get(anchorRef.id());
		if (entity instanceof LivingEntity living && living.level() == level
				&& RangedCombatSafety.isLiveTarget(living)) {
			return EntityAdapter.toVec3(living);
		}
		if (brain != null && brain.targetRef() != null && brain.targetRef().id().equals(anchorRef.id())
				&& brain.lastTargetPos() != null) {
			return brain.lastTargetPos();
		}
		return null;
	}

	static MemoryView filterUnloadedLastKnown(MemoryView memory, java.util.function.Predicate<UUID> loaded) {
		return filterUnloadedMemory(memory, loaded);
	}

	static TargetSelection syntheticSelection(EntityRef target, Vec3 position, TargetSource source,
			String reason, boolean switched) {
		if (target == null) {
			return null;
		}
		Vec3 safePosition = position != null ? position : new Vec3(0.0, 0.0, 0.0);
		TargetSource safeSource = source != null ? source : TargetSource.TARGET_SELECTOR;
		String safeReason = reason == null || reason.isBlank() ? "current target" : reason;
		return new TargetSelection(target, safePosition, 0.0, -1L, false, false, switched, safeReason,
				Optional.empty(), 0.0, 0.0, safeSource);
	}

	/**
	 * Removes facts and observations bound to entity ids that are not loaded in this level
	 * so behaviors (including pack hunting) cannot propose or chase an unloaded target.
	 */
	static SenseSnapshot filterUnloadedSenses(SenseSnapshot senses, Predicate<UUID> loaded) {
		if (senses == null || loaded == null) {
			return senses;
		}
		List<ThreatFact> threats = filterLoadedFacts(senses.threats(), loaded);
		EntityObservation current = senses.currentTarget();
		if (current != null && (current.entity() == null || !loaded.test(current.entity().id()))) {
			current = null;
		}
		List<EntityObservation> nearby = new ArrayList<>(senses.nearbyEntities().size());
		for (EntityObservation observation : senses.nearbyEntities()) {
			if (observation != null && observation.entity() != null
					&& loaded.test(observation.entity().id())) {
				nearby.add(observation);
			}
		}
		List<EntityRef> visible = new ArrayList<>(senses.visibleEntities().size());
		for (EntityRef ref : senses.visibleEntities()) {
			if (ref != null && loaded.test(ref.id())) {
				visible.add(ref);
			}
		}
		boolean unchanged = threats.size() == senses.threats().size()
				&& nearby.size() == senses.nearbyEntities().size()
				&& visible.size() == senses.visibleEntities().size()
				&& current == senses.currentTarget();
		if (unchanged) {
			return senses;
		}
		return new SenseSnapshot(senses.selfPosition(), senses.capturedAtTick(), threats, visible,
				senses.healthFraction(), senses.exposedToSunBurn(), current, nearby, senses.destinations(),
				senses.projectiles());
	}

	static MemoryView filterUnloadedMemory(MemoryView memory, Predicate<UUID> loaded) {
		if (memory == null || loaded == null) {
			return memory;
		}
		List<ThreatFact> grudges = filterLoadedFacts(memory.attackerGrudges(), loaded);
		List<ThreatFact> known = filterLoadedFacts(memory.lastKnownPositions(), loaded);
		if (grudges.size() == memory.attackerGrudges().size()
				&& known.size() == memory.lastKnownPositions().size()) {
			return memory;
		}
		return new MemoryView(grudges, known, memory.deathSites(), memory.capturedAtTick());
	}

	private static List<ThreatFact> filterLoadedFacts(List<ThreatFact> facts, Predicate<UUID> loaded) {
		List<ThreatFact> filtered = new ArrayList<>();
		for (int i = 0; i < facts.size(); i++) {
			ThreatFact fact = facts.get(i);
			if (fact != null && loaded.test(fact.target().id())) {
				filtered.add(fact);
			}
		}
		return filtered;
	}

	static boolean shouldClearIncumbentAfterSelectionRejection(boolean rejectedFreshUnloaded,
			EntityRef previousTarget) {
		return previousTarget != null && !rejectedFreshUnloaded;
	}

	static GroupView sanitizeDirectiveTarget(GroupView groupView, boolean directiveEvaluated,
			boolean directiveAccepted, EntityRef fallbackTarget) {
		if (groupView == null || !directiveEvaluated || directiveAccepted) {
			return groupView;
		}
		Optional<GroupDirective> directiveOpt = groupView.directive();
		if (directiveOpt.isEmpty() || directiveOpt.get().target() == null) {
			return groupView;
		}
		GroupDirective directive = directiveOpt.get();
		if (fallbackTarget != null && fallbackTarget.id().equals(directive.target().id())) {
			return groupView;
		}
		GroupDirective sanitized = new GroupDirective(directive.kind(), directive.issuer(), fallbackTarget,
				directive.destination(), directive.urgency(), directive.issuedAtTick());
		return new GroupView(groupView.leader(), groupView.members(), groupView.sameTypeAllies(),
				groupView.organizationTier(), Optional.of(sanitized), groupView.lastDirectiveTick());
	}

	/**
	 * Rebuilds directive authority from the post-sanitization group directive. FOCUS_TARGET
	 * authority is dropped when its target was rejected/changed; RETREAT/SEEK_COVER keep their
	 * destination authority even when the informational target was cleared.
	 */
	static GroupAuthority sanitizeDirectiveAuthority(GroupView sanitizedGroup, GroupAuthority base, long now) {
		Objects.requireNonNull(sanitizedGroup, "sanitizedGroup");
		if (base == null) {
			return GroupAuthority.none();
		}
		Optional<DirectiveAuthority> baseDirective = base.directive()
				.filter(authority -> authority.appliesToSelf()
						&& now <= authority.leaseExpiresAtTick());
		if (baseDirective.isEmpty()) {
			return new GroupAuthority(Optional.empty(), base.pack());
		}
		DirectiveAuthority authority = baseDirective.get();
		Optional<GroupDirective> sanitized = sanitizedGroup.directive();
		if (sanitized.isEmpty()) {
			return new GroupAuthority(Optional.empty(), base.pack());
		}
		GroupDirective directive = sanitized.get();
		if (!directive.issuer().equals(authority.directive().issuer())) {
			return new GroupAuthority(Optional.empty(), base.pack());
		}
		if (directive.kind() == DirectiveKind.FOCUS_TARGET) {
			EntityRef originalTarget = authority.directive().target();
			EntityRef sanitizedTarget = directive.target();
			if (sanitizedTarget == null
					|| (originalTarget != null && !originalTarget.id().equals(sanitizedTarget.id()))) {
				return new GroupAuthority(Optional.empty(), base.pack());
			}
		}
		DirectiveAuthority rebuilt = new DirectiveAuthority(directive, authority.epoch(),
				authority.leaseExpiresAtTick(), authority.adoptedAtTick(), authority.lastRenewedAtTick(),
				authority.rationale(), true);
		return new GroupAuthority(Optional.of(rebuilt), base.pack());
	}

	/** Builds the lightweight semantic key stored in MobBrain for group change diffing. */
	static MobBrain.GroupSemanticKey groupSemanticKey(GroupWhy why) {
		if (why == null) {
			return MobBrain.GroupSemanticKey.empty();
		}
		Optional<dev.zbvirus.smartmobs.core.api.LeaderWhy> leaderWhy = why.leader();
		Optional<UUID> leaderId = leaderWhy.map(entry -> entry.leader().id());
		boolean selfLeader = leaderWhy.map(dev.zbvirus.smartmobs.core.api.LeaderWhy::selfLeader).orElse(false);
		int tier = leaderWhy.map(dev.zbvirus.smartmobs.core.api.LeaderWhy::tier).orElse(0);
		boolean onRoster = leaderWhy.map(dev.zbvirus.smartmobs.core.api.LeaderWhy::onCommandRoster)
				.orElse(false);
		DirectiveAuthority directive = why.directive().orElse(null);
		long directiveEpoch = directive == null ? 0L : directive.epoch();
		String directiveSignature = directive == null ? "" : directiveSignature(directive.directive());
		boolean directiveApplies = directive != null && directive.appliesToSelf();
		dev.zbvirus.smartmobs.core.api.FlankWhy flank = why.flank().orElse(null);
		int flankSlot = flank == null ? 0 : flank.slot();
		int flankMax = flank == null ? 0 : flank.maxSlots();
		String flankReason = flank == null ? "" : flank.reason().name();
		return new MobBrain.GroupSemanticKey(leaderId, selfLeader, tier, directiveEpoch, directiveSignature,
				directiveApplies, onRoster, flankSlot, flankMax, flankReason);
	}

	private static String directiveSignature(GroupDirective directive) {
		StringBuilder builder = new StringBuilder();
		builder.append(directive.kind().name()).append('|').append(directive.issuedAtTick()).append('|');
		if (directive.target() == null) {
			builder.append('-');
		} else {
			builder.append(directive.target().id()).append(':').append(directive.target().kind().ordinal());
		}
		builder.append('|');
		if (directive.destination() == null) {
			builder.append('-');
		} else {
			Vec3 destination = directive.destination();
			builder.append(String.format(Locale.ROOT, "%.3f,%.3f,%.3f", destination.x(), destination.y(),
					destination.z()));
		}
		return builder.toString();
	}

	/**
	 * Records semantic group/directive/flank transitions into the brain ChangeLog. Only
	 * semantic changes are recorded; directive lease renewals produce no entry/event.
	 */
	static void recordGroupSemanticChanges(MobBrain brain, GroupView group, GroupWhy why,
			Optional<DirectiveChangeKind> directiveChangeKind, long now) {
		recordGroupSemanticChanges(brain, group, why, directiveChangeKind, Optional.empty(), now);
	}

	/**
	 * Extended semantic transition recorder that also accepts terminated directive metadata
	 * for follower-side expiry/clear reasons.
	 */
	static void recordGroupSemanticChanges(MobBrain brain, GroupView group, GroupWhy why,
			Optional<DirectiveChangeKind> directiveChangeKind,
			Optional<LeaderSystem.DirectiveEnd> directiveEnd, long now) {
		if (brain == null || why == null) {
			return;
		}
		MobBrain.GroupSemanticKey previous = brain.lastGroupSemantic();
		MobBrain.GroupSemanticKey next = groupSemanticKey(why);
		Optional<DirectiveChangeKind> legacyKind = directiveChangeKind == null ? Optional.empty()
				: directiveChangeKind;
		Optional<LeaderSystem.DirectiveEnd> end = directiveEnd == null ? Optional.empty()
				: directiveEnd;
		if (!next.equals(previous)) {
			if (!previous.leaderId().equals(next.leaderId())) {
				if (previous.leaderId().isEmpty() && next.leaderId().isPresent()) {
					recordGroupChange(brain, now, ChangeDomain.GROUP, ChangeCause.LEADER_ASSIGNED, "",
							next.leaderId().get().toString(), leaderChangeDetail(why));
				} else if (previous.leaderId().isPresent() && next.leaderId().isEmpty()) {
					recordGroupChange(brain, now, ChangeDomain.GROUP, ChangeCause.LEADER_LOST,
							previous.leaderId().get().toString(), "", "leader no longer assigned");
				} else {
					recordGroupChange(brain, now, ChangeDomain.GROUP, ChangeCause.LEADER_SWITCHED,
							previous.leaderId().get().toString(), next.leaderId().get().toString(),
							leaderChangeDetail(why));
				}
			} else if (previous.leaderId().isPresent() && previous.tier() != next.tier()) {
				recordGroupChange(brain, now, ChangeDomain.GROUP, ChangeCause.LEADER_TIER_CHANGED,
						"tier " + previous.tier(), "tier " + next.tier(), leaderChangeDetail(why));
			}

			boolean previousDirective = previous.directiveEpoch() > 0L;
			boolean nextDirective = next.directiveEpoch() > 0L;
			if (!previousDirective && nextDirective) {
				recordGroupChange(brain, now, ChangeDomain.DIRECTIVE, ChangeCause.DIRECTIVE_ISSUED, "",
						directiveChangeText(next), directiveChangeDetail(why, legacyKind));
			} else if (previousDirective && !nextDirective) {
				DirectiveTermination termination = resolveDirectiveTermination(previous, next, end,
						legacyKind);
				recordGroupChange(brain, now, ChangeDomain.DIRECTIVE, termination.cause(),
						directiveChangeText(previous), "",
						directiveTerminationDetail(termination.rationale(), previous.directiveEpoch()));
			} else if (previousDirective && nextDirective
					&& (previous.directiveEpoch() != next.directiveEpoch()
							|| !previous.directiveSignature().equals(next.directiveSignature()))) {
				recordGroupChange(brain, now, ChangeDomain.DIRECTIVE, ChangeCause.DIRECTIVE_CHANGED,
						directiveChangeText(previous), directiveChangeText(next),
						directiveChangeDetail(why, legacyKind));
			}

			int previousSlot = previous.flankSlot();
			int nextSlot = next.flankSlot();
			if (previousSlot <= 0 && nextSlot > 0) {
				recordGroupChange(brain, now, ChangeDomain.GROUP, ChangeCause.FLANK_SLOT_ASSIGNED, "",
						"slot " + nextSlot + "/" + next.flankMax(),
						flankDetail(next.flankReason()));
			} else if (previousSlot > 0 && nextSlot <= 0) {
				recordGroupChange(brain, now, ChangeDomain.GROUP, ChangeCause.FLANK_SLOT_RELEASED,
						"slot " + previousSlot + "/" + previous.flankMax(), "",
						next.flankReason().isBlank() ? "flank released"
								: flankDetail(next.flankReason()));
			} else if (previousSlot > 0 && nextSlot > 0 && previousSlot != nextSlot) {
				recordGroupChange(brain, now, ChangeDomain.GROUP, ChangeCause.FLANK_SLOT_RELEASED,
						"slot " + previousSlot + "/" + previous.flankMax(), "", "flank slot changed");
				recordGroupChange(brain, now, ChangeDomain.GROUP, ChangeCause.FLANK_SLOT_ASSIGNED, "",
						"slot " + nextSlot + "/" + next.flankMax(),
						flankDetail(next.flankReason()));
			}
		}
		// Pack semantic diff runs after the group/directive/flank diff so a pack formation or
		// dissolution emits exactly one lifecycle cause and never doubles target changes.
		recordPackSemanticChanges(brain, why, now);
		brain.setLastGroupSemantic(next);
	}

	private record DirectiveTermination(ChangeCause cause, DirectiveRationale rationale) {
	}

	private static DirectiveTermination resolveDirectiveTermination(MobBrain.GroupSemanticKey previous,
			MobBrain.GroupSemanticKey next, Optional<LeaderSystem.DirectiveEnd> directiveEnd,
			Optional<DirectiveChangeKind> legacyKind) {
		if (directiveEnd != null && directiveEnd.isPresent()) {
			LeaderSystem.DirectiveEnd end = directiveEnd.get();
			if (end.endedEpoch() == previous.directiveEpoch()) {
				if (end.kind() == DirectiveChangeKind.EXPIRED) {
					return new DirectiveTermination(ChangeCause.DIRECTIVE_EXPIRED, end.rationale());
				}
				if (end.kind() == DirectiveChangeKind.CLEARED) {
					return new DirectiveTermination(ChangeCause.DIRECTIVE_CLEARED, end.rationale());
				}
			}
		}
		if (next.leaderId().isEmpty()) {
			return new DirectiveTermination(ChangeCause.DIRECTIVE_CLEARED,
					DirectiveRationale.LEADER_INELIGIBLE);
		}
		if (previous.leaderId().isPresent() && !previous.leaderId().equals(next.leaderId())) {
			return new DirectiveTermination(ChangeCause.DIRECTIVE_CLEARED,
					DirectiveRationale.LEADER_CHANGED);
		}
		if (previous.leaderId().equals(next.leaderId()) && previous.onCommandRoster()
				&& !next.onCommandRoster()) {
			return new DirectiveTermination(ChangeCause.DIRECTIVE_CLEARED,
					DirectiveRationale.LEFT_ROSTER);
		}
		if (legacyKind != null && legacyKind.isPresent()) {
			DirectiveChangeKind kind = legacyKind.get();
			if (kind == DirectiveChangeKind.EXPIRED) {
				return new DirectiveTermination(ChangeCause.DIRECTIVE_EXPIRED,
						DirectiveRationale.LEASE_EXPIRED);
			}
			return new DirectiveTermination(ChangeCause.DIRECTIVE_CLEARED, null);
		}
		// Only reachable for an inconsistent snapshot: keep a human label, never an enum name.
		return new DirectiveTermination(ChangeCause.DIRECTIVE_CLEARED, null);
	}

	private static String flankDetail(String storedReason) {
		if (storedReason == null || storedReason.isBlank()) {
			return "flank status changed";
		}
		try {
			return ExplanationText.label(FlankReason.valueOf(storedReason));
		} catch (IllegalArgumentException ex) {
			return "flank status changed";
		}
	}

	private static String leaderChangeDetail(GroupWhy why) {
		return why.leader()
				.map(leader -> ExplanationText.label(leader.reason()) + " tier=" + leader.tier())
				.orElse("");
	}

	private static String directiveChangeText(MobBrain.GroupSemanticKey key) {
		if (key.directiveSignature().isEmpty()) {
			return "";
		}
		return key.directiveSignature() + " epoch " + key.directiveEpoch();
	}

	private static String directiveChangeDetail(GroupWhy why, Optional<DirectiveChangeKind> changeKind) {
		Optional<DirectiveAuthority> authority = why.directive();
		if (authority.isPresent()) {
			return ExplanationText.label(authority.get().rationale()) + " epoch "
					+ authority.get().epoch();
		}
		return ExplanationText.rationaleLabel(null);
	}

	private static String directiveTerminationDetail(DirectiveRationale rationale, long epoch) {
		return ExplanationText.rationaleLabel(rationale) + " epoch " + Math.max(0L, epoch);
	}

	private static void recordPackSemanticChanges(MobBrain brain, GroupWhy why, long now) {
		MobBrain.PackSemanticKey previous = brain.lastPackSemantic();
		PackWhy pack = why.pack().orElse(null);
		boolean present = pack != null;
		Optional<UUID> alphaId = present ? Optional.of(pack.alpha().id()) : Optional.empty();
		Optional<UUID> targetId = present && pack.target().isPresent()
				? Optional.of(pack.target().get().target().id()) : Optional.empty();
		MobBrain.PackSemanticKey next = new MobBrain.PackSemanticKey(present, alphaId, targetId);
		if (!next.equals(previous)) {
			if (!previous.present() && present) {
				recordGroupChange(brain, now, ChangeDomain.PACK, ChangeCause.PACK_FORMED, "",
						packKeyText(next), ExplanationText.label(pack.alphaReason()));
			} else if (previous.present() && !present) {
				recordGroupChange(brain, now, ChangeDomain.PACK, ChangeCause.PACK_DISSOLVED,
						packKeyText(previous), "", "pack dissolved");
			} else if (previous.present() && present) {
				if (!previous.alphaId().equals(next.alphaId())) {
					recordGroupChange(brain, now, ChangeDomain.PACK, ChangeCause.PACK_ALPHA_CHANGED,
							packKeyText(previous), packKeyText(next),
							ExplanationText.label(pack.alphaReason()));
				}
				Optional<UUID> previousTarget = previous.targetId();
				if (!previousTarget.equals(targetId)) {
					PackTargetAuthority target = pack.target().orElse(null);
					String detail = target == null ? "pack target changed"
							: ExplanationText.label(target.reason());
					if (previousTarget.isEmpty() && targetId.isPresent()) {
						recordGroupChange(brain, now, ChangeDomain.PACK,
								ChangeCause.PACK_TARGET_ACQUIRED, "", targetKeyText(next), detail);
					} else if (previousTarget.isPresent() && targetId.isPresent()) {
						recordGroupChange(brain, now, ChangeDomain.PACK,
								ChangeCause.PACK_TARGET_CHANGED, targetKeyText(previous),
								targetKeyText(next), detail);
					} else if (previousTarget.isPresent() && targetId.isEmpty()) {
						recordGroupChange(brain, now, ChangeDomain.PACK, ChangeCause.PACK_TARGET_LOST,
								targetKeyText(previous), "", "pack target lost");
					}
				}
			}
		}
		brain.setLastPackSemantic(next);
	}

	private static String packKeyText(MobBrain.PackSemanticKey key) {
		return key.alphaId().map(UUID::toString).orElse("");
	}

	private static String targetKeyText(MobBrain.PackSemanticKey key) {
		return key.targetId().map(UUID::toString).orElse("");
	}

	private static void recordGroupChange(MobBrain brain, long now, ChangeDomain domain, ChangeCause cause,
			String before, String after, String detail) {
		TriggerSource source = domain == ChangeDomain.DIRECTIVE
				? TriggerSource.GROUP_DIRECTIVE : TriggerSource.RUNTIME;
		brain.recordChange(new ChangeExplanation(Math.max(0L, now), domain, cause, source,
				before == null ? "" : before, after == null ? "" : after, detail == null ? "" : detail,
				Optional.empty()));
	}

	static boolean isFreshSelectionLoaded(EntityRef selected, EntityRef previousTarget, boolean loaded) {
		if (selected == null) {
			return true;
		}
		if (loaded) {
			return true;
		}
		return previousTarget != null && previousTarget.id().equals(selected.id());
	}

	static boolean shouldRecordEngineChange(boolean leaderSuppressed, ChangeExplanation change,
			IntentKind appliedKind) {
		return !leaderSuppressed && change != null && appliedKind != null
				&& change.after().equals(appliedKind.name());
	}

	static boolean shouldClearLeaderSuppressedTarget(MobBrain brain, UUID currentVanillaTargetId) {
		if (brain == null) {
			return false;
		}
		return TargetOwnershipPolicy.shouldClear(brain.vanillaTargetOwned, false,
				brain.vanillaTargetRef, currentVanillaTargetId);
	}

	private boolean isCommittedPointSafe(Mob mob, Vec3 point) {
		if (point == null || !(mob.level() instanceof ServerLevel serverLevel)) {
			return false;
		}
		int bx = (int) Math.floor(point.x());
		int by = (int) Math.floor(point.y());
		int bz = (int) Math.floor(point.z());
		if (serverLevel.isOutsideBuildHeight(new BlockPos(bx, by, bz))) {
			return false;
		}
		return WorldSafety.isSafeStandable(serverLevel, bx, by, bz, mob.getBbHeight(), mob.getBbWidth());
	}

	private static boolean sameTargetRef(EntityRef a, EntityRef b) {
		if (a == null || b == null) {
			return a == b;
		}
		return a.id().equals(b.id());
	}

	private static dev.zbvirus.smartmobs.core.api.DestinationKind findCandidateKind(SenseSnapshot senses,
			Vec3 point) {
		if (senses == null || point == null) {
			return null;
		}
		for (dev.zbvirus.smartmobs.core.api.DestinationCandidate candidate : senses.destinations()) {
			if (candidate != null && candidate.position().distanceSquared(point) <= 1.0e-6) {
				return candidate.kind();
			}
		}
		return null;
	}

	private static void recordDestinationChange(MobBrain brain, long now, ChangeCause cause,
			DestinationCommitment before, DestinationCommitment after, String detail) {
		String beforeText = before == null ? "" : before.kind().name() + " rev " + before.revision();
		String afterText = after == null ? "" : after.kind().name() + " rev " + after.revision();
		brain.recordChange(new ChangeExplanation(Math.max(0L, now), ChangeDomain.DESTINATION, cause,
				TriggerSource.RUNTIME, beforeText, afterText, detail == null ? "" : detail,
				Optional.empty()));
	}

	private static Intent withDestination(Intent intent, Vec3 destination) {
		return new Intent(intent.kind(), intent.urgency(), intent.target(), destination, intent.protectee(),
				intent.speed(), intent.reason());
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

	private boolean computeDirectAttacker(MobBrain brain, Mob mob, EntityRef target, SenseSnapshot senses,
			MemoryView memory, long now, SmartMobsConfig config) {
		return isDirectThreatTarget(target, senses, memory, now, config)
				|| isKnownDirectAttacker(brain, target, mob, now);
	}

	private boolean isPackHuntTargetValid(EntityRef target, Mob mob, MemoryView memory, long now,
			SmartMobsConfig config) {
		if (target == null) {
			return false;
		}
		Entity targetEntity = loadedEntities.get(target.id());
		if (!(targetEntity instanceof LivingEntity living) || living == mob || !living.isAlive()
				|| living.isRemoved() || living.level() != level
				|| !RangedCombatSafety.isLiveTarget(living)) {
			return false;
		}
		EntityRef targetRef = EntityAdapter.refOf(living);
		ResolvedProfile targetProfile = EntityAdapter.profileOf(living);
		boolean directAttacker = PackTargetPolicy.isDirectAttacker(targetRef, memory, levelKey, now,
				config.memoryAttackerGrudgeTicks());
		return PackTargetPolicy.canTarget(targetRef, targetProfile, directAttacker);
	}

	private void handlePackHuntTarget(MobBrain brain, Mob mob, EntityRef selfRef, ResolvedProfile profile,
			Intent intent, SenseSnapshot senses, dev.zbvirus.smartmobs.core.api.MemoryView memory,
			GroupView groupView, RuleSnapshot rules, long now, SmartMobsConfig config) {
		if (intent.target() == null) {
			return;
		}
		Entity targetEntity = loadedEntities.get(intent.target().id());
		if (!(targetEntity instanceof LivingEntity living) || living == mob || !living.isAlive()
				|| living.isRemoved() || living.level() != level
				|| !RangedCombatSafety.isLiveTarget(living)) {
			return;
		}
		EntityRef targetRef = EntityAdapter.refOf(living);
		ResolvedProfile targetProfile = EntityAdapter.profileOf(living);
		boolean directAttacker = PackTargetPolicy.isDirectAttacker(targetRef, memory, levelKey, now,
				config.memoryAttackerGrudgeTicks());
		if (!PackTargetPolicy.canTarget(targetRef, targetProfile, directAttacker)) {
			return;
		}
		Vec3 position = EntityAdapter.toVec3(living);
		EntityRef previous = brain.targetRef;
		boolean changed = previous == null || !previous.id().equals(targetRef.id());
		TargetSelection selection = syntheticSelection(targetRef, position, TargetSource.PACK, intent.reason(),
				changed && previous != null);
		if (changed) {
			brain.targetRef = targetRef;
			brain.targetSinceTick = now;
			brain.targetSelection = selection;
			brain.targetSource = TargetSource.PACK;
			recordTargetChange(brain, now,
					previous == null ? ChangeCause.TARGET_ACQUIRED : ChangeCause.TARGET_SWITCHED,
					TriggerSource.RUNTIME, previous, targetRef,
					"applied pack hunt target: " + intent.reason(), selection);
		} else {
			if (brain.targetSelection == null || brain.targetSelection.target() == null
					|| !targetRef.id().equals(brain.targetSelection.target().id())
					|| brain.targetSelection.source() != TargetSource.PACK) {
				brain.targetSelection = selection;
			}
			brain.targetSource = TargetSource.PACK;
		}
		brain.clearTargetUnloadedGrace();
		brain.lastTargetPos = position;
		brain.memory.recordLastKnown(new ThreatFact(targetRef, position, now, selfRef, levelKey, 0.9));
		if (groupView.leader().isPresent() && !groupView.leader().get().equals(selfRef)) {
			PackCoordinator.reportFollowerSighting(leaderSystem.knowledgeBoard(), selfRef, targetRef, position,
					now, levelKey, 0.9, now, config);
		} else {
			leaderSystem.reportSighting(selfRef, targetRef, position, now, now, config);
		}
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
		brain.lastGroupSemantic = MobBrain.GroupSemanticKey.empty();
		brain.lastPackSemantic = MobBrain.PackSemanticKey.empty();
		brain.emergencyBypass = false;
		brain.clearDecisionHoldContext();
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
		scheduleNext(brain, mob, now, computeDecisionInterval(mob));
	}

	private void scheduleNext(MobBrain brain, Mob mob, long now, int interval) {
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
			brain.onTargetEvicted(evictedId, currentGameTime);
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
			clearModOwnedTarget(mob, brain);
			return;
		}
		Entity targetEntity = loadedEntities.get(targetRef.id());
		if (!(targetEntity instanceof LivingEntity living) || living == mob || !living.isAlive()
				|| living.isRemoved() || living.level() != level
				|| (living instanceof ServerPlayer player && player.isSpectator())) {
			clearModOwnedTargetForFailedTarget(mob, brain, targetRef);
			return;
		}
		ResolvedProfile targetProfile = EntityAdapter.profileOf(living);
		if (!ProtectionPolicy.canTarget(selfRef, selfProfile, targetRef, targetProfile, rules, directAttacker)) {
			clearModOwnedTargetForFailedTarget(mob, brain, targetRef);
			return;
		}
		setModOwnedTarget(mob, brain, living, targetRef);
	}

	static boolean shouldClearOwnedTargetForFailedTarget(boolean owned, EntityRef ownedTarget,
			EntityRef failedTarget) {
		if (!owned || failedTarget == null) {
			return false;
		}
		return TargetOwnershipPolicy.matchesOwned(ownedTarget, failedTarget.id());
	}

	private void clearModOwnedTargetForFailedTarget(Mob mob, MobBrain brain, EntityRef failedTarget) {
		if (mob == null || brain == null) {
			return;
		}
		if (!shouldClearOwnedTargetForFailedTarget(brain.vanillaTargetOwned, brain.vanillaTargetRef,
				failedTarget)) {
			return;
		}
		clearModOwnedTarget(mob, brain);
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
		UUID currentId = current == null ? null : current.getUUID();
		if (shouldClearLeaderSuppressedTarget(brain, currentId)) {
			mob.setTarget(null);
		}
		if (brain.vanillaTargetOwned) {
			brain.vanillaTargetOwned = false;
			brain.vanillaTargetRef = null;
		} else {
			brain.vanillaTargetRef = null;
		}
	}

	/**
	 * Records a bounded own-sighting last-known fact when the reconciled target is actually
	 * visible in the final authoritative senses. Keeps solo mobs' remembered positions fresh.
	 */
	static boolean recordOwnTargetSighting(MobBrain brain, EntityRef selfRef, EntityRef target,
			EntityObservation authoritative, SenseSnapshot senses, String levelKey, long now) {
		if (brain == null || selfRef == null || target == null || authoritative == null
				|| senses == null || levelKey == null || levelKey.isBlank() || now < 0) {
			return false;
		}
		if (target.id().equals(selfRef.id()) || authoritative.entity() == null
				|| !authoritative.entity().id().equals(target.id())) {
			return false;
		}
		Vec3 position = authoritative.position();
		if (position == null || !isTargetVisible(senses, target)) {
			return false;
		}
		brain.memory().recordLastKnown(new ThreatFact(target, position, now, selfRef, levelKey, 0.9));
		return true;
	}

	static boolean isTargetVisible(SenseSnapshot senses, EntityRef target) {
		if (senses == null || target == null) {
			return false;
		}
		if (senses.currentTarget() != null && senses.currentTarget().entity() != null
				&& senses.currentTarget().entity().id().equals(target.id())) {
			return true;
		}
		for (EntityRef visible : senses.visibleEntities()) {
			if (visible != null && visible.id().equals(target.id())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Stores the decision-time target position for a freshly proposed DEMOLISH intent using
	 * the same precedence as {@code CoordinatedSupport.targetPosition}. Held intents keep their
	 * previous snapshot, and non-DEMOLISH decisions clear it.
	 */
	static void updateDemolitionDecisionSnapshot(MobBrain brain, Intent intent, IntentKind kind,
			DecisionResult result, SenseSnapshot decisionSenses, MemoryView decisionMemory) {
		if (brain == null) {
			return;
		}
		if (kind != IntentKind.DEMOLISH || intent == null || intent.target() == null) {
			brain.setDemolitionDecisionTargetPos(null);
			return;
		}
		boolean proposed = false;
		if (result != null && result.candidates() != null) {
			for (ScoredIntent candidate : result.candidates()) {
				if (candidate != null && candidate.intent() != null
						&& candidate.intent().kind() == IntentKind.DEMOLISH) {
					proposed = true;
					break;
				}
			}
		}
		if (!proposed) {
			return;
		}
		Vec3 snapshot = resolveCoordinatedTargetPosition(intent.target(), decisionSenses,
				decisionMemory);
		if (snapshot != null) {
			brain.setDemolitionDecisionTargetPos(snapshot);
		}
	}

	/** Mirrors {@code CoordinatedSupport.targetPosition} precedence for decision-time capture. */
	static Vec3 resolveCoordinatedTargetPosition(EntityRef target, SenseSnapshot senses,
			MemoryView memory) {
		if (target == null || senses == null) {
			return null;
		}
		if (senses.currentTarget() != null && senses.currentTarget().entity().equals(target)) {
			return senses.currentTarget().position();
		}
		if (senses.nearbyEntities() != null) {
			for (EntityObservation observation : senses.nearbyEntities()) {
				if (observation != null && observation.entity().equals(target)) {
					return observation.position();
				}
			}
		}
		ThreatFact threat = freshestForTarget(senses.threats(), target);
		if (threat != null) {
			return threat.lastKnownPosition();
		}
		if (memory != null) {
			ThreatFact grudge = freshestForTarget(memory.attackerGrudges(), target);
			if (grudge != null) {
				return grudge.lastKnownPosition();
			}
			ThreatFact lastKnown = freshestForTarget(memory.lastKnownPositions(), target);
			if (lastKnown != null) {
				return lastKnown.lastKnownPosition();
			}
		}
		return null;
	}

	private static ThreatFact freshestForTarget(List<ThreatFact> facts, EntityRef target) {
		if (facts == null) {
			return null;
		}
		ThreatFact best = null;
		for (ThreatFact fact : facts) {
			if (fact == null || !fact.target().equals(target)) {
				continue;
			}
			if (best == null || ThreatFact.PRECEDENCE.compare(fact, best) < 0) {
				best = fact;
			}
		}
		return best;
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
			TargetSelection rawSelection = brain.targetSelection();
			TargetSelection selection = rawSelection != null && rawSelection.target() != null
					&& rawSelection.target().id().equals(brain.targetRef.id()) ? rawSelection : null;
			if (selection != null) {
				if (selection.reason() != null && !selection.reason().isBlank()) {
					data.put("reason", selection.reason());
				}
				data.put("score", formatScore(selection.score()));
				data.put("rival", formatScore(selection.rivalScore()));
				data.put("required", formatScore(selection.requiredScore()));
				data.put("source", selection.source().name());
				selection.rival().ifPresent(rival -> data.put("rivalTarget", rival.id().toString()));
			} else {
				data.put("source", brain.targetSource().name());
			}
			for (ChangeExplanation change : brain.changeLog.snapshot()) {
				if (change.domain() == ChangeDomain.TARGET && change.tick() == now) {
					putChangeEventData(data, change);
					break;
				}
			}
			if (!data.containsKey("reason") || data.get("reason").isBlank()) {
				data.put("reason", resolveDebugTargetReason(brain, selection, brain.targetRef, intent));
			}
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

	/**
	 * Resolves a non-empty target debug reason: matching selection reason first, then the
	 * latest recorded target change detail, then the applied intent reason.
	 */
	static String resolveDebugTargetReason(MobBrain brain, TargetSelection selection, EntityRef target,
			Intent intent) {
		if (selection != null && target != null && selection.target() != null
				&& selection.target().id().equals(target.id())
				&& selection.reason() != null && !selection.reason().isBlank()) {
			return selection.reason();
		}
		if (brain != null) {
			for (ChangeExplanation change : brain.changeLog.snapshot()) {
				if (change.domain() == ChangeDomain.TARGET && change.detail() != null
						&& !change.detail().isBlank()) {
					return change.detail();
				}
			}
		}
		if (intent != null && intent.reason() != null && !intent.reason().isBlank()) {
			return intent.reason();
		}
		return "target changed";
	}

	/** Emits concise debug events only for meaningful recorded target/destination/mechanic changes. */
	static boolean shouldEmitChangeDebug(ChangeExplanation change) {
		if (change == null) {
			return false;
		}
		return switch (change.domain()) {
			case DESTINATION, CREEPER, DODGE, RANGED -> true;
			case TARGET -> change.cause() == ChangeCause.TARGET_LOST
					|| change.cause() == ChangeCause.TARGET_TEMPORARILY_UNAVAILABLE;
			case DIRECTIVE -> change.cause() == ChangeCause.DIRECTIVE_ISSUED
					|| change.cause() == ChangeCause.DIRECTIVE_CHANGED
					|| change.cause() == ChangeCause.DIRECTIVE_EXPIRED
					|| change.cause() == ChangeCause.DIRECTIVE_CLEARED;
			case GROUP -> change.cause() == ChangeCause.LEADER_ASSIGNED
					|| change.cause() == ChangeCause.LEADER_SWITCHED
					|| change.cause() == ChangeCause.LEADER_LOST
					|| change.cause() == ChangeCause.LEADER_TIER_CHANGED
					|| change.cause() == ChangeCause.FLANK_SLOT_ASSIGNED
					|| change.cause() == ChangeCause.FLANK_SLOT_RELEASED;
			case PACK -> change.cause() == ChangeCause.PACK_FORMED
					|| change.cause() == ChangeCause.PACK_DISSOLVED
					|| change.cause() == ChangeCause.PACK_ALPHA_CHANGED
					|| change.cause() == ChangeCause.PACK_TARGET_ACQUIRED
					|| change.cause() == ChangeCause.PACK_TARGET_CHANGED
					|| change.cause() == ChangeCause.PACK_TARGET_LOST;
			default -> false;
		};
	}

	private void emitChangeDebug(MobBrain brain, ChangeExplanation change) {
		if (brain == null || brain.selfRef == null || brain.profile == null
				|| !shouldEmitChangeDebug(change)) {
			return;
		}
		DebugSink debug = ServerDebugManager.get();
		if (!debug.isEnabled()) {
			return;
		}
		Map<String, String> data = new HashMap<>();
		putChangeEventData(data, change);
		String detail = change.detail() == null || change.detail().isBlank()
				? "" : ": " + change.detail();
		String message = brain.profile.base().id() + " " + change.cause().name() + " ["
				+ change.domain().name().toLowerCase(Locale.ROOT) + "]" + detail;
		debug.emit(new DebugEvent(Math.max(0L, change.tick()), change.domain().name().toLowerCase(Locale.ROOT),
				brain.selfRef, message, data));
	}

	private static void putChangeEventData(Map<String, String> data, ChangeExplanation change) {
		data.put("cause", change.cause().name());
		data.put("domain", change.domain().name());
		data.put("source", change.source().name());
		if (change.detail() != null && !change.detail().isBlank()) {
			data.put("detail", change.detail());
		}
		if (change.comparison().isPresent()) {
			ScoreComparison comparison = change.comparison().get();
			data.put("method", comparison.method().name());
			data.put("chosen", formatScore(comparison.chosenScore()));
			data.put("rival", formatScore(comparison.rivalScore()));
			data.put("required", formatScore(comparison.requiredScore()));
			if (comparison.optionCount() > 0) {
				data.put("options", Integer.toString(comparison.optionCount()));
			}
		}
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

	public Optional<MobWhy> explain(EntityRef entity) {
		if (entity == null) {
			return Optional.empty();
		}
		MobBrain brain = brains.get(entity.id());
		if (brain == null) {
			return Optional.empty();
		}
		return brain.why(Math.max(0L, currentGameTime));
	}

	public Optional<GroupWhy> explainGroup(EntityRef entity) {
		if (entity == null) {
			return Optional.empty();
		}
		long now = Math.max(0L, currentGameTime != 0L ? currentGameTime : level.getGameTime());
		Optional<GroupWhy> snapshot = leaderSystem.explainGroup(entity, now);
		if (snapshot.isPresent()) {
			return snapshot;
		}
		if (brains.containsKey(entity.id())) {
			return Optional.of(GroupWhy.empty(entity, now));
		}
		return Optional.empty();
	}

	public void clear() {
		for (RuntimeExtension extension : root.extensions()) {
			try {
				extension.onShutdown(this);
			} catch (RuntimeException ignored) {
				// Extension cleanup must never break runtime teardown.
			}
		}
		long now = level.getGameTime();
		for (Map.Entry<UUID, MobBrain> entry : brains.entrySet()) {
			Entity entity = loadedEntities.get(entry.getKey());
			defuseSwellOnLifecycle(entity, entry.getValue(), now, "runtime cleared", false);
			if (entity instanceof Mob mob && !mob.isRemoved()) {
				clearModOwnedTarget(mob, entry.getValue());
			}
		}
		for (UUID id : new ArrayList<>(smartDemolitionSwells)) {
			Entity entity = loadedEntities.get(id);
			defuseSwellOnLifecycle(entity, brains.get(id), now, "runtime cleared", false);
		}
		smartDemolitionSwells.clear();
		brains.clear();
		normalQueue.clear();
		emergencyQueue.clear();
		validationQueue.clear();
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

	private record DestinationValidation(UUID uuid, long dueTick) {
		private DestinationValidation {
			if (dueTick < 0) {
				throw new IllegalArgumentException("dueTick must be non-negative");
			}
		}
	}

	private record Scheduled(UUID uuid, long dueTick) {
	}
}
