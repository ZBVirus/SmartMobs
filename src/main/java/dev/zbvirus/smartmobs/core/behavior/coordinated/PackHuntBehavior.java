package dev.zbvirus.smartmobs.core.behavior.coordinated;

import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.pack.PackAlphaPolicy;
import dev.zbvirus.smartmobs.core.pack.PackTargetPolicy;

/**
 * Wild pack hunt behavior for pack members/alpha. Only non-tamed pack hunters in a pack
 * with an alpha may propose {@link IntentKind#PACK_HUNT}; targets are vanilla prey or direct
 * attackers only, never proactively players, never tamed pets, and never demolition.
 */
public final class PackHuntBehavior implements Behavior {
	private final SmartMobsConfig config;

	public PackHuntBehavior(SmartMobsConfig config) {
		this.config = Objects.requireNonNull(config, "config");
	}

	public PackHuntBehavior() {
		this(SmartMobsConfig.defaults());
	}

	public SmartMobsConfig config() {
		return config;
	}

	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (ctx == null) {
			return Optional.empty();
		}
		if (!PackAlphaPolicy.isWildPackHunter(ctx.profile()) || ctx.profile().baby()) {
			return Optional.empty();
		}
		if (!CoordinatedSupport.isLeaderGroup(ctx.group())) {
			return Optional.empty();
		}
		if (CoordinatedSupport.allies(ctx.group(), ctx.self()).isEmpty()) {
			return Optional.empty();
		}
		Optional<String> levelKey = CoordinatedSupport.inferLevelKey(ctx);
		Optional<EntityRef> target;
		if (levelKey.isPresent()) {
			target = PackTargetPolicy.selectTarget(ctx.senses().selfPosition(), ctx.senses(), ctx.memory(),
					levelKey.get(), ctx.gameTime(), config);
		} else {
			target = PackTargetPolicy.selectPreyObservation(ctx.senses().selfPosition(), ctx.senses())
					.map(observation -> observation.entity());
		}
		if (target.isEmpty()) {
			return Optional.empty();
		}
		Vec3 destination = CoordinatedSupport.targetPosition(ctx, target.get()).orElse(null);
		Intent intent = new Intent(IntentKind.PACK_HUNT, Urgency.TACTICAL, target.get(), destination, null,
				1.15, "wild-pack-hunt");
		return Optional.of(new ScoredIntent(intent, 68.0));
	}
}
