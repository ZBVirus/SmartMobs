package dev.zbvirus.smartmobs.mc.projectile;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.ProjectileThreat;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.runtime.MobBrain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;

/**
 * Per-level bounded tracker of active projectiles. Tracks projectiles via entity lifecycle
 * events plus the tiny projectile-tick mixin, prunes removed/stationary projectiles, and
 * only performs a bounded AABB query around each tracked projectile on server tick to mark
 * an incoming projectile's target urgent. Never scans per-mob every tick.
 */
public final class LevelProjectileSensing {
	public static final int MAX_TRACKED_PROJECTILES = 128;
	private static final int MAX_PROJECTILE_CHECKS_PER_TICK = 32;
	private static final int MAX_NEARBY_MOBS_PER_PROJECTILE = 6;
	private static final int MAX_STATIONARY_TICKS = 5;
	private static final int MAX_TRACKED_AGE_TICKS = 600;
	private static final int MAX_CANDIDATES_FOR_PROVIDER = 32;
	private static final int MAX_THREATS = 16;
	private static final double NEAR_PROJECTILE_RADIUS = 5.0;

	private final ServerLevel level;
	private final Function<UUID, MobBrain> brainResolver;
	private final Supplier<SmartMobsConfig> configSupplier;
	private final Map<UUID, TrackedProjectile> tracked = new LinkedHashMap<>();

	public LevelProjectileSensing(ServerLevel level, Function<UUID, MobBrain> brainResolver,
			Supplier<SmartMobsConfig> configSupplier) {
		this.level = level;
		this.brainResolver = brainResolver;
		this.configSupplier = configSupplier;
	}

	private static final class TrackedProjectile {
		final Projectile projectile;
		final long firstSeenTick;
		int stationaryTicks;

		TrackedProjectile(Projectile projectile, long firstSeenTick) {
			this.projectile = projectile;
			this.firstSeenTick = firstSeenTick;
		}
	}

	public void onProjectileLoad(Projectile projectile) {
		if (projectile == null || projectile.level() != level) {
			return;
		}
		UUID id = projectile.getUUID();
		if (tracked.containsKey(id)) {
			return;
		}
		if (tracked.size() >= MAX_TRACKED_PROJECTILES) {
			evictOne();
		}
		tracked.put(id, new TrackedProjectile(projectile, level.getGameTime()));
	}

	public void onProjectileUnload(Projectile projectile) {
		if (projectile != null) {
			tracked.remove(projectile.getUUID());
		}
	}

