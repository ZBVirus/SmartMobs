package dev.zbvirus.smartmobs.core.behavior.coordinated;

import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.leader.LeaderRole;

/**
 * Leader-only flank tactic. Requires an actual group leader, a valid organization tier, a
 * runtime {@link DestinationKind#FLANK} destination, and a non-leader group member.
 */
public final class FlankBehavior implements Behavior {
	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (ctx == null) {
			return Optional.empty();
		}
		if (!CoordinatedSupport.isLeaderGroup(ctx.group())) {
			return Optional.empty();
		}
		if (LeaderRole.isGroupLeader(ctx.self(), ctx.group())) {
			return Optional.empty();
		}
		int tier = ctx.group().organizationTier();
		OrganizationProfile organization = OrganizationProfile.forTier(tier);
		if (organization.maxFlankers() < 1) {
			return Optional.empty();
		}
		Optional<DestinationCandidate> destination = CoordinatedSupport.bestDestination(ctx.senses(),
				DestinationKind.FLANK);
		if (destination.isEmpty()) {
			return Optional.empty();
		}
		EntityRef target = CoordinatedSupport.effectiveTarget(ctx).orElse(null);
		double score = 60.0 + (tier * 4.0);
		Intent intent = new Intent(IntentKind.FLANK, Urgency.TACTICAL, target, destination.get().position(),
				null, 1.1, "leader-flank-tier-" + tier);
		return Optional.of(new ScoredIntent(intent, score));
	}
}
