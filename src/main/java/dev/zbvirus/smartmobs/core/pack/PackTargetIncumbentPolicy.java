package dev.zbvirus.smartmobs.core.pack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.PackTargetReason;

/**
 * Pure pack shared-target stability policy.
 *
 * <p>One shared target state exists per pack. Direct-attacker proposals are safety
 * overrides processed immediately; follower prey sightings are bounded proposals resolved
 * at alpha refresh with a switch grace and distance margin. Unloaded targets are held
 * immutably for 40 ticks and unobserved targets until the 320-tick lease expires.
 */
public final class PackTargetIncumbentPolicy {
	/** Minimum target age before a prey challenger may replace the incumbent. */
	public static final int PACK_TARGET_SWITCH_GRACE_TICKS = 20;

	/** Challenger must be at least 20% closer to the alpha (0.8 squared distance factor). */
	public static final double PACK_TARGET_SWITCH_MARGIN = 0.20;

	/** Grace in ticks for an unloaded incumbent target. */
	public static final int PACK_TARGET_UNLOADED_GRACE_TICKS = 40;

	/** Target lease length in ticks without observation. */
	public static final int PACK_TARGET_LEASE_TICKS = 320;

	/** Maximum bounded target proposals stored per pack. */
	public static final int MAX_PACK_TARGET_PROPOSALS = 8;

	private static final Comparator<EntityRef> ENTITY_ORDER = Comparator
			.comparing((EntityRef ref) -> ref.id())
			.thenComparingInt(ref -> ref.kind().ordinal());

	private PackTargetIncumbentPolicy() {
	}

	/**
	 * Incumbent shared pack target state.
	 *
	 * @param target target entity
	 * @param lastKnownPosition last known target position
	 * @param sinceTick game time when the target was adopted
	 * @param leaseExpiresAtTick game time when the lease expires without observation
	 * @param unavailableSinceTick first tick the target was unloaded, or {@code -1}
	 * @param reason why the target is held
	 */
	public record PackTargetIncumbent(
			EntityRef target,
			Vec3 lastKnownPosition,
			long sinceTick,
			long leaseExpiresAtTick,
			long unavailableSinceTick,
			PackTargetReason reason) {
		public PackTargetIncumbent {
			Objects.requireNonNull(target, "target");
			Objects.requireNonNull(lastKnownPosition, "lastKnownPosition");
			if (sinceTick < 0) {
				throw new IllegalArgumentException("sinceTick must be non-negative");
			}
			if (leaseExpiresAtTick < 0) {
				throw new IllegalArgumentException("leaseExpiresAtTick must be non-negative");
			}
			if (unavailableSinceTick < -1) {
				throw new IllegalArgumentException("unavailableSinceTick must be >= -1");
			}
			Objects.requireNonNull(reason, "reason");
		}
	}

	/**
	 * Bounded pack target proposal.
	 *
	 * @param target proposed target
	 * @param position proposed target position
	 * @param observer member that observed the proposal
	 * @param observedAtTick game time of the observation or attack
	 * @param directAttacker whether this is a direct-attacker override proposal
	 * @param legal whether the target passed caller-supplied legality checks
	 * @param loaded whether the target is currently loaded/observed
	 */
	public record PackTargetProposal(
			EntityRef target,
			Vec3 position,
			EntityRef observer,
			long observedAtTick,
			boolean directAttacker,
			boolean legal,
			boolean loaded) {
		public PackTargetProposal {
			Objects.requireNonNull(target, "target");
			Objects.requireNonNull(position, "position");
			Objects.requireNonNull(observer, "observer");
			if (observedAtTick < 0) {
				throw new IllegalArgumentException("observedAtTick must be non-negative");
			}
		}
	}

	/**
	 * Fresh observation of the incumbent target.
	 *
	 * @param target observed target identity
	 * @param position current position
	 * @param loaded whether the target is loaded
	 * @param hardInvalid whether the target is dead, removed, tamed, boss, protected, or illegal
	 */
	public record TargetObservation(
			EntityRef target,
			Vec3 position,
			boolean loaded,
			boolean hardInvalid) {
		public TargetObservation {
			Objects.requireNonNull(target, "target");
			Objects.requireNonNull(position, "position");
		}
	}

	/** Result of resolving the pack's shared target. */
	public record PackTargetDecision(
			Optional<PackTargetIncumbent> incumbent,
			PackTargetReason reason,
			boolean changed) {
		public PackTargetDecision {
			Objects.requireNonNull(incumbent, "incumbent");
			Objects.requireNonNull(reason, "reason");
		}
	}

