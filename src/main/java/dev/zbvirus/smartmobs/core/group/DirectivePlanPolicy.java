package dev.zbvirus.smartmobs.core.group;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.DirectiveChangeKind;
import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;

/**
 * Pure leader directive plan stability policy.
 *
 * <p>The policy owns a single leader's plan (no cross-leader arbitration), renews leases
 * without semantic change, and applies health, cover, destination, and target hysteresis.
 */
public final class DirectivePlanPolicy {
	/** Directive lease length in ticks (two maximum decision intervals). */
	public static final int DIRECTIVE_LEASE_TICKS = 320;

	/** Minimum dwell in ticks before downgrading a higher-priority order. */
	public static final int DIRECTIVE_MIN_DWELL_TICKS = 40;

	/** Health fraction hysteresis above the retreat threshold. */
	public static final double HEALTH_HYSTERESIS = 0.10;

	/** Health fraction at which cover is entered. */
	public static final double COVER_ENTER_HEALTH = 0.65;

	/** Health fraction at which cover may be left. */
	public static final double COVER_EXIT_HEALTH = 0.75;

	/** Minimum ticks a destination is held before a quality upgrade may switch it. */
	public static final int DIRECTIVE_DESTINATION_DWELL_TICKS = 40;

	/** Required fractional quality advantage before switching destinations. */
	public static final double DIRECTIVE_DESTINATION_MARGIN = 0.20;

	/**
	 * Grace in ticks for an unavailable incumbent target before it is lost.
	 *
	 * <p>Applies equally to unloaded and loaded-but-unseen incumbent targets: callers
	 * signal both through {@code TargetState.valid=true, loaded=false}.
	 */
	public static final int DIRECTIVE_TARGET_UNAVAILABLE_GRACE_TICKS = 40;

	/** Destination distance threshold above which destinations count as changed. */
	public static final double DESTINATION_CHANGE_EPSILON = 0.1;

	private static final Comparator<DestinationCandidate> DESTINATION_ORDER = Comparator
			.comparingDouble(DestinationCandidate::quality).reversed()
			.thenComparingInt(candidate -> kindPriority(candidate.kind()))
			.thenComparingDouble(candidate -> candidate.position().x())
			.thenComparingDouble(candidate -> candidate.position().y())
			.thenComparingDouble(candidate -> candidate.position().z());

	private DirectivePlanPolicy() {
	}

	/**
	 * Current target state supplied by the caller.
	 *
	 * <p>{@code valid=true, loaded=false} represents an incumbent target that still exists
	 * and is legal but cannot currently be resolved to a loaded entity; it covers both
	 * unloaded and loaded-but-unseen targets and uses the same 40-tick
	 * {@link #DIRECTIVE_TARGET_UNAVAILABLE_GRACE_TICKS} grace.
	 */
	public record TargetState(EntityRef target, boolean valid, boolean loaded) {
		public TargetState {
			Objects.requireNonNull(target, "target");
		}

		public static TargetState none() {
			return new TargetState(new EntityRef(new java.util.UUID(0L, 0L), dev.zbvirus.smartmobs.core.api.EntityKind.OTHER),
					false, false);
		}
	}

	/** Inputs for resolving one leader's directive plan. */
	public record Request(
			long now,
			EntityRef leader,
			boolean leaderEligible,
			boolean hasFollowers,
			OrganizationProfile organization,
			double healthFraction,
			boolean coverCapable,
			Optional<TargetState> target,
			boolean currentDestinationSafe,
			List<DestinationCandidate> destinations) {
		public Request {
			if (now < 0) {
				throw new IllegalArgumentException("now must be non-negative");
			}
			Objects.requireNonNull(leader, "leader");
			Objects.requireNonNull(organization, "organization");
			if (!Double.isFinite(healthFraction) || healthFraction < 0.0 || healthFraction > 1.0) {
				throw new IllegalArgumentException("healthFraction must be in [0, 1]");
			}
			Objects.requireNonNull(target, "target");
			destinations = List.copyOf(Objects.requireNonNull(destinations, "destinations"));
			for (DestinationCandidate candidate : destinations) {
				if (candidate == null) {
					throw new NullPointerException("destinations must not contain null");
				}
			}
		}
	}

