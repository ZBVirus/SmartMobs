package dev.zbvirus.smartmobs.mc.special;

/**
 * Pure timestamp/dwell helpers for creeper demolition episodes. Timestamps make goal and
 * guard updates idempotent per game tick without counters.
 */
public final class CreeperDemolitionState {
	public static final long NO_TICK = Long.MIN_VALUE / 4;

	private CreeperDemolitionState() {
	}

	/** Advances or resets a continuous dwell start timestamp. */
	public static long updateDwellStart(long currentStartTick, boolean condition, long now) {
		if (!condition) {
			return NO_TICK;
		}
		return currentStartTick == NO_TICK ? now : currentStartTick;
	}

	/** Whether a dwell that started at {@code startTick} has persisted for {@code dwellTicks}. */
	public static boolean dwellElapsed(long startTick, long now, int dwellTicks) {
		if (startTick == NO_TICK || dwellTicks < 0 || now < startTick) {
			return false;
		}
		return now - startTick >= dwellTicks;
	}

	/** Whether bounded obstacle re-ray verification is due at the 10-tick cadence. */
	public static boolean verifyDue(long lastVerifyTick, long now) {
		if (lastVerifyTick == NO_TICK) {
			return true;
		}
		return now < lastVerifyTick
				|| now - lastVerifyTick >= CreeperDemolitionPolicy.CREEPER_VERIFY_INTERVAL_TICKS;
	}
}
