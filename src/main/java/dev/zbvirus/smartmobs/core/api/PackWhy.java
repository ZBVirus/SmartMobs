package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.explain.PackAlphaReason;
import dev.zbvirus.smartmobs.core.explain.PackStatusReason;

/**
 * Immutable wild pack explanation for one member.
 *
 * @param alpha current pack alpha
 * @param selfAlpha whether the inspected entity is the alpha
 * @param memberCount total pack member count including the alpha
 * @param formedAtTick game time when the pack formed
 * @param status current pack lifecycle status
 * @param alphaReason why the alpha is current
 * @param alphaSinceTick game time when the current alpha took over
 * @param target shared pack target authority when present
 */
public record PackWhy(
		EntityRef alpha,
		boolean selfAlpha,
		int memberCount,
		long formedAtTick,
		PackStatusReason status,
		PackAlphaReason alphaReason,
		long alphaSinceTick,
		Optional<PackTargetAuthority> target) {
	public PackWhy {
		Objects.requireNonNull(alpha, "alpha");
		if (memberCount < 1) {
			throw new IllegalArgumentException("memberCount must be at least 1");
		}
		if (formedAtTick < 0) {
			throw new IllegalArgumentException("formedAtTick must be non-negative");
		}
		Objects.requireNonNull(status, "status");
		Objects.requireNonNull(alphaReason, "alphaReason");
		if (alphaSinceTick < 0) {
			throw new IllegalArgumentException("alphaSinceTick must be non-negative");
		}
		Objects.requireNonNull(target, "target");
	}
}
