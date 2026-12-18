package io.github.zbvirus.smartmobs.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.flee.HidePoint;
import io.github.zbvirus.smartmobs.place.PlaceMemoryManager;

/**
 * Place memory on a real server. Each test sets its own clock and pressure level and uses
 * its own test environment. Three zombies are killed in one spot to form a danger spot, then
 * a monster on the far side of it with a target is checked for a detour. The structure is
 * small, so the tests shorten {@code placeMemoryRadius} through the config and restore the
 * file when they finish. Monsters are spawned without free will and with the target
 * selector cleared so vanilla goals do not move them behind the mechanic's back, and the
 * mock-player helper puts the target at the far side of the spot.
 */
public class PlaceMemoryGameTest extends IsolatedGameTest {
	private static final String LEVEL_TWO = "smartmobs-gametest:place_memory_level_two";
	private static final String LEVEL_ONE = "smartmobs-gametest:place_memory_level_one";
	private static final String LEVEL_TWO_OTHER_MOB = "smartmobs-gametest:place_memory_other_mob";
	private static final String LEVEL_TWO_DECAY = "smartmobs-gametest:place_memory_decay";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final BlockPos SPOT_POS = new BlockPos(3, 0, 3);
	private static final BlockPos CHASER_POS = new BlockPos(0, 0, 3);
	private static final double TEST_RADIUS = 2.0;

