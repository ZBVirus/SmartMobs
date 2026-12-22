package io.github.zbvirus.smartmobs.gametest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.permissions.LevelBasedPermissionSet;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The config on a real server: the file in the run directory, the values the mod holds
 * after the server started, and the reload command through the server's command source.
 */
public class ConfigGameTest extends IsolatedGameTest {
	private static final String SMOKE = "smartmobs-gametest:smoke";

	@GameTest(environment = SMOKE, maxTicks = 1800)
	public void configFileHoldsTheDefaults(GameTestHelper context) {
		ConfigTestLock.acquire(context, () -> {
			try {
				Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());

				context.assertTrue(Files.isRegularFile(file), "The config file " + file + " was not created at server start");
				var written = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
				var expected = GameTestConfig.baseConfig();
				context.assertTrue(written.equals(expected),
						"The config file does not hold the game-test base config. Written: " + written + " Expected: " + expected);
				context.succeed();
			} catch (Exception e) {
				throw new RuntimeException(e);
			} finally {
				ConfigTestLock.release();
			}
		});
	}

	@GameTest(environment = SMOKE, maxTicks = 1800)
	public void loadedConfigReportsTheDefaults(GameTestHelper context) {
		ConfigTestLock.acquire(context, () -> {
			try {
				SmartMobsConfig config = ConfigManager.config();

				context.assertTrue(config.toJson().equals(GameTestConfig.baseConfig()),
						"The loaded config does not report the game-test base config: " + config.toJson());
				context.assertTrue(config.get(ConfigOptions.TICK_INTERVAL_TICKS) == 10, "tickIntervalTicks is not 10");
				context.assertTrue(config.get(ConfigOptions.WORLD_STAGE_DAYS).equals(List.of(8, 24, 48)), "worldStageDays is not [8, 24, 48]");
				context.assertTrue(config.get(ConfigOptions.REVENGE_ENABLED), "revenge.enabled is not true");
				context.succeed();
			} finally {
				ConfigTestLock.release();
			}
		});
	}

	@GameTest(environment = SMOKE, maxTicks = 1800)
	public void reloadCommandRunsOnTheServer(GameTestHelper context) {
		ConfigTestLock.acquire(context, () -> reloadAndCheck(context));
	}

	@GameTest(environment = SMOKE, maxTicks = 1800)
	public void reloadCommandRunsForOperatorPlayerButNotOrdinaryPlayer(GameTestHelper context) {
		ConfigTestLock.acquire(context, () -> reloadAsPlayer(context));
	}

	private static void reloadAsPlayer(GameTestHelper context) {
		try {
			MinecraftServer server = context.getLevel().getServer();
			ServerLevel level = context.getLevel();
			GameProfile profile = new GameProfile(UUID.randomUUID(), "reload-test-player");
			TestPlayer player = new TestPlayer(server, level, profile, ClientInformation.createDefault());
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			new EmbeddedChannel(connection);
			server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
			NameAndId nameAndId = new NameAndId(profile);
			try {
				player.messages.clear();
				server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "smartmobs reload");
				context.assertTrue(player.messages.stream().noneMatch(message -> message.startsWith("Smart Mobs config reloaded")),
						"An ordinary multiplayer player should not run the reload command. Feedback: " + player.messages);

				server.getPlayerList().op(nameAndId, Optional.of(LevelBasedPermissionSet.GAMEMASTER), Optional.empty());
				player.messages.clear();
				server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "smartmobs reload");
				context.assertTrue(player.messages.stream().anyMatch(message -> message.equals("Smart Mobs config reloaded: 0 corrections")),
						"The reload command did not report zero corrections for the player. Feedback: " + player.messages);
				context.assertTrue(ConfigManager.config().correctionCount() == 0, "The reloaded config has corrections");
				context.succeed();
			} finally {
				server.getPlayerList().deop(nameAndId);
				server.getPlayerList().remove(player);
			}
		} finally {
			ConfigTestLock.release();
		}
	}

	private static void reloadAndCheck(GameTestHelper context) {
		try {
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

		context.assertTrue(feedbackContains(feedback, "Smart Mobs config reloaded: 0 corrections"),
				"The reload command did not report zero corrections. Feedback: " + feedback);
		context.assertTrue(ConfigManager.config().correctionCount() == 0, "The reloaded config has corrections");
		context.succeed();
		} finally {
			ConfigTestLock.release();
		}
	}

	private static boolean feedbackContains(List<String> feedback, String expected) {
		return feedback.stream().anyMatch(message -> message.equals(expected));
	}

	private static final class TestPlayer extends ServerPlayer {
		private final List<String> messages = new ArrayList<>();

		TestPlayer(MinecraftServer server, ServerLevel level, GameProfile profile, ClientInformation information) {
			super(server, level, profile, information);
		}

		@Override
		public void sendSystemMessage(Component message) {
			messages.add(message.getString());
		}

		@Override
		public void sendSystemMessage(Component message, boolean actionBar) {
			messages.add(message.getString());
		}
	}
}
