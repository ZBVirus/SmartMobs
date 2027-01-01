package dev.zbvirus.smartmobs.core.behavior.coordinated;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.leader.LeaderRole;

/**
 * Leader-commanded creeper demolition proposal.
 *
 * <p>Only a follower with {@link MobCapability#CREEPER_DEMOLITION} in a leader group may
 * propose {@link IntentKind#DEMOLISH}. The intent requires {@code mobGriefing} to be true
 * and a current or last-known target/destination. This class never breaks blocks; runtime
 * adapters execute vanilla explosion behavior.
 */
public final class CreeperDemolishBehavior implements Behavior {
	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (ctx == null) {
			return Optional.empty();
		}
		if (CoordinatedSupport.hasActiveDirective(ctx)) {
			return Optional.empty();
		}
		if (!ctx.profile().alive() || ctx.profile().tamed() || ctx.profile().neutral()) {
			return Optional.empty();
		}
		if (!ctx.profile().has(MobCapability.CREEPER_DEMOLITION)) {
			return Optional.empty();
		}
		if (!ctx.rules().mobGriefing()) {
			return Optional.empty();
		}
		if (!CoordinatedSupport.isLeaderGroup(ctx.group())) {
			return Optional.empty();
		}
		if (LeaderRole.isGroupLeader(ctx.self(), ctx.group())) {
			return Optional.empty();
		}
		Optional<EntityRef> target = CoordinatedSupport.effectiveTarget(ctx);
		if (target.isEmpty()) {
			return Optional.empty();
		}
		Vec3 destination = ctx.group().directive()
				.map(directive -> directive.destination())
				.orElse(null);
		if (destination == null) {
			destination = CoordinatedSupport.targetPosition(ctx, target.get()).orElse(null);
		}
		if (destination == null) {
			return Optional.empty();
		}
		Intent intent = new Intent(IntentKind.DEMOLISH, Urgency.SURVIVAL, target.get(), destination, null,
				1.0, "leader-commanded-demolish");
		return Optional.of(new ScoredIntent(intent, 88.0));
	}
}