	@GameTest(environment = LEVEL_TWO, skyAccess = true, maxTicks = 300)
	public void killingThreeZombiesCreatesADangerSpotAndAChasingZombieDetoursAtLevelTwo(GameTestHelper context) {
		withPlaceConfig(context, Map.of("placeMemoryRadius", 2, "placeMemoryRadiusHigh", 2), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			double[] spot = killThreeZombies(context, SPOT_POS);
			Mob chaser = spawnMonster(context, EntityTypes.ZOMBIE, CHASER_POS);
			ServerPlayer player = spawnTargetPlayer(context, chaser, 6.0);
			context.assertTrue(MobDifficulty.level(chaser) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(chaser));
			chaser.setTarget(player);
			double startZ = chaser.getZ();
			context.assertTrue(
					PlaceMemoryManager.hasActiveSpotNear(chaser, 2, "minecraft:zombie", spot[0], spot[1]),
					"Three zombie deaths in one spot must create one active danger spot");

			waitFor(context, done, "the zombie to start detouring around the danger spot",
					() -> PlaceMemoryManager.isDetouring(chaser), 100, () -> {
						context.assertTrue(PlaceMemoryManager.detourLevel(chaser) == 2,
								"The detour should keep the level it started with");
						HidePoint.Point waypoint = PlaceMemoryManager.detourTarget(chaser);
						context.assertTrue(waypoint != null, "A detouring zombie must have a detour waypoint");
						double toCentre = Math.hypot(waypoint.x() - spot[0], waypoint.z() - spot[1]);
						context.assertTrue(Math.abs(toCentre - TEST_RADIUS) < 0.25,
								"The detour waypoint should be tangent at the spot radius from its centre, not "
										+ toCentre);
						context.assertTrue(chaser.getTarget() == player,
								"A detour must never clear or replace the target");
						waitFor(context, done, "the zombie to move sideways around the danger spot",
								() -> Math.abs(chaser.getZ() - startZ) > 0.8, 100, () -> {
									context.assertTrue(Math.abs(chaser.getZ() - startZ) > 0.8,
											"The zombie should detour sideways, not walk through the spot. Moved from z="
													+ startZ + " to z=" + chaser.getZ());
									context.assertTrue(Math.hypot(chaser.getX() - spot[0], chaser.getZ() - spot[1]) > TEST_RADIUS
											- 0.5,
											"The detouring zombie should stay outside the danger spot");
									context.assertTrue(chaser.getTarget() == player,
											"The target must still be untouched");
									done.run();
									context.succeed();
								});
					});
		});
	}

	@GameTest(environment = LEVEL_ONE, skyAccess = true, maxTicks = 240)
	public void levelOneZombieDoesNotDetour(GameTestHelper context) {
		withPlaceConfig(context, Map.of("placeMemoryRadius", 2, "placeMemoryRadiusHigh", 2), done -> {
			setClock(context, NOON_OF_DAY);
			double[] spot = killThreeZombies(context, SPOT_POS);
			Mob chaser = spawnMonster(context, EntityTypes.ZOMBIE, CHASER_POS);
			ServerPlayer player = spawnTargetPlayer(context, chaser, 6.0);
			context.assertTrue(MobDifficulty.level(chaser) == 1, "Noon of day one should be level 1, not "
					+ MobDifficulty.level(chaser));
			chaser.setTarget(player);
			double startX = chaser.getX();
			double startZ = chaser.getZ();
			context.assertFalse(
					PlaceMemoryManager.hasActiveSpotNear(chaser, 2, "minecraft:zombie", spot[0], spot[1]),
					"Kills at pressure level 1 must not create a danger spot");

			context.runAfterDelay(80, () -> {
				try {
					context.assertFalse(PlaceMemoryManager.isDetouring(chaser),
							"At level 1 a zombie must not detour around a danger spot");
					context.assertTrue(Math.hypot(chaser.getX() - startX, chaser.getZ() - startZ) < 0.5,
							"At level 1 the zombie must not be steered by place memory");
					context.assertTrue(chaser.getTarget() == player, "The target must be untouched");
					done.run();
					context.succeed();
				} catch (Throwable t) {
					done.run();
					throw t;
				}
			});
		});
	}

	@GameTest(environment = LEVEL_TWO_OTHER_MOB, skyAccess = true, maxTicks = 240)
	public void anotherMobTypeIsNotSteeredByTheZombieDangerSpot(GameTestHelper context) {
		withPlaceConfig(context, Map.of("placeMemoryRadius", 2, "placeMemoryRadiusHigh", 2), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			double[] spot = killThreeZombies(context, SPOT_POS);
			Mob skeleton = spawnMonster(context, EntityTypes.SKELETON, CHASER_POS);
			ServerPlayer player = spawnTargetPlayer(context, skeleton, 6.0);
			context.assertTrue(MobDifficulty.level(skeleton) == 2, "Midnight of the first day should be level 2");
			skeleton.setTarget(player);
			double startX = skeleton.getX();
			double startZ = skeleton.getZ();
			context.assertTrue(
					PlaceMemoryManager.hasActiveSpotNear(skeleton, 2, "minecraft:zombie", spot[0], spot[1]),
					"The zombie deaths must have created the danger spot");

			context.runAfterDelay(80, () -> {
				try {
					context.assertFalse(PlaceMemoryManager.isDetouring(skeleton),
							"A skeleton must not be steered by a zombie danger spot");
					context.assertTrue(Math.hypot(skeleton.getX() - startX, skeleton.getZ() - startZ) < 0.5,
							"Another mob type must not be moved by the zombie spot");
					context.assertTrue(skeleton.getTarget() == player, "The target must be untouched");
					done.run();
					context.succeed();
				} catch (Throwable t) {
					done.run();
					throw t;
				}
			});
		});
	}

	@GameTest(environment = LEVEL_TWO_DECAY, skyAccess = true, maxTicks = 300)
	public void afterTheDecayTimeTheSpotIsGoneAndTheZombieIsNotSteered(GameTestHelper context) {
		withPlaceConfig(context, Map.of("placeMemoryRadius", 2, "placeMemoryRadiusHigh", 2, "placeMemoryDecaySeconds", 1),
				done -> {
					setClock(context, MIDNIGHT_OF_DAY);
					Mob marker = context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(3, 0, 5));
					double[] spot = killThreeZombies(context, SPOT_POS);
					context.assertTrue(
							PlaceMemoryManager.hasActiveSpotNear(marker, 2, "minecraft:zombie", spot[0], spot[1]),
							"Three zombie deaths should form the spot before it decays");

					waitFor(context, done, "the danger spot to decay after its one second",
							() -> !PlaceMemoryManager.hasActiveSpotNear(marker, 2, "minecraft:zombie", spot[0], spot[1]),
							80, () -> {
								Mob chaser = spawnMonster(context, EntityTypes.ZOMBIE, CHASER_POS);
								context.assertTrue(MobDifficulty.level(chaser) == 2,
										"Midnight of the first day should be level 2");
								ServerPlayer player = spawnTargetPlayer(context, chaser, 6.0);
								chaser.setTarget(player);
								double startX = chaser.getX();
								double startZ = chaser.getZ();
								context.runAfterDelay(80, () -> {
									try {
										context.assertFalse(PlaceMemoryManager.isDetouring(chaser),
												"After the decay time the zombie must not detour");
										context.assertTrue(
												Math.hypot(chaser.getX() - startX, chaser.getZ() - startZ) < 0.5,
												"After the decay time the zombie must not be steered by place memory");
										done.run();
										context.succeed();
									} catch (Throwable t) {
										done.run();
										throw t;
									}
								});
							});
				});
	}

	/** Spawns and kills three zombies in one neighbourhood and returns the first death's world x and z. */
	private static double[] killThreeZombies(GameTestHelper context, BlockPos spotPos) {
		Mob first = spawnMonster(context, EntityTypes.ZOMBIE, spotPos);
		double spotX = first.getX();
		double spotZ = first.getZ();
		context.kill(first);
		Mob second = spawnMonster(context, EntityTypes.ZOMBIE, spotPos.east());
		context.kill(second);
		Mob third = spawnMonster(context, EntityTypes.ZOMBIE, spotPos.west());
		context.kill(third);
		return new double[] {spotX, spotZ};
	}

	private static ServerPlayer spawnTargetPlayer(GameTestHelper context, Mob near, double dx) {
		// The in-level mock player helper reports creative mode, and Mob.getTarget() rejects
		// creative players. Make a survival mock player with the helper and add it to the level.
		ServerPlayer player = (ServerPlayer) context.makeMockServerPlayer(GameType.SURVIVAL);
		MinecraftServer server = context.getLevel().getServer();
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player,
				CommonListenerCookie.createInitial(player.getGameProfile(), false));
		GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
		player.onUpdateAbilities();
		player.teleportTo(near.getX() + dx, near.getY(), near.getZ());
		return player;
	}

	private static Mob spawnMonster(GameTestHelper context, EntityType<? extends Mob> type, BlockPos pos) {
		Mob mob = context.spawnWithNoFreeWill(type, pos);
		// The no-free-will spawn removes the migration goals but not the target selector;
		// clear it too so vanilla does not set or clear a target behind the mechanic.
		try {
			var field = Mob.class.getDeclaredField("targetSelector");
			field.setAccessible(true);
			((net.minecraft.world.entity.ai.goal.GoalSelector) field.get(mob)).removeAllGoals(goal -> true);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
		return mob;
	}

	private interface Scenario {
		void run(Runnable done) throws Exception;
	}

	private static void withPlaceConfig(GameTestHelper context, Map<String, Object> options, Scenario scenario) {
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
				JsonObject placeMemory = root.getAsJsonObject("placeMemory");
				for (Map.Entry<String, Object> entry : options.entrySet()) {
					if (entry.getValue() instanceof Boolean bool) {
						placeMemory.addProperty(entry.getKey(), bool);
					} else if (entry.getValue() instanceof Number number) {
						placeMemory.addProperty(entry.getKey(), number);
					} else {
						throw new IllegalArgumentException("Unsupported config value for " + entry.getKey());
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

	private static void waitFor(GameTestHelper context, Runnable done, String what, Supplier<Boolean> condition,
			int maxTicks, Runnable then) {
		context.runAfterDelay(1, () -> {
			try {
				if (condition.get()) {
					then.run();
				} else if (maxTicks <= 1) {
					done.run();
					context.assertTrue(false, "The game did not settle in time: waited for " + what);
				} else {
					waitFor(context, done, what, condition, maxTicks - 1, then);
				}
			} catch (Throwable t) {
				done.run();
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