	/** Result of resolving a plan: the new plan and how it changed. */
	public record Update(
			Optional<DirectivePlan> plan,
			DirectiveChangeKind changeKind,
			DirectiveRationale rationale,
			DirectiveDiff diff) {
		public Update {
			Objects.requireNonNull(plan, "plan");
			Objects.requireNonNull(changeKind, "changeKind");
			Objects.requireNonNull(rationale, "rationale");
			Objects.requireNonNull(diff, "diff");
		}
	}

	/**
	 * Resolves the leader's directive plan for one tick.
	 *
	 * @param incumbent current plan when present
	 * @param request caller-supplied inputs (no world access)
	 * @return plan update
	 */
	public static Update resolve(Optional<DirectivePlan> incumbent, Request request) {
		Objects.requireNonNull(incumbent, "incumbent");
		Objects.requireNonNull(request, "request");
		Optional<DirectivePlan> current = incumbent;
		if (current.isPresent() && !current.get().directive().issuer().equals(request.leader())) {
			// Leader-scoped plan: never arbitrate or resolve another leader's plan.
			current = Optional.empty();
		}

		if (current.isPresent() && request.now() > current.get().leaseExpiresAtTick()) {
			return cleared(current, DirectiveChangeKind.EXPIRED, DirectiveRationale.LEASE_EXPIRED);
		}
		if (!request.leaderEligible()) {
			return cleared(current, DirectiveChangeKind.CLEARED, DirectiveRationale.LEADER_INELIGIBLE);
		}
		if (!request.hasFollowers()) {
			return cleared(current, DirectiveChangeKind.CLEARED, DirectiveRationale.NO_FOLLOWERS);
		}

		long now = request.now();
		TargetResolution target = resolveTarget(current, request, now);
		DirectiveKind incumbentKind = current.map(plan -> plan.directive().kind()).orElse(null);
		long age = current.map(plan -> now - plan.adoptedAtTick()).orElse(0L);
		double health = request.healthFraction();
		double retreatThreshold = request.organization().retreatHealthThreshold();

		DirectiveKind desired = null;
		DirectiveRationale base = null;
		DirectiveRationale failure = DirectiveRationale.TARGET_LOST;

		if (health <= retreatThreshold) {
			desired = DirectiveKind.RETREAT;
			base = DirectiveRationale.LOW_HEALTH;
			failure = DirectiveRationale.NO_DESTINATION;
		} else if (incumbentKind == DirectiveKind.RETREAT
				&& (health < retreatThreshold + HEALTH_HYSTERESIS || age < DIRECTIVE_MIN_DWELL_TICKS)) {
			desired = DirectiveKind.RETREAT;
			base = DirectiveRationale.RETAINED_HEALTH_DWELL;
			failure = DirectiveRationale.NO_DESTINATION;
		} else if (incumbentKind == DirectiveKind.RETREAT) {
			if (request.coverCapable() && health < COVER_EXIT_HEALTH) {
				desired = DirectiveKind.SEEK_COVER;
				base = DirectiveRationale.COVER;
				failure = DirectiveRationale.NO_DESTINATION;
			} else if (target.usable()) {
				desired = DirectiveKind.FOCUS_TARGET;
				base = DirectiveRationale.TARGET;
			}
		} else if (incumbentKind == DirectiveKind.SEEK_COVER) {
			if (health < COVER_EXIT_HEALTH || age < DIRECTIVE_MIN_DWELL_TICKS) {
				desired = DirectiveKind.SEEK_COVER;
				base = DirectiveRationale.RETAINED_COVER_DWELL;
				failure = DirectiveRationale.NO_DESTINATION;
			} else if (target.usable()) {
				desired = DirectiveKind.FOCUS_TARGET;
				base = DirectiveRationale.TARGET;
			}
		} else if (request.coverCapable() && health < COVER_ENTER_HEALTH) {
			desired = DirectiveKind.SEEK_COVER;
			base = DirectiveRationale.COVER;
			failure = DirectiveRationale.NO_DESTINATION;
		} else if (target.usable()) {
			desired = DirectiveKind.FOCUS_TARGET;
			base = DirectiveRationale.TARGET;
		}

		DestinationChoice destination = null;
		DirectiveRationale reason = base;

		if (desired == DirectiveKind.RETREAT) {
			destination = chooseDestination(current, now, DirectiveKind.RETREAT,
					request, true, request.currentDestinationSafe());
			if (destination == null) {
				if (request.coverCapable() && health < COVER_EXIT_HEALTH) {
					desired = DirectiveKind.SEEK_COVER;
					base = DirectiveRationale.NO_DESTINATION;
					failure = DirectiveRationale.NO_DESTINATION;
				} else if (target.usable()) {
					desired = DirectiveKind.FOCUS_TARGET;
					base = DirectiveRationale.NO_DESTINATION;
					failure = DirectiveRationale.NO_DESTINATION;
				} else {
					desired = null;
					failure = DirectiveRationale.NO_DESTINATION;
				}
				reason = base;
			} else if (destination.replacedUnsafe) {
				reason = DirectiveRationale.DESTINATION_UNSAFE;
			} else {
				reason = base;
			}
		}

		if (desired == DirectiveKind.SEEK_COVER) {
			destination = chooseDestination(current, now, DirectiveKind.SEEK_COVER,
					request, false, request.currentDestinationSafe());
			if (destination == null) {
				if (target.usable()) {
					desired = DirectiveKind.FOCUS_TARGET;
					reason = DirectiveRationale.NO_DESTINATION;
					failure = DirectiveRationale.NO_DESTINATION;
				} else {
					desired = null;
					failure = DirectiveRationale.NO_DESTINATION;
				}
			} else if (destination.replacedUnsafe) {
				reason = DirectiveRationale.DESTINATION_UNSAFE;
			} else {
				reason = base;
			}
		}

		if (desired == DirectiveKind.FOCUS_TARGET) {
			if (!target.usable()) {
				desired = null;
				failure = DirectiveRationale.TARGET_LOST;
			} else {
				if (reason == null) {
					reason = DirectiveRationale.TARGET;
				}
				destination = null;
			}
		}

		if (desired == null) {
			return cleared(current, DirectiveChangeKind.CLEARED,
					failure != null ? failure : DirectiveRationale.TARGET_LOST);
		}

		EntityRef directiveTarget;
		if (desired == DirectiveKind.FOCUS_TARGET) {
			directiveTarget = target.entity();
		} else {
			directiveTarget = target.usable() ? target.entity() : null;
		}
		Vec3 destinationPoint = destination == null ? null : destination.point;
		DestinationKind destinationKind = destination == null ? null : destination.kind;
		double destinationQuality = destination == null ? 0.0 : destination.quality;
		long destinationSince = destination == null ? 0L : destination.sinceTick;
		long unavailableSince = target.usable() && target.unavailableSinceTick >= 0
				? target.unavailableSinceTick : -1L;

		GroupDirective candidate = new GroupDirective(desired, request.leader(), directiveTarget,
				destinationPoint, urgencyFor(desired), now);

		if (current.isPresent()
				&& semanticallySame(current.get(), candidate, destinationKind, destinationQuality)) {
			DirectivePlan plan = new DirectivePlan(current.get().directive(), current.get().epoch(),
					now + DIRECTIVE_LEASE_TICKS, current.get().adoptedAtTick(), now,
					current.get().rationale(), current.get().destinationKind(),
					current.get().destinationQuality(), current.get().destinationSinceTick(),
					unavailableSince);
			DirectiveDiff diff = new DirectiveDiff(false, false, false, false, false, true);
			return new Update(Optional.of(plan), DirectiveChangeKind.RENEWED,
					current.get().rationale(), diff);
		}

		long epoch = current.map(plan -> plan.epoch() + 1).orElse(1L);
		DirectivePlan plan = new DirectivePlan(candidate, epoch, now + DIRECTIVE_LEASE_TICKS,
				now, now, reason, destinationKind, destinationQuality, destinationSince,
				unavailableSince);
		DirectiveChangeKind kind = current.isPresent() ? DirectiveChangeKind.CHANGED
				: DirectiveChangeKind.ISSUED;
		return new Update(Optional.of(plan), kind, reason, diff(current.orElse(null), plan));
	}

