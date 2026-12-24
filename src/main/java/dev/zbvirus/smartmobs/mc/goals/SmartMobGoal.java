package dev.zbvirus.smartmobs.mc.goals;

import java.util.EnumSet;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.PathPriority;
import dev.zbvirus.smartmobs.core.api.PathStatus;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.mc.pathing.McPathingService;
import dev.zbvirus.smartmobs.mc.sensors.WorldSafety;
import dev.zbvirus.smartmobs.mc.special.CreeperDemolitionDriver;
import dev.zbvirus.smartmobs.mc.special.CreeperDemolitionPolicy;
import dev.zbvirus.smartmobs.runtime.GapLeapPolicy;
import dev.zbvirus.smartmobs.runtime.LevelRuntime;
import dev.zbvirus.smartmobs.runtime.MobBrain;
import dev.zbvirus.smartmobs.runtime.PathCachePolicy;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;

/**
 * Priority-0 smart goal that executes non-IDLE, non-ENGAGE intents using only vanilla
 * movement controls and cached pathing. Protected vanilla states and IDLE/ENGAGE yield all
 * flags so vanilla goals and farms continue normally.
 */
public final class SmartMobGoal extends Goal {
	private static final long ATTACK_COOLDOWN_TICKS = 20L;
	private static final long JUMP_COOLDOWN_TICKS = 12L;
	private static final int OBSTACLE_RECHECK_TICKS = 5;
	private static final int TARGET_DESTINATION_REFRESH_TICKS = 10;
	private static final int STATIC_DESTINATION_REFRESH_TICKS = 20;

	private final Mob mob;
	private IntentKind activeKind;
	private boolean requestedPath;
	private boolean abort;
	private int dodgeTicks;
	private long lastJumpTick = Long.MIN_VALUE / 4;
	private Vec3 cachedObstacle;
	private Vec3 cachedApproach;
	private long nextObstacleCheckTick = Long.MIN_VALUE / 4;
	private boolean demolitionPriming;

	private boolean destinationCacheValid;
	private Vec3 cachedDestination;
	private IntentKind cachedDestinationKind;
	private EntityRef cachedDestinationTarget;
	private Vec3 cachedIntentDestination;
	private long cachedDecisionTick = Long.MIN_VALUE / 4;
	private long cachedDestinationTick = Long.MIN_VALUE / 4;

	private boolean protectionCached;
	private boolean protectedCached;
	private long protectionCheckedTick = Long.MIN_VALUE / 4;

	public SmartMobGoal(Mob mob) {
		this.mob = mob;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
	}

	@Override
	public boolean canUse() {
		LevelRuntime lr = levelRuntime();
		if (lr == null || mob.isRemoved() || !mob.isAlive()) {
			return false;
		}
		MobBrain brain = lr.brain(mob.getUUID());
		if (brain == null) {
			return false;
		}
		Intent intent = brain.currentIntent();
		if (intent == null) {
			return false;
		}
		IntentKind kind = intent.kind();
		if (kind == IntentKind.IDLE || kind == IntentKind.ENGAGE) {
			return false;
		}
		ResolvedProfile profile = brain.profile();
		SmartMobsConfig config = lr.config();
		if (profile == null || profile.tamed() || profile.has(MobCapability.BOSS)) {
			return false;
		}
		if (!categoryEnabled(profile, config)) {
			return false;
		}
		long now = lr.gameTime();
		RuleSnapshot rules = lr.rules();
		if (rules.peaceful() && profile.base().category() == MobCategory.MONSTER) {
			return false;
		}
		if (kind == IntentKind.DEMOLISH && !rules.mobGriefing()) {
			return false;
		}
		if (isProtectedState(profile, now)) {
			return false;
		}
		if (requiresDestination(kind)) {
			Vec3 destination = resolveDestinationCached(brain, intent, lr, now);
			if (destination == null) {
				return false;
			}
			McPathingService pathing = lr.pathing();
			EntityRef ref = EntityAdapter.refOf(mob);
			if (!pathing.hasPath(ref) && !pathing.canPlan(ref, now)) {
				return false;
			}
		}
		return true;
	}

