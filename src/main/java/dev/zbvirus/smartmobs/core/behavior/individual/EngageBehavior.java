package dev.zbvirus.smartmobs.core.behavior.individual;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;

/** Normal hostile engagement proposal when a valid visible or remembered target exists. */
public final class EngageBehavior implements Behavior {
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
				|| ctx.profile().has(MobCapability.CREEPER_DEMOLITION)
				|| ctx.profile().has(MobCapability.PACK_HUNTER))) {
			return Optional.empty();
		}
		EntityRef target = IndividualSupport.engageTarget(ctx);
		if (target == null) {
			return Optional.empty();
		}
		Vec3 targetPos = IndividualSupport.targetPosition(ctx, target);
		double proximity = targetPos == null ? 0.5
				: IndividualSupport.proximity(ctx.senses().selfPosition(), targetPos);
		double health = ctx.senses().healthFraction();
		double healthScale = 0.6 + 0.4 * health;
		double score = (30.0 + 15.0 * proximity) * healthScale;
		Intent intent = new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, target, null, null, 1.15,
				"engaging target");
		return Optional.of(new ScoredIntent(intent, score));
	}
}
