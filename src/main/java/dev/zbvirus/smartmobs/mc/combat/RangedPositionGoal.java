package dev.zbvirus.smartmobs.mc.combat;

import java.util.EnumSet;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.PathPriority;
import dev.zbvirus.smartmobs.core.api.PathStatus;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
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
 * Priority-1 ranged positioning goal for smart ranged monsters. Movement flags are held only
 * while actively repositioning; once the releasable standoff band and clear shot hold, the
 * goal yields MOVE/LOOK so vanilla ranged goals can fire during the persisted release dwell.
 */
public final class RangedPositionGoal extends Goal {
	private static final double ARRIVE_DISTANCE = RangedStandoffPolicy.NEAR_DESTINATION_DISTANCE;
	private static final double MOVE_SPEED = 1.1;

	private final Mob mob;
	private LivingEntity target;
	private Vec3 destination;
	private boolean requestedPath;
	private boolean pathOwned;
	private boolean abort;
	private boolean yieldingForRelease;
	private long lastDestinationTick = RangedStandoffPolicy.NO_TICK;
	private long lastTargetRefreshTick = RangedStandoffPolicy.NO_TICK;
	private long nearDestinationStartTick = RangedStandoffPolicy.NO_TICK;
	private boolean repositioning;
	private boolean episodeActive;
	private boolean protectionCached;
	private boolean protectedCached;
	private long protectionCheckedTick = RangedStandoffPolicy.NO_TICK;
	private long lastEvaluationTick = RangedStandoffPolicy.NO_TICK;
	private UUID lastEvaluationTargetId;
	private RangedStandoffPolicy.Evaluation lastEvaluation;
	private final RangedStandoffPolicy.EvaluationCache idleEvaluationCache =
			new RangedStandoffPolicy.EvaluationCache();
	private long lastNullDestinationFailureTick = RangedStandoffPolicy.NO_TICK;

	public RangedPositionGoal(Mob mob) {
		this.mob = mob;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		abort = false;
		yieldingForRelease = false;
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
			clearDwellAndEndEpisode(brain, lr, "intent left engage during ranged repositioning");
			return false;
		}
		ResolvedProfile profile = EntityAdapter.profileOf(mob);
		if (!RangedCombatSafety.isSmartMonsterRanged(profile)) {
			clearDwellAndEndEpisode(brain, lr, "profile no longer ranged monster");
			return false;
		}
		SmartMobsConfig config = lr.config();
		if (!config.masterEnabled() || !config.monstersEnabled()) {
			clearDwellAndEndEpisode(brain, lr, "monster config disabled");
			return false;
		}
		RuleSnapshot rules = lr.rules();
		if (rules.peaceful()) {
			clearDwellAndEndEpisode(brain, lr, "rules became peaceful");
			return false;
		}
		long now = lr.gameTime();
		if (isProtectedState(profile, now)) {
			clearDwellAndEndEpisode(brain, lr, "protected state ended repositioning");
			return false;
		}
		LivingEntity living = resolveTarget(lr, intent);
		if (living == null) {
			clearDwellAndEndEpisode(brain, lr, "ranged target unavailable");
			return false;
		}
		if (!RangedCombatSafety.canTargetSmart(mob, living, profile, rules,
				isDirectAttacker(lr, brain, living, now))) {
			clearDwellAndEndEpisode(brain, lr, "ranged target no longer legal");
			return false;
		}