	private void evictOne() {
		UUID fallback = null;
		Iterator<Map.Entry<UUID, TrackedProjectile>> iterator = tracked.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<UUID, TrackedProjectile> entry = iterator.next();
			if (fallback == null) {
				fallback = entry.getKey();
			}
			if (entry.getValue().stationaryTicks >= MAX_STATIONARY_TICKS
					|| entry.getValue().projectile.isRemoved()) {
				iterator.remove();
				return;
			}
		}
		if (fallback != null) {
			tracked.remove(fallback);
		}
	}

	/** Prunes stale projectiles and marks imminent targets urgent. Bounded per tick. */
	public void tick(long gameTime, Consumer<Mob> urgentSink) {
		if (urgentSink == null) {
			return;
		}
		Iterator<Map.Entry<UUID, TrackedProjectile>> iterator = tracked.entrySet().iterator();
		while (iterator.hasNext()) {
			TrackedProjectile entry = iterator.next().getValue();
			Projectile projectile = entry.projectile;
			if (projectile.isRemoved() || !projectile.isAlive() || projectile.level() != level
					|| gameTime < entry.firstSeenTick
					|| gameTime - entry.firstSeenTick > MAX_TRACKED_AGE_TICKS) {
				iterator.remove();
				continue;
			}
			double speedSqr = projectile.getDeltaMovement().lengthSqr();
			if (speedSqr < ProjectileThreatGeometry.MIN_SPEED_SQR) {
				entry.stationaryTicks++;
				if (entry.stationaryTicks >= MAX_STATIONARY_TICKS) {
					iterator.remove();
				}
			} else {
				entry.stationaryTicks = 0;
			}
		}

		int projectileChecks = 0;
		for (TrackedProjectile entry : tracked.values()) {
			if (projectileChecks >= MAX_PROJECTILE_CHECKS_PER_TICK) {
				break;
			}
			Projectile projectile = entry.projectile;
			if (entry.stationaryTicks > 0 || projectile.isRemoved() || !projectile.isAlive()) {
				continue;
			}
			Entity owner = projectile.getOwner();
			if (owner == null || owner == projectile) {
				continue;
			}
			projectileChecks++;
			Vec3 velocity = EntityAdapter.toVec3(projectile.getDeltaMovement());
			if (velocity.x() * velocity.x() + velocity.y() * velocity.y()
					+ velocity.z() * velocity.z() < ProjectileThreatGeometry.MIN_SPEED_SQR) {
				continue;
			}
			EntityRef ownerRef = EntityAdapter.refOf(owner);
			Vec3 position = EntityAdapter.toVec3(projectile);
			AABB area = projectile.getBoundingBox().inflate(NEAR_PROJECTILE_RADIUS);
			int checked = 0;
			for (Mob mob : level.getEntitiesOfClass(Mob.class, area,
					candidate -> isDodgeCandidates(candidate, owner))) {
				if (checked >= MAX_NEARBY_MOBS_PER_PROJECTILE) {
					break;
				}
				checked++;
				MobBrain brain = brainResolver.apply(mob.getUUID());
				if (!isTargetOrAttacker(mob, owner, ownerRef, brain, gameTime)) {
					continue;
				}
				Vec3 center = targetCenter(mob);
				double radius = targetRadius(mob);
				if (ProjectileThreatGeometry.intersectsWithin(position, velocity, center, radius,
						ProjectileThreatGeometry.DEFAULT_MAX_TICKS)) {
					if (brain != null) {
						brain.recordDodgeThreat(ownerRef, position, velocity, gameTime);
					}
					urgentSink.accept(mob);
				}
			}
		}
	}

	private boolean isDodgeCandidates(Mob candidate, Entity owner) {
		if (candidate == null || candidate == owner || !candidate.isAlive() || candidate.isRemoved()
				|| candidate.level() != level || candidate.isAlliedTo(owner)) {
			return false;
		}
		ResolvedProfile profile = EntityAdapter.profileOf(candidate);
		return EntityAdapter.isSmartCapable(profile) && profile.has(MobCapability.PROJECTILE_DODGE);
	}

	/** Builds the bounded incoming projectile threat list for one budgeted mob decision. */
	public List<ProjectileThreat> threatsFor(Mob mob, EntityRef self, Vec3 selfPos, long gameTime) {
		if (mob == null || self == null || selfPos == null || tracked.isEmpty()) {
			return List.of();
		}
		MobBrain brain = brainResolver.apply(mob.getUUID());
		Set<UUID> allowedOwners = allowedOwners(mob, brain, gameTime);
		if (allowedOwners.isEmpty()) {
			return List.of();
		}
		List<ProjectileThreatGeometry.Candidate> candidates = new ArrayList<>();
		for (TrackedProjectile entry : tracked.values()) {
			if (candidates.size() >= MAX_CANDIDATES_FOR_PROVIDER) {
				break;
			}
			Projectile projectile = entry.projectile;
			if (projectile.isRemoved() || !projectile.isAlive() || projectile.level() != level) {
				continue;
			}
			if (entry.stationaryTicks > 0
					|| projectile.getDeltaMovement().lengthSqr() < ProjectileThreatGeometry.MIN_SPEED_SQR) {
				continue;
			}
			Entity owner = projectile.getOwner();
			if (!(owner instanceof LivingEntity) || owner == mob || mob.isAlliedTo(owner)) {
				continue;
			}
			if (!allowedOwners.contains(owner.getUUID())) {
				continue;
			}
			if (owner.level() != level) {
				continue;
			}
			EntityRef projectileRef = new EntityRef(projectile.getUUID(), EntityKind.PROJECTILE);
			candidates.add(new ProjectileThreatGeometry.Candidate(projectile.getUUID(), projectileRef,
					owner.getUUID(), EntityAdapter.refOf(owner), EntityAdapter.toVec3(projectile),
					EntityAdapter.toVec3(projectile.getDeltaMovement())));
		}
		if (candidates.isEmpty()) {
			return List.of();
		}
		List<ProjectileThreat> selected = ProjectileThreatGeometry.selectThreats(candidates, self.id(),
				allowedOwners, targetCenter(mob), targetRadius(mob),
				ProjectileThreatGeometry.DEFAULT_MAX_TICKS, MAX_THREATS);
		if (brain != null && !selected.isEmpty()) {
			ProjectileThreat soonest = selected.get(0);
			brain.recordDodgeThreat(soonest.owner(), soonest.position(), soonest.velocity(), gameTime);
		}
		return selected;
	}

	private Set<UUID> allowedOwners(Mob mob, MobBrain brain, long gameTime) {
		Set<UUID> owners = new HashSet<>();
		LivingEntity target = mob.getTarget();
		if (target != null) {
			owners.add(target.getUUID());
		}
		LivingEntity hurtBy = mob.getLastHurtByMob();
		if (hurtBy != null) {
			owners.add(hurtBy.getUUID());
		}
		if (brain != null) {
			if (brain.targetRef() != null) {
				owners.add(brain.targetRef().id());
			}
			SmartMobsConfig config = configSupplier.get();
			if (config != null) {
				for (ThreatFact fact : brain.memory().view(gameTime, config).attackerGrudges()) {
					if (fact != null && fact.target() != null) {
						owners.add(fact.target().id());
					}
				}
			}
		}
		owners.remove(mob.getUUID());
		return owners;
	}

	private boolean isTargetOrAttacker(Mob mob, Entity owner, EntityRef ownerRef, MobBrain brain,
			long gameTime) {
		if (mob.getTarget() == owner || mob.getLastHurtByMob() == owner) {
			return true;
		}
		if (brain != null) {
			if (brain.targetRef() != null && brain.targetRef().id().equals(owner.getUUID())) {
				return true;
			}
			SmartMobsConfig config = configSupplier.get();
			if (config != null && brain.memory().attackerOf(ownerRef, gameTime, config).isPresent()) {
				return true;
			}
		}
		return false;
	}

	private static Vec3 targetCenter(Mob mob) {
		return new Vec3(mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ());
	}

	private static double targetRadius(Mob mob) {
		return Math.max(mob.getBbWidth(), mob.getBbHeight()) * 0.5 + 0.35;
	}

	public int trackedCount() {
		return tracked.size();
	}

	public void clear() {
		tracked.clear();
	}
}
