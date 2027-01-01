package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;
import java.util.Optional;

/**
 * Immutable group and pack explanation snapshot for one entity.
 *
 * @param entity inspected entity
 * @param tick game time of this snapshot
 * @param leader leader assignment explanation when assigned to a leader
 * @param directive directive authority explanation when under a directive
 * @param flank flank-slot explanation when attached to a leader roster
 * @param pack pack explanation when belonging to a wild pack
 */
public record GroupWhy(
		EntityRef entity,
		long tick,
		Optional<LeaderWhy> leader,
		Optional<DirectiveAuthority> directive,
		Optional<FlankWhy> flank,
		Optional<PackWhy> pack) {
	public GroupWhy {
		Objects.requireNonNull(entity, "entity");
		if (tick < 0) {
			throw new IllegalArgumentException("tick must be non-negative");
		}
		Objects.requireNonNull(leader, "leader");
		Objects.requireNonNull(directive, "directive");
		Objects.requireNonNull(flank, "flank");
		Objects.requireNonNull(pack, "pack");
	}

	public static GroupWhy empty(EntityRef entity, long tick) {
		return new GroupWhy(entity, tick, Optional.empty(), Optional.empty(), Optional.empty(),
				Optional.empty());
	}
}