		// Monitor a persisted release dwell outside the active goal. Cheap distance is checked
		// every tick; the expensive LOS/ally check also runs every tick while inside the release
		// band so sub-interval failures reset the dwell and it never advances unobserved.
		if (brain.rangedReleaseDwellStartTick() != RangedStandoffPolicy.NO_TICK) {
			UUID dwellTarget = brain.rangedReleaseDwellTargetId();
			if (intent.target() != null && dwellTarget != null
					&& !dwellTarget.equals(intent.target().id())) {
				clearDwellAndEndEpisode(brain, lr, "release dwell target changed");
			} else {
				double distance = horizontalDistanceTo(living);
				boolean release = false;
				if (RangedStandoffPolicy.isReleaseBandDistance(distance)) {
					RangedStandoffPolicy.Evaluation eval = evaluateNow(living, now);
					release = eval != null && RangedStandoffPolicy.releasesReposition(
							eval.horizontalDistance(), eval.shotLineBlocked(), eval.allyBlocking());
				}
				if (release) {
					long updated = brain.updateRangedReleaseDwell(true, now);
					brain.setRangedReleaseDwellTargetId(
							intent.target() != null ? intent.target().id() : null);
					if (RangedStandoffPolicy.releaseDwellElapsed(updated, now,
							RangedStandoffPolicy.RANGED_RELEASE_DWELL_TICKS)) {
						completeReleaseDwell(brain, now);
					}
					return false;
				}
				brain.updateRangedReleaseDwell(false, now);
				recordEpisodeRelease(brain, now, "release dwell broken");
			}
		}

