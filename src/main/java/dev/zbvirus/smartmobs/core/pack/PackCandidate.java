package dev.zbvirus.smartmobs.core.pack;

import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Immutable pack candidate snapshot used by pure alpha and pack selection rules.
 *
 * @param entity entity reference
 * @param profile resolved dynamic profile
 * @param position current position
 * @param healthFraction current health fraction in {@code [0, 1]}
 * @param levelKey dimension/level key
 */
public record PackCandidate(
		EntityRef entity,
		ResolvedProfile profile,
		Vec3 position,
		double healthFraction,
		String levelKey) {
	public PackCandidate {
		Objects.requireNonNull(entity, "entity");
		Objects.requireNonNull(profile, "profile");
		Objects.requireNonNull(position, "position");
		if (!Double.isFinite(healthFraction) || healthFraction < 0.0 || healthFraction > 1.0) {
			throw new IllegalArgumentException("healthFraction must be in [0, 1]");
		}
		Objects.requireNonNull(levelKey, "levelKey");
		if (levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
	}

	/** Builds a candidate from a runtime observation and its level key. */
	public static PackCandidate fromObservation(EntityObservation observation, String levelKey) {
		Objects.requireNonNull(observation, "observation");
		return new PackCandidate(observation.entity(), observation.profile(), observation.position(),
				observation.healthFraction(), levelKey);
	}

	/** Current absolute health, derived from health fraction and profile maximum health. */
	public double currentHealth() {
		return healthFraction * profile.base().maxHealth();
	}

	public String speciesId() {
		return profile.base().id();
	}
}
