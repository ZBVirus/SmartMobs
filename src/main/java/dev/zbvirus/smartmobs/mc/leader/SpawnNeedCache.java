package dev.zbvirus.smartmobs.mc.leader;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

/**
 * Small-area TTL cache for natural leader spawn need counts so farms spawning many zombies do
 * not trigger an AABB scan per spawn.
 *
 * <p>Entries are only reused for positions within a small tolerance of the position they were
 * computed for and for the same configured radius, so a 16-block cell can never serve a
 * stale result for a distant spawn position inside the 24-block query radius.
 */
public final class SpawnNeedCache {
	public static final int CELL_BLOCKS = 16;
	public static final int TTL_TICKS = 20;
	public static final int MAX_ENTRIES = 256;
	public static final double REUSE_TOLERANCE_BLOCKS = 2.0;
	private static final double REUSE_TOLERANCE_SQ = REUSE_TOLERANCE_BLOCKS * REUSE_TOLERANCE_BLOCKS;

	public record Need(int nearbyMonsters, int nearbyLeaders) {
	}

	private record CacheKey(long cell, double radius) {
	}

	private record CachedNeed(long computedTick, Vec3 center, double radius, Need need) {
	}

	private final Map<CacheKey, CachedNeed> cache = new HashMap<>();

	public Need needFor(ServerLevel level, Vec3 position, SmartMobsConfig config, UUID excludeId, long gameTime) {
		double radius = config.leaderSpawnNeedRadius();
		CacheKey key = new CacheKey(cellKey(position), radius);
		CachedNeed cached = cache.get(key);
		if (cached != null && gameTime >= cached.computedTick()
				&& gameTime - cached.computedTick() <= TTL_TICKS
				&& cached.radius() == radius
				&& cached.center().distanceSquared(position) <= REUSE_TOLERANCE_SQ) {
			return cached.need();
		}
		Need computed = compute(level, position, config, excludeId);
		if (cached == null && cache.size() >= MAX_ENTRIES) {
			prune(gameTime);
			if (cache.size() >= MAX_ENTRIES) {
				evictOldest();
			}
		}
		cache.put(key, new CachedNeed(gameTime, position, radius, computed));
		return computed;
	}

	private static Need compute(ServerLevel level, Vec3 center, SmartMobsConfig config, UUID excludeId) {
		double radius = config.leaderSpawnNeedRadius();
		double radiusSq = radius * radius;
		BlockPos blockPos = BlockPos.containing(center.x(), center.y(), center.z());
		AABB area = new AABB(blockPos).inflate(radius);
		int monsters = 0;
		int leaders = 0;
		for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, area,
				e -> e != null && e.isAlive() && !e.isRemoved() && e instanceof Mob
						&& (excludeId == null || !excludeId.equals(e.getUUID())))) {
			double dx = entity.getX() - center.x();
			double dy = entity.getY() - center.y();
			double dz = entity.getZ() - center.z();
			if (dx * dx + dy * dy + dz * dz > radiusSq) {
				continue;
			}
			ResolvedProfile profile = EntityAdapter.profileOf(entity);
			boolean eligibleMonster = profile.alive() && !profile.tamed() && !profile.neutral()
					&& !profile.has(MobCapability.BOSS)
					&& profile.base().category() == MobCategory.MONSTER
					&& profile.has(MobCapability.OVERWORLD_HOSTILE);
			if (eligibleMonster) {
				monsters++;
				if (McLeaderDetector.hasLeaderModifier(entity)) {
					leaders++;
				}
			}
		}
		return new Need(monsters, leaders);
	}

	private void prune(long gameTime) {
		Iterator<Map.Entry<CacheKey, CachedNeed>> iterator = cache.entrySet().iterator();
		while (iterator.hasNext()) {
			CachedNeed entry = iterator.next().getValue();
			if (gameTime < entry.computedTick() || gameTime - entry.computedTick() > TTL_TICKS) {
				iterator.remove();
			}
		}
	}

	private void evictOldest() {
		CacheKey oldestKey = null;
		long oldestTick = Long.MAX_VALUE;
		for (Map.Entry<CacheKey, CachedNeed> entry : cache.entrySet()) {
			if (entry.getValue().computedTick() < oldestTick) {
				oldestTick = entry.getValue().computedTick();
				oldestKey = entry.getKey();
			}
		}
		if (oldestKey != null) {
			cache.remove(oldestKey);
		}
	}

	public void invalidateAll() {
		cache.clear();
	}

	public int size() {
		return cache.size();
	}

	private static long cellKey(Vec3 pos) {
		long cx = Math.floorDiv((long) Math.floor(pos.x()), CELL_BLOCKS);
		long cy = Math.floorDiv((long) Math.floor(pos.y()), CELL_BLOCKS);
		long cz = Math.floorDiv((long) Math.floor(pos.z()), CELL_BLOCKS);
		long key = cx & 0x1FFFFFL;
		key = (key << 21) | (cy & 0x1FFFFFL);
		key = (key << 21) | (cz & 0x1FFFFFL);
		return key;
	}
}