	@Override
	public boolean canContinueToUse() {
		if (abort) {
			return false;
		}
		LevelRuntime lr = levelRuntime();
		if (lr == null || mob.isRemoved() || !mob.isAlive()) {
			return false;
		}
		MobBrain brain = lr.brain(mob.getUUID());
		if (brain == null) {
			return false;
		}
		Intent intent = brain.currentIntent();
		if (intent == null || activeKind == null || intent.kind() != activeKind) {
			return false;
		}
		if (activeKind == IntentKind.IDLE || activeKind == IntentKind.ENGAGE) {
			return false;
		}
		ResolvedProfile profile = brain.profile();
		SmartMobsConfig config = lr.config();
		if (profile == null || profile.tamed() || profile.has(MobCapability.BOSS)) {
			return false;
		}
		if (!categoryEnabled(profile, config)) {
			return false;
		}
		long now = lr.gameTime();
		RuleSnapshot rules = lr.rules();
		if (rules.peaceful() && profile.base().category() == MobCategory.MONSTER) {
			return false;
		}
		if (activeKind == IntentKind.DEMOLISH && !rules.mobGriefing()) {
			return false;
		}
		if (isProtectedState(profile, now)) {
			return false;
		}
		if (requiresDestination(activeKind) && resolveDestinationCached(brain, intent, lr, now) == null) {
			return false;
		}
		return true;
	}

	@Override
	public void start() {
		abort = false;
		dodgeTicks = 0;
		requestedPath = false;
		protectionCached = false;
		destinationCacheValid = false;
		LevelRuntime lr = levelRuntime();
		if (lr == null) {
			abort = true;
			activeKind = null;
			return;
		}
		MobBrain brain = lr.brain(mob.getUUID());
		if (brain == null || brain.currentIntent() == null) {
			abort = true;
			activeKind = null;
			return;
		}
		Intent intent = brain.currentIntent();
		activeKind = intent.kind();
		if (activeKind == IntentKind.WAIT_FOR_BACKUP) {
			Vec3 regroup = regroupDestination(brain, lr);
			if (regroup == null) {
				mob.getNavigation().stop();
			} else {
				requestInitialPath(lr, regroup, activeKind);
			}
			return;
		}
		if (requiresDestination(activeKind)) {
			Vec3 destination = resolveDestinationCached(brain, intent, lr, lr.gameTime());
			if (destination == null) {
				abort = true;
				return;
			}
			requestInitialPath(lr, destination, activeKind);
		}
	}

	@Override
	public void stop() {
		LevelRuntime lr = levelRuntime();
		if (requestedPath && lr != null) {
			McPathingService pathing = lr.pathing();
			EntityRef ref = EntityAdapter.refOf(mob);
			pathing.cancelPath(ref);
		}
		clearCreeperDemolitionState(lr, true);
		requestedPath = false;
		abort = false;
		activeKind = null;
		demolitionPriming = false;
		cachedObstacle = null;
		cachedApproach = null;
		nextObstacleCheckTick = Long.MIN_VALUE / 4;
		destinationCacheValid = false;
		cachedDestination = null;
		cachedDestinationKind = null;
		cachedDestinationTarget = null;
		cachedIntentDestination = null;
		cachedDecisionTick = Long.MIN_VALUE / 4;
		cachedDestinationTick = Long.MIN_VALUE / 4;
		protectionCached = false;
		protectedCached = false;
		protectionCheckedTick = Long.MIN_VALUE / 4;
	}

