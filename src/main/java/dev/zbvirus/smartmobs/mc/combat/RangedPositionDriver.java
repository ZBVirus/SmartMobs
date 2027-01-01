package dev.zbvirus.smartmobs.mc.combat;

import java.util.List;

import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.mc.sensors.WorldSafety;
import dev.zbvirus.smartmobs.runtime.LevelRuntime;
import dev.zbvirus.smartmobs.runtime.MobBrain;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * Minecraft-side standoff destination selection for ranged monsters. Bounded candidate
 * sampling with cached/pathing-service movement; no per-tick raycast storms.
 */
public final class RangedPositionDriver {
	public static final double MIN_STANDOFF = 5.0;
	public static final double MAX_STANDOFF = 14.0;
	public static final double PREFERRED_STANDOFF = 9.0;
	public static final double FAR_LIMIT = 28.0;
	private static final double ALLY_RADIUS = 16.0;
	private static final double TARGET_EYE_HEIGHT_APPROX = 1.4;
	private static final int MAX_CANDIDATES = 8;

	private RangedPositionDriver() {
	}

	/**
	 * Whether vanilla navigation toward the current smart target must be suppressed for this
	 * mob. True only for an initialized, enabled, non-peaceful, unprotected smart ranged
	 * monster whose live ENGAGE intent targets exactly {@code target}; release dwell or a
	 * horizontal distance within {@link #FAR_LIMIT} suppresses the chase. Never mutates state.
	 */
	public static boolean shouldSuppressVanillaChase(Mob mob, Entity target) {
		if (mob == null || target == null || target == mob) {
			return false;
		}
		if (!(mob.level() instanceof ServerLevel level) || target.level() != level) {
			return false;
		}
		if (!target.isAlive() || target.isRemoved()) {
			return false;
		}
		SmartMobsRuntime runtime = SmartMobsRuntime.getInstanceIfInitialized();
		if (runtime == null || !runtime.isActive()) {
			return false;
		}
		SmartMobsConfig config = runtime.config();
		if (!config.masterEnabled() || !config.monstersEnabled()) {
			return false;
		}
		LevelRuntime levelRuntime = runtime.levelRuntimeIfPresent(level);
		if (levelRuntime == null || levelRuntime.rules().peaceful()) {
			return false;
		}
		MobBrain brain = levelRuntime.brain(mob.getUUID());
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
		boolean targetMatchesIntent = intent.target() != null
				&& intent.target().id().equals(target.getUUID());
		if (!targetMatchesIntent) {
			return false;
		}
		long now = levelRuntime.gameTime();
		if (levelRuntime.computeProtectedShared(mob, brain, profile, now)) {
			return false;
		}
		Vec3 mobCenter = bodyCenter(mob);
		Vec3 targetCenter = bodyCenter(target);
		double horizontalDistance = RangedStandoffPolicy.horizontalDistance(mobCenter, targetCenter);
		boolean releaseDwellActive =
				brain.rangedReleaseDwellStartTick() != RangedStandoffPolicy.NO_TICK;
		return RangedStandoffPolicy.shouldSuppressVanillaChase(true, targetMatchesIntent,
				releaseDwellActive, horizontalDistance, FAR_LIMIT);
	}

	public static boolean needsReposition(Mob shooter, LivingEntity target) {
		RangedStandoffPolicy.Evaluation evaluation = evaluateStandoff(shooter, target);
		if (evaluation == null) {
			return false;
		}
		return RangedStandoffPolicy.enterReposition(evaluation.horizontalDistance(),
				evaluation.shotLineBlocked(), evaluation.allyBlocking(), FAR_LIMIT);
	}