	/**
	 * Resolves the shared pack target for one refresh or immediate override.
	 *
	 * @param now current game time
	 * @param alphaRefresh whether this is an alpha refresh (prey proposals resolved)
	 * @param alphaPosition current alpha position
	 * @param incumbent current shared target when present
	 * @param incumbentObservation fresh observation of the incumbent target when available
	 * @param proposals member proposals
	 * @return target decision
	 */
	public static PackTargetDecision resolve(
			long now,
			boolean alphaRefresh,
			Vec3 alphaPosition,
			Optional<PackTargetIncumbent> incumbent,
			Optional<TargetObservation> incumbentObservation,
			Collection<PackTargetProposal> proposals) {
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		Objects.requireNonNull(alphaPosition, "alphaPosition");
		Objects.requireNonNull(incumbent, "incumbent");
		Objects.requireNonNull(incumbentObservation, "incumbentObservation");
		Objects.requireNonNull(proposals, "proposals");
		List<PackTargetProposal> bounded = boundedProposals(proposals);

		PackTargetIncumbent current = incumbent.orElse(null);
		TargetObservation observation = incumbentObservation.orElse(null);
		boolean invalid = current != null
				&& (now > current.leaseExpiresAtTick()
						|| (observation != null && observation.hardInvalid()));

		PackTargetProposal attacker = selectDirectAttacker(bounded);
		if (attacker != null) {
			PackTargetIncumbent base = invalid ? null : current;
			if (base == null || !base.target().equals(attacker.target())) {
				boolean previousWasAttacker = base != null && isAttackerReason(base.reason());
				PackTargetReason reason = previousWasAttacker ? PackTargetReason.NEWER_ATTACKER
						: PackTargetReason.DIRECT_ATTACKER;
				PackTargetIncumbent next = new PackTargetIncumbent(attacker.target(),
						attacker.position(), now, now + PACK_TARGET_LEASE_TICKS, -1, reason);
				return new PackTargetDecision(Optional.of(next), reason, true);
			}
			boolean attackedAgain = isAttackerReason(base.reason());
			PackTargetReason reason = attackedAgain ? PackTargetReason.NEWER_ATTACKER
					: PackTargetReason.DIRECT_ATTACKER;
			PackTargetIncumbent next = new PackTargetIncumbent(base.target(),
					attacker.position(), base.sinceTick(), now + PACK_TARGET_LEASE_TICKS,
					-1, reason);
			return new PackTargetDecision(Optional.of(next), reason, false);
		}

		if (invalid) {
			return new PackTargetDecision(Optional.empty(), PackTargetReason.LOST, true);
		}

		PackTargetIncumbent retained = current;
		if (retained != null) {
			if (observation == null) {
				// No observation yet: immutable until the lease expires without observation.
				return new PackTargetDecision(Optional.of(retained), retained.reason(), false);
			}
			if (!observation.loaded()) {
				long since = retained.unavailableSinceTick() >= 0
						? retained.unavailableSinceTick() : now;
				if (now - since >= PACK_TARGET_UNLOADED_GRACE_TICKS) {
					return new PackTargetDecision(Optional.empty(), PackTargetReason.LOST, true);
				}
				PackTargetIncumbent held = new PackTargetIncumbent(retained.target(),
						retained.lastKnownPosition(), retained.sinceTick(),
						retained.leaseExpiresAtTick(), since, PackTargetReason.RETAINED_GRACE);
				return new PackTargetDecision(Optional.of(held), PackTargetReason.RETAINED_GRACE, false);
			}
			// Loaded observation: reset unloaded grace and renew lease.
			Vec3 observedPosition = observation.position();
			long renewedLease = now + PACK_TARGET_LEASE_TICKS;
			boolean retainedAttacker = isAttackerReason(retained.reason());
			if (!retainedAttacker && alphaRefresh
					&& now - retained.sinceTick() >= PACK_TARGET_SWITCH_GRACE_TICKS) {
				PackTargetProposal challenger = selectPrey(bounded, alphaPosition, retained.target());
				if (challenger != null) {
					double incumbentDistanceSquared = alphaPosition.distanceSquared(observedPosition);
					double challengerDistanceSquared = alphaPosition.distanceSquared(challenger.position());
					double factor = 1.0 - PACK_TARGET_SWITCH_MARGIN;
					double threshold = incumbentDistanceSquared * factor * factor;
					if (challengerDistanceSquared < incumbentDistanceSquared
							&& challengerDistanceSquared <= threshold) {
						PackTargetIncumbent next = new PackTargetIncumbent(challenger.target(),
								challenger.position(), now, renewedLease, -1,
								PackTargetReason.PREY_NEAREST);
						return new PackTargetDecision(Optional.of(next), PackTargetReason.PREY_NEAREST,
								true);
					}
					return new PackTargetDecision(Optional.of(new PackTargetIncumbent(
							retained.target(), observedPosition, retained.sinceTick(), renewedLease, -1,
							PackTargetReason.RETAINED_MARGIN)), PackTargetReason.RETAINED_MARGIN, false);
				}
			}
			PackTargetReason reason = retainedAttacker ? retained.reason()
					: PackTargetReason.INCUMBENT_RETAINED;
			PackTargetIncumbent next = new PackTargetIncumbent(retained.target(), observedPosition,
					retained.sinceTick(), renewedLease, -1, reason);
			return new PackTargetDecision(Optional.of(next), reason, false);
		}

		if (alphaRefresh) {
			PackTargetProposal prey = selectPrey(bounded, alphaPosition, null);
			if (prey != null) {
				PackTargetIncumbent next = new PackTargetIncumbent(prey.target(), prey.position(),
						now, now + PACK_TARGET_LEASE_TICKS, -1, PackTargetReason.PREY_NEAREST);
				return new PackTargetDecision(Optional.of(next), PackTargetReason.PREY_NEAREST, true);
			}
		}
		return new PackTargetDecision(Optional.empty(), PackTargetReason.NONE, false);
	}

