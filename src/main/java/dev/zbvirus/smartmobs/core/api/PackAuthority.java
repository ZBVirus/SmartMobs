package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;
import java.util.Optional;

/**
 * Immutable wild pack authority snapshot for one member.
 *
 * @param alpha current pack alpha
 * @param target shared pack target when present
 */
public record PackAuthority(EntityRef alpha, Optional<PackTargetAuthority> target) {
	public PackAuthority {
		Objects.requireNonNull(alpha, "alpha");
		Objects.requireNonNull(target, "target");
	}
}
