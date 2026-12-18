package io.github.zbvirus.smartmobs.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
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
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.behavior.VillagerPanicTrigger;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.villagers.VillageShelterManager;
import io.github.zbvirus.smartmobs.villagers.VillageShelterState;

/**
 * Villagers run to the nearest iron golem on a real server. Each test sets its own clock
 * and pressure level and has its own test environment. A villager is spawned with its
 * brain intact, hurt without an attacker every few ticks so the vanilla hurt memory keeps
 * the panic activity running without a panic walk target of its own, and a survival mock
 * player is placed next to it so the per-player query finds it. The golem is spawned
 * without free will so it stays where it was placed.
 */
public class VillageShelterGameTest extends IsolatedGameTest {
	private static final String LEVEL_TWO = "smartmobs-gametest:village_shelter_level_two";
	private static final String LEVEL_ONE = "smartmobs-gametest:village_shelter_level_one";
	private static final String NO_GOLEM = "smartmobs-gametest:village_shelter_no_golem";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final int PANIC_REFRESH_TICKS = 30;
	private static final BlockPos VILLAGER_POS = new BlockPos(1, 0, 3);
	private static final BlockPos GOLEM_POS = new BlockPos(6, 0, 3);

	@GameTest(environment = LEVEL_TWO, skyAccess = true, maxTicks = 300)
	public void panickingVillagerRunsTowardNearbyIronGolemAtLevelTwo(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Villager villager = context.spawn(EntityTypes.VILLAGER, VILLAGER_POS);
		context.assertTrue(MobDifficulty.level(villager) == 2, "Midnight of the first day should be level 2, not "
				+ MobDifficulty.level(villager));
		IronGolem golem = context.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, GOLEM_POS);
		spawnSurvivalPlayer(context, villager, 0, -2);
		AtomicBoolean stop = new AtomicBoolean();
		keepPanicking(context, villager, stop);
		double startDistance = horizontalDistance(villager, golem);
		context.assertTrue(startDistance > 4.0, "The golem should start well away from the villager, not "
				+ startDistance);

