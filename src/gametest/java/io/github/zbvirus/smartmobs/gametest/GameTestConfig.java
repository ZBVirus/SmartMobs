package io.github.zbvirus.smartmobs.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import io.github.zbvirus.smartmobs.config.ConfigLoader;

/**
 * Changes the shared config file for one game test, reloads it, and restores the original
 * file and releases {@link ConfigTestLock} when the test finishes or fails.
 */
final class GameTestConfig {
	private GameTestConfig() {
	}

	@FunctionalInterface
	interface Setup {
		void apply(JsonObject root);
	}

	@FunctionalInterface
	interface Body {
		void run(Path file, String original) throws Exception;
	}

	static void with(GameTestHelper context, Setup setup, Body body) {
		ConfigTestLock.acquire(context, () -> {
			Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
			String original = null;
			try {
				original = Files.readString(file, StandardCharsets.UTF_8);
				JsonObject root = JsonParser.parseString(original).getAsJsonObject();
				setup.apply(root);
				Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
				reloadConfig(context);
				body.run(file, original);
			} catch (Throwable e) {
				try {
					if (original != null) {
						restoreConfig(context, file, original);
					}
				} finally {
					ConfigTestLock.release();
				}
				if (e instanceof RuntimeException runtime) {
					throw runtime;
				}
				if (e instanceof Error error) {
					throw error;
				}
				throw new RuntimeException(e);
			}
		});
	}

	static void finish(GameTestHelper context, Path file, String original, Runnable assertions) {
		try {
			assertions.run();
			context.succeed();
		} finally {
			try {
				restoreConfig(context, file, original);
			} finally {
				ConfigTestLock.release();
			}
		}
	}

	static void fail(GameTestHelper context, Path file, String original, String message) {
		try {
			restoreConfig(context, file, original);
		} finally {
			ConfigTestLock.release();
		}
		context.assertTrue(false, message);
	}

	private static void restoreConfig(GameTestHelper context, Path file, String original) {
		try {
			Files.writeString(file, original, StandardCharsets.UTF_8);
			reloadConfig(context);
		} catch (IOException e) {
			throw new IllegalStateException("The config file could not be restored", e);
		}
	}

	private static void reloadConfig(GameTestHelper context) {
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
		context.assertTrue(feedback.stream().anyMatch(message -> message.equals("Smart Mobs config reloaded: 0 corrections")),
				"The reload did not read a valid file. Feedback: " + feedback);
	}
}
