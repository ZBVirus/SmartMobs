package dev.zbvirus.smartmobs.core.behavior.individual;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;

/** Adult wild animal protecting a nearby baby (feature 23). */
public final class ProtectYoungBehavior implements Behavior {
	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (!IndividualSupport.aliveAndNotBoss(ctx)) {
			return Optional.empty();
		}
		if (!ProtectionPolicy.canProtectYoung(ctx.profile())) {
			return Optional.empty();
		}
		EntityObservation young = IndividualSupport.nearestYoung(ctx);
		if (young == null) {
			return Optional.empty();
		}
		// Protection triggers only from a real attacker/threat/current target, never from an
		// arbitrary nearby player.
		IndividualSupport.ThreatInfo threat = IndividualSupport.threatInfoDirect(ctx, true);
		if (threat == null) {
			return Optional.empty();
		}
		double babyVulnerability = 1.0 - young.healthFraction();
		double proximity = IndividualSupport.proximity(ctx.senses().selfPosition(), threat.position());
		double score = 15.0 + 10.0 * babyVulnerability + 15.0 + 10.0 * proximity;
		Urgency urgency = (young.healthFraction() < 0.4 && proximity >= 0.8)
				? Urgency.EMERGENCY : Urgency.SURVIVAL;
		String reason = urgency == Urgency.EMERGENCY ? "protecting critically endangered nearby young"
				: "protecting nearby young";
		Intent intent = new Intent(IntentKind.PROTECT_YOUNG, urgency, threat.entity(), young.position(),
				young.entity(), 1.2, reason);
		return Optional.of(new ScoredIntent(intent, score));
	}
}
