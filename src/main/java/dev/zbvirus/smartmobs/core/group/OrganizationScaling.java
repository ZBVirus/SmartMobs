package dev.zbvirus.smartmobs.core.group;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.OrganizationProfile;

/**
 * Pure organizational scaling rules derived from the number of leaders in a cluster.
 *
 * <p>Scaling is organizational only: it changes command/shared-knowledge radii, alert
 * cooldowns, retreat thresholds, and flanker slots. It never grants stat or effect buffs.
 * Tier mapping is frozen:
 * <ul>
 *   <li>1 leader -> tier 1</li>
 *   <li>2 leaders -> tier 2</li>
 *   <li>3-4 leaders -> tier 3</li>
 *   <li>5+ leaders -> tier 4</li>
 * </ul>
 */
public final class OrganizationScaling {
	/** Organization tier used when no leader exists. */
	public static final int NO_ORGANIZATION_TIER = 0;

	/** Minimum leader count that yields an organization. */
	public static final int MIN_LEADERS = 1;

	/** Minimum leader count for tier 2. */
	public static final int TIER_2_MIN_LEADERS = 2;

	/** Minimum leader count for tier 3. */
	public static final int TIER_3_MIN_LEADERS = 3;

	/** Minimum leader count for tier 4 (5+ leaders). */
	public static final int TIER_4_MIN_LEADERS = 5;

	/** Largest supported organization tier. */
	public static final int MAX_TIER = OrganizationProfile.MAX_TIER;

	/** Largest number of flanker slots grantable by any tier. */
	public static final int MAX_FLANKERS = OrganizationProfile.forTier(MAX_TIER).maxFlankers();

	/** Largest command radius granted by any tier. */
	public static final double MAX_COMMAND_RADIUS = OrganizationProfile.forTier(MAX_TIER).commandRadius();

	/** Largest shared-knowledge radius granted by any tier. */
	public static final double MAX_SHARED_KNOWLEDGE_RADIUS = OrganizationProfile.forTier(MAX_TIER).sharedKnowledgeRadius();

	private OrganizationScaling() {
	}

	/**
	 * Maps a leader count to an organization tier.
	 *
	 * @param leaderCount number of leaders in the cluster, non-negative
	 * @return {@link #NO_ORGANIZATION_TIER} when zero, otherwise a tier in {@code [1, 4]}
	 */
	public static int tierForLeaderCount(int leaderCount) {
		if (leaderCount < 0) {
			throw new IllegalArgumentException("leaderCount must be non-negative");
		}
		if (leaderCount == 0) {
			return NO_ORGANIZATION_TIER;
		}
		if (leaderCount == 1) {
			return 1;
		}
		if (leaderCount == 2) {
			return 2;
		}
		if (leaderCount < TIER_4_MIN_LEADERS) {
			return 3;
		}
		return 4;
	}

	/**
	 * Returns the organization profile for a positive leader count.
	 *
	 * @param leaderCount number of leaders, at least one
	 * @return frozen organization profile for the computed tier
	 */
	public static OrganizationProfile profileForLeaderCount(int leaderCount) {
		if (leaderCount < MIN_LEADERS) {
			throw new IllegalArgumentException("leaderCount must be at least " + MIN_LEADERS);
		}
		return OrganizationProfile.forTier(tierForLeaderCount(leaderCount));
	}

	/** Returns the profile for a leader count, or empty when there is no leader. */
	public static Optional<OrganizationProfile> optionalProfileForLeaderCount(int leaderCount) {
		if (leaderCount < 0) {
			throw new IllegalArgumentException("leaderCount must be non-negative");
		}
		if (leaderCount == 0) {
			return Optional.empty();
		}
		return Optional.of(profileForLeaderCount(leaderCount));
	}

	/** Clamps a tier into the supported organization tier range. */
	public static int clampTier(int tier) {
		return Math.max(OrganizationProfile.MIN_TIER, Math.min(MAX_TIER, tier));
	}

	/** Returns the command radius limit for the leader count. */
	public static double commandRadius(int leaderCount) {
		return profileForLeaderCount(leaderCount).commandRadius();
	}

	/** Returns the shared-knowledge radius limit for the leader count. */
	public static double sharedKnowledgeRadius(int leaderCount) {
		return profileForLeaderCount(leaderCount).sharedKnowledgeRadius();
	}

	/** Returns the alert cooldown in ticks for the leader count. */
	public static int alertCooldownTicks(int leaderCount) {
		return profileForLeaderCount(leaderCount).alertCooldownTicks();
	}

	/** Returns the retreat health threshold for the leader count. */
	public static double retreatHealthThreshold(int leaderCount) {
		return profileForLeaderCount(leaderCount).retreatHealthThreshold();
	}

	/** Returns the flanker slot limit for the leader count. */
	public static int maxFlankers(int leaderCount) {
		return profileForLeaderCount(leaderCount).maxFlankers();
	}

	/** Returns the frozen profile for a validated tier in {@code [1, 4]}. */
	public static OrganizationProfile profileForTier(int tier) {
		return OrganizationProfile.forTier(tier);
	}
}