		if (!RangedStandoffPolicy.destinationRetryAllowed(lastNullDestinationFailureTick, now)) {
			return false;
		}
		// Idle enter decision is throttled and target-keyed: the expensive LOS/ally evaluation
		// runs at most once per evaluation interval, not every tick for every engaged mob.
		RangedStandoffPolicy.Evaluation evaluation = idleEvaluationCache.get(living.getUUID(), now,
				RangedStandoffPolicy.EVALUATION_INTERVAL_TICKS, () -> evaluateNow(living, now));
		boolean needs = evaluation != null
				&& (RangedStandoffPolicy.enterReposition(evaluation.horizontalDistance(),
						evaluation.shotLineBlocked(), evaluation.allyBlocking(),
						RangedPositionDriver.FAR_LIMIT)
						|| RangedStandoffPolicy.inDeadZone(evaluation.horizontalDistance()));
		if (!needs) {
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
		if (abort || yieldingForRelease) {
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
		long now = lr.gameTime();
		if (!RangedCombatSafety.canTargetSmart(mob, target, profile, rules,
				isDirectAttacker(lr, brain, target, now))) {
			return false;
		}
		if (isProtectedState(profile, now)) {
			return false;
		}
		if (target == null || !target.isAlive() || target.isRemoved() || target.level() != mob.level()) {
			return false;
		}
		return updateActiveStandoff(lr, brain, now);
	}

	@Override
	public void start() {
		abort = false;
		yieldingForRelease = false;
		requestedPath = false;
		pathOwned = false;
		destination = null;
		lastDestinationTick = RangedStandoffPolicy.NO_TICK;
		lastTargetRefreshTick = RangedStandoffPolicy.NO_TICK;
		nearDestinationStartTick = RangedStandoffPolicy.NO_TICK;
		repositioning = true;
		episodeActive = false;
		protectionCached = false;
		protectedCached = false;
		protectionCheckedTick = RangedStandoffPolicy.NO_TICK;
		lastEvaluationTick = RangedStandoffPolicy.NO_TICK;
		lastEvaluationTargetId = null;
		lastEvaluation = null;
		idleEvaluationCache.reset();
		LevelRuntime lr = levelRuntime();
		MobBrain brain = lr == null ? null : lr.brain(mob.getUUID());
		if (brain != null) {
			brain.clearRangedReleaseDwell();
		}
	}

	@Override
	public void stop() {
		LevelRuntime lr = levelRuntime();
		MobBrain brain = lr == null ? null : lr.brain(mob.getUUID());
		long now = lr != null ? lr.gameTime() : 0L;
		boolean releaseYield = yieldingForRelease;
		cancelOwnedPath(lr, true);
		if (!releaseYield && brain != null) {
			// Target/intent/protection/hard-invalid abort: clear transient dwell state. A
			// graceful yield for release leaves the brain-owned dwell monitored by canUse().
			brain.clearRangedReleaseDwell();
		}
		if (episodeActive && !(releaseYield && brain != null)) {
			// Aborted/cleared episode: record the end transition once. A graceful yield keeps
			// the episode open so completeReleaseDwell records the release exactly once.
			recordEpisodeRelease(brain, now, "ranged repositioning stopped");
		}
		requestedPath = false;
		pathOwned = false;
		destination = null;
		target = null;
		abort = false;
		yieldingForRelease = false;
		repositioning = false;
		lastDestinationTick = RangedStandoffPolicy.NO_TICK;
		lastTargetRefreshTick = RangedStandoffPolicy.NO_TICK;
		nearDestinationStartTick = RangedStandoffPolicy.NO_TICK;
		protectionCached = false;
		protectedCached = false;
		protectionCheckedTick = RangedStandoffPolicy.NO_TICK;
		lastEvaluationTick = RangedStandoffPolicy.NO_TICK;
		lastEvaluationTargetId = null;
		lastEvaluation = null;
		idleEvaluationCache.reset();
	}

	@Override
	public void tick() {
		if (abort || yieldingForRelease) {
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
		if (target != liveTarget || lastTargetRefreshTick == RangedStandoffPolicy.NO_TICK
				|| now < lastTargetRefreshTick
				|| now - lastTargetRefreshTick >= RangedStandoffPolicy.EVALUATION_INTERVAL_TICKS * 2L) {
			target = liveTarget;
			lastTargetRefreshTick = now;
		}
		if (!updateActiveStandoff(lr, brain, now)) {
			return;
		}
		if (destination == null) {
			lastDestinationTick = now;
			Vec3 chosen = RangedPositionDriver.chooseStandoffDestination(mob, target, lr);
			if (chosen == null) {
				abortNullDestination(lr, brain, now);
				abort = true;
				return;
			}
			destination = chosen;
			beginEpisodeIfNeeded(brain, now);
		} else if (now < lastDestinationTick
				|| now - lastDestinationTick >= RangedStandoffPolicy.DESTINATION_VALIDATION_INTERVAL_TICKS) {
			lastDestinationTick = now;
			if (RangedPositionDriver.isDestinationHardInvalid(mob, target, destination)) {
				Vec3 chosen = RangedPositionDriver.chooseStandoffDestination(mob, target, lr);
				if (chosen != null) {
					destination = chosen;
				} else {
					abortNullDestination(lr, brain, now);
					abort = true;
					return;
				}
			} else if (!RangedPositionDriver.isStandoffDestinationValid(mob, target, destination, lr)) {
				// Safe destination in the release band with transient LOS/ally/score failure:
				// preserve the existing destination and path instead of churning destinations.
			}
		}
		Vec3 mobPos = EntityAdapter.toVec3(mob);
		if (near(destination, mobPos, ARRIVE_DISTANCE)) {
			double targetDistance = horizontalDistanceTo(target);
			if (RangedStandoffPolicy.isReleaseBandDistance(targetDistance)) {
				RangedStandoffPolicy.Evaluation evaluation = evaluateNow(target, now);
				if (evaluation != null && RangedStandoffPolicy.releasesReposition(
						evaluation.horizontalDistance(), evaluation.shotLineBlocked(),
						evaluation.allyBlocking())) {
					nearDestinationStartTick = RangedStandoffPolicy.NO_TICK;
					brain.updateRangedReleaseDwell(true, now);
					brain.setRangedReleaseDwellTargetId(target.getUUID());
					yieldForRelease(lr, brain, now);
					mob.getLookControl().setLookAt(target, 30.0f, 30.0f);
					return;
				}
			}
			// Never early-return holding flags in the dead zone or while the shot is blocked:
			// re-target/move into the release band or end the bounded episode.
			nearDestinationStartTick = RangedStandoffPolicy.updateNearDestinationStreak(
					nearDestinationStartTick, true, now);
			if (RangedStandoffPolicy.nearDestinationAbortElapsed(nearDestinationStartTick, now,
					RangedStandoffPolicy.NEAR_DESTINATION_ABORT_TICKS)) {
				finishEpisode(lr, brain, now, true);
				abort = true;
				return;
			}
			lastDestinationTick = now;
			Vec3 chosen = RangedPositionDriver.chooseStandoffDestination(mob, target, lr);
			if (chosen == null) {
				abortNullDestination(lr, brain, now);
				abort = true;
				return;
			}
			destination = chosen;
		} else {
			nearDestinationStartTick = RangedStandoffPolicy.NO_TICK;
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

	private boolean updateActiveStandoff(LevelRuntime lr, MobBrain brain, long now) {
		if (!repositioning || target == null) {
			return repositioning;
		}
		// Cheap distance check every tick: outside the release band the dwell resets without
		// an expensive LOS/ally query, and active movement continues toward the release band.
		double distance = horizontalDistanceTo(target);
		if (!RangedStandoffPolicy.isReleaseBandDistance(distance)) {
			brain.updateRangedReleaseDwell(false, now);
			return true;
		}
		RangedStandoffPolicy.Evaluation evaluation = evaluateNow(target, now);
		if (evaluation == null) {
			brain.updateRangedReleaseDwell(false, now);
			return true;
		}
		boolean release = RangedStandoffPolicy.releasesReposition(evaluation.horizontalDistance(),
				evaluation.shotLineBlocked(), evaluation.allyBlocking());
		brain.updateRangedReleaseDwell(release, now);
		if (release) {
			brain.setRangedReleaseDwellTargetId(target.getUUID());
			yieldForRelease(lr, brain, now);
			return false;
		}
		return true;
	}

	private void yieldForRelease(LevelRuntime lr, MobBrain brain, long now) {
		// Safe release may stop movement and yields MOVE/LOOK so vanilla ranged goals fire.
		cancelOwnedPath(lr, true);
		yieldingForRelease = true;
		repositioning = false;
		nearDestinationStartTick = RangedStandoffPolicy.NO_TICK;
	}

	private void finishEpisode(LevelRuntime lr, MobBrain brain, long now, boolean cancelPath) {
		cancelOwnedPath(lr, cancelPath);
		if (brain != null) {
			brain.clearRangedReleaseDwell();
		}
		destination = null;
		repositioning = false;
		nearDestinationStartTick = RangedStandoffPolicy.NO_TICK;
		recordEpisodeRelease(brain, now, "ranged repositioning episode ended");
	}

	private void abortNullDestination(LevelRuntime lr, MobBrain brain, long now) {
		finishEpisode(lr, brain, now, true);
		lastNullDestinationFailureTick = now;
	}

	private void beginEpisodeIfNeeded(MobBrain brain, long now) {
		if (!episodeActive) {
			episodeActive = recordRangedStartOnce(brain, now, episodeActive,
					"ranged standoff repositioning started");
		}
	}

	private void completeReleaseDwell(MobBrain brain, long now) {
		if (brain != null) {
			brain.clearRangedReleaseDwell();
		}
		episodeActive = recordReleaseEndOnce(brain, now, episodeActive,
				"standoff band and clear shot persisted "
						+ RangedStandoffPolicy.RANGED_RELEASE_DWELL_TICKS + " ticks");
	}

	private void clearDwellAndEndEpisode(MobBrain brain, LevelRuntime lr, String detail) {
		if (brain == null) {
			return;
		}
		brain.clearRangedReleaseDwell();
		nearDestinationStartTick = RangedStandoffPolicy.NO_TICK;
		recordEpisodeRelease(brain, lr != null ? lr.gameTime() : 0L, detail);
	}

	private void recordEpisodeRelease(MobBrain brain, long now, String detail) {
		episodeActive = recordReleaseEndOnce(brain, now, episodeActive, detail);
	}

	/**
	 * Pure once-guard helper: records the start transition only once a real destination has
	 * been chosen, returning the resulting active flag.
	 */
	public static boolean recordRangedStartOnce(MobBrain brain, long now, boolean active, String detail) {
		return recordRangedStartOnce(brain == null ? null : brain::recordChange, now, active, detail);
	}

	public static boolean recordRangedStartOnce(Consumer<ChangeExplanation> sink, long now,
			boolean active, String detail) {
		if (active) {
			return true;
		}
		if (sink != null) {
			sink.accept(new ChangeExplanation(Math.max(0L, now), ChangeDomain.RANGED,
					ChangeCause.RANGED_REPOSITION_STARTED, TriggerSource.MECHANIC, "idle",
					"repositioning", detail, Optional.empty()));
		}
		return true;
	}

	/**
	 * Pure once-guard helper: records the release end transition only while the episode is
	 * active, returning the resulting active flag (false after recording).
	 */
	public static boolean recordReleaseEndOnce(MobBrain brain, long now, boolean active, String detail) {
		if (!active) {
			return false;
		}
		if (brain != null) {
			brain.recordChange(new ChangeExplanation(Math.max(0L, now), ChangeDomain.RANGED,
					ChangeCause.RANGED_REPOSITION_RELEASED, TriggerSource.MECHANIC, "repositioning",
					"idle", detail, Optional.empty()));
		}
		return false;
	}

	private void cancelOwnedPath(LevelRuntime lr, boolean stopNavigation) {
		if (lr != null && pathOwned) {
			lr.pathing().cancelPath(EntityAdapter.refOf(mob));
		}
		requestedPath = false;
		pathOwned = false;
		if (stopNavigation) {
			PathNavigation nav = mob.getNavigation();
			if (nav != null) {
				nav.stop();
			}
		}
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
			pathOwned = true;
			if (pathing.isDestinationDifferent(ref, destination) && pathing.canPlan(ref, now)) {
				PathStatus status = pathing.requestPath(ref, destination, PathPriority.NORMAL, now);
				if (status == PathStatus.FOUND || status == PathStatus.PARTIAL) {
					requestedPath = true;
					pathOwned = true;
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
				pathOwned = true;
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
				cancelOwnedPath(lr, true);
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
				pathOwned = true;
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

	private RangedStandoffPolicy.Evaluation evaluateNow(LivingEntity liveTarget, long now) {
		UUID targetId = liveTarget.getUUID();
		if (lastEvaluation != null && lastEvaluationTick == now
				&& targetId.equals(lastEvaluationTargetId)) {
			return lastEvaluation;
		}
		RangedStandoffPolicy.Evaluation evaluation = RangedPositionDriver.evaluateStandoff(mob, liveTarget);
		lastEvaluation = evaluation;
		lastEvaluationTick = now;
		lastEvaluationTargetId = targetId;
		return evaluation;
	}

	private double horizontalDistanceTo(LivingEntity liveTarget) {
		Vec3 selfPos = EntityAdapter.toVec3(mob);
		Vec3 targetCenter = new Vec3(liveTarget.getX(),
				liveTarget.getY() + liveTarget.getBbHeight() * 0.5, liveTarget.getZ());
		return RangedStandoffPolicy.horizontalDistance(selfPos, targetCenter);
	}

	private boolean isDirectAttacker(LevelRuntime lr, MobBrain brain, LivingEntity liveTarget, long now) {
		if (liveTarget == null) {
			return false;
		}
		boolean hasGrudge = brain != null && brain.memory() != null
				&& brain.memory().attackerOf(EntityAdapter.refOf(liveTarget), now, lr.config())
						.isPresent();
		return RangedCombatSafety.isDirectAttacker(mob.getTarget() == liveTarget,
				mob.getLastHurtByMob() == liveTarget, hasGrudge);
	}

	private LivingEntity resolveTarget(LevelRuntime lr, Intent intent) {
		if (intent.target() == null) {
			return null;
		}
		Entity entity = lr.findEntity(intent.target().id());
		if (!(entity instanceof LivingEntity living) || living == mob
				|| !RangedCombatSafety.isLiveTarget(living) || living.level() != mob.level()) {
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
