package dev.zbvirus.smartmobs.runtime;

/**
 * Pure probability scaling for the vanilla zombie leader roll.
 *
 * <p>Vanilla rolls {@code random.nextFloat() < vanillaChance}. To raise the effective chance
 * to {@code boostedChance} without touching any other vanilla logic, the roll is multiplied
 * by {@code scale = vanillaChance / boostedChance}. Then
 * {@code raw * scale < vanillaChance} holds exactly when {@code raw < boostedChance}.
 * When not boosting, the scale is 1.0 and the raw roll is returned unchanged.
 */
public final class LeaderRollAdjuster {
	private LeaderRollAdjuster() {
	}

	public static double vanillaLeaderChance(double difficultySpecialMultiplier, double leaderChance) {
		if (!Double.isFinite(difficultySpecialMultiplier) || !Double.isFinite(leaderChance)) {
			return 0.0;
		}
		double value = difficultySpecialMultiplier * leaderChance;
		if (!Double.isFinite(value) || value <= 0.0) {
			return 0.0;
		}
		return Math.min(1.0, value);
	}

	/**
	 * Returns the unique per-entity roll scale. Never boosts when the vanilla chance is not
	 * positive or the boosted chance does not exceed it.
	 */
	public static double rollScale(double vanillaChance, double boostedChance) {
		if (!Double.isFinite(vanillaChance) || !Double.isFinite(boostedChance)) {
			return 1.0;
		}
		if (vanillaChance <= 0.0 || boostedChance <= vanillaChance) {
			return 1.0;
		}
		double scale = vanillaChance / boostedChance;
		if (!Double.isFinite(scale) || scale <= 0.0 || scale >= 1.0) {
			return 1.0;
		}
		return scale;
	}

	public static boolean isBoosting(double scale) {
		return Double.isFinite(scale) && scale > 0.0 && scale < 1.0;
	}

	public static float adjustRoll(float rawRoll, double scale) {
		if (!Double.isFinite(scale) || scale >= 1.0) {
			return rawRoll;
		}
		if (scale <= 0.0) {
			return 0.0f;
		}
		return (float) (rawRoll * scale);
	}
}