	@Override
	public void tick() {
		if (abort) {
			return;
		}
		LevelRuntime lr = levelRuntime();
		if (lr == null || apiAbort()) {
			abort = true;
			return;
		}
		MobBrain brain = lr.brain(mob.getUUID());
		if (brain == null || brain.currentIntent() == null) {
			abort = true;
			return;
		}
		Intent intent = brain.currentIntent();
		ResolvedProfile profile = brain.profile();
		long now = lr.gameTime();
		Vec3 destination = null;

		if (activeKind == IntentKind.WAIT_FOR_BACKUP) {
			destination = regroupDestination(brain, lr);
			if (destination == null) {
				if (requestedPath) {
					lr.pathing().cancelPath(EntityAdapter.refOf(mob));
					requestedPath = false;
				}
				mob.getNavigation().stop();
			} else {
				moveToward(lr, brain, intent, destination, profile, now);
			}
		} else if (requiresDestination(activeKind)) {
			destination = resolveDestinationCached(brain, intent, lr, now);
			if (destination != null) {
				if (activeKind == IntentKind.DEMOLISH && mob instanceof Creeper creeper) {
					tickDemolition(lr, brain, intent, profile, creeper, destination, now);
				} else {
					moveToward(lr, brain, intent, destination, profile, now);
				}
			} else if (activeKind == IntentKind.DEMOLISH) {
				clearCreeperDemolitionState(lr, true);
				abort = true;
				return;
			} else if (activeKind == IntentKind.DODGE) {
				dodge(now);
			} else {
				abort = true;
				return;
			}
		} else if (activeKind == IntentKind.DODGE) {
			destination = resolveDestinationCached(brain, intent, lr, now);
			if (destination != null) {
				moveToward(lr, brain, intent, destination, profile, now);
			} else {
				dodge(now);
			}
		}

		if (abort) {
			return;
		}
		updateLook(lr, intent, destination);
		tryMeleeAttack(lr, brain, intent, profile, now);
	}

	private boolean apiAbort() {
		return mob.isRemoved() || !mob.isAlive();
	}

	private void moveToward(LevelRuntime lr, MobBrain brain, Intent intent, Vec3 destination,
			ResolvedProfile profile, long now) {
		McPathingService pathing = lr.pathing();
		EntityRef ref = EntityAdapter.refOf(mob);
		PathNavigation nav = mob.getNavigation();
		if (nav == null) {
			abort = true;
			return;
		}
		if (pathing.hasPath(ref)) {
			if (pathing.isDestinationDifferent(ref, destination) && pathing.canPlan(ref, now)) {
				// Destination change is only a replan trigger: keep the existing path and
				// navigation alive until a replan is actually allowed and succeeds.
				PathStatus status = pathing.requestPath(ref, destination, priorityFor(activeKind), now);
				handleReplanStatus(status);
				if (abort) {
					return;
				}
			}
		} else {
			if (!pathing.canPlan(ref, now)) {
				// Cooldown/backoff: wait without dropping the goal or path state.
				return;
			}
			PathStatus status = pathing.requestPath(ref, destination, priorityFor(activeKind), now);
			handleReplanStatus(status);
			if (abort) {
				return;
			}
		}
		if (!pathing.hasPath(ref)) {
			// Deferred/pending request: keep waiting; do not abort the goal.
			return;
		}
		Path path = nav.getPath();
		if (path == null || nav.isDone()) {
			if (near(destination, EntityAdapter.toVec3(mob), 1.5)) {
				pathing.cancelPath(ref);
				requestedPath = false;
				nav.stop();
				return;
			}
			pathing.invalidatePath(ref);
			requestedPath = false;
			if (!pathing.canPlan(ref, now)) {
				return;
			}
			PathStatus status = pathing.requestPath(ref, destination, priorityFor(activeKind), now);
			handleReplanStatus(status);
			return;
		}
		double speed = intent.speed() > 0.0 ? intent.speed() : 1.0;
		nav.setSpeedModifier(speed);
		tryGapLeap(profile, nav, now, lr);
	}

	private void handleReplanStatus(PathStatus status) {
		if (status == PathStatus.FOUND || status == PathStatus.PARTIAL) {
			requestedPath = true;
			return;
		}
		if (PathCachePolicy.isTerminalFailure(status)) {
			abort = true;
		}
		// PENDING/STALE: deferred; wait and keep existing path/navigation.
	}

	private void requestInitialPath(LevelRuntime lr, Vec3 destination, IntentKind kind) {
		McPathingService pathing = lr.pathing();
		EntityRef ref = EntityAdapter.refOf(mob);
		long now = lr.gameTime();
		if (!pathing.canPlan(ref, now)) {
			return;
		}
		PathStatus status = pathing.requestPath(ref, destination, priorityFor(kind), now);
		handleReplanStatus(status);
	}

