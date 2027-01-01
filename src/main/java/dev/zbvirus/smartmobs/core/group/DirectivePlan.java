package dev.zbvirus.smartmobs.core.group;

import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;

/**
 * Immutable leader directive plan with lease, epoch, destination dwell, and rationale state.
 *
 * <p>{@code directive.issuedAtTick()} is the semantic adoption tick and never changes on
 * renewal. Renewal only extends {@code leaseExpiresAtTick} and updates
 * {@code lastRenewedAtTick}.
 *
 * @param directive committed directive
 * @param epoch monotonic semantic-change epoch
 * @param leaseExpiresAtTick game time when the lease expires
 * @param adoptedAtTick game time when the current semantic order was adopted
 * @param lastRenewedAtTick game time when the lease was last renewed
 * @param rationale why the current order was issued or retained
 * @param destinationKind destination kind when a destination is present, otherwise {@code null}
 * @param destinationQuality quality of the current destination in {@code [0, 1]}
 * @param destinationSinceTick game time when the current destination was adopted
 * @param targetUnavailableSinceTick first tick the incumbent target became unavailable
 *        (unloaded or loaded-but-unseen; callers signal both via
 *        {@code TargetState.valid=true, loaded=false}) or {@code -1}
 */
public record DirectivePlan(
		GroupDirective directive,
		long epoch,
		long leaseExpiresAtTick,
		long adoptedAtTick,
		long lastRenewedAtTick,
		DirectiveRationale rationale,
		DestinationKind destinationKind,
		double destinationQuality,
		long destinationSinceTick,
		long targetUnavailableSinceTick) {
	public DirectivePlan {
		Objects.requireNonNull(directive, "directive");
		if (epoch < 0) {
			throw new IllegalArgumentException("epoch must be non-negative");
		}
		if (leaseExpiresAtTick < 0) {
			throw new IllegalArgumentException("leaseExpiresAtTick must be non-negative");
		}
		if (adoptedAtTick < 0) {
			throw new IllegalArgumentException("adoptedAtTick must be non-negative");
		}
		if (lastRenewedAtTick < 0) {
			throw new IllegalArgumentException("lastRenewedAtTick must be non-negative");
		}
		Objects.requireNonNull(rationale, "rationale");
		if (directive.destination() == null && destinationKind != null) {
			throw new IllegalArgumentException("destinationKind must be null when no destination is present");
		}
		if (directive.destination() != null && destinationKind == null) {
			throw new IllegalArgumentException("destinationKind must be present when a destination is present");
		}
		if (!Double.isFinite(destinationQuality) || destinationQuality < 0.0 || destinationQuality > 1.0) {
			throw new IllegalArgumentException("destinationQuality must be in [0, 1]");
		}
		if (destinationSinceTick < 0) {
			throw new IllegalArgumentException("destinationSinceTick must be non-negative");
		}
		if (targetUnavailableSinceTick < -1) {
			throw new IllegalArgumentException("targetUnavailableSinceTick must be >= -1");
		}
	}

	/** Convenience constructor with no target unload grace active. */
	public DirectivePlan(
			GroupDirective directive,
			long epoch,
			long leaseExpiresAtTick,
			long adoptedAtTick,
			long lastRenewedAtTick,
			DirectiveRationale rationale,
			DestinationKind destinationKind,
			double destinationQuality,
			long destinationSinceTick) {
		this(directive, epoch, leaseExpiresAtTick, adoptedAtTick, lastRenewedAtTick, rationale,
				destinationKind, destinationQuality, destinationSinceTick, -1);
	}
}
