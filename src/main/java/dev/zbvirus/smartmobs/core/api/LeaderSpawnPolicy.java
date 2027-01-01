package dev.zbvirus.smartmobs.core.api;

/**
 * Computes the natural leader promotion chance for a newly finalized zombie spawn.
 *
 * <p>Called only for natural zombie spawn finalization. Implementations must not boost
 * when {@code context.nearbyLeaders() > 0} or when
 * {@code context.nearbyMonsters() < config.leaderSpawnMinNearbyMonsters()}. The returned
 * chance must be finite and within
 * {@code [vanillaChance, config.leaderSpawnMaxNaturalChance()]}; implementations must
 * never reduce the vanilla chance and must preserve vanilla leader setup,
 * reinforcements, and gamerules.
 */
@FunctionalInterface
public interface LeaderSpawnPolicy {
	double adjustNaturalChance(double vanillaChance, LeaderSpawnContext context, SmartMobsConfig config);
}
