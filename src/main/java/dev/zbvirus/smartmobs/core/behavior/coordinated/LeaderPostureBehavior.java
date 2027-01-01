package dev.zbvirus.smartmobs.core.behavior.coordinated;

import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.LeaderDetector;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.leader.LeaderPosturePolicy;
import dev.zbvirus.smartmobs.core.leader.LeaderRole;

/**
 * Leader-only posture behavior: kites with runtime KITE/SAFE_POINT destinations while the
 * group is present and fights only when cornered or the group is gone.
 */
public final class LeaderPostureBehavior implements Behavior {
	private final LeaderDetector detector;

	public LeaderPostureBehavior(LeaderDetector detector) {
		this.detector = Objects.requireNonNull(detector, "detector");
	}

	public LeaderDetector detector() {
		return detector;
	}

	@Override
	public Optional<ScoredIntent> propose(DecisionContext ctx) {
		if (ctx == null) {
			return Optional.empty();
		}
		if (!LeaderRole.isLeaderEntity(ctx.self(), ctx.profile(), detector, ctx.rules())) {
			return Optional.empty();
		}
		if (!LeaderRole.isGroupLeader(ctx.self(), ctx.group())) {
			return Optional.empty();
		}
		if (!CoordinatedSupport.isLeaderGroup(ctx.group())) {
			return Optional.empty();
		}
		return LeaderPosturePolicy.propose(ctx);
	}
}
