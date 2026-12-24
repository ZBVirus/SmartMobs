package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;
import java.util.UUID;

/**
 * Static profile combined with dynamic per-entity state.
 *
 * @param base static entity type profile
 * @param tamed whether the entity is a tamed pet
 * @param ownerId owner UUID when tamed; may be {@code null} when not tamed
 * @param baby whether the entity is a baby
 * @param neutral whether a normally hostile mob is currently neutral
 * @param conditionalHostility whether hostility is conditional (for example provoked neutral mobs)
 * @param burning whether the entity is currently burning
 * @param alive whether the entity is alive
 */
public record ResolvedProfile(
		MobProfile base,
		boolean tamed,
		UUID ownerId,
		boolean baby,
		boolean neutral,
		boolean conditionalHostility,
		boolean burning,
		boolean alive) {
	public ResolvedProfile {
		Objects.requireNonNull(base, "base");
		if (tamed && ownerId == null) {
			throw new IllegalArgumentException("tamed entity must have an ownerId");
		}
	}

	public boolean has(MobCapability capability) {
		return base.has(capability);
	}

	public boolean wild() {
		return !tamed;
	}
}
