package io.github.zbvirus.smartmobs.gametest;

import java.util.function.Supplier;

import net.minecraft.gametest.framework.GameTestHelper;

/**
 * Shared condition-based game test waits. A condition is checked on every tick until it
 * holds or a generous tick budget runs out, instead of sampling the world at one fixed
 * tick. The negative form checks an assertion on every tick for an observation window, so
 * a rule that must hold continuously is not only sampled at the end of the window.
 */
final class GameTestWait {
	/** The smallest tick budget a condition wait gets, so a busy runner does not starve it. */
	static final int MIN_WAIT_TICKS = 200;

	private GameTestWait() {
	}

	static void waitFor(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks,
			Runnable onMet) {
		waitFor(context, what, condition, maxTicks, onMet,
				() -> context.assertTrue(false, "The game did not settle in time: waited for " + what));
	}

	/**
	 * Checks the condition every tick. Calls onMet on the first tick it holds, or onTimeout
	 * once the (raised to at least {@link #MIN_WAIT_TICKS}) budget has passed.
	 */
	static void waitFor(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks,
			Runnable onMet, Runnable onTimeout) {
		int budget = Math.max(maxTicks, MIN_WAIT_TICKS);
		int[] remaining = {budget};
		boolean[] finished = {false};
		context.onEachTick(new Runnable() {
			@Override
			public void run() {
				if (finished[0]) {
					return;
				}
				try {
					if (condition.get()) {
						finished[0] = true;
						onMet.run();
					} else if (--remaining[0] <= 0) {
						finished[0] = true;
						onTimeout.run();
					}
				} catch (Throwable t) {
					finished[0] = true;
					if (t instanceof RuntimeException runtime) {
						throw runtime;
					}
					if (t instanceof Error error) {
						throw error;
					}
					throw new RuntimeException(t);
				}
			}
		});
	}

	/** Runs the check on every tick for the given window, then calls onDone. */
	static void holdsFor(GameTestHelper context, int ticks, Runnable checkEachTick, Runnable onDone) {
		int[] remaining = {Math.max(ticks, 1)};
		boolean[] finished = {false};
		context.onEachTick(new Runnable() {
			@Override
			public void run() {
				if (finished[0]) {
					return;
				}
				try {
					checkEachTick.run();
					if (--remaining[0] <= 0) {
						finished[0] = true;
						onDone.run();
					}
				} catch (Throwable t) {
					finished[0] = true;
					if (t instanceof RuntimeException runtime) {
						throw runtime;
					}
					if (t instanceof Error error) {
						throw error;
					}
					throw new RuntimeException(t);
				}
			}
		});
	}
}
