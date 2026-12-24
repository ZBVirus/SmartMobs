package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;
import java.util.Set;

/**
 * Immutable static profile for an entity type.
 *
 * @param id vanilla entity type identifier, for example {@code minecraft:zombie}
 * @param category coarse animal/monster classification
 * @param capabilities immutable capability set
 * @param moveSpeed baseline movement speed, non-negative
 * @param maxHealth baseline maximum health, positive
 */
public record MobProfile(
		String id,
		MobCategory category,
		Set<MobCapability> capabilities,
		double moveSpeed,
		double maxHealth) {
	public MobProfile {
		Objects.requireNonNull(id, "id");
		if (id.isBlank()) {
			throw new IllegalArgumentException("id must not be blank");
		}
		Objects.requireNonNull(category, "category");
		Objects.requireNonNull(capabilities, "capabilities");
		capabilities = Set.copyOf(capabilities);
		if (!Double.isFinite(moveSpeed) || moveSpeed < 0.0) {
			throw new IllegalArgumentException("moveSpeed must be finite and non-negative");
		}
		if (!Double.isFinite(maxHealth) || maxHealth <= 0.0) {
			throw new IllegalArgumentException("maxHealth must be finite and positive");
		}
	}

	public boolean has(MobCapability capability) {
		return capabilities.contains(Objects.requireNonNull(capability, "capability"));
	}
}
