package dev.zbvirus.smartmobs.mc.combat;

import java.util.EnumSet;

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
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.mc.goals.VanillaGoalGuard;
import dev.zbvirus.smartmobs.mc.pathing.McPathingService;
import dev.zbvirus.smartmobs.runtime.LevelRuntime;
import dev.zbvirus.smartmobs.runtime.MobBrain;
import dev.zbvirus.smartmobs.runtime.PathCachePolicy;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;

/**
 * Priority-1 ranged positioning goal for smart ranged monsters. It only takes over movement
 * when the standoff policy says the shooter is too close/too far, has a melee ally in the
 * shot line, or stands in front of a melee ally. While active its MOVE/LOOK flags suppress
 * vanilla ranged goals so there is never double-firing; when active is false it yields and
 * vanilla ranged attack goals keep their normal shot cadence.
 */
public final class RangedPositionGoal extends Goal {
	private static final int EVAL_INTERVAL_TICKS = 10;
	private static final int DESTINATION_INTERVAL_TICKS = 20;
	private static final int TARGET_REFRESH_TICKS = 20;
	private static final double ARRIVE_DISTANCE = 1.5;
	private static final double MOVE_SPEED = 1.1;

	private final Mob mob;
	private LivingEntity target;
	private Vec3 destination;
	private boolean requestedPath;
	private boolean abort;
	private long lastEvalTick = Long.MIN_VALUE / 4;
	private boolean cachedNeeds;
	private long lastDestinationTick = Long.MIN_VALUE / 4;
	private long lastTargetRefreshTick = Long.MIN_VALUE / 4;
	private boolean protectionCached;
	private boolean protectedCached;
	private long protectionCheckedTick = Long.MIN_VALUE / 4;

	public RangedPositionGoal(Mob mob) {
		this.mob = mob;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		abort = false;
		LevelRuntime lr = levelRuntime();
		if (lr == null || mob.isRemoved() || !mob.isAlive()) {
			return false;
		}
		MobBrain brain = lr.brain(mob.getUUID());
		if (brain == null) {
			return false;
		}
		Intent intent = brain.currentIntent();
		if (intent == null || intent.kind() != IntentKind.ENGAGE) {
			return false;
		}
		ResolvedProfile profile = EntityAdapter.profileOf(mob);
		if (!RangedCombatSafety.isSmartMonsterRanged(profile)) {
			return false;
		}
		SmartMobsConfig config = lr.config();
		if (!config.masterEnabled() || !config.monstersEnabled()) {
			return false;
		}
		RuleSnapshot rules = lr.rules();
		if (rules.peaceful()) {
			return false;
		}
		long now = lr.gameTime();
		if (isProtectedState(profile, now)) {
			return false;
		}
		LivingEntity living = resolveTarget(lr, intent);
		if (living == null) {
			return false;
		}
		if (now < lastEvalTick || now - lastEvalTick >= EVAL_INTERVAL_TICKS) {
			lastEvalTick = now;
			cachedNeeds = RangedPositionDriver.needsReposition(mob, living);
		}
		if (!cachedNeeds) {
			return false;
		}
		EntityRef ref = EntityAdapter.refOf(mob);
		McPathingService pathing = lr.pathing();
		if (!pathing.hasPath(ref) && !pathing.canPlan(ref, now)) {
			return false;
		}
		this.target = living;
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
		if (intent == null || intent.kind() != IntentKind.ENGAGE) {
			return false;
		}
		ResolvedProfile profile = EntityAdapter.profileOf(mob);
		if (!RangedCombatSafety.isSmartMonsterRanged(profile)) {
			return false;
		}
		SmartMobsConfig config = lr.config();
		if (!config.masterEnabled() || !config.monstersEnabled()) {
			return false;
		}
		RuleSnapshot rules = lr.rules();
		if (!RangedCombatSafety.canTargetSmart(mob, target, profile, rules)) {
			return false;
		}
		if (isProtectedState(profile, lr.gameTime())) {
			return false;
		}
		return target != null && target.isAlive() && !target.isRemoved()
				&& target.level() == mob.level();
	}

	@Override
	public void start() {
		abort = false;
		requestedPath = false;
		destination = null;
		lastDestinationTick = Long.MIN_VALUE / 4;
		lastTargetRefreshTick = Long.MIN_VALUE / 4;
		protectionCached = false;
		protectedCached = false;
		protectionCheckedTick = Long.MIN_VALUE / 4;
	}

