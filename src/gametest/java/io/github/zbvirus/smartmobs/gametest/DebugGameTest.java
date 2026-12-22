package io.github.zbvirus.smartmobs.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.state.DecisionRolls;

/**
 * Optional debug output on a real server: a decision roll sends one chat line to a nearby
 * player when enabled, the shared cooldown drops a second line in the same window, and
 * nothing is sent when the master switch is off.
 */
public class DebugGameTest extends IsolatedGameTest {
	private static final String CHAT = "smartmobs-gametest:debug_chat";
	private static final String OFF = "smartmobs-gametest:debug_off";

	@GameTest(environment = CHAT, maxTicks = 600)
	public void debugOnSendsDecisionToNearbyChatAndTheCooldownDropsTheSecondLine(GameTestHelper context) {
		withDebugConfig(context, Map.of(
				"enabled", true,
				"toChat", true,
				"toServerLog", false,
				"chatRadius", 32,
				"chatCooldownTicks", 20,
				"mechanics", "[]"), done -> {
					Mob first = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(0, 0, 3));
					Mob second = context.spawnWithNoFreeWill(EntityTypes.SKELETON, new BlockPos(1, 0, 3));
					TestPlayer player = spawnChatPlayer(context, first, 2, 0);
					try {
						player.messages.clear();
						long now = context.getLevel().getServer().overworld().getGameTime();

						context.assertFalse(DecisionRolls.roll(first, DecisionRolls.SEARCH_START, 0.0, now),
								"a zero-chance roll should fail");
						context.assertTrue(player.messages.size() == 1,
								"The enabled debug output should send one chat line. Got: " + player.messages);
						String line = player.messages.getFirst();
						context.assertTrue(line.startsWith("[Smart Mobs] "), "Chat line should have the mod prefix: " + line);
						context.assertTrue(line.contains("Zombie"), "Chat line should name the mob: " + line);
						context.assertTrue(line.contains("search roll 0.00/0.00 -> fail (retry 60t)"),
								"Chat line should describe the roll: " + line);

						// A second decision in the same tick is dropped by the shared chat cooldown.
						DecisionRolls.roll(second, DecisionRolls.BREACH_ORDER, 0.0, now);
						context.assertTrue(player.messages.size() == 1,
								"The shared chat cooldown should drop the second line. Got: " + player.messages);

						// After the cooldown and retry window, the next actual roll is sent again.
						context.assertTrue(DecisionRolls.roll(second, DecisionRolls.BREACH_ORDER, 1.0, now + 70),
								"a certain roll after the retry window should pass");
						context.assertTrue(player.messages.size() == 2,
								"The next line after the cooldown should arrive. Got: " + player.messages);
						context.assertTrue(player.messages.get(1).contains("breach roll 1.00/1.00 -> pass (no retry)"),
								"Second chat line should describe the breach roll: " + player.messages.get(1));
						context.succeed();
					} finally {
						done.run();
						removePlayer(context, player);
						first.discard();
						second.discard();
					}
				});
	}

	@GameTest(environment = OFF, maxTicks = 600)
	public void debugOffSendsNothing(GameTestHelper context) {
		withDebugConfig(context, Map.of("enabled", false), done -> {
			Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(0, 0, 3));
			TestPlayer player = spawnChatPlayer(context, zombie, 2, 0);
			try {
				player.messages.clear();
				long now = context.getLevel().getServer().overworld().getGameTime();
				DecisionRolls.roll(zombie, DecisionRolls.SEARCH_START, 0.0, now);
				context.assertTrue(player.messages.isEmpty(),
						"With debug.enabled false no chat message should be sent. Got: " + player.messages);
				context.succeed();
			} finally {
				done.run();
				removePlayer(context, player);
				zombie.discard();
			}
		});
	}

	private static TestPlayer spawnChatPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "debug-test-player");
		ClientInformation information = ClientInformation.createDefault();
		TestPlayer player = new TestPlayer(server, level, profile, information, GameType.SURVIVAL);
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
		GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
		player.onUpdateAbilities();
		player.teleportTo(near.getX() + dx, near.getY(), near.getZ() + dz);
		return player;
	}

	private static void removePlayer(GameTestHelper context, ServerPlayer player) {
		context.getLevel().getServer().getPlayerList().remove(player);
	}

	private interface Scenario {
		void run(Runnable done);
	}

	private static void withDebugConfig(GameTestHelper context, Map<String, Object> options, Scenario scenario) {
		ConfigTestLock.acquire(context, () -> {
			Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
			String[] originalRef = new String[1];
			java.util.concurrent.atomic.AtomicBoolean restored = new java.util.concurrent.atomic.AtomicBoolean();
			Runnable done = () -> {
				if (restored.compareAndSet(false, true)) {
					try {
						if (originalRef[0] != null) {
							Files.writeString(file, originalRef[0], StandardCharsets.UTF_8);
							reloadConfig(context);
						}
					} catch (IOException e) {
						throw new IllegalStateException("The config file could not be restored", e);
					} finally {
						ConfigTestLock.release();
					}
				}
			};
			try {
				String original = Files.readString(file, StandardCharsets.UTF_8);
				originalRef[0] = original;
				JsonObject root = JsonParser.parseString(original).getAsJsonObject();
				JsonObject debug = root.getAsJsonObject("debug");
				if (debug == null) {
					debug = new JsonObject();
					root.add("debug", debug);
				}
				for (Map.Entry<String, Object> entry : options.entrySet()) {
					if (entry.getValue() instanceof Boolean bool) {
						debug.addProperty(entry.getKey(), bool);
					} else if (entry.getValue() instanceof Number number) {
						debug.addProperty(entry.getKey(), number);
					} else {
						debug.add(entry.getKey(), JsonParser.parseString(entry.getValue().toString()));
					}
				}
				Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
				reloadConfig(context);
				scenario.run(done);
			} catch (Throwable e) {
				try {
					if (originalRef[0] != null && !restored.get()) {
						Files.writeString(file, originalRef[0], StandardCharsets.UTF_8);
						reloadConfig(context);
					}
				} catch (Throwable ignored) {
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

	private static void reloadConfig(GameTestHelper context) {
		MinecraftServer server = context.getLevel().getServer();
		List<String> feedback = new ArrayList<>();
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack()
				.withSource(new net.minecraft.commands.CommandSource() {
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
				}), "smartmobs reload");
		context.assertTrue(feedback.stream().anyMatch(message -> message.equals("Smart Mobs config reloaded: 0 corrections")),
				"The reload did not read a valid file. Feedback: " + feedback);
	}

	private static final class TestPlayer extends ServerPlayer {
		private final GameType mode;
		private final List<String> messages = new ArrayList<>();

		TestPlayer(MinecraftServer server, ServerLevel level, GameProfile profile, ClientInformation information,
				GameType mode) {
			super(server, level, profile, information);
			this.mode = mode;
		}

		@Override
		public void sendSystemMessage(Component message) {
			messages.add(message.getString());
		}

		@Override
		public void sendSystemMessage(Component message, boolean actionBar) {
			messages.add(message.getString());
		}

		@Override
		public GameType gameMode() {
			return mode;
		}

		@Override
		public boolean isClientAuthoritative() {
			return false;
		}
	}
}
