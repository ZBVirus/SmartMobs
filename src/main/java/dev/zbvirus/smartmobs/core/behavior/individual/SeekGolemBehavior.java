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

/** Villager proposal to seek the nearest Iron Golem destination (feature 17). */
public final class SeekGolemBehavior implements Behavior {
	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (!IndividualSupport.aliveAndNotBoss(ctx)) {
			return Optional.empty();
		}
		if (!ctx.profile().has(MobCapability.VILLAGER) || ctx.profile().tamed()) {
			return Optional.empty();
		}
		DestinationCandidate golem = IndividualSupport.nearestDestination(ctx, DestinationKind.GOLEM);
		if (golem == null) {
			return Optional.empty();
		}
		IndividualSupport.ThreatInfo threat = IndividualSupport.threatInfo(ctx, true);
		double quality = IndividualSupport.effectiveQuality(ctx, golem);
		double threatBonus = threat == null ? 0.0
				: 25.0 + 20.0 * IndividualSupport.proximity(ctx.senses().selfPosition(), threat.position());
		double score = 20.0 + 15.0 * quality + threatBonus;
		double health = ctx.senses().healthFraction();
		Urgency urgency;
		if (threat != null || health <= 0.25) {
			urgency = Urgency.SURVIVAL;
		} else {
			urgency = Urgency.TACTICAL;
		}
		String reason = health <= 0.25 ? "villager seeking iron golem at low health"
				: "villager seeking iron golem";
		Intent intent = new Intent(IntentKind.SEEK_GOLEM, urgency, threat == null ? null : threat.entity(),
				golem.position(), null, 1.2, reason);
		return Optional.of(new ScoredIntent(intent, score));
	}
}