	/** Returns the directive visible to followers; a leader never receives its own order as a follower. */
	public static Optional<GroupDirective> visibleDirective(Optional<DirectivePlan> plan, boolean selfIsLeader) {
		Objects.requireNonNull(plan, "plan");
		if (selfIsLeader) {
			return Optional.empty();
		}
		return plan.map(DirectivePlan::directive);
	}

	private static boolean semanticallySame(DirectivePlan before, GroupDirective after,
			DestinationKind nextKind, double nextQuality) {
		GroupDirective prior = before.directive();
		if (prior.kind() != after.kind()) {
			return false;
		}
		if (!Objects.equals(prior.target(), after.target())) {
			return false;
		}
		if (prior.urgency() != after.urgency()) {
			return false;
		}
		Vec3 priorDestination = prior.destination();
		Vec3 nextDestination = after.destination();
		if ((priorDestination == null) != (nextDestination == null)) {
			return false;
		}
		if (priorDestination == null) {
			return true;
		}
		if (before.destinationKind() != nextKind
				|| Double.compare(before.destinationQuality(), nextQuality) != 0) {
			return false;
		}
		return priorDestination.distance(nextDestination) <= DESTINATION_CHANGE_EPSILON;
	}

	private static DirectiveDiff diff(DirectivePlan before, DirectivePlan after) {
		if (before == null && after == null) {
			return DirectiveDiff.none();
		}
		GroupDirective prior = before == null ? null : before.directive();
		GroupDirective next = after == null ? null : after.directive();
		boolean kindChanged = prior == null || next == null || prior.kind() != next.kind();
		boolean targetChanged = prior == null || next == null
				|| !Objects.equals(prior.target(), next.target());
		boolean destinationChanged = prior == null || next == null
				|| destinationChanged(prior, next, before, after);
		boolean urgencyChanged = prior == null || next == null || prior.urgency() != next.urgency();
		boolean semantic = kindChanged || targetChanged || destinationChanged || urgencyChanged;
		return new DirectiveDiff(semantic, kindChanged, targetChanged, destinationChanged,
				urgencyChanged, false);
	}

