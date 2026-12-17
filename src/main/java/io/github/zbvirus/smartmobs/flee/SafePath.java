package io.github.zbvirus.smartmobs.flee;

/**
 * The pure danger-aware destination rule: given the danger facts and the hiding facts of
 * each candidate in {@link HidePoint} order, which candidate index is chosen. No Minecraft
 * class is involved. A dangerous candidate is skipped and the next safe one in the existing
 * order is tried; when every candidate is dangerous, the straight-away candidate (index 0)
 * is still used so a cornered mob moves. With the check switched off, the old hiding
 * selection is restored exactly.
 */
public final class SafePath {
	private SafePath() {
	}

	/**
	 * The chosen candidate index among {@code candidateCount} candidates in existing order.
	 *
	 * @param tryToHide   whether a hidden candidate is preferred over a visible one
	 * @param hidden      the visibility facts per candidate, or null when hiding is off
	 * @param safePathing whether dangerous candidates are skipped
	 * @param dangerous   the danger facts per candidate, or null when none is known
	 */
	public static int chooseIndex(int candidateCount, boolean tryToHide, boolean[] hidden, boolean safePathing,
			boolean[] dangerous) {
		if (candidateCount < 1) {
			throw new IllegalArgumentException("There must be at least one candidate: " + candidateCount);
		}

		boolean anySafe = false;
		for (int i = 0; i < candidateCount; i++) {
			if (isSafe(i, safePathing, dangerous)) {
				anySafe = true;
				break;
			}
		}
		if (!anySafe) {
			return 0;
		}

		if (tryToHide) {
			for (int i = 0; i < candidateCount; i++) {
				if (isSafe(i, safePathing, dangerous) && hidden != null && i < hidden.length && hidden[i]) {
					return i;
				}
			}
		}

		for (int i = 0; i < candidateCount; i++) {
			if (isSafe(i, safePathing, dangerous)) {
				return i;
			}
		}
		return 0;
	}

	/**
	 * Whether a drop of {@code dropBlocks} blocks below the destination standing block is
	 * deeper than {@code maxDrop}. A destination with ground directly below has a drop of 0.
	 */
	public static boolean dropTooDeep(int dropBlocks, int maxDrop) {
		if (dropBlocks < 0) {
			throw new IllegalArgumentException("The drop must not be negative: " + dropBlocks);
		}
		if (maxDrop < 0) {
			throw new IllegalArgumentException("The maximum drop must not be negative: " + maxDrop);
		}
		return dropBlocks > maxDrop;
	}

	private static boolean isSafe(int index, boolean safePathing, boolean[] dangerous) {
		if (!safePathing || dangerous == null || index >= dangerous.length) {
			return true;
		}
		return !dangerous[index];
	}
}
