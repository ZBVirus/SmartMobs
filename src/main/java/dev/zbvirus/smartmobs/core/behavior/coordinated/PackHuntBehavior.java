package dev.zbvirus.smartmobs.core.behavior.coordinated;

import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.PackAuthority;
import dev.zbvirus.smartmobs.core.api.PackTargetAuthority;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.pack.PackAlphaPolicy;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;

/**
 * Wild pack hunt behavior for pack members/alpha. Only non-tamed adult pack hunters with a
 * pack shared-target authority may propose {@link IntentKind#PACK_HUNT}. Targets come solely
 * from {@link PackAuthority#target()}; there is no local target selection here.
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
		if (!PackAlphaPolicy.isWildPackHunter(ctx.profile()) || ctx.profile().baby()
				|| ctx.profile().neutral() || ctx.profile().has(MobCapability.BOSS)
				|| ProtectionPolicy.isUnknownFallback(ctx.profile())) {
			return Optional.empty();
		}
		Optional<PackAuthority> pack = ctx.groupAuthority().pack();
		if (pack.isEmpty()) {
			return Optional.empty();
		}
		Optional<PackTargetAuthority> sharedTarget = pack.get().target();
		if (sharedTarget.isEmpty()) {
			return Optional.empty();
		}
		EntityRef target = sharedTarget.get().target();
		Vec3 destination = CoordinatedSupport.targetPosition(ctx, target)
				.orElse(sharedTarget.get().lastKnownPosition());
		Intent intent = new Intent(IntentKind.PACK_HUNT, Urgency.TACTICAL, target, destination, null,
				1.15, "wild-pack-hunt");
		return Optional.of(new ScoredIntent(intent, 68.0));
	}
}
