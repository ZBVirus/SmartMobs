package io.github.zbvirus.smartmobs.gametest;

import java.util.function.Supplier;

import net.minecraft.gametest.framework.GameTestHelper;

/**
 * Shared condition-based game test waits. A condition is checked on every tick until it
 * holds or a generous tick budget runs out, instead of sampling the world at one fixed
 * tick. The negative form checks an assertion on every tick for an observation window, so
 * a rule that must hold continuously is not only sampled at the end of the window.
 *
 * <p>Each step schedules the next check one tick ahead. The framework keeps its scheduled
 * actions in an identity map that is iterated while a callback runs; scheduling a whole
 * {@code onEachTick} range from inside a callback rehashes that map during iteration and
 * crashes the test server, so only one action is added per step.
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
	 * Checks the condition every tick. Calls onMet on the first tick it holds, onTimeout once
	 * the (raised to at least {@link #MIN_WAIT_TICKS}) budget has passed, and onFailure before
	 * rethrowing an assertion or other error.
	 */
	static void waitFor(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks,
			Runnable onMet, Runnable onTimeout) {
		waitFor(context, what, condition, maxTicks, onMet, onTimeout, () -> {
		});
	}

	static void waitFor(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks,
			Runnable onMet, Runnable onTimeout, Runnable onFailure) {
		tickWaitFor(context, what, condition, Math.max(maxTicks, MIN_WAIT_TICKS), onMet, onTimeout, onFailure);
	}

	private static void tickWaitFor(GameTestHelper context, String what, Supplier<Boolean> condition,
			int remaining, Runnable onMet, Runnable onTimeout, Runnable onFailure) {
		context.runAfterDelay(1, () -> {
			try {
				if (condition.get()) {
					onMet.run();
				} else if (remaining <= 1) {
					onTimeout.run();
				} else {
					tickWaitFor(context, what, condition, remaining - 1, onMet, onTimeout, onFailure);
				}
			} catch (Throwable t) {
				onFailure.run();
				if (t instanceof RuntimeException runtime) {
					throw runtime;
				}
				if (t instanceof Error error) {
					throw error;
				}
				throw new RuntimeException(t);
			}
		});
	}

	/** Runs the check on every tick for the given window, then calls onDone. */
	static void holdsFor(GameTestHelper context, int ticks, Runnable checkEachTick, Runnable onDone) {
		holdsFor(context, ticks, checkEachTick, onDone, () -> {
		});
	}

	/** Like {@link #holdsFor(GameTestHelper, int, Runnable, Runnable)}, also calling onFailure on a failed check. */
	static void holdsFor(GameTestHelper context, int ticks, Runnable checkEachTick, Runnable onDone,
			Runnable onFailure) {
		tickHoldsFor(context, Math.max(ticks, 1), checkEachTick, onDone, onFailure);
	}

	private static void tickHoldsFor(GameTestHelper context, int remaining, Runnable checkEachTick, Runnable onDone,
			Runnable onFailure) {
		context.runAfterDelay(1, () -> {
			try {
				checkEachTick.run();
				if (remaining <= 1) {
					onDone.run();
				} else {
					tickHoldsFor(context, remaining - 1, checkEachTick, onDone, onFailure);
				}
			} catch (Throwable t) {
				onFailure.run();
				if (t instanceof RuntimeException runtime) {
					throw runtime;
				}
				if (t instanceof Error error) {
					throw error;
				}
				throw new RuntimeException(t);
			}
		});
	}
}
