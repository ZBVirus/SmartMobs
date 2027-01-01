package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;

/**
 * Immutable leader directive authority snapshot exposed through explanations.
 *
 * @param directive the committed directive
 * @param epoch monotonic semantic-change epoch for this leader's plan
 * @param leaseExpiresAtTick game time when the directive lease expires
 * @param adoptedAtTick game time when the current semantic order was adopted
 * @param lastRenewedAtTick game time when the lease was last renewed
 * @param rationale why the order was issued or retained
 * @param appliesToSelf whether this authority applies to the inspected entity itself
 */
public record DirectiveAuthority(
		GroupDirective directive,
		long epoch,
		long leaseExpiresAtTick,
		long adoptedAtTick,
		long lastRenewedAtTick,
		DirectiveRationale rationale,
		boolean appliesToSelf) {
	public DirectiveAuthority {
		Objects.requireNonNull(directive, "directive");
		Objects.requireNonNull(rationale, "rationale");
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
	}
}
