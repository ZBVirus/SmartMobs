package dev.zbvirus.smartmobs.core.behavior.individual;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.Urgency;

/** Low-weight idle fallback proposal. */
public final class IdleBehavior implements Behavior {
	public static final double IDLE_SCORE = 0.5;

	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (ctx == null) {
			return Optional.empty();
		}
		Intent intent = new Intent(IntentKind.IDLE, Urgency.IDLE, null, null, null, 0.0, "idle fallback");
		return Optional.of(new ScoredIntent(intent, IDLE_SCORE));
	}
}
