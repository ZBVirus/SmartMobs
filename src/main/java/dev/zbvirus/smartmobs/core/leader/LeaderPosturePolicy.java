package dev.zbvirus.smartmobs.core.leader;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Urgency;

/**
 * Pure leader posture policy.
 *
 * <p>A leader stays back, keeps distance/line of sight, kites using runtime-supplied
 * {@link DestinationKind#KITE} or {@link DestinationKind#SAFE_POINT} destinations, and lets
 * the group fight. It proposes fighting only when cornered (no kite/safe destination while
 * a target is present) or when the group is gone (no followers remain). No backward gait or
 * extra abilities are modeled here.
 */
public final class LeaderPosturePolicy {
	private static final Comparator<ThreatFact> THREAT_ORDER = ThreatFact.PRECEDENCE;
	private static final Comparator<DestinationCandidate> KITE_ORDER = Comparator
			.comparingDouble(DestinationCandidate::quality).reversed()
			.thenComparingInt(candidate -> candidate.kind() == DestinationKind.KITE ? 0 : 1)
			.thenComparingDouble(candidate -> candidate.position().x())
			.thenComparingDouble(candidate -> candidate.position().y())
			.thenComparingDouble(candidate -> candidate.position().z());

	private LeaderPosturePolicy() {
	}

	/** Leader posture outcome. */
	public enum Posture {
		/** Related but no target to kite or fight; directives may still drive the leader. */
		COMMAND,
		/** Target present, group present, and a kite/safe destination is available. */
		KITE,
		/** Target present and the leader is cornered or the group is gone. */
		FIGHT
	}

	/** Immutable posture decision with the chosen runtime destination. */
	public record PosturePlan(
			Posture posture,
			DestinationCandidate destination,
			EntityRef target,
			Urgency urgency,
			double score,
			String reason) {
		public PosturePlan {
			Objects.requireNonNull(posture, "posture");
			Objects.requireNonNull(urgency, "urgency");
			if (!Double.isFinite(score)) {
				throw new IllegalArgumentException("score must be finite");
			}
			Objects.requireNonNull(reason, "reason");
		}

		/** Converts this plan into a scored intent, or empty for a COMMAND posture. */
		public Optional<ScoredIntent> toScoredIntent() {
			return switch (posture) {
				case COMMAND -> Optional.empty();
				case KITE -> {
					if (destination == null) {
						yield Optional.empty();
					}
					Intent intent = new Intent(IntentKind.KITE, urgency, target, destination.position(), null,
							1.1, reason);
					yield Optional.of(new ScoredIntent(intent, score));
				}
				case FIGHT -> {
					if (target == null) {
						yield Optional.empty();
					}
					Intent intent = new Intent(IntentKind.ENGAGE, urgency, target, null, null, 1.0, reason);
					yield Optional.of(new ScoredIntent(intent, score));
				}
			};
		}
	}

	/**
	 * Returns whether the group has at least one follower besides the leader. A group with
	 * only a leader reference is considered gone for posture purposes.
	 */
	public static boolean groupPresent(GroupView group) {
		Objects.requireNonNull(group, "group");
		if (group.leader().isEmpty()) {
			return false;
		}
		EntityRef leader = group.leader().get();
		for (EntityRef member : group.members()) {
			if (!member.equals(leader)) {
				return true;
			}
		}
		return false;
	}

	/** Returns whether the snapshot carries a visible target or threat observation. */
	public static boolean hasTarget(SenseSnapshot senses) {
		Objects.requireNonNull(senses, "senses");
		return senses.currentTarget() != null || !senses.threats().isEmpty();
	}

	/**
	 * Returns whether the snapshot has a target with direct line of sight. A target known
	 * only from shared board/memory threat facts has no LOS and must not cause a cornered
	 * fight posture.
	 */
	public static boolean hasVisibleTarget(SenseSnapshot senses) {
		Objects.requireNonNull(senses, "senses");
		return senses.currentTarget() != null;
	}