	private void tryGapLeap(ResolvedProfile profile, PathNavigation nav, long now, LevelRuntime lr) {
		if (!profile.has(MobCapability.GAP_LEAP) || !mob.onGround() || now - lastJumpTick < JUMP_COOLDOWN_TICKS) {
			return;
		}
		Path path = nav.getPath();
		if (path == null) {
			return;
		}
		BlockPos next = path.getNextNodePos();
		if (next == null) {
			return;
		}
		if (!(mob.level() instanceof ServerLevel level)) {
			return;
		}
		double mobY = mob.getY();
		int feetY = (int) Math.floor(mobY);
		double mobHeight = mob.getBbHeight();
		double mobWidth = mob.getBbWidth();
		if (next.getY() > mobY + 0.5 && next.getY() <= feetY + 1.0) {
			// Existing step-up jump.
			if (WorldSafety.isSafeStandable(level, next.getX(), next.getY(), next.getZ(), mobHeight,
					mobWidth)) {
				mob.getJumpControl().jump();
				lastJumpTick = now;
			}
			return;
		}
		if (next.getY() != feetY) {
			return;
		}
		GapLeapPolicy.Grid grid = new GapLeapPolicy.Grid() {
			@Override
			public boolean safeLanding(GapLeapPolicy.Cell cell) {
				return WorldSafety.isSafeStandable(level, cell.x(), cell.y(), cell.z(), mobHeight,
						mobWidth);
			}

			@Override
			public boolean openGapCell(GapLeapPolicy.Cell cell) {
				return WorldSafety.isOpenGapCell(level, cell.x(), cell.y(), cell.z(), mobHeight,
						mobWidth);
			}

			@Override
			public boolean sweptCellClear(GapLeapPolicy.Cell cell) {
				return WorldSafety.isBodyClear(level, cell.x(), cell.y(), cell.z(), mobHeight,
						mobWidth);
			}
		};
		Optional<GapLeapPolicy.LeapPlan> plan = GapLeapPolicy.plan(mob.getX(), mob.getY(), mob.getZ(),
				next.getX(), next.getY(), next.getZ(), GapLeapPolicy.DEFAULT_MAX_GAP_BLOCKS, grid);
		if (plan.isPresent()) {
			mob.getJumpControl().jump();
			lastJumpTick = now;
		}
	}

	private void dodge(long now) {
		dodgeTicks++;
		int side = ((dodgeTicks / 8) % 2 == 0) ? 1 : -1;
		mob.getMoveControl().strafe(0.0f, side * 0.8f);
		if (mob.onGround() && now - lastJumpTick >= JUMP_COOLDOWN_TICKS * 2) {
			mob.getJumpControl().jump();
			lastJumpTick = now;
		}
	}

	private void updateLook(LevelRuntime lr, Intent intent, Vec3 destination) {
		EntityRef targetRef = intent.target();
		if (targetRef != null) {
			Entity target = lr.findEntity(targetRef.id());
			if (target instanceof LivingEntity living && living.isAlive() && !living.isRemoved()) {
				mob.getLookControl().setLookAt(living, 30.0f, 30.0f);
				return;
			}
			MobBrain brain = lr.brain(mob.getUUID());
			if (brain != null && brain.lastTargetPos() != null
					&& brain.targetRef() != null && brain.targetRef().id().equals(targetRef.id())) {
				Vec3 pos = brain.lastTargetPos();
				mob.getLookControl().setLookAt(pos.x(), pos.y() + 1.2, pos.z());
				return;
			}
		}
		if (destination != null) {
			mob.getLookControl().setLookAt(destination.x(), destination.y() + 1.2, destination.z());
		} else if (activeKind == IntentKind.WAIT_FOR_BACKUP) {
			MobBrain brain = lr.brain(mob.getUUID());
			if (brain != null && brain.lastLeader().isPresent()) {
				Entity leader = lr.findEntity(brain.lastLeader().get().id());
				if (leader != null) {
					Vec3 pos = EntityAdapter.toVec3(leader);
					mob.getLookControl().setLookAt(pos.x(), pos.y() + 1.5, pos.z());
				}
			}
		}
	}

