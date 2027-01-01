package dev.zbvirus.smartmobs.mc.special;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.mc.combat.RangedCombatSafety;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.mc.goals.VanillaGoalGuard;
import dev.zbvirus.smartmobs.mc.sensors.WorldSafety;
import dev.zbvirus.smartmobs.runtime.LevelRuntime;
import dev.zbvirus.smartmobs.runtime.MobBrain;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Bounded obstacle search and vanilla-swell helpers for creeper demolition. Never writes
 * blocks; vanilla creeper explosion (gated by mobGriefing) is the only block interaction.
 */
public final class CreeperDemolitionDriver {
	// Keep the snapped safe block center inside the policy's arrival-adjusted prime range:
	// adjacent center ~1.12 (3D), diagonal ~1.5, both under PRIME_RANGE - ARRIVAL_TOLERANCE.
	private static final double APPROACH_DISTANCE = 1.0;

	private CreeperDemolitionDriver() {
	}

	/** Finds the first solid obstacle between the creeper and target within bounds. */
	public static Optional<Vec3> findObstacle(ServerLevel level, Creeper creeper, Vec3 targetPos,
			int maxDistance) {
		if (level == null || creeper == null || targetPos == null || maxDistance <= 0) {
			return Optional.empty();
		}
		Vec3 from = new Vec3(creeper.getX(), creeper.getY() + 0.5, creeper.getZ());
		Vec3 to = new Vec3(targetPos.x(), targetPos.y() + 0.5, targetPos.z());
		double distance = from.distance(to);
		double limit = Math.min(maxDistance, Math.max(0.0, distance - 1.0));
		if (limit <= 0.0) {
			return Optional.empty();
		}
		Optional<Vec3> hit = CreeperDemolitionPolicy.firstSolid(from, to,
				CreeperDemolitionPolicy.DEFAULT_SEARCH_STEP,
				CreeperDemolitionPolicy.DEFAULT_MAX_SAMPLES, limit,
				point -> isSolidObstacle(level, point));
		if (hit.isEmpty()) {
			return Optional.empty();
		}
		BlockPos pos = BlockPos.containing(hit.get().x(), hit.get().y(), hit.get().z());
		if (!level.isLoaded(pos)) {
			return Optional.empty();
		}
		return Optional.of(new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
	}

	private static boolean isSolidObstacle(ServerLevel level, Vec3 point) {
		BlockPos pos = BlockPos.containing(point.x(), point.y(), point.z());
		if (!level.isLoaded(pos) || level.isOutsideBuildHeight(pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		if (state.isAir() || !state.getFluidState().isEmpty()) {
			return false;
		}
		return !state.getCollisionShape(level, pos).isEmpty();
	}

	/** Computes a safe standing approach point just in front of the obstacle. */
	public static Vec3 approachPoint(ServerLevel level, Vec3 creeperPos, Vec3 obstacle) {
		return approachPoint(level, creeperPos, obstacle, WorldSafety.DEFAULT_HEIGHT,
				WorldSafety.DEFAULT_WIDTH);
	}

	public static Vec3 approachPoint(ServerLevel level, Vec3 creeperPos, Vec3 obstacle, double height,
			double width) {
		if (level == null || creeperPos == null || obstacle == null) {
			return null;
		}
		double dx = creeperPos.x() - obstacle.x();
		double dz = creeperPos.z() - obstacle.z();
		double length = Math.sqrt(dx * dx + dz * dz);
		if (length < 1.0e-3) {
			dx = 1.0;
			dz = 0.0;
			length = 1.0;
		}
		double x = obstacle.x() + (dx / length) * APPROACH_DISTANCE;
		double z = obstacle.z() + (dz / length) * APPROACH_DISTANCE;
		Vec3 safe = WorldSafety.findSafeCandidate(level, x, z, obstacle.y() - 0.5, 2, height, width);
		if (safe == null) {
			return null;
		}
		if (!CreeperDemolitionPolicy.isUsableApproachCandidate(safe, obstacle)) {
			return null;
		}
		return safe;
	}

	/** Whether the stored obstacle block still has a solid collision shape. */
	public static boolean isStillSolidObstacle(ServerLevel level, Vec3 obstacle) {
		if (level == null || obstacle == null) {
			return false;
		}
		BlockPos pos = BlockPos.containing(obstacle.x(), obstacle.y(), obstacle.z());
		if (!level.isLoaded(pos) || level.isOutsideBuildHeight(pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		if (state.isAir() || !state.getFluidState().isEmpty()) {
			return false;
		}
		return !state.getCollisionShape(level, pos).isEmpty();
	}

	/** Executor guard combining profile/rules/leader/target/obstacle prerequisites. */
	public static boolean isExecutionAllowed(MobBrain brain, ResolvedProfile profile, RuleSnapshot rules,
			boolean hasTarget, boolean obstacleFound) {
		if (brain == null || profile == null || rules == null) {
			return false;
		}
		EntityRef selfRef = brain.selfRef();
		boolean leaderGroup = brain.lastLeader().isPresent();
		boolean selfIsLeader = brain.lastLeader()
				.map(leader -> selfRef != null && leader.id().equals(selfRef.id()))
				.orElse(false);
		return CreeperDemolitionPolicy.canExecute(profile, rules, leaderGroup, selfIsLeader, hasTarget,
				false, obstacleFound);
	}

	/** Executor guard including live runtime config master/category and peaceful state. */
	public static boolean isExecutionAllowed(MobBrain brain, ResolvedProfile profile, RuleSnapshot rules,
			SmartMobsConfig config, boolean hasTarget, boolean obstacleFound) {
		if (brain == null || profile == null || rules == null || config == null) {
			return false;
		}
		EntityRef selfRef = brain.selfRef();
		boolean leaderGroup = brain.lastLeader().isPresent();
		boolean selfIsLeader = brain.lastLeader()
				.map(leader -> selfRef != null && leader.id().equals(selfRef.id()))
				.orElse(false);
		return CreeperDemolitionPolicy.canExecute(profile, rules, config, leaderGroup, selfIsLeader,
				hasTarget, false, obstacleFound);
	}

	/** Resolves a live, loaded demolition target. Returns null when target is absent/dead. */
	public static LivingEntity resolveLiveTarget(MobBrain brain, LevelRuntime levelRuntime,
			ServerLevel level, long now) {
		if (brain == null || levelRuntime == null || level == null || brain.currentIntent() == null
				|| brain.currentIntent().target() == null) {
			return null;
		}
		EntityRef targetRef = brain.currentIntent().target();
		if (levelRuntime.leaderSystem().isRecentlyDead(targetRef.id(), now)) {
			return null;
		}
		Entity target = levelRuntime.findEntity(targetRef.id());
		if (!(target instanceof LivingEntity living)) {
			return null;
		}
		boolean spectator = living instanceof ServerPlayer player && player.isSpectator();
		if (!isLiveDemolitionTarget(living.isAlive(), living.isRemoved(), spectator,
				living.level() == level)) {
			return null;
		}
		return living;
	}

	/** Pure demolition target gate: alive, present, non-spectator, and in the creeper's level. */
	public static boolean isLiveDemolitionTarget(boolean alive, boolean removed, boolean spectator,
			boolean sameLevel) {
		return RangedCombatSafety.isLiveTargetEntity(alive, removed, spectator) && sameLevel;
	}

	/**
	 * Cheap per-tick approach safety check (no obstacle re-ray): the locked approach must be
	 * standable and anchored near the locked obstacle; the creeper does not need to have arrived.
	 */
	public static boolean isApproachStillSafe(ServerLevel level, Creeper creeper, MobBrain brain,
			Vec3 creeperPos) {
		Vec3 obstacle = brain.demolitionObstacle();
		Vec3 approach = brain.demolitionApproach();
		if (obstacle == null || approach == null) {
			return false;
		}
		if (!CreeperDemolitionPolicy.isApproachAnchored(approach, obstacle)) {
			return false;
		}
		int ax = (int) Math.floor(approach.x());
		int ay = (int) Math.floor(approach.y());
		int az = (int) Math.floor(approach.z());
		return WorldSafety.isSafeStandable(level, ax, ay, az, creeper.getBbHeight(), creeper.getBbWidth());
	}

	/**
	 * Bounded obstacle/approach verification at the 10-tick cadence. Timestamped in
	 * MobBrain so goal and guard calls in the same tick do not double-ray.
	 */
	public static boolean verifyObstacleIfDue(ServerLevel level, Creeper creeper, MobBrain brain,
			Vec3 targetPos, long now) {
		if (level == null || creeper == null || brain == null || targetPos == null) {
			return false;
		}
		if (!CreeperDemolitionState.verifyDue(brain.demolitionLastVerifyTick(), now)) {
			return true;
		}
		brain.markDemolitionVerified(now);
		return isObstacleAndApproachStillValid(level, creeper, brain, targetPos);
	}

	/**
	 * Defuses an active demolition swell by pointing the swell direction down before the
	 * vanilla explosion check. Never cancels {@code explodeCreeper()}; vanilla explosion
	 * semantics (including gamerule gating) remain untouched.
	 */
	public static void defuseIfInvalid(Creeper creeper) {
		if (creeper == null || !(creeper.level() instanceof ServerLevel level)) {
			return;
		}
		if (creeper.isIgnited()) {
			// Player-ignited vanilla explosions keep their vanilla semantics.
			return;
		}
		SmartMobsRuntime runtime = SmartMobsRuntime.getInstanceIfInitialized();
		if (runtime == null || !runtime.isActive()) {
			return;
		}
		LevelRuntime levelRuntime = runtime.levelRuntimeIfPresent(level);
		if (levelRuntime == null) {
			return;
		}
		MobBrain brain = levelRuntime.brain(creeper.getUUID());
		boolean markerOwned = levelRuntime.isSmartDemolitionSwellOwned(creeper.getUUID());
		if (brain == null) {
			if (markerOwned) {
				creeper.setSwellDir(-1);
				levelRuntime.clearSmartDemolitionSwell(creeper.getUUID());
			}
			return;
		}
		if (!brain.isDemolitionPriming()) {
			if (markerOwned) {
				defusePriming(creeper, brain, levelRuntime.gameTime(), false,
						"demolition swell aborted");
			}
			return;
		}
		long now = levelRuntime.gameTime();
		ResolvedProfile profile = brain.profile() != null ? brain.profile() : EntityAdapter.profileOf(creeper);
		RuleSnapshot rules = levelRuntime.rules();
		SmartMobsConfig config = levelRuntime.config();
		EntityRef selfRef = brain.selfRef();
		boolean leaderGroup = brain.lastLeader().isPresent();
		boolean selfIsLeader = brain.lastLeader()
				.map(leader -> selfRef != null && leader.id().equals(selfRef.id()))
				.orElse(false);
		boolean leaderAlive = true;
		if (brain.lastLeader().isPresent() && !selfIsLeader) {
			var leaderEntity = levelRuntime.findEntity(brain.lastLeader().get().id());
			leaderAlive = leaderEntity != null && leaderEntity.isAlive() && !leaderEntity.isRemoved();
		}
		boolean protectedState = levelRuntime.computeProtectedShared(creeper, brain, profile, now);
		boolean intentActive = brain.currentIntent() != null
				&& brain.currentIntent().kind() == IntentKind.DEMOLISH;
		LivingEntity liveTarget = resolveLiveTarget(brain, levelRuntime, level, now);
		boolean hasTarget = liveTarget != null;
		Vec3 obstacle = brain.demolitionObstacle();
		Vec3 approach = brain.demolitionApproach();
		Vec3 creeperPos = EntityAdapter.toVec3(creeper);
		boolean obstacleSolid = obstacle != null && isStillSolidObstacle(level, obstacle);
		boolean approachSafe = obstacleSolid && approach != null
				&& isApproachStillSafe(level, creeper, brain, creeperPos);
		boolean baseValid = intentActive && hasTarget && leaderGroup && !selfIsLeader && leaderAlive
				&& !protectedState && profile != null && rules != null && rules.mobGriefing()
				&& CreeperDemolitionPolicy.runtimeAllowsDemolition(config, profile, rules)
				&& profile.alive() && profile.has(MobCapability.CREEPER_DEMOLITION)
				&& !profile.tamed() && !profile.neutral() && !profile.has(MobCapability.BOSS);
		if (!baseValid || !obstacleSolid || !approachSafe) {
			String detail;
			if (!obstacleSolid || !approachSafe) {
				detail = "obstacle or approach became invalid";
				logObstacleLost(brain, now, detail);
			} else if (!intentActive) {
				detail = "demolition intent ended";
			} else if (!hasTarget) {
				detail = "demolition target lost";
			} else if (!leaderAlive || !leaderGroup || selfIsLeader) {
				detail = "leader state invalid";
			} else if (protectedState) {
				detail = "creeper became protected";
			} else if (rules == null || !rules.mobGriefing()) {
				detail = "mobGriefing disabled";
			} else if (!CreeperDemolitionPolicy.runtimeAllowsDemolition(config, profile, rules)) {
				detail = runtimeDisallowedDetail(config, profile, rules);
			} else {
				detail = "profile no longer allows demolition";
			}
			defusePriming(creeper, brain, now, false, detail);
			return;
		}
		Vec3 targetPos = EntityAdapter.toVec3(liveTarget);
		if (!verifyObstacleIfDue(level, creeper, brain, targetPos, now)) {
			logObstacleLost(brain, now, "obstacle re-ray validation failed");
			defusePriming(creeper, brain, now, false, "obstacle lost during bounded verification");
			return;
		}
		boolean withinHold = CreeperDemolitionPolicy.withinHoldRange(creeperPos, obstacle);
		// Safety wins over release dwell: vanilla swell cannot be safely held outside the
		// hold band without readable fuse headroom, so defuse immediately on departure.
		if (!CreeperDemolitionPolicy.canContinueSwellDuringReleaseDwell(withinHold, -1,
				CreeperDemolitionPolicy.CREEPER_RELEASE_DWELL_TICKS)) {
			defusePriming(creeper, brain, now, true,
					"left prime hold band; defused immediately for safety");
		} else {
			brain.setDemolitionReleaseDwellStartTick(CreeperDemolitionState.NO_TICK);
		}
	}

	/** Defuses priming swell while preserving or clearing the locked obstacle episode. */
	public static void defusePriming(Creeper creeper, MobBrain brain, long now, boolean keepObstacle,
			String detail) {
		if (brain == null) {
			return;
		}
		boolean wasPriming = brain.isDemolitionPriming();
		boolean ignited = creeper != null && creeper.isIgnited();
		boolean removed = creeper != null && creeper.isRemoved();
		LevelRuntime levelRuntime = levelRuntimeFor(creeper);
		boolean markerOwned = levelRuntime != null && levelRuntime.isSmartDemolitionSwellOwned(creeper.getUUID());
		boolean shouldDefuse = creeper != null
				&& CreeperDemolitionPolicy.shouldDefuseOwnedSwell(ignited, removed, wasPriming, markerOwned);
		boolean cancelledSwell = false;
		if (shouldDefuse) {
			creeper.setSwellDir(-1);
			cancelledSwell = true;
		}
		if (levelRuntime != null) {
			levelRuntime.clearSmartDemolitionSwell(creeper.getUUID());
		}
		brain.clearDemolitionEpisode(keepObstacle);
		boolean shouldLog = CreeperDemolitionPolicy.shouldRecordDefused(creeper != null, wasPriming,
				cancelledSwell);
		if (shouldLog) {
			recordCreeperChange(brain, now, ChangeCause.CREEPER_DEFUSED, "priming", "idle",
					detail == null ? "demolition defused" : detail);
		}
	}

	public static void logObstacleLocked(MobBrain brain, long now, Vec3 obstacle, String detail) {
		if (brain == null) {
			return;
		}
		brain.clearDemolitionObstacleLost();
		recordCreeperChange(brain, now, ChangeCause.CREEPER_OBSTACLE_LOCKED, "",
				obstacle == null ? "locked" : CreeperDemolitionFormat.point(obstacle),
				detail == null ? "obstacle locked" : detail);
	}

	public static void logObstacleLost(MobBrain brain, long now, String detail) {
		if (brain == null) {
			return;
		}
		boolean hadLock = brain.demolitionObstacle() != null || brain.demolitionApproach() != null
				|| brain.isDemolitionPriming();
		logObstacleLost(brain, now, hadLock, detail);
	}

	/** Logs obstacle loss using a pre-clear lock snapshot so clear-then-log order cannot hide it. */
	public static void logObstacleLost(MobBrain brain, long now, boolean hadLock, String detail) {
		if (brain == null || !hadLock || !brain.markDemolitionObstacleLost(now)) {
			return;
		}
		recordCreeperChange(brain, now, ChangeCause.CREEPER_OBSTACLE_LOST, "obstacle", "lost",
				detail == null ? "obstacle lost" : detail);
	}

	public static void logPrimeDwell(MobBrain brain, long now, String detail) {
		recordCreeperChange(brain, now, ChangeCause.CREEPER_PRIMING, "approach", "dwell",
				detail == null ? "prime dwell started" : detail);
	}

	public static void logPrimingStarted(MobBrain brain, long now, String detail) {
		recordCreeperChange(brain, now, ChangeCause.CREEPER_PRIMING, "dwell", "priming",
				detail == null ? "prime dwell complete; swell started" : detail);
	}

	private static void recordCreeperChange(MobBrain brain, long now, ChangeCause cause, String before,
			String after, String detail) {
		brain.recordChange(new ChangeExplanation(Math.max(0L, now), ChangeDomain.CREEPER, cause,
				TriggerSource.MECHANIC, before, after, detail, Optional.empty()));
	}

	private static boolean isObstacleAndApproachStillValid(ServerLevel level, Creeper creeper,
			MobBrain brain, Vec3 targetPos) {
		Vec3 obstacle = brain.demolitionObstacle();
		Vec3 approach = brain.demolitionApproach();
		if (obstacle == null || approach == null) {
			return false;
		}
		Vec3 creeperPos = EntityAdapter.toVec3(creeper);
		if (!isStillSolidObstacle(level, obstacle)) {
			return false;
		}
		if (!isApproachStillSafe(level, creeper, brain, creeperPos)) {
			return false;
		}
		// Bounded re-ray: the stored obstacle must still be the first blocking obstacle on the
		// live creeper->target line within search bounds.
		Optional<Vec3> liveObstacle = findObstacle(level, creeper, targetPos,
				(int) CreeperDemolitionPolicy.DEFAULT_MAX_SEARCH_DISTANCE);
		if (liveObstacle.isEmpty()) {
			return false;
		}
		return CreeperDemolitionPolicy.sameObstacleBlock(liveObstacle.get(), obstacle);
	}

	private static String runtimeDisallowedDetail(SmartMobsConfig config, ResolvedProfile profile,
			RuleSnapshot rules) {
		if (config == null || !config.masterEnabled()) {
			return "smart mobs master disabled";
		}
		if (profile != null && rules != null && rules.peaceful()
				&& profile.base().category() == MobCategory.MONSTER) {
			return "peaceful mode disabled creeper demolition";
		}
		return "monster category disabled";
	}

	private static LevelRuntime levelRuntimeFor(Creeper creeper) {
		if (creeper == null || !(creeper.level() instanceof ServerLevel level)) {
			return null;
		}
		SmartMobsRuntime runtime = SmartMobsRuntime.getInstanceIfInitialized();
		if (runtime == null) {
			return null;
		}
		return runtime.levelRuntimeIfPresent(level);
	}

	private static final class CreeperDemolitionFormat {
		private CreeperDemolitionFormat() {
		}

		static String point(Vec3 p) {
			return String.format(java.util.Locale.ROOT, "%.1f,%.1f,%.1f", p.x(), p.y(), p.z());
		}
	}
}
