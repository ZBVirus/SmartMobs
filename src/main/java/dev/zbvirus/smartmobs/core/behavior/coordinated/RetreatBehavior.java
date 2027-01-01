package dev.zbvirus.smartmobs.core.behavior.coordinated;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.Vec3;

/** Follows a leader {@link DirectiveKind#RETREAT} directive using directive or ESCAPE/SAFE_POINT destinations. */
public final class RetreatBehavior implements Behavior {
	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (ctx == null || !CoordinatedSupport.isLeaderGroup(ctx.group())) {
			return Optional.empty();
		}
		Optional<GroupDirective> directive = ctx.group().directive();
		if (directive.isEmpty() || directive.get().kind() != DirectiveKind.RETREAT) {
			return Optional.empty();
		}
		GroupDirective active = directive.get();
		Vec3 destination = active.destination();
		if (destination == null) {
			Optional<DestinationCandidate> candidate = CoordinatedSupport.bestDestination(ctx.senses(),
					DestinationKind.ESCAPE, DestinationKind.SAFE_POINT, DestinationKind.HIDE);
			destination = candidate.map(DestinationCandidate::position).orElse(null);
		}
		if (destination == null) {
			// Never emit a RETREAT intent without a valid destination.
			return Optional.empty();
		}
		Intent intent = new Intent(IntentKind.RETREAT, active.urgency(), null, destination, null,
				1.2, "retreat-directive");
		return Optional.of(new ScoredIntent(intent, 82.0));
	}
}
