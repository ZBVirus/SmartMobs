package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;
import java.util.Optional;

/**
 * Immutable inspection view for an entity.
 *
 * @param entity inspected entity
 * @param profile current resolved profile
 * @param intent current intent, nullable when no decision has been made
 * @param intentScore score of the current intent, 0 when none
 * @param decisionTick game time of the latest decision, or 0 when none
 * @param leader current leader when present
 * @param organizationTier current organization tier in {@code [0, 4]}
 * @param summary short human-readable summary
 */
public record MobInspection(
		EntityRef entity,
		ResolvedProfile profile,
		Intent intent,
		double intentScore,
		long decisionTick,
		Optional<EntityRef> leader,
		int organizationTier,
		String summary) {
	public MobInspection {
		Objects.requireNonNull(entity, "entity");
		Objects.requireNonNull(profile, "profile");
		if (!Double.isFinite(intentScore)) {
			throw new IllegalArgumentException("intentScore must be finite");
		}
		if (decisionTick < 0) {
			throw new IllegalArgumentException("decisionTick must be non-negative");
		}
		Objects.requireNonNull(leader, "leader");
		if (organizationTier < 0 || organizationTier > OrganizationProfile.MAX_TIER) {
			throw new IllegalArgumentException("organizationTier must be in [0, " + OrganizationProfile.MAX_TIER + "]");
		}
		Objects.requireNonNull(summary, "summary");
	}
}