	private static boolean destinationChanged(GroupDirective prior, GroupDirective next,
			DirectivePlan before, DirectivePlan after) {
		Vec3 left = prior.destination();
		Vec3 right = next.destination();
		if ((left == null) != (right == null)) {
			return true;
		}
		if (left == null) {
			return false;
		}
		return left.distance(right) > DESTINATION_CHANGE_EPSILON
				|| before.destinationKind() != after.destinationKind()
				|| Double.compare(before.destinationQuality(), after.destinationQuality()) != 0;
	}

	private static Update cleared(Optional<DirectivePlan> current, DirectiveChangeKind kind,
			DirectiveRationale rationale) {
		DirectiveDiff diff;
		if (current.isEmpty()) {
			diff = DirectiveDiff.none();
		} else {
			DirectivePlan before = current.get();
			GroupDirective directive = before.directive();
			diff = new DirectiveDiff(true, true, directive.target() != null,
					directive.destination() != null, true, false);
		}
		return new Update(Optional.empty(), kind, rationale, diff);
	}

	/**
	 * Resolves target usability, applying the shared unloaded/unseen grace to any valid
	 * incumbent target reported as {@code loaded=false}.
	 */
	private static TargetResolution resolveTarget(Optional<DirectivePlan> current, Request request, long now) {
		if (request.target().isEmpty()) {
			return TargetResolution.lost();
		}
		TargetState state = request.target().get();
		if (!state.valid()) {
			return TargetResolution.lost();
		}
		if (state.loaded()) {
			return new TargetResolution(state.target(), true, -1L);
		}
		DirectivePlan incumbent = current.orElse(null);
		if (incumbent != null && state.target().equals(incumbent.directive().target())) {
			long since = incumbent.targetUnavailableSinceTick() >= 0
					? incumbent.targetUnavailableSinceTick() : now;
			if (now - since >= DIRECTIVE_TARGET_UNAVAILABLE_GRACE_TICKS) {
				return TargetResolution.lost();
			}
			return new TargetResolution(state.target(), true, since);
		}
		return TargetResolution.lost();
	}

