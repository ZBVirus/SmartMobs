package dev.zbvirus.smartmobs.runtime;

/** Pure mob-dimension-aware headroom sizing rules for safe standing and gap leaps. */
public final class HeadroomPolicy {
	private HeadroomPolicy() {
	}

	/** Number of full block columns required for a mob of {@code height} blocks. */
	public static int requiredBlocks(double height) {
		if (!Double.isFinite(height) || height <= 0.0) {
			return 1;
		}
		int blocks = (int) Math.ceil(height - 1.0e-6);
		return Math.max(1, blocks);
	}
}
