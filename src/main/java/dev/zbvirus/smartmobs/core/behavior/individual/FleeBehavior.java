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

/** Wild animal flee proposal toward a reachable escape/safe destination. */
public final class FleeBehavior implements Behavior {
	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (!IndividualSupport.aliveAndNotBoss(ctx)) {
			return Optional.empty();
		}
		if (!ctx.profile().has(MobCapability.FLEE) || ctx.profile().tamed()) {
			return Optional.empty();
		}
		if (ctx.profile().base().category() != dev.zbvirus.smartmobs.core.api.MobCategory.ANIMAL) {
			return Optional.empty();
		}
		if (ctx.profile().has(MobCapability.VILLAGER)
				&& IndividualSupport.nearestDestination(ctx, DestinationKind.GOLEM) != null) {
			// Yield to SEEK_GOLEM when an iron golem refuge is available.
			return Optional.empty();
		}
		IndividualSupport.ThreatInfo threat = IndividualSupport.threatInfo(ctx, true);
		if (threat == null) {
			return Optional.empty();
		}
		DestinationCandidate destination = IndividualSupport.bestDestination(ctx,
				DestinationKind.ESCAPE, DestinationKind.SAFE_POINT);
		if (destination == null) {
			return Optional.empty();
		}
		double health = ctx.senses().healthFraction();
		double low = IndividualSupport.lowHealthFactor(health);
		double proximity = IndividualSupport.proximity(ctx.senses().selfPosition(), threat.position());
		double quality = IndividualSupport.effectiveQuality(ctx, destination);
		double score = 20.0 + 25.0 * low + 20.0 * proximity + 10.0 * quality;
		Urgency urgency;
		if (proximity >= 0.8) {
			urgency = Urgency.EMERGENCY;
		} else if (health <= 0.5) {
			urgency = Urgency.SURVIVAL;
		} else {
			urgency = Urgency.TACTICAL;
		}
		String reason = proximity >= 0.8 ? "fleeing immediate threat"
				: (health <= 0.5 ? "fleeing threat at low health" : "fleeing threat");
		Intent intent = new Intent(IntentKind.FLEE, urgency, threat.entity(), destination.position(), null,
				1.3, reason);
		return Optional.of(new ScoredIntent(intent, score));
	}
}
