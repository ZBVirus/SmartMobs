package dev.zbvirus.smartmobs.core.behavior.individual;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.Urgency;

/** Sun-burning species shade seeker; requires exposedToSunBurn. */
public final class SeekShadeBehavior implements Behavior {
	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (!IndividualSupport.aliveAndNotBoss(ctx)) {
			return Optional.empty();
		}
		if (!ctx.profile().has(MobCapability.SHADE_SEEKER) || ctx.profile().tamed()
				|| !ctx.senses().exposedToSunBurn()) {
			return Optional.empty();
		}
		DestinationCandidate destination = IndividualSupport.bestDestination(ctx, DestinationKind.SHADE);
		if (destination == null) {
			return Optional.empty();
		}
		double health = ctx.senses().healthFraction();
		double low = IndividualSupport.lowHealthFactor(health);
		double quality = IndividualSupport.effectiveQuality(ctx, destination);
		double score = 25.0 + 25.0 * low + 10.0 * quality;
		Urgency urgency = Urgency.SURVIVAL;
		String reason = health <= 0.35 ? "seeking shade while burning at low health"
				: "seeking shade while burning";
		Intent intent = new Intent(IntentKind.SEEK_SHADE, urgency, null, destination.position(), null,
				1.1, reason);
		return Optional.of(new ScoredIntent(intent, score));
	}
}
