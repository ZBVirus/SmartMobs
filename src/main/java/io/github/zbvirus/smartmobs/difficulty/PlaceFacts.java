package io.github.zbvirus.smartmobs.difficulty;

/**
 * The facts about a mob's place that decide its place tier. They are all cheap to read:
 * the dimension, the time of day, the sky light at the mob's block and, for tier 4, whether
 * the block is inside a late-game structure.
 *
 * @param dimension          the dimension the mob is in
 * @param day                whether it is day in the Overworld sense; see {@link MobDifficulty}
 * @param skyLight           whether sky light reaches the mob's block
 * @param lateGameStructure  whether the mob's block is inside a late-game structure
 */
public record PlaceFacts(Dimension dimension, boolean day, boolean skyLight, boolean lateGameStructure) {
	public PlaceFacts {
		if (dimension == null) {
			throw new IllegalArgumentException("The dimension must not be null");
		}
	}
}
