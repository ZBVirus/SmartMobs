package dev.zbvirus.smartmobs.mc.special;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.mc.goals.VanillaGoalGuard;
import dev.zbvirus.smartmobs.mc.sensors.WorldSafety;
import dev.zbvirus.smartmobs.runtime.LevelRuntime;
import dev.zbvirus.smartmobs.runtime.MobBrain;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Bounded obstacle search and vanilla-swell helpers for creeper demolition. Never writes
 * blocks; vanilla creeper explosion (gated by mobGriefing) is the only block interaction.
 */
public final class CreeperDemolitionDriver {
	private static final double APPROACH_DISTANCE = 1.8;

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
		if (creeperPos == null || obstacle == null) {
			return obstacle;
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
		return safe != null ? safe : obstacle;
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
		if (brain == null || !brain.isDemolitionPriming()) {
			return;
		}
		ResolvedProfile profile = brain.profile() != null ? brain.profile() : EntityAdapter.profileOf(creeper);
		RuleSnapshot rules = levelRuntime.rules();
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
		boolean protectedState = VanillaGoalGuard.computeProtected(creeper, profile);
		boolean intentActive = brain.currentIntent() != null
				&& brain.currentIntent().kind() == IntentKind.DEMOLISH;
		Vec3 targetPos = resolveLiveTargetPos(creeper, brain, levelRuntime, level);
		boolean hasTarget = targetPos != null;
		boolean obstacleValid = hasTarget
				&& isObstacleAndApproachStillValid(level, creeper, brain, targetPos);
		boolean valid = intentActive && leaderAlive && !protectedState && obstacleValid
				&& CreeperDemolitionPolicy.canExecute(profile, rules, leaderGroup, selfIsLeader, hasTarget,
						protectedState, obstacleValid);
		if (!valid) {
			creeper.setSwellDir(-1);
			brain.setDemolitionPriming(false);
			brain.setDemolitionSafe(false);
			brain.setDemolitionObstacle(null);
			brain.setDemolitionApproach(null);
		}
	}

	private static Vec3 resolveLiveTargetPos(Creeper creeper, MobBrain brain, LevelRuntime levelRuntime,
			ServerLevel level) {
		if (brain.currentIntent() == null || brain.currentIntent().target() == null) {
			return brain.lastTargetPos();
		}
		EntityRef targetRef = brain.currentIntent().target();
		if (levelRuntime.leaderSystem().isRecentlyDead(targetRef.id(), levelRuntime.gameTime())) {
			return null;
		}
		var target = levelRuntime.findEntity(targetRef.id());
		if (target != null) {
			if (!(target instanceof net.minecraft.world.entity.LivingEntity living) || !living.isAlive()
					|| living.isRemoved() || living.level() != level) {
				return null;
			}
			return EntityAdapter.toVec3(living);
		}
		return brain.lastTargetPos();
	}

	private static boolean isObstacleAndApproachStillValid(ServerLevel level, Creeper creeper,
			MobBrain brain, Vec3 targetPos) {
		Vec3 obstacle = brain.demolitionObstacle();
		Vec3 approach = brain.demolitionApproach();
		if (obstacle == null || approach == null) {
			return false;
		}
		Vec3 creeperPos = EntityAdapter.toVec3(creeper);
		if (!CreeperDemolitionPolicy.withinPrimeRange(creeperPos, obstacle,
				CreeperDemolitionPolicy.PRIME_RANGE)) {
			return false;
		}
		if (!isStillSolidObstacle(level, obstacle)) {
			return false;
		}
		if (approach.distanceSquared(obstacle) > 16.0 || approach.distanceSquared(creeperPos) > 25.0) {
			return false;
		}
		int ax = (int) Math.floor(approach.x());
		int ay = (int) Math.floor(approach.y());
		int az = (int) Math.floor(approach.z());
		if (!WorldSafety.isSafeStandable(level, ax, ay, az, creeper.getBbHeight(), creeper.getBbWidth())) {
			return false;
		}
		// Bounded re-ray: the stored obstacle must still be the first blocking obstacle on the
		// live creeper->target line within search bounds.
		Optional<Vec3> liveObstacle = findObstacle(level, creeper, targetPos,
				(int) CreeperDemolitionPolicy.DEFAULT_MAX_SEARCH_DISTANCE);
		if (liveObstacle.isEmpty()) {
			return false;
		}
		return liveObstacle.get().distanceSquared(obstacle) <= 2.25;
	}
}
