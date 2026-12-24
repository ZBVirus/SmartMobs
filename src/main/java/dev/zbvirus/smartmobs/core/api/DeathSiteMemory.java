package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

/**
 * Remembered death site used for soft avoidance.
 *
 * @param position death position
 * @param levelKey dimension/level key
 * @param firstObservedTick game time of the first qualifying death
 * @param lastObservedTick game time of the most recent qualifying death
 * @param deathCount number of qualifying deaths within the window and radius
 */
public record DeathSiteMemory(
		Vec3 position,
		String levelKey,
		long firstObservedTick,
		long lastObservedTick,
		int deathCount) {
	public DeathSiteMemory {
		Objects.requireNonNull(position, "position");
		Objects.requireNonNull(levelKey, "levelKey");
		if (levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
		if (firstObservedTick < 0 || lastObservedTick < firstObservedTick) {
			throw new IllegalArgumentException("invalid observation tick range");
		}
		if (deathCount < 1) {
			throw new IllegalArgumentException("deathCount must be at least 1");
		}
	}
}
