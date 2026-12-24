package dev.zbvirus.smartmobs.core.behavior.coordinated;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;

/** Follows a leader {@link DirectiveKind#FOCUS_TARGET} directive. */
public final class FocusTargetBehavior implements Behavior {
	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (ctx == null || !CoordinatedSupport.isLeaderGroup(ctx.group())) {
			return Optional.empty();
		}
		Optional<GroupDirective> directive = ctx.group().directive();
		if (directive.isEmpty() || directive.get().kind() != DirectiveKind.FOCUS_TARGET) {
			return Optional.empty();
		}
		GroupDirective active = directive.get();
		EntityRef target = active.target() != null
				? active.target()
				: CoordinatedSupport.effectiveTarget(ctx).orElse(null);
		if (target == null) {
			return Optional.empty();
		}
		Intent intent = new Intent(IntentKind.ENGAGE, active.urgency(), target, active.destination(), null,
				1.05, "focus-target-directive");
		return Optional.of(new ScoredIntent(intent, 66.0));
	}
}