	private static DestinationChoice chooseDestination(Optional<DirectivePlan> current, long now,
			DirectiveKind orderKind, Request request, boolean retreatOrder, boolean currentSafe) {
		List<DestinationCandidate> candidates = new ArrayList<>();
		for (DestinationCandidate candidate : request.destinations()) {
			if (retreatOrder) {
				if (candidate.kind() == DestinationKind.ESCAPE
						|| candidate.kind() == DestinationKind.SAFE_POINT) {
					candidates.add(candidate);
				}
			} else if (candidate.kind() == DestinationKind.COVER) {
				candidates.add(candidate);
			}
		}
		candidates.sort(DESTINATION_ORDER);
		DestinationCandidate best = candidates.isEmpty() ? null : candidates.get(0);

		DirectivePlan incumbent = current.orElse(null);
		boolean currentValid = incumbent != null
				&& incumbent.directive().kind() == orderKind
				&& incumbent.directive().destination() != null
				&& incumbent.destinationKind() != null
				&& allowedKind(incumbent.destinationKind(), retreatOrder)
				&& currentSafe;
		if (currentValid) {
			Vec3 currentPoint = incumbent.directive().destination();
			if (best == null) {
				return new DestinationChoice(currentPoint, incumbent.destinationKind(),
						incumbent.destinationQuality(), incumbent.destinationSinceTick(),
						true, false);
			}
			double currentQuality = incumbent.destinationQuality();
			boolean pastDwell = now - incumbent.destinationSinceTick() >= DIRECTIVE_DESTINATION_DWELL_TICKS;
			boolean advantage = best.quality() > currentQuality
					&& best.quality() >= currentQuality * (1.0 + DIRECTIVE_DESTINATION_MARGIN);
			if (!pastDwell || !advantage) {
				return new DestinationChoice(currentPoint, incumbent.destinationKind(),
						currentQuality, incumbent.destinationSinceTick(), true, false);
			}
			boolean changedPoint = currentPoint.distance(best.position()) > DESTINATION_CHANGE_EPSILON;
			return new DestinationChoice(best.position(), best.kind(), best.quality(),
					changedPoint ? now : incumbent.destinationSinceTick(), true, false);
		}
		if (best == null) {
			return null;
		}
		boolean hadDestination = incumbent != null && incumbent.directive().destination() != null;
		boolean replacedUnsafe = hadDestination && !currentSafe;
		boolean samePoint = hadDestination
				&& incumbent.directive().destination().distance(best.position()) <= DESTINATION_CHANGE_EPSILON
				&& incumbent.destinationKind() == best.kind();
		long since = samePoint ? incumbent.destinationSinceTick() : now;
		return new DestinationChoice(best.position(), best.kind(), best.quality(), since,
				false, replacedUnsafe);
	}

	private static boolean allowedKind(DestinationKind kind, boolean retreatOrder) {
		if (retreatOrder) {
			return kind == DestinationKind.ESCAPE || kind == DestinationKind.SAFE_POINT;
		}
		return kind == DestinationKind.COVER;
	}

	private static int kindPriority(DestinationKind kind) {
		return switch (kind) {
			case ESCAPE -> 0;
			case SAFE_POINT -> 1;
			case COVER -> 2;
			case HIDE -> 3;
			case SHADE -> 4;
			case KITE -> 5;
			case RALLY -> 6;
			case FLANK -> 7;
			case GOLEM -> 8;
		};
	}

	private static Urgency urgencyFor(DirectiveKind kind) {
		return switch (kind) {
			case RETREAT, SEEK_COVER -> Urgency.SURVIVAL;
			case FOCUS_TARGET -> Urgency.TACTICAL;
			default -> Urgency.TACTICAL;
		};
	}

	private record DestinationChoice(
			Vec3 point,
			DestinationKind kind,
			double quality,
			long sinceTick,
			boolean retainedCurrent,
			boolean replacedUnsafe) {
	}

	private record TargetResolution(EntityRef entity, boolean usable, long unavailableSinceTick) {
		private static TargetResolution lost() {
			return new TargetResolution(null, false, -1L);
		}
	}
}
