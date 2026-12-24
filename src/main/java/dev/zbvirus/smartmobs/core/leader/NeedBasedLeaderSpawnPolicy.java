package dev.zbvirus.smartmobs.core.leader;

import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.LeaderSpawnContext;
import dev.zbvirus.smartmobs.core.api.LeaderSpawnPolicy;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;

/**
 * Need-based natural leader spawn policy.
 *
 * <p>This policy only adjusts the finalization chance of a natural zombie spawn. It boosts
 * to the configured cap only when:
 * <ul>
 *   <li>master and leader features are enabled;</li>
 *   <li>the candidate is a living, wild, currently hostile Overworld monster that is
 *       leader-capable and not a boss;</li>
 *   <li>no eligible leader is nearby ({@code nearbyLeaders == 0}); and</li>
 *   <li>the nearby monster count meets {@code leaderSpawnMinNearbyMonsters}.</li>
 * </ul>
 * Otherwise the vanilla chance is returned unchanged. The result is finite and never below
 * the (sanitized) vanilla chance. Vanilla leader setup, reinforcements, and gamerules are
 * never touched here.
 */
public final class NeedBasedLeaderSpawnPolicy implements LeaderSpawnPolicy {
	/** Stateless shared instance. */
	public static final NeedBasedLeaderSpawnPolicy INSTANCE = new NeedBasedLeaderSpawnPolicy();

	public NeedBasedLeaderSpawnPolicy() {
	}

	@Override
	public double adjustNaturalChance(double vanillaChance, LeaderSpawnContext context, SmartMobsConfig config) {
		double base = sanitizeVanilla(vanillaChance);
		if (context == null || config == null) {
			return base;
		}
		if (!config.masterEnabled() || !config.leadersEnabled()) {
			return base;
		}
		if (!eligibleCandidate(context.profile())) {
			return base;
		}
		if (context.nearbyLeaders() != 0) {
			return base;
		}
		if (context.nearbyMonsters() < config.leaderSpawnMinNearbyMonsters()) {
			return base;
		}
		double cap = sanitizeCap(config.leaderSpawnMaxNaturalChance());
		// Never reduce the vanilla chance; when eligible the configured cap is the target
		// unless vanilla is already higher.
		double boosted = Math.max(base, cap);
		return Math.max(0.0, Math.min(1.0, boosted));
	}

	/** Returns whether the candidate profile satisfies spawn eligibility gates. */
	public static boolean eligibleCandidate(ResolvedProfile profile) {
		if (profile == null) {
			return false;
		}
		if (!profile.alive() || profile.tamed() || profile.neutral()) {
			return false;
		}
		if (!profile.has(MobCapability.OVERWORLD_HOSTILE)) {
			return false;
		}
		if (!profile.has(MobCapability.LEADER_CAPABLE)) {
			return false;
		}
		return !profile.has(MobCapability.BOSS);
	}

	private static double sanitizeVanilla(double vanillaChance) {
		if (!Double.isFinite(vanillaChance)) {
			return 0.0;
		}
		return Math.max(0.0, Math.min(1.0, vanillaChance));
	}

	private static double sanitizeCap(double cap) {
		if (!Double.isFinite(cap)) {
			return 0.0;
		}
		return Math.max(0.0, Math.min(1.0, cap));
	}

	/** Null-safe helper for callers that only want the eligibility boolean. */
	public static boolean isEligible(LeaderSpawnContext context, SmartMobsConfig config) {
		Objects.requireNonNull(context, "context");
		Objects.requireNonNull(config, "config");
		if (!config.masterEnabled() || !config.leadersEnabled()) {
			return false;
		}
		if (!eligibleCandidate(context.profile())) {
			return false;
		}
		if (context.nearbyLeaders() != 0) {
			return false;
		}
		return context.nearbyMonsters() >= config.leaderSpawnMinNearbyMonsters();
	}
}