	@Override
	public void stop() {
		LevelRuntime lr = levelRuntime();
		if (requestedPath && lr != null) {
			lr.pathing().cancelPath(EntityAdapter.refOf(mob));
		}
		requestedPath = false;
		destination = null;
		target = null;
		abort = false;
		cachedNeeds = false;
		lastEvalTick = Long.MIN_VALUE / 4;
		lastDestinationTick = Long.MIN_VALUE / 4;
		lastTargetRefreshTick = Long.MIN_VALUE / 4;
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
		if (lr == null || mob.isRemoved() || !mob.isAlive()) {
			abort = true;
			return;
		}
		MobBrain brain = lr.brain(mob.getUUID());
		Intent intent = brain == null ? null : brain.currentIntent();
		if (intent == null || intent.kind() != IntentKind.ENGAGE) {
			abort = true;
			return;
		}
		LivingEntity liveTarget = resolveTarget(lr, intent);
		if (liveTarget == null) {
			abort = true;
			return;
		}
		long now = lr.gameTime();
		if (target != liveTarget || lastTargetRefreshTick == Long.MIN_VALUE / 4
				|| now < lastTargetRefreshTick || now - lastTargetRefreshTick >= TARGET_REFRESH_TICKS) {
			target = liveTarget;
			lastTargetRefreshTick = now;
		}
		if (now < lastEvalTick || now - lastEvalTick >= EVAL_INTERVAL_TICKS) {
			lastEvalTick = now;
			cachedNeeds = RangedPositionDriver.needsReposition(mob, target);
			if (!cachedNeeds) {
				abort = true;
				return;
			}
		}
		if (destination == null || now < lastDestinationTick
				|| now - lastDestinationTick >= DESTINATION_INTERVAL_TICKS) {
			lastDestinationTick = now;
			Vec3 chosen = RangedPositionDriver.chooseStandoffDestination(mob, target, lr);
			if (chosen == null) {
				abort = true;
				return;
			}
			if (destination == null || destination.distanceSquared(chosen) > 1.0E-4) {
				destination = chosen;
				// Keep any existing path/navigation until a replan is allowed; destination
				// change is handled as a trigger in ensurePath.
			}
		}
		Vec3 mobPos = EntityAdapter.toVec3(mob);
		if (near(destination, mobPos, ARRIVE_DISTANCE)) {
			PathNavigation nav = mob.getNavigation();
			if (nav != null && nav.isDone()) {
				nav.stop();
			}
			if (requestedPath) {
				lr.pathing().cancelPath(EntityAdapter.refOf(mob));
				requestedPath = false;
			}
			destination = null;
			mob.getLookControl().setLookAt(target, 30.0f, 30.0f);
			return;
		}
		if (!ensurePath(lr, now)) {
			return;
		}
		PathNavigation nav = mob.getNavigation();
		if (nav != null) {
			nav.setSpeedModifier(MOVE_SPEED);
		}
		mob.getLookControl().setLookAt(target, 30.0f, 30.0f);
	}

	private boolean ensurePath(LevelRuntime lr, long now) {
		McPathingService pathing = lr.pathing();
		EntityRef ref = EntityAdapter.refOf(mob);
		PathNavigation nav = mob.getNavigation();
		if (nav == null) {
			abort = true;
			return false;
		}
		if (pathing.hasPath(ref)) {
			if (pathing.isDestinationDifferent(ref, destination) && pathing.canPlan(ref, now)) {
				PathStatus status = pathing.requestPath(ref, destination, PathPriority.NORMAL, now);
				if (status == PathStatus.FOUND || status == PathStatus.PARTIAL) {
					requestedPath = true;
				} else if (PathCachePolicy.isTerminalFailure(status)) {
					abort = true;
					return false;
				}
			}
		} else {
			if (!pathing.canPlan(ref, now)) {
				return false;
			}
			PathStatus status = pathing.requestPath(ref, destination, PathPriority.NORMAL, now);
			if (status == PathStatus.FOUND || status == PathStatus.PARTIAL) {
				requestedPath = true;
				return true;
			}
			if (PathCachePolicy.isDeferred(status)) {
				return false;
			}
			abort = true;
			return false;
		}
		if (!pathing.hasPath(ref)) {
			return false;
		}
		Path path = nav.getPath();
		if (path == null || nav.isDone()) {
			if (near(destination, EntityAdapter.toVec3(mob), ARRIVE_DISTANCE)) {
				pathing.cancelPath(ref);
				requestedPath = false;
				nav.stop();
				return false;
			}
			pathing.invalidatePath(ref);
			requestedPath = false;
			if (!pathing.canPlan(ref, now)) {
				return false;
			}
			PathStatus status = pathing.requestPath(ref, destination, PathPriority.NORMAL, now);
			if (status == PathStatus.FOUND || status == PathStatus.PARTIAL) {
				requestedPath = true;
				return true;
			}
			if (PathCachePolicy.isDeferred(status)) {
				return false;
			}
			abort = true;
			return false;
		}
		return true;
	}

	private LivingEntity resolveTarget(LevelRuntime lr, Intent intent) {
		if (intent.target() == null) {
			return null;
		}
		Entity entity = lr.findEntity(intent.target().id());
		if (!(entity instanceof LivingEntity living) || living == mob || !living.isAlive()
				|| living.isRemoved() || living.level() != mob.level()) {
			return null;
		}
		return living;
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

	private static boolean near(Vec3 a, Vec3 b, double tolerance) {
		return a != null && b != null && a.distanceSquared(b) <= tolerance * tolerance;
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