		waitFor(context, "the shelter run to start", () -> VillageShelterManager.isSheltering(villager), 80, () -> {
			VillageShelterState state = VillageShelterManager.shelterState(villager);
			context.assertTrue(state != null && state.level() == 2,
					"The shelter run should keep the level it started with");
			context.assertTrue(VillagerPanicTrigger.isHurt(villager) || VillagerPanicTrigger.hasHostile(villager),
					"The villager should still be panicking while sheltering");
			waitFor(context, "the villager to run toward the iron golem",
					() -> horizontalDistance(villager, golem) < 3.5, 180, () -> {
						context.assertTrue(horizontalDistance(villager, golem) < 3.5,
								"The panicking villager should move toward the golem. Distance from "
										+ startDistance + " to " + horizontalDistance(villager, golem) + " at ("
										+ villager.getX() + ", " + villager.getZ() + "), golem at (" + golem.getX()
										+ ", " + golem.getZ() + ")");
						context.assertTrue(VillageShelterManager.isSheltering(villager),
								"The shelter run should still be active once the villager reached the golem");
						stop.set(true);
						context.succeed();
					}, () -> stop.set(true));
		}, () -> stop.set(true));
	}

	@GameTest(environment = LEVEL_ONE, skyAccess = true, maxTicks = 240)
	public void levelOneVillagerIsNotSteeredToTheGolemByTheMod(GameTestHelper context) {
		setClock(context, NOON_OF_DAY);
		Villager villager = context.spawn(EntityTypes.VILLAGER, VILLAGER_POS);
		context.assertTrue(MobDifficulty.level(villager) == 1, "Noon of the first day should be level 1, not "
				+ MobDifficulty.level(villager));
		context.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, GOLEM_POS);
		spawnSurvivalPlayer(context, villager, 0, -2);
		AtomicBoolean stop = new AtomicBoolean();
		keepPanicking(context, villager, stop);

		waitFor(context, "the villager to be panicking in the vanilla sense",
				() -> VillagerPanicTrigger.isHurt(villager) || VillagerPanicTrigger.hasHostile(villager), 60, () -> {
					context.runAfterDelay(80, () -> {
						try {
							context.assertFalse(VillageShelterManager.isSheltering(villager),
									"At level 1 the mod must not start a shelter run for a panicking villager");
							context.assertTrue(VillageShelterManager.shelterState(villager) == null,
									"At level 1 the mod must keep no shelter state");
							stop.set(true);
							context.succeed();
						} catch (Throwable t) {
							stop.set(true);
							throw t;
						}
					});
				}, () -> stop.set(true));
	}

	@GameTest(environment = NO_GOLEM, skyAccess = true, maxTicks = 240)
	public void panickingVillagerWithNoGolemInRangeIsNotSteeredByTheMod(GameTestHelper context) {
		withVillageShelterConfig(context, Map.of("golemSearchRadius", 2), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Villager villager = context.spawn(EntityTypes.VILLAGER, VILLAGER_POS);
			context.assertTrue(MobDifficulty.level(villager) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(villager));
			// The golem is five blocks away, outside the two-block configured search radius.
			context.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, GOLEM_POS);
			trapVillager(context);
			spawnSurvivalPlayer(context, villager, 0, -2);
			AtomicBoolean stop = new AtomicBoolean();
			keepPanicking(context, villager, stop);

			waitFor(context, "the villager to be panicking in the vanilla sense",
					() -> VillagerPanicTrigger.isHurt(villager) || VillagerPanicTrigger.hasHostile(villager), 60,
					() -> {
						context.runAfterDelay(80, () -> {
							try {
								context.assertFalse(VillageShelterManager.isSheltering(villager),
										"A golem outside the search radius must not start a shelter run");
								context.assertTrue(VillageShelterManager.shelterState(villager) == null,
										"No shelter state should exist without a golem in range");
								stop.set(true);
								done.run();
								context.succeed();
							} catch (Throwable t) {
								stop.set(true);
								done.run();
								throw t;
							}
						});
					}, () -> {
						stop.set(true);
						done.run();
					});
		});
	}

	private static double horizontalDistance(Villager villager, IronGolem golem) {
		return Math.hypot(villager.getX() - golem.getX(), villager.getZ() - golem.getZ());
	}

	/**
	 * Surrounds the villager's block with stone on the four sides so vanilla panic wandering
	 * cannot walk it into range of the golem during the no-golem test.
	 */
	private static void trapVillager(GameTestHelper context) {
		int x = VILLAGER_POS.getX();
		int y = VILLAGER_POS.getY();
		int z = VILLAGER_POS.getZ();
		for (int dy = 0; dy <= 1; dy++) {
			context.setBlock(new BlockPos(x - 1, y + dy, z), Blocks.STONE);
			context.setBlock(new BlockPos(x + 1, y + dy, z), Blocks.STONE);
			context.setBlock(new BlockPos(x, y + dy, z - 1), Blocks.STONE);
			context.setBlock(new BlockPos(x, y + dy, z + 1), Blocks.STONE);
		}
	}

	/**
	 * Hurts the villager with a damage source that has no entity every few ticks, so the
	 * hurt memory stays fresh and the vanilla panic activity keeps running without a threat
	 * entity that would make the panic activity pick its own escape point.
	 */
	private static void keepPanicking(GameTestHelper context, Villager villager, AtomicBoolean stop) {
		if (stop.get() || villager.isRemoved() || !villager.isAlive()) {
			return;
		}
		villager.hurtServer(context.getLevel(), context.getLevel().damageSources().generic(), 0.25F);
		context.runAfterDelay(PANIC_REFRESH_TICKS, () -> keepPanicking(context, villager, stop));
	}

	private static ServerPlayer spawnSurvivalPlayer(GameTestHelper context, Villager near, double dx, double dz) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "village-shelter-test-player");
		ClientInformation information = ClientInformation.createDefault();
		ServerPlayer player = new TestPlayer(server, level, profile, information, GameType.SURVIVAL);
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
		GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
		player.onUpdateAbilities();
		player.teleportTo(near.getX() + dx, near.getY(), near.getZ() + dz);
		return player;
	}

	private interface Scenario {
		void run(Runnable done) throws Exception;
	}

	private static void withVillageShelterConfig(GameTestHelper context, Map<String, Object> options, Scenario scenario) {
		ConfigTestLock.acquire(context, () -> {
			Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
			String original = null;
			String[] originalRef = new String[1];
			AtomicBoolean restored = new AtomicBoolean();
			Runnable done = () -> {
				if (restored.compareAndSet(false, true)) {
					try {
						restoreConfig(context, file, originalRef[0]);
					} finally {
						ConfigTestLock.release();
					}
				}
			};
			try {
				original = Files.readString(file, StandardCharsets.UTF_8);
				originalRef[0] = original;
				JsonObject root = JsonParser.parseString(original).getAsJsonObject();
				JsonObject group = root.getAsJsonObject("villageShelter");
				for (Map.Entry<String, Object> entry : options.entrySet()) {
					if (entry.getValue() instanceof Boolean bool) {
						group.addProperty(entry.getKey(), bool);
					} else {
						group.addProperty(entry.getKey(), (Number) entry.getValue());
					}
				}
				Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
				reloadConfig(context);
				scenario.run(done);
			} catch (Throwable e) {
				try {
					if (original != null && !restored.get()) {
						restoreConfigQuietly(file, original);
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

	private static void restoreConfigQuietly(Path file, String original) {
		try {
			Files.writeString(file, original, StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new IllegalStateException("The config file could not be restored", e);
		}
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

	private static void setClock(GameTestHelper context, long clockTicks) {
		ServerLevel level = context.getLevel();
		level.getServer().clockManager().setTotalTicks(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD), clockTicks);
		level.environmentAttributes().invalidateTickCache();
		level.updateSkyBrightness();
		context.assertTrue(level.getOverworldClockTime() == clockTicks, "The clock should be at " + clockTicks + ", not "
				+ level.getOverworldClockTime());
	}

	private static void waitFor(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks,
			Runnable then, Runnable cleanup) {
		context.runAfterDelay(1, () -> {
			try {
				if (condition.get()) {
					then.run();
				} else if (maxTicks <= 1) {
					cleanup.run();
					context.assertTrue(false, "The game did not settle in time: waited for " + what);
				} else {
					waitFor(context, what, condition, maxTicks - 1, then, cleanup);
				}
			} catch (Throwable t) {
				cleanup.run();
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

	private static final class TestPlayer extends ServerPlayer {
		private final GameType mode;

		TestPlayer(MinecraftServer server, ServerLevel level, GameProfile profile, ClientInformation information,
				GameType mode) {
			super(server, level, profile, information);
			this.mode = mode;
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
