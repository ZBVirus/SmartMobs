package dev.zbvirus.smartmobs.mc.combat;

import java.util.ArrayList;
import java.util.List;

import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.runtime.LevelRuntime;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * Minecraft adapter for ranged friendly-fire gating and bounded ally collection.
 * Queries are bounded and only performed when a ranged attack is about to fire or when a
 * ranged positioning destination is recomputed (never per-mob per-tick scans).
 */
public final class RangedCombatSafety {
	private static final int MAX_LINE_ENTITIES = 16;
	private static final int MAX_MELEE_ALLIES = 8;
	private static final double LINE_INFLATE = 1.5;
	private static final double SHOT_CLEARANCE = 0.25;

	private RangedCombatSafety() {
	}

	/**
	 * Returns true when a smart monster ranged shooter must not fire because a non-target
	 * living entity is in the shot line. Non-smart mobs, disabled config, peaceful, and
	 * non-ranged profiles are never affected.
	 */
	public static boolean shouldCancelRangedAttack(Mob shooter, LivingEntity target) {
		if (shooter == null || target == null || target == shooter) {
			return false;
		}
		if (!(shooter.level() instanceof ServerLevel level)) {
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
		ResolvedProfile profile = EntityAdapter.profileOf(shooter);
		if (!isSmartMonsterRanged(profile)) {
			return false;
		}
		Vec3 from = EntityAdapter.toVec3(shooter.getEyePosition());
		Vec3 to = bodyCenter(target);
		double minX = Math.min(from.x(), to.x()) - LINE_INFLATE;
		double minY = Math.min(from.y(), to.y()) - LINE_INFLATE;
		double minZ = Math.min(from.z(), to.z()) - LINE_INFLATE;
		double maxX = Math.max(from.x(), to.x()) + LINE_INFLATE;
		double maxY = Math.max(from.y(), to.y()) + LINE_INFLATE;
		double maxZ = Math.max(from.z(), to.z()) + LINE_INFLATE;
		AABB area = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
		List<RangedCombatGeometry.Blocker> blockers = new ArrayList<>();
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, area,
				entity -> entity != null && entity != shooter && entity != target && entity.isAlive()
						&& !entity.isRemoved() && entity.level() == level
						&& !(entity instanceof Player player && player.isSpectator()))) {
			if (blockers.size() >= MAX_LINE_ENTITIES) {
				break;
			}
			blockers.add(blockerOf(other));
		}
		if (blockers.isEmpty()) {
			return false;
		}
		return RangedCombatGeometry.isShotBlocked(from, to, blockers, SHOT_CLEARANCE);
	}

	/** Collects bounded body centers of nearby melee allies for standoff positioning. */
	public static List<Vec3> collectMeleeAllyCenters(Mob shooter, LivingEntity target, double radius) {
		if (shooter == null || !(shooter.level() instanceof ServerLevel level)) {
			return List.of();
		}
		AABB area = shooter.getBoundingBox().inflate(radius);
		List<Vec3> allies = new ArrayList<>(MAX_MELEE_ALLIES);
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, area,
				entity -> entity != null && entity != shooter && entity != target && entity.isAlive()
						&& !entity.isRemoved() && entity.level() == level
						&& !(entity instanceof Player player && player.isSpectator()))) {
			if (allies.size() >= MAX_MELEE_ALLIES) {
				break;
			}
			ResolvedProfile profile = EntityAdapter.profileOf(living);
			if (profile.tamed() || profile.has(MobCapability.BOSS) || profile.neutral()) {
				continue;
			}
			if (profile.base().category() != MobCategory.MONSTER) {
				continue;
			}
			if (!(profile.has(MobCapability.MELEE) || profile.has(MobCapability.CREEPER_DEMOLITION))) {
				continue;
			}
			if (living instanceof Mob other && other.getTarget() == shooter) {
				continue;
			}
			allies.add(bodyCenter(living));
		}
		return allies;
	}

	public static boolean isSmartMonsterRanged(ResolvedProfile profile) {
		if (profile == null || !EntityAdapter.isSmartCapable(profile)) {
			return false;
		}
		if (profile.base().category() != MobCategory.MONSTER || profile.tamed()) {
			return false;
		}
		if (profile.has(MobCapability.BOSS) || !profile.has(MobCapability.RANGED)) {
			return false;
		}
		return !profile.neutral();
	}

	/** Whether a living target is still a legal smart target for the shooter. */
	public static boolean canTargetSmart(Mob shooter, LivingEntity target, ResolvedProfile shooterProfile,
			RuleSnapshot rules) {
		if (shooter == null || target == null || target == shooter || !target.isAlive() || target.isRemoved()) {
			return false;
		}
		if (!ProtectionPolicy.hostileBehaviorsAllowed(shooterProfile, rules)) {
			return false;
		}
		ResolvedProfile targetProfile = EntityAdapter.profileOf(target);
		return ProtectionPolicy.canTarget(EntityAdapter.refOf(shooter), shooterProfile,
				EntityAdapter.refOf(target), targetProfile, rules);
	}

	private static RangedCombatGeometry.Blocker blockerOf(LivingEntity entity) {
		double height = entity.getBbHeight();
		double radius = Math.max(0.4, Math.max(entity.getBbWidth(), height) * 0.35);
		return new RangedCombatGeometry.Blocker(bodyCenter(entity), radius);
	}

	private static Vec3 bodyCenter(LivingEntity entity) {
		return new Vec3(entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ());
	}
}
