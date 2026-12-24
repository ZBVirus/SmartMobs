package dev.zbvirus.smartmobs.core.behavior.individual;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.ProjectileThreat;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Urgency;

/** Projectile dodge proposal limited to projectiles owned by the current target/attacker. */
public final class DodgeBehavior implements Behavior {
	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (!IndividualSupport.aliveAndNotBoss(ctx)) {
			return Optional.empty();
		}
		if (!ctx.profile().has(MobCapability.PROJECTILE_DODGE)) {
			return Optional.empty();
		}
		Set<UUID> allowedOwners = new HashSet<>();
		if (ctx.senses().currentTarget() != null) {
			allowedOwners.add(ctx.senses().currentTarget().entity().id());
		}
		for (int i = 0; i < ctx.memory().attackerGrudges().size(); i++) {
			ThreatFact fact = ctx.memory().attackerGrudges().get(i);
			allowedOwners.add(fact.target().id());
		}
		for (int i = 0; i < ctx.senses().threats().size(); i++) {
			ThreatFact fact = ctx.senses().threats().get(i);
			allowedOwners.add(fact.target().id());
		}
		ProjectileThreat incoming = null;
		for (int i = 0; i < ctx.senses().projectiles().size(); i++) {
			ProjectileThreat threat = ctx.senses().projectiles().get(i);
			EntityRef owner = threat.owner();
			if (owner == null || !allowedOwners.contains(owner.id())) {
				continue;
			}
			if (IndividualSupport.isExcludedOwner(ctx, owner)) {
				continue;
			}
			if (incoming == null || threat.ticksToImpact() < incoming.ticksToImpact()) {
				incoming = threat;
			}
		}
		if (incoming == null) {
			return Optional.empty();
		}
		DestinationCandidate destination = IndividualSupport.bestDestination(ctx,
				DestinationKind.ESCAPE, DestinationKind.SAFE_POINT, DestinationKind.COVER);
		double urgencyScore = Math.max(0.0, 20.0 - incoming.ticksToImpact()) * 2.0;
		double qualityBonus = destination == null ? 0.0
				: 10.0 * IndividualSupport.effectiveQuality(ctx, destination);
		double score = 55.0 + urgencyScore + qualityBonus;
		Urgency urgency = incoming.ticksToImpact() <= 10 ? Urgency.EMERGENCY : Urgency.SURVIVAL;
		Intent intent = new Intent(IntentKind.DODGE, urgency, incoming.owner(),
				destination == null ? null : destination.position(), null, 1.4,
				"dodging incoming projectile");
		return Optional.of(new ScoredIntent(intent, score));
	}
}
