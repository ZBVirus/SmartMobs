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

/** Hide proposal using reachable HIDE/SAFE_POINT destinations. */
public final class HideBehavior implements Behavior {
	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (!IndividualSupport.aliveAndNotBoss(ctx)) {
			return Optional.empty();
		}
		if (!ctx.profile().has(MobCapability.HIDE) || ctx.profile().tamed()) {
			return Optional.empty();
		}
		if (!dev.zbvirus.smartmobs.core.profile.ProtectionPolicy.fearBehaviorsAllowed(ctx.profile(), ctx.rules())) {
			return Optional.empty();
		}
		if (ctx.profile().has(MobCapability.VILLAGER)
				&& IndividualSupport.nearestDestination(ctx, DestinationKind.GOLEM) != null) {
			// Yield to SEEK_GOLEM when an iron golem refuge is available.
			return Optional.empty();
		}
		double health = ctx.senses().healthFraction();
		boolean monster = ctx.profile().base().category() == MobCategory.MONSTER;
		IndividualSupport.ThreatInfo threat;
		if (monster) {
			// Hostile monsters only hide as a low-health threat response; a visible player or
			// current target is not a reason to hide at full health (they should engage).
			if (health > 0.5) {
				return Optional.empty();
			}
			threat = IndividualSupport.threatInfo(ctx, false);
		} else {
			threat = IndividualSupport.threatInfo(ctx, true);
			if (threat == null && health > 0.5) {
				return Optional.empty();
			}
		}
		DestinationCandidate destination = IndividualSupport.bestDestination(ctx,
				DestinationKind.HIDE, DestinationKind.SAFE_POINT);
		if (destination == null) {
			return Optional.empty();
		}
		double low = IndividualSupport.lowHealthFactor(health);
		double proximity = threat == null ? 0.0
				: IndividualSupport.proximity(ctx.senses().selfPosition(), threat.position());
		double quality = IndividualSupport.effectiveQuality(ctx, destination);
		double score = 18.0 + 28.0 * low + 18.0 * proximity + 10.0 * quality;
		Urgency urgency;
		if (threat != null && proximity >= 0.8) {
			urgency = Urgency.EMERGENCY;
		} else if (threat != null || health <= 0.5) {
			urgency = Urgency.SURVIVAL;
		} else {
			urgency = Urgency.TACTICAL;
		}
		String reason;
		if (threat == null) {
			reason = "hiding due to low health";
		} else if (proximity >= 0.8) {
			reason = "hiding from immediate threat";
		} else {
			reason = health <= 0.5 ? "hiding from threat at low health" : "hiding from threat";
		}
		Intent intent = new Intent(IntentKind.HIDE, urgency, threat == null ? null : threat.entity(),
				destination.position(), null, 1.1, reason);
		return Optional.of(new ScoredIntent(intent, score));
	}
}
