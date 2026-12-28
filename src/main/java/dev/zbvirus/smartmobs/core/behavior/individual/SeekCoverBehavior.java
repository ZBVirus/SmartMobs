package dev.zbvirus.smartmobs.core.behavior.individual;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;

/** Monster cover-approach proposal (feature 19). */
public final class SeekCoverBehavior implements Behavior {
	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (!IndividualSupport.aliveAndNotBoss(ctx)) {
			return Optional.empty();
		}
		if (ctx.profile().base().category() != MobCategory.MONSTER
				|| !ctx.profile().has(MobCapability.COVER_APPROACH)
				|| ctx.profile().tamed()) {
			return Optional.empty();
		}
		if (!ProtectionPolicy.hostileBehaviorsAllowed(ctx.profile(), ctx.rules())) {
			return Optional.empty();
		}
		IndividualSupport.ThreatInfo threat = IndividualSupport.threatInfo(ctx, false);
		EntityRef target = threat != null ? threat.entity() : IndividualSupport.engageTarget(ctx);
		if (target == null) {
			return Optional.empty();
		}
		DestinationCandidate destination = IndividualSupport.bestDestination(ctx,
				DestinationKind.COVER, DestinationKind.HIDE);
		if (destination == null) {
			return Optional.empty();
		}
		double health = ctx.senses().healthFraction();
		double low = IndividualSupport.lowHealthFactor(health);
		double proximity = threat == null ? 0.5
				: IndividualSupport.proximity(ctx.senses().selfPosition(), threat.position());
		double quality = IndividualSupport.effectiveQuality(ctx, destination);
		// Healthy monsters should prefer direct engagement; cover scales up sharply as health drops.
		double score = 8.0 + 30.0 * low + 12.0 * proximity + 8.0 * quality;
		Urgency urgency = health <= 0.3 ? Urgency.SURVIVAL : Urgency.TACTICAL;
		Intent intent = new Intent(IntentKind.SEEK_COVER, urgency, target, destination.position(), null,
				1.1, "approaching target using cover");
		return Optional.of(new ScoredIntent(intent, score));
	}
}
