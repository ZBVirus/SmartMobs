package io.github.zbvirus.smartmobs.difficulty;

/**
 * The dimension a mob is in, reduced to the cases the place tier distinguishes.
 */
public enum Dimension {
	/** The Overworld, where the day and the sky light decide between tier 1 and tier 2. */
	OVERWORLD,
	/** The Nether, tier 3 at any height. */
	NETHER,
	/** The End, tier 4 from the first day. */
	END,
	/** Any other dimension, such as one added by another mod. */
	OTHER
}
