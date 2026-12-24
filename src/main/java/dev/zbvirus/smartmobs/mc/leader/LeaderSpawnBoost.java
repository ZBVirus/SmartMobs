package dev.zbvirus.smartmobs.mc.leader;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.LeaderSpawnContext;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.leader.NeedBasedLeaderSpawnPolicy;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.runtime.LeaderRollAdjuster;
import dev.zbvirus.smartmobs.runtime.LevelRuntime;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.monster.zombie.Zombie;

/**
 * Bridges vanilla zombie leader finalization to the pure need-based spawn policy while
 * keeping all vanilla attribute, reinforcement, door-breaking, and gamerule logic intact.
 */
public final class LeaderSpawnBoost {
	private LeaderSpawnBoost() {
	}

	/** Returns the roll scale for this spawn; 1.0 means the vanilla roll is untouched. */
	public static double computeScale(Zombie zombie, ServerLevel level, EntitySpawnReason reason,
			float difficultySpecialMultiplier) {
		try {
			if (zombie == null || level == null || reason != EntitySpawnReason.NATURAL) {
				return 1.0;
			}
			// Vanilla spawning gamerules disabled: never boost leader rolls.
			if (!level.isSpawningMonsters()) {
				return 1.0;
			}
			SmartMobsRuntime runtime = SmartMobsRuntime.getInstanceIfInitialized();
			if (runtime == null || !runtime.isActive()) {
				return 1.0;
			}
			SmartMobsConfig config = runtime.config();
			if (!config.masterEnabled() || !config.leadersEnabled()) {
				return 1.0;
			}
			double vanillaChance = LeaderRollAdjuster.vanillaLeaderChance(difficultySpecialMultiplier,
					Zombie.ZOMBIE_LEADER_CHANCE);
			if (vanillaChance <= 0.0) {
				return 1.0;
			}
			ResolvedProfile profile = EntityAdapter.profileOf(zombie);
			if (!NeedBasedLeaderSpawnPolicy.eligibleCandidate(profile)) {
				return 1.0;
			}
			LevelRuntime levelRuntime = runtime.levelRuntimeIfPresent(level);
			if (levelRuntime == null) {
				return 1.0;
			}
			Vec3 position = EntityAdapter.toVec3(zombie);
			SpawnNeedCache.Need need = levelRuntime.leaderSystem().spawnNeed(level, position, config,
					zombie.getUUID(), level.getGameTime());
			EntityRef candidateRef = EntityAdapter.refOf(zombie);
			LeaderSpawnContext context = new LeaderSpawnContext(candidateRef, profile, position,
					EntityAdapter.levelKey(level), need.nearbyMonsters(), need.nearbyLeaders(),
					level.getGameTime());
			double boosted = NeedBasedLeaderSpawnPolicy.INSTANCE.adjustNaturalChance(vanillaChance, context, config);
			return LeaderRollAdjuster.rollScale(vanillaChance, boosted);
		} catch (RuntimeException e) {
			return 1.0;
		}
	}

	/** Called after vanilla attribute setup; refreshes nearby need cache when a boosted leader appears. */
	public static void afterAttributes(Zombie zombie, ServerLevel level, EntitySpawnReason reason) {
		try {
			if (zombie == null || level == null || reason != EntitySpawnReason.NATURAL) {
				return;
			}
			if (!McLeaderDetector.hasLeaderModifier(zombie)) {
				return;
			}
			SmartMobsRuntime runtime = SmartMobsRuntime.getInstanceIfInitialized();
			if (runtime != null && runtime.isActive()) {
				runtime.onLeaderSpawned(level, zombie);
			}
		} catch (RuntimeException ignored) {
			// Never disrupt vanilla spawn finalization.
		}
	}
}
