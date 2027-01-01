package dev.zbvirus.smartmobs.core.behavior.individual;

import java.util.List;
import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.BehaviorCatalog;

/** Default individual behavior catalog (reserved implementation name). */
public final class IndividualBehaviors implements BehaviorCatalog {
	private final List<Behavior> behaviors;

	public IndividualBehaviors() {
		this(defaultBehaviors());
	}

	public IndividualBehaviors(List<Behavior> behaviors) {
		this.behaviors = List.copyOf(Objects.requireNonNull(behaviors, "behaviors"));
	}

	public static IndividualBehaviors defaults() {
		return new IndividualBehaviors();
	}

	public static List<Behavior> defaultBehaviors() {
		return List.of(
				new DodgeBehavior(),
				new FleeBehavior(),
				new HideBehavior(),
				new RetreatBehavior(),
				new SeekShadeBehavior(),
				new SeekCoverBehavior(),
				new ProtectYoungBehavior(),
				new SeekGolemBehavior(),
				new InvestigateBehavior(),
				new EngageBehavior(),
				new IdleBehavior());
	}

	@Override
	public List<Behavior> behaviors() {
		return behaviors;
	}
}
