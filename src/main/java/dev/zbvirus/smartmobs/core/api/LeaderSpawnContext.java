package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

/**
 * Inputs for natural leader promotion checks.
 *
 * @param candidate candidate entity
 * @param profile candidate resolved profile
 * @param position candidate position
 * @param levelKey dimension/level key
 * @param nearbyMonsters count of nearby eligible monsters within the configured need radius
 * @param nearbyLeaders count of eligible vanilla leaders near the candidate within the
 *     configured need radius, non-negative
 * @param gameTime current game time
 */
public record LeaderSpawnContext(
		EntityRef candidate,
		ResolvedProfile profile,
		Vec3 position,
		String levelKey,
		int nearbyMonsters,
		int nearbyLeaders,
		long gameTime) {
	public LeaderSpawnContext {
		Objects.requireNonNull(candidate, "candidate");
		Objects.requireNonNull(profile, "profile");
		Objects.requireNonNull(position, "position");
		Objects.requireNonNull(levelKey, "levelKey");
		if (levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
		if (nearbyMonsters < 0) {
			throw new IllegalArgumentException("nearbyMonsters must be non-negative");
		}
		if (nearbyLeaders < 0) {
			throw new IllegalArgumentException("nearbyLeaders must be non-negative");
		}
		if (gameTime < 0) {
			throw new IllegalArgumentException("gameTime must be non-negative");
		}
	}
}