	/**
	 * Chooses a safe, reachable-looking standoff point with line of sight to the target and
	 * no melee ally blocking the shot. Returns {@code null} when no bounded candidate works.
	 */
	public static Vec3 chooseStandoffDestination(Mob shooter, LivingEntity target, LevelRuntime levelRuntime) {
		if (shooter == null || target == null || levelRuntime == null) {
			return null;
		}
		if (!(shooter.level() instanceof ServerLevel level)) {
			return null;
		}
		Vec3 shooterCenter = bodyCenter(shooter);
		Vec3 targetCenter = bodyCenter(target);
		List<Vec3> allies = RangedCombatSafety.collectMeleeAllyCenters(shooter, target, ALLY_RADIUS);
		double standoff = RangedCombatGeometry.standoffDistance(shooterCenter, targetCenter, allies,
				PREFERRED_STANDOFF, MIN_STANDOFF, MAX_STANDOFF);
		// Keep the frozen geometry constants/functions unchanged, but generate/accept only
		// candidates that land inside the narrow releasable band so the episode can release.
		double effectiveStandoff = Math.max(RangedStandoffPolicy.RELEASE_MIN_DISTANCE,
				Math.min(RangedStandoffPolicy.RELEASE_MAX_DISTANCE, standoff));
		List<Vec3> candidates = RangedCombatGeometry.standoffCandidates(shooterCenter, targetCenter,
				effectiveStandoff, MAX_CANDIDATES);
		if (candidates.isEmpty()) {
			return null;
		}
		double eyeHeight = Math.max(0.2, shooter.getEyeY() - shooter.getY());
		Vec3 targetEye = new Vec3(target.getX(), target.getY() + TARGET_EYE_HEIGHT_APPROX, target.getZ());
		Vec3 shooterFeet = new Vec3(shooter.getX(), shooter.getY(), shooter.getZ());
		Vec3 best = null;
		double bestScore = 0.0;
		for (Vec3 raw : candidates) {
			Vec3 safe = WorldSafety.findSafeCandidate(level, raw.x(), raw.z(), shooter.getY(), 2,
					shooter.getBbHeight(), shooter.getBbWidth());
			if (safe == null) {
				continue;
			}
			// Reject near-zero-progress candidates so a dead-zone upper edge cannot pin the
			// shooter next to its current position while holding MOVE/LOOK forever.
			if (!RangedStandoffPolicy.candidateSatisfiesForcedMove(safe, shooterFeet,
					RangedStandoffPolicy.FORCED_MOVE_RADIUS)) {
				continue;
			}
			Vec3 candidateCenter = new Vec3(safe.x(), safe.y() + shooter.getBbHeight() * 0.5, safe.z());
			double candidateDistance = RangedStandoffPolicy.horizontalDistance(candidateCenter, targetCenter);
			if (!RangedStandoffPolicy.isReleaseBandDistance(candidateDistance)) {
				continue;
			}
			double score = RangedCombatGeometry.scoreStandoffCandidate(candidateCenter, targetCenter, allies,
					PREFERRED_STANDOFF, MIN_STANDOFF, MAX_STANDOFF);
			if (score <= 0.0) {
				continue;
			}
			if (score <= bestScore) {
				continue;
			}
			Vec3 candidateEye = new Vec3(safe.x(), safe.y() + eyeHeight, safe.z());
			if (!WorldSafety.hasLineOfSight(level, candidateEye, targetEye)) {
				continue;
			}
			best = safe;
			bestScore = score;
		}
		return best;
	}

	/** Bounded standoff evaluation: range, world shot-line, and melee ally checks. */
	public static RangedStandoffPolicy.Evaluation evaluateStandoff(Mob shooter, LivingEntity target) {
		if (shooter == null || target == null) {
			return null;
		}
		Vec3 shooterCenter = bodyCenter(shooter);
		Vec3 targetCenter = bodyCenter(target);
		List<Vec3> allies = RangedCombatSafety.collectMeleeAllyCenters(shooter, target,
				RangedStandoffPolicy.allyRadius());
		double distance = RangedStandoffPolicy.horizontalDistance(shooterCenter, targetCenter);
		boolean allyBlocking = RangedStandoffPolicy.alliesBlock(shooterCenter, targetCenter, allies,
				MAX_STANDOFF);
		boolean shotLineBlocked = false;
		if (shooter.level() instanceof ServerLevel level) {
			Vec3 shooterEye = new Vec3(shooter.getX(), shooter.getEyeY(), shooter.getZ());
			Vec3 targetEye = new Vec3(target.getX(), target.getY() + TARGET_EYE_HEIGHT_APPROX, target.getZ());
			shotLineBlocked = !WorldSafety.hasLineOfSight(level, shooterEye, targetEye);
		}
		return new RangedStandoffPolicy.Evaluation(distance, shotLineBlocked, allyBlocking);
	}

