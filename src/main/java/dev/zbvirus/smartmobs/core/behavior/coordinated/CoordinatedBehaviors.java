package dev.zbvirus.smartmobs.core.behavior.coordinated;

import java.util.List;
import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.BehaviorCatalog;
import dev.zbvirus.smartmobs.core.api.LeaderDetector;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;

/**
 * Catalog of coordinated group and pack behaviors.
 *
 * <p>Behaviors are stateless strategy objects except for injected configuration/detector
 * dependencies. No static mutable state is used.
 */
public final class CoordinatedBehaviors implements BehaviorCatalog {
	private final List<Behavior> behaviors;

	public CoordinatedBehaviors(LeaderDetector leaderDetector, SmartMobsConfig config) {
		Objects.requireNonNull(leaderDetector, "leaderDetector");
		Objects.requireNonNull(config, "config");
		this.behaviors = List.of(
				new LeaderPostureBehavior(leaderDetector),
				new WaitForBackupBehavior(),
				new FlankBehavior(),
				new FocusTargetBehavior(),
				new RetreatBehavior(),
				new SeekCoverBehavior(),
				new CreeperDemolishBehavior(),
				new PackHuntBehavior(config));
	}

	public CoordinatedBehaviors(LeaderDetector leaderDetector) {
		this(leaderDetector, SmartMobsConfig.defaults());
	}

	public static CoordinatedBehaviors defaults(LeaderDetector leaderDetector) {
		return new CoordinatedBehaviors(leaderDetector, SmartMobsConfig.defaults());
	}

	@Override
	public List<Behavior> behaviors() {
		return behaviors;
	}
}
