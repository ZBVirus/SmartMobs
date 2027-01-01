package dev.zbvirus.smartmobs.core.behavior.individual;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;

/** Last-known-position investigation proposal for active hostiles. */
public final class InvestigateBehavior implements Behavior {
	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (!IndividualSupport.aliveAndNotBoss(ctx)) {
			return Optional.empty();
		}
		if (ctx.profile().base().category() != MobCategory.MONSTER || ctx.profile().tamed()) {
			return Optional.empty();
		}
		if (!ProtectionPolicy.hostileBehaviorsAllowed(ctx.profile(), ctx.rules())) {
			return Optional.empty();
		}
		if (!(ctx.profile().has(MobCapability.MELEE) || ctx.profile().has(MobCapability.RANGED)
				|| ctx.profile().has(MobCapability.COVER_APPROACH))) {
			return Optional.empty();
		}
		// A visible current target should be engaged; investigation is for lost targets.
		if (ctx.senses().currentTarget() != null) {
			return Optional.empty();
		}
		ThreatFact best = null;
		for (int i = 0; i < ctx.memory().lastKnownPositions().size(); i++) {
			ThreatFact fact = ctx.memory().lastKnownPositions().get(i);
			if (!IndividualSupport.validTargetRef(ctx, fact.target())) {
				continue;
			}
			if (best == null || ThreatFact.PRECEDENCE.compare(fact, best) < 0) {
				best = fact;
			}
		}
		if (best == null) {
			for (int i = 0; i < ctx.memory().attackerGrudges().size(); i++) {
				ThreatFact fact = ctx.memory().attackerGrudges().get(i);
				if (!IndividualSupport.validTargetRef(ctx, fact.target())) {
					continue;
				}
				if (best == null || ThreatFact.PRECEDENCE.compare(fact, best) < 0) {
					best = fact;
				}
			}
		}
		if (best == null) {
			return Optional.empty();
		}
		long age = Math.max(0L, ctx.gameTime() - best.observedAtTick());
		double recency = Math.max(0.0, 1.0 - age / 900.0);
		double score = 12.0 + 15.0 * recency + 10.0 * best.confidence();
		Intent intent = new Intent(IntentKind.INVESTIGATE, Urgency.TACTICAL, best.target(),
				best.lastKnownPosition(), null, 1.0, "investigating last-known position");
		return Optional.of(new ScoredIntent(intent, score));
	}
}
