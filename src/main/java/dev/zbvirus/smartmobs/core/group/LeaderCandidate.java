package dev.zbvirus.smartmobs.core.group;

import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Immutable positional view of a leader used by pure nearest-leader and clustering logic.
 *
 * @param leader leader entity reference
 * @param levelKey dimension/level key
 * @param position last known leader position
 */
public record LeaderCandidate(EntityRef leader, String levelKey, Vec3 position) {
	public LeaderCandidate {
		Objects.requireNonNull(leader, "leader");
		Objects.requireNonNull(levelKey, "levelKey");
		if (levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
		Objects.requireNonNull(position, "position");
	}
}
