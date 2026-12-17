package io.github.zbvirus.smartmobs.gametest;

import net.minecraft.gametest.framework.GameTestHelper;

/**
 * Serializes the game tests that temporarily change the config file. The game test runner
 * ticks tests in different environments at the same time on one server, and the config file
 * is shared by all of them. A test that changes an option holds this lock until it restores
 * the file.
 */
final class ConfigTestLock {
	private static boolean held;

	private ConfigTestLock() {
	}

	/** Runs the action as soon as no other test holds the config file, waiting one tick at a time. */
	static void acquire(GameTestHelper context, Runnable action) {
		if (!held) {
			held = true;
			action.run();
			return;
		}
		context.runAfterDelay(1, () -> acquire(context, action));
	}

	static void release() {
		held = false;
	}
}