	private static final Comparator<PackTargetProposal> PROPOSAL_FRESHNESS_ORDER = (left, right) -> {
		int tick = Long.compare(right.observedAtTick(), left.observedAtTick());
		if (tick != 0) {
			return tick;
		}
		int observer = left.observer().id().compareTo(right.observer().id());
		if (observer != 0) {
			return observer;
		}
		return ENTITY_ORDER.compare(left.target(), right.target());
	};

	private static List<PackTargetProposal> boundedProposals(Collection<PackTargetProposal> proposals) {
		List<PackTargetProposal> attackers = new ArrayList<>();
		List<PackTargetProposal> prey = new ArrayList<>();
		for (PackTargetProposal proposal : proposals) {
			if (proposal == null) {
				throw new NullPointerException("proposals must not contain null");
			}
			if (proposalRank(proposal) == 0) {
				attackers.add(proposal);
			} else {
				prey.add(proposal);
			}
		}
		attackers.sort(PROPOSAL_FRESHNESS_ORDER);
		prey.sort(PROPOSAL_FRESHNESS_ORDER);
		List<PackTargetProposal> bounded = new ArrayList<>(
				Math.min(MAX_PACK_TARGET_PROPOSALS, attackers.size() + prey.size()));
		for (PackTargetProposal attacker : attackers) {
			if (bounded.size() >= MAX_PACK_TARGET_PROPOSALS) {
				break;
			}
			bounded.add(attacker);
		}
		for (PackTargetProposal candidate : prey) {
			if (bounded.size() >= MAX_PACK_TARGET_PROPOSALS) {
				break;
			}
			bounded.add(candidate);
		}
		return List.copyOf(bounded);
	}

	private static int proposalRank(PackTargetProposal proposal) {
		return proposal.directAttacker() && proposal.legal() ? 0 : 1;
	}

	private static boolean isAttackerReason(PackTargetReason reason) {
		return reason == PackTargetReason.DIRECT_ATTACKER
				|| reason == PackTargetReason.NEWER_ATTACKER;
	}

	private static PackTargetProposal selectDirectAttacker(List<PackTargetProposal> proposals) {
		PackTargetProposal best = null;
		for (PackTargetProposal proposal : proposals) {
			if (!proposal.directAttacker() || !proposal.legal()) {
				continue;
			}
			if (best == null || attackerOrder(proposal, best) < 0) {
				best = proposal;
			}
		}
		return best;
	}

	private static int attackerOrder(PackTargetProposal left, PackTargetProposal right) {
		int tick = Long.compare(right.observedAtTick(), left.observedAtTick());
		if (tick != 0) {
			return tick;
		}
		int observer = left.observer().id().compareTo(right.observer().id());
		if (observer != 0) {
			return observer;
		}
		return ENTITY_ORDER.compare(left.target(), right.target());
	}

	private static PackTargetProposal selectPrey(List<PackTargetProposal> proposals, Vec3 alphaPosition,
			EntityRef excludeTarget) {
		PackTargetProposal best = null;
		double bestDistance = Double.POSITIVE_INFINITY;
		for (PackTargetProposal proposal : proposals) {
			if (proposal.directAttacker() || !proposal.legal() || !proposal.loaded()) {
				continue;
			}
			if (excludeTarget != null && proposal.target().equals(excludeTarget)) {
				continue;
			}
			double distance = alphaPosition.distanceSquared(proposal.position());
			if (best == null) {
				best = proposal;
				bestDistance = distance;
				continue;
			}
			if (distance < bestDistance) {
				best = proposal;
				bestDistance = distance;
				continue;
			}
			if (distance == bestDistance) {
				int target = ENTITY_ORDER.compare(proposal.target(), best.target());
				if (target < 0 || (target == 0
						&& ENTITY_ORDER.compare(proposal.observer(), best.observer()) < 0)) {
					best = proposal;
					bestDistance = distance;
				}
			}
		}
		return best;
	}
}
