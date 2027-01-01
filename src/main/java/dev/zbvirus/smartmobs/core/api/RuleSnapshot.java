package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

/**
 * Immutable live gamerule snapshot. Adapters refresh this each time rules may have changed.
 *
 * @param mobGriefing value of {@code mobGriefing}; gates vanilla creeper explosion damage
 * @param doMobSpawning value of {@code doMobSpawning}
 * @param difficulty current difficulty
 * @param observedAtTick game time when the snapshot was captured
 */
public record RuleSnapshot(
		boolean mobGriefing,
		boolean doMobSpawning,
		Difficulty difficulty,
		long observedAtTick) {
	public RuleSnapshot {
		Objects.requireNonNull(difficulty, "difficulty");
		if (observedAtTick < 0) {
			throw new IllegalArgumentException("observedAtTick must be non-negative");
		}
	}

	public boolean peaceful() {
		return difficulty == Difficulty.PEACEFUL;
	}
}
