package io.github.zbvirus.smartmobs.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import io.github.zbvirus.smartmobs.config.ConfigLoader;

/**
 * Serializes the game tests that temporarily change the config file. The game test runner
 * ticks tests in different environments at the same time on one server, and the config file
 * is shared by all of them. A test that changes an option holds this lock until it restores
 * the file.
 *
 * <p>The original file content is captured when the lock is taken. A test that ends by a
 * framework timeout cannot run its normal restore callback, so the lock also registers a
 * restore just before the test end and exposes a forced restore that the next test runs
 * before it starts. That keeps a timeout from leaving a changed config and a held lock for
 * every later test.
 */
final class ConfigTestLock {
	private static boolean held;
	private static String originalConfig;

	private ConfigTestLock() {
	}

	/** Runs the action as soon as no other test holds the config file, waiting one tick at a time. */
	static void acquire(GameTestHelper context, Runnable action) {
		if (!held) {
			held = true;
			originalConfig = readConfig();
			context.runBeforeTestEnd(() -> restoreIfLeaked(context));
			action.run();
			return;
		}
		context.runAfterDelay(1, () -> acquire(context, action));
	}

	static void release() {
		held = false;
		originalConfig = null;
	}

	/** Restores the config captured by an earlier test that timed out while holding the lock. */
	static void restoreIfLeaked(GameTestHelper context) {
		restoreIfLeakedConfig(context);
	}

	private static void restoreIfLeakedConfig(GameTestHelper context) {
		if (!held || originalConfig == null) {
			held = false;
			originalConfig = null;
			return;
		}
		String original = originalConfig;
		held = false;
		originalConfig = null;
		Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
		try {
			Files.writeString(file, original, StandardCharsets.UTF_8);
			reloadQuietly(context);
		} catch (IOException e) {
			throw new IllegalStateException("The config file could not be restored", e);
		}
	}

	private static String readConfig() {
		Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
		try {
			return Files.exists(file) ? Files.readString(file, StandardCharsets.UTF_8) : null;
		} catch (IOException e) {
			throw new IllegalStateException("The config file could not be read", e);
		}
	}

	private static void reloadQuietly(GameTestHelper context) {
		MinecraftServer server = context.getLevel().getServer();
		List<String> feedback = new ArrayList<>();
		CommandSourceStack source = server.createCommandSourceStack().withSource(new CommandSource() {
			@Override
			public void sendSystemMessage(Component message) {
				feedback.add(message.getString());
			}

			@Override
			public boolean acceptsSuccess() {
				return true;
			}

			@Override
			public boolean acceptsFailure() {
				return true;
			}

			@Override
			public boolean shouldInformAdmins() {
				return false;
			}
		});
		server.getCommands().performPrefixedCommand(source, "smartmobs reload");
	}
}