	public static boolean releaseAllowed(Mob shooter, LivingEntity target) {
		RangedStandoffPolicy.Evaluation evaluation = evaluateStandoff(shooter, target);
		if (evaluation == null) {
			return false;
		}
		return RangedStandoffPolicy.releasesReposition(evaluation.horizontalDistance(),
				evaluation.shotLineBlocked(), evaluation.allyBlocking());
	}

	/** Revalidates a chosen standoff point: safe floor/headroom, LOS, and valid standoff score. */
	public static boolean isStandoffDestinationValid(Mob shooter, LivingEntity target, Vec3 destination,
			LevelRuntime levelRuntime) {
		if (shooter == null || target == null || destination == null || levelRuntime == null) {
			return false;
		}
		if (!(shooter.level() instanceof ServerLevel level)) {
			return false;
		}
		int bx = (int) Math.floor(destination.x());
		int by = (int) Math.floor(destination.y());
		int bz = (int) Math.floor(destination.z());
		if (level.isOutsideBuildHeight(new net.minecraft.core.BlockPos(bx, by, bz))
				|| !WorldSafety.isSafeStandable(level, bx, by, bz, shooter.getBbHeight(),
						shooter.getBbWidth())) {
			return false;
		}
		Vec3 targetCenter = bodyCenter(target);
		double distance = RangedStandoffPolicy.horizontalDistance(destination, targetCenter);
		if (!RangedStandoffPolicy.isReleaseBandDistance(distance)) {
			return false;
		}
		Vec3 candidateCenter = new Vec3(destination.x(), destination.y() + shooter.getBbHeight() * 0.5,
				destination.z());
		List<Vec3> allies = RangedCombatSafety.collectMeleeAllyCenters(shooter, target,
				RangedStandoffPolicy.allyRadius());
		double score = RangedCombatGeometry.scoreStandoffCandidate(candidateCenter, targetCenter, allies,
				PREFERRED_STANDOFF, MIN_STANDOFF, MAX_STANDOFF);
		if (score <= 0.0) {
			return false;
		}
		double eyeHeight = Math.max(0.2, shooter.getEyeY() - shooter.getY());
		Vec3 candidateEye = new Vec3(destination.x(), destination.y() + eyeHeight, destination.z());
		Vec3 targetEye = new Vec3(target.getX(), target.getY() + TARGET_EYE_HEIGHT_APPROX, target.getZ());
		return WorldSafety.hasLineOfSight(level, candidateEye, targetEye);
	}

	public static boolean isDestinationSafeStandable(Mob shooter, Vec3 destination) {
		if (shooter == null || destination == null || !(shooter.level() instanceof ServerLevel level)) {
			return false;
		}
		int bx = (int) Math.floor(destination.x());
		int by = (int) Math.floor(destination.y());
		int bz = (int) Math.floor(destination.z());
		if (level.isOutsideBuildHeight(new net.minecraft.core.BlockPos(bx, by, bz))) {
			return false;
		}
		return WorldSafety.isSafeStandable(level, bx, by, bz, shooter.getBbHeight(), shooter.getBbWidth());
	}

	/**
	 * Hard invalidation only: destination unsafe/unstandable or outside the releasable band.
	 * Transient LOS/ally/score validation failures keep the existing safe destination.
	 */
	public static boolean isDestinationHardInvalid(Mob shooter, LivingEntity target, Vec3 destination) {
		if (shooter == null || target == null || destination == null) {
			return true;
		}
		if (!isDestinationSafeStandable(shooter, destination)) {
			return true;
		}
		Vec3 targetCenter = bodyCenter(target);
		double distance = RangedStandoffPolicy.horizontalDistance(destination, targetCenter);
		return RangedStandoffPolicy.destinationNeedsReplacement(true, distance);
	}

	private static Vec3 bodyCenter(Entity entity) {
		return new Vec3(entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ());
	}
}
