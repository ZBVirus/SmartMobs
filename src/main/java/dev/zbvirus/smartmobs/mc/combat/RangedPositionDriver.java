package dev.zbvirus.smartmobs.mc.combat;

import java.util.List;

import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.mc.sensors.WorldSafety;
import dev.zbvirus.smartmobs.runtime.LevelRuntime;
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

	public static boolean needsReposition(Mob shooter, LivingEntity target) {
		if (shooter == null || target == null) {
			return false;
		}
		Vec3 shooterCenter = bodyCenter(shooter);
		Vec3 targetCenter = bodyCenter(target);
		List<Vec3> allies = RangedCombatSafety.collectMeleeAllyCenters(shooter, target, ALLY_RADIUS);
		return RangedCombatGeometry.needsReposition(shooterCenter, targetCenter, allies, MIN_STANDOFF,
				MAX_STANDOFF, FAR_LIMIT);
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
		List<Vec3> candidates = RangedCombatGeometry.standoffCandidates(shooterCenter, targetCenter, standoff,
				MAX_CANDIDATES);
		if (candidates.isEmpty()) {
			return null;
		}
		double eyeHeight = Math.max(0.2, shooter.getEyeY() - shooter.getY());
		Vec3 targetEye = new Vec3(target.getX(), target.getY() + TARGET_EYE_HEIGHT_APPROX, target.getZ());
		Vec3 best = null;
		double bestScore = 0.0;
		for (Vec3 raw : candidates) {
			Vec3 safe = WorldSafety.findSafeCandidate(level, raw.x(), raw.z(), shooter.getY(), 2,
					shooter.getBbHeight(), shooter.getBbWidth());
			if (safe == null) {
				continue;
			}
			Vec3 candidateCenter = new Vec3(safe.x(), safe.y() + shooter.getBbHeight() * 0.5, safe.z());
			double score = RangedCombatGeometry.scoreStandoffCandidate(candidateCenter, targetCenter, allies,
					standoff, MIN_STANDOFF, MAX_STANDOFF);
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

	private static Vec3 bodyCenter(Entity entity) {
		return new Vec3(entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ());
	}
}