	private void tryMeleeAttack(LevelRuntime lr, MobBrain brain, Intent intent, ResolvedProfile profile,
			long now) {
		if (!shouldMeleeAttack(activeKind) || !profile.has(MobCapability.MELEE)) {
			return;
		}
		if (intent.target() == null || now - brain.lastAttackTick() < ATTACK_COOLDOWN_TICKS) {
			return;
		}
		Entity targetEntity = lr.findEntity(intent.target().id());
		if (!(targetEntity instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()) {
			return;
		}
		if (living.level() != mob.level()) {
			return;
		}
		ResolvedProfile targetProfile = EntityAdapter.profileOf(living);
		RuleSnapshot rules = lr.rules();
		EntityRef selfRef = EntityAdapter.refOf(mob);
		if (!ProtectionPolicy.canTarget(selfRef, profile, intent.target(), targetProfile, rules)) {
			return;
		}
		double reach = 1.0 + mob.getBbWidth() + living.getBbWidth();
		if (mob.distanceToSqr(living) > reach * reach) {
			return;
		}
		if (!mob.canAttack(living)) {
			return;
		}
		if (!(mob.level() instanceof ServerLevel level)) {
			return;
		}
		mob.doHurtTarget(level, living);
		brain.markAttack(now);
	}

	private static boolean shouldMeleeAttack(IntentKind kind) {
		return kind == IntentKind.PACK_HUNT || kind == IntentKind.FLANK
				|| kind == IntentKind.PROTECT_YOUNG;
	}

	private Vec3 regroupDestination(MobBrain brain, LevelRuntime lr) {
		if (brain.lastLeader().isEmpty()) {
			return null;
		}
		Entity leader = lr.findEntity(brain.lastLeader().get().id());
		if (leader == null || !leader.isAlive() || leader.isRemoved()) {
			return null;
		}
		Vec3 leaderPos = EntityAdapter.toVec3(leader);
		if (EntityAdapter.toVec3(mob).distanceSquared(leaderPos) <= 64.0) {
			return null;
		}
		return leaderPos;
	}

	private Vec3 resolveDestinationCached(MobBrain brain, Intent intent, LevelRuntime lr, long now) {
		IntentKind kind = intent.kind();
		IntentKind cachedKind = cachedDestinationKind;
		boolean intentChanged = !destinationCacheValid || cachedKind != kind
				|| !sameTarget(cachedDestinationTarget, intent.target())
				|| !sameVec(cachedIntentDestination, intent.destination());
		boolean decisionUpdated = cachedDecisionTick != brain.lastDecisionTick();
		long refreshTicks = refreshInterval(kind);
		boolean periodicDue = !destinationCacheValid || now < cachedDestinationTick
				|| now - cachedDestinationTick >= refreshTicks;
		if (intentChanged || decisionUpdated || periodicDue) {
			cachedDestination = computeDestination(brain, intent, lr, now);
			cachedDestinationKind = kind;
			cachedDestinationTarget = intent.target();
			cachedIntentDestination = intent.destination();
			cachedDecisionTick = brain.lastDecisionTick();
			cachedDestinationTick = now;
			destinationCacheValid = true;
		}
		return cachedDestination;
	}

	private static long refreshInterval(IntentKind kind) {
		if (kind == IntentKind.DEMOLISH) {
			return OBSTACLE_RECHECK_TICKS;
		}
		if (kind == IntentKind.INVESTIGATE || kind == IntentKind.PACK_HUNT
				|| kind == IntentKind.PROTECT_YOUNG || kind == IntentKind.FLANK) {
			return TARGET_DESTINATION_REFRESH_TICKS;
		}
		return STATIC_DESTINATION_REFRESH_TICKS;
	}

	private static boolean sameTarget(EntityRef a, EntityRef b) {
		return a == null ? b == null : a.equals(b);
	}

	private static boolean sameVec(Vec3 a, Vec3 b) {
		if (a == null || b == null) {
			return a == b;
		}
		return a.distanceSquared(b) <= 1.0e-6;
	}

	private Vec3 computeDestination(MobBrain brain, Intent intent, LevelRuntime lr, long now) {
		IntentKind kind = intent.kind();
		if (kind == IntentKind.DEMOLISH) {
			return demolishDestination(brain, intent, lr, now);
		}
		if (intent.destination() != null) {
			return intent.destination();
		}
		if (kind == IntentKind.DODGE || kind == IntentKind.WAIT_FOR_BACKUP
				|| kind == IntentKind.IDLE || kind == IntentKind.ENGAGE) {
			return null;
		}
		if (kind == IntentKind.INVESTIGATE || kind == IntentKind.PACK_HUNT
				|| kind == IntentKind.PROTECT_YOUNG || kind == IntentKind.FLANK) {
			if (intent.target() != null) {
				Entity target = lr.findEntity(intent.target().id());
				if (target instanceof LivingEntity living && living.isAlive() && !living.isRemoved()) {
					return EntityAdapter.toVec3(living);
				}
				if (brain.targetRef() != null && brain.targetRef().id().equals(intent.target().id())
						&& brain.lastTargetPos() != null) {
					return brain.lastTargetPos();
				}
			}
		}
		return null;
	}

	/**
	 * S6 leader-commanded creeper demolition: finds a bounded blocking obstacle and returns
	 * a safe approach point. Returns null when gamerule/leader/target/obstacle prerequisites
	 * fail so the goal yields and never swells at nothing.
	 */
	private Vec3 demolishDestination(MobBrain brain, Intent intent, LevelRuntime lr, long now) {
		if (!(mob instanceof Creeper creeper) || !(mob.level() instanceof ServerLevel level)) {
			return null;
		}
		ResolvedProfile profile = brain.profile();
		RuleSnapshot rules = lr.rules();
		if (profile == null || !rules.mobGriefing() || !profile.has(MobCapability.CREEPER_DEMOLITION)
				|| profile.tamed() || profile.neutral()) {
			return null;
		}
		if (intent.target() == null || brain.lastLeader().isEmpty()) {
			return null;
		}
		EntityRef selfRef = EntityAdapter.refOf(mob);
		if (brain.lastLeader().get().id().equals(selfRef.id())) {
			return null;
		}
		Vec3 targetPos = resolveTargetPos(brain, intent, lr);
		if (targetPos == null) {
			return null;
		}
		if (now >= nextObstacleCheckTick) {
			nextObstacleCheckTick = now + OBSTACLE_RECHECK_TICKS;
			var obstacle = CreeperDemolitionDriver.findObstacle(level, creeper, targetPos,
					(int) CreeperDemolitionPolicy.DEFAULT_MAX_SEARCH_DISTANCE);
			if (obstacle.isEmpty()) {
				cachedObstacle = null;
				cachedApproach = null;
			} else {
				cachedObstacle = obstacle.get();
				cachedApproach = CreeperDemolitionDriver.approachPoint(level, EntityAdapter.toVec3(creeper),
						cachedObstacle, creeper.getBbHeight(), creeper.getBbWidth());
			}
		}
		if (cachedObstacle == null || cachedApproach == null) {
			brain.setDemolitionSafe(false);
			return null;
		}
		boolean allowed = CreeperDemolitionDriver.isExecutionAllowed(brain, profile, rules, true, true);
		brain.setDemolitionSafe(allowed);
		if (!allowed) {
			return null;
		}
		return cachedApproach;
	}

	private Vec3 resolveTargetPos(MobBrain brain, Intent intent, LevelRuntime lr) {
		if (intent.target() == null) {
			return null;
		}
		Entity target = lr.findEntity(intent.target().id());
		if (target instanceof LivingEntity living && living.isAlive() && !living.isRemoved()) {
			return EntityAdapter.toVec3(living);
		}
		if (brain.targetRef() != null && brain.targetRef().id().equals(intent.target().id())
				&& brain.lastTargetPos() != null) {
			return brain.lastTargetPos();
		}
		return null;
	}

	private void tickDemolition(LevelRuntime lr, MobBrain brain, Intent intent, ResolvedProfile profile,
			Creeper creeper, Vec3 approach, long now) {
		RuleSnapshot rules = lr.rules();
		if (cachedObstacle == null || profile == null || !rules.mobGriefing()
				|| !CreeperDemolitionDriver.isExecutionAllowed(brain, profile, rules, true, true)
				|| isProtectedState(profile, now)) {
			clearCreeperDemolitionState(lr, true);
			abort = true;
			return;
		}
		Vec3 creeperPos = EntityAdapter.toVec3(creeper);
		if (CreeperDemolitionPolicy.withinPrimeRange(creeperPos, cachedObstacle,
				CreeperDemolitionPolicy.PRIME_RANGE)) {
			if (requestedPath) {
				lr.pathing().cancelPath(EntityAdapter.refOf(creeper));
				requestedPath = false;
			}
			PathNavigation nav = creeper.getNavigation();
			if (nav != null) {
				nav.stop();
			}
			creeper.setSwellDir(1);
			demolitionPriming = true;
			brain.setDemolitionPriming(true);
			brain.setDemolitionSafe(true);
			brain.setDemolitionObstacle(cachedObstacle);
			brain.setDemolitionApproach(cachedApproach);
		} else {
			if (demolitionPriming) {
				creeper.setSwellDir(-1);
				demolitionPriming = false;
			}
			brain.setDemolitionPriming(false);
			brain.setDemolitionSafe(false);
			brain.setDemolitionObstacle(null);
			brain.setDemolitionApproach(null);
			moveToward(lr, brain, intent, approach, profile, now);
		}
	}

	private void clearCreeperDemolitionState(LevelRuntime lr, boolean defuse) {
		MobBrain brain = lr == null ? null : lr.brain(mob.getUUID());
		boolean smartPriming = activeKind == IntentKind.DEMOLISH || demolitionPriming
				|| (brain != null && brain.isDemolitionPriming());
		if (mob instanceof Creeper creeper && !mob.isRemoved() && defuse && smartPriming) {
			creeper.setSwellDir(-1);
		}
		demolitionPriming = false;
		if (brain != null) {
			brain.setDemolitionPriming(false);
			brain.setDemolitionSafe(false);
			brain.setDemolitionObstacle(null);
			brain.setDemolitionApproach(null);
		}
	}

	private static boolean requiresDestination(IntentKind kind) {
		return switch (kind) {
			case FLEE, HIDE, RETREAT, SEEK_SHADE, INVESTIGATE, SEEK_GOLEM, PROTECT_YOUNG,
					KITE, SEEK_COVER, FLANK, PACK_HUNT, DEMOLISH -> true;
			case WAIT_FOR_BACKUP, DODGE, IDLE, ENGAGE -> false;
		};
	}

	private PathPriority priorityFor(IntentKind kind) {
		return switch (kind) {
			case FLEE, HIDE, RETREAT, SEEK_SHADE, PROTECT_YOUNG -> PathPriority.CRITICAL;
			case DODGE, KITE, SEEK_COVER -> PathPriority.HIGH;
			default -> PathPriority.NORMAL;
		};
	}

	private boolean isProtectedState(ResolvedProfile profile, long now) {
		if (profile == null) {
			return true;
		}
		if (protectionCached && now >= protectionCheckedTick
				&& now - protectionCheckedTick < VanillaGoalGuard.CACHE_TICKS) {
			return protectedCached;
		}
		protectedCached = VanillaGoalGuard.computeProtected(mob, profile);
		protectionCached = true;
		protectionCheckedTick = now;
		return protectedCached;
	}

	private static boolean categoryEnabled(ResolvedProfile profile, SmartMobsConfig config) {
		if (!config.masterEnabled()) {
			return false;
		}
		return profile.base().category() == MobCategory.ANIMAL ? config.animalsEnabled() : config.monstersEnabled();
	}

	private static boolean near(Vec3 a, Vec3 b, double tolerance) {
		return a.distanceSquared(b) <= tolerance * tolerance;
	}

	private LevelRuntime levelRuntime() {
		if (!(mob.level() instanceof ServerLevel level)) {
			return null;
		}
		SmartMobsRuntime runtime = SmartMobsRuntime.getInstanceIfInitialized();
		if (runtime == null || !runtime.isActive()) {
			return null;
		}
		return runtime.levelRuntimeIfPresent(level);
	}
}
