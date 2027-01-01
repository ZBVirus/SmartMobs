package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;
import java.util.Optional;

/**
 * Immutable group and pack authority snapshot passed with a decision context.
 *
 * @param directive leader directive authority when present
 * @param pack pack authority when the entity belongs to a wild pack
 */
public record GroupAuthority(
		Optional<DirectiveAuthority> directive,
		Optional<PackAuthority> pack) {
	public GroupAuthority {
		Objects.requireNonNull(directive, "directive");
		Objects.requireNonNull(pack, "pack");
	}

	public static GroupAuthority none() {
		return new GroupAuthority(Optional.empty(), Optional.empty());
	}
}
