package dev.zbvirus.smartmobs.core.behavior.individual;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.Urgency;

/** Low-health monster retreat proposal. */
public final class RetreatBehavior implements Behavior {
	public static final double RETREAT_HEALTH_THRESHOLD = 0.5;

	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (!IndividualSupport.aliveAndNotBoss(ctx)) {
			return Optional.empty();
		}
		if (ctx.profile().base().category() != MobCategory.MONSTER
				|| !ctx.profile().has(MobCapability.RETREAT)
				|| ctx.profile().tamed() || ctx.profile().neutral()
				|| ctx.rules().peaceful()) {
			return Optional.empty();
		}
		double health = ctx.senses().healthFraction();
		if (health > RETREAT_HEALTH_THRESHOLD) {
			return Optional.empty();
		}
		IndividualSupport.ThreatInfo threat = IndividualSupport.threatInfo(ctx, false);
		if (threat == null) {
			return Optional.empty();
		}
		DestinationCandidate destination = IndividualSupport.bestDestination(ctx,
				DestinationKind.ESCAPE, DestinationKind.SAFE_POINT, DestinationKind.HIDE);
		if (destination == null) {
			return Optional.empty();
		}
		double low = IndividualSupport.lowHealthFactor(health);
		double proximity = IndividualSupport.proximity(ctx.senses().selfPosition(), threat.position());
		double quality = IndividualSupport.effectiveQuality(ctx, destination);
		double score = 20.0 + 35.0 * low + 20.0 * proximity + 10.0 * quality;
		Urgency urgency = Urgency.SURVIVAL;
		Intent intent = new Intent(IntentKind.RETREAT, urgency, threat.entity(), destination.position(), null,
				1.1, "low-health monster retreat");
		return Optional.of(new ScoredIntent(intent, score));
	}
}