	/**
	 * Resolves the current target reference: visible current target first, otherwise the
	 * highest-precedence threat observation. Does not require leader line of sight beyond
	 * the supplied snapshot.
	 */
	public static Optional<EntityRef> targetRef(SenseSnapshot senses) {
		Objects.requireNonNull(senses, "senses");
		if (senses.currentTarget() != null) {
			return Optional.of(senses.currentTarget().entity());
		}
		return senses.threats().stream()
				.filter(Objects::nonNull)
				.min(THREAT_ORDER)
				.map(ThreatFact::target);
	}

	/** Selects the best runtime-supplied KITE or SAFE_POINT destination. */
	public static Optional<DestinationCandidate> selectKiteDestination(SenseSnapshot senses) {
		Objects.requireNonNull(senses, "senses");
		return senses.destinations().stream()
				.filter(Objects::nonNull)
				.filter(candidate -> candidate.kind() == DestinationKind.KITE
						|| candidate.kind() == DestinationKind.SAFE_POINT)
				.min(KITE_ORDER);
	}

	/**
	 * A leader is cornered only when it has a visible (LOS) target and no KITE/SAFE_POINT
	 * destination is available.
	 */
	public static boolean isCornered(SenseSnapshot senses) {
		Objects.requireNonNull(senses, "senses");
		if (!hasVisibleTarget(senses)) {
			return false;
		}
		return selectKiteDestination(senses).isEmpty();
	}

	/** Computes the current leader posture from pure snapshot and group inputs. */
	public static Posture decide(SenseSnapshot senses, GroupView group) {
		Objects.requireNonNull(senses, "senses");
		Objects.requireNonNull(group, "group");
		if (!hasTarget(senses)) {
			return Posture.COMMAND;
		}
		if (!hasVisibleTarget(senses)) {
			// Shared-board/memory knowledge without LOS: kite if possible, otherwise command.
			return selectKiteDestination(senses).isPresent() ? Posture.KITE : Posture.COMMAND;
		}
		if (!groupPresent(group)) {
			return Posture.FIGHT;
		}
		if (selectKiteDestination(senses).isPresent()) {
			return Posture.KITE;
		}
		return Posture.FIGHT;
	}

	/** Builds a full posture plan for a leader decision context. */
	public static PosturePlan plan(DecisionContext ctx) {
		Objects.requireNonNull(ctx, "ctx");
		Posture posture = decide(ctx.senses(), ctx.group());
		Optional<EntityRef> target = targetRef(ctx.senses());
		return switch (posture) {
			case COMMAND -> new PosturePlan(Posture.COMMAND, null, target.orElse(null), Urgency.IDLE, 0.0,
					"leader-command");
			case KITE -> {
				DestinationCandidate destination = selectKiteDestination(ctx.senses()).orElse(null);
				yield new PosturePlan(Posture.KITE, destination, target.orElse(null), Urgency.TACTICAL, 62.0,
						"leader-kite");
			}
			case FIGHT -> {
				boolean cornered = isCornered(ctx.senses());
				Urgency urgency = cornered ? Urgency.SURVIVAL : Urgency.TACTICAL;
				double score = cornered ? 78.0 : 70.0;
				String reason = cornered ? "leader-cornered-fight" : "leader-group-gone-fight";
				yield new PosturePlan(Posture.FIGHT, null, target.orElse(null), urgency, score, reason);
			}
		};
	}

	/** Proposes the leader posture intent directly, or empty for COMMAND/no target. */
	public static Optional<ScoredIntent> propose(DecisionContext ctx) {
		return plan(ctx).toScoredIntent();
	}

	/** Returns all destination candidates matching KITE or SAFE_POINT for tests/inspection. */
	public static List<DestinationCandidate> kiteCandidates(SenseSnapshot senses) {
		Objects.requireNonNull(senses, "senses");
		return senses.destinations().stream()
				.filter(Objects::nonNull)
				.filter(candidate -> candidate.kind() == DestinationKind.KITE
						|| candidate.kind() == DestinationKind.SAFE_POINT)
				.sorted(KITE_ORDER)
				.toList();
	}
}
