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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.cover.CoverEnd;
import io.github.zbvirus.smartmobs.cover.CoverManager;
import io.github.zbvirus.smartmobs.cover.CoverRules;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.place.PlaceMemoryManager;

/**
 * Advancing under cover on a real server. Each test sets its own clock and pressure level
 * and its own environment, and switches {@code coverApproach.enabled} through the shared
 * config test lock. A zombie with no goals and an empty target selector is placed on a
 * stone strip with a two-block wall pillar between it and a survival mock player. At level
 * 2 the zombie picks the hidden point behind the pillar; with the mechanic off or at level
 * 1 it stays put. In the stall test the zombie is boxed in so its hidden waypoint cannot be
 * reached and steering stops for the cooldown.
 */
public class CoverGameTest extends IsolatedGameTest {
	private static final String LEVEL_TWO = "smartmobs-gametest:cover_level_two";
	private static final String OFF = "smartmobs-gametest:cover_off";
	private static final String LEVEL_ONE = "smartmobs-gametest:cover_level_one";
	private static final String STALL = "smartmobs-gametest:cover_stall";
	private static final String LEVEL_TWO_DANGER = "smartmobs-gametest:cover_level_two_danger_spot";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final BlockPos MOB_POS = new BlockPos(4, 0, 4);
	private static final int SEARCH_RADIUS = 8;

	@GameTest(environment = LEVEL_TWO, skyAccess = true, maxTicks = 360)
	public void zombieApproachesTheHiddenWaypointAtLevelTwo(GameTestHelper context) {
		withCoverConfig(context, Map.of("enabled", true), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnZombie(context, MOB_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(zombie));
			BlockPos origin = zombie.blockPosition();
			prepareArea(context, zombie, SEARCH_RADIUS);
			buildPillar(context, origin.getX() + 3, origin.getY(), origin.getZ());
			ServerPlayer target = spawnTarget(context, zombie, 6, 0);
			zombie.setTarget(target);

			CoverRules.Point expectedHidden = new CoverRules.Point(origin.getX() - 4, origin.getY(), origin.getZ());
			double startX = zombie.getX();
			waitFor(context, done, "the zombie to start cover steering",
					() -> CoverManager.isCoverSteering(zombie), 100, () -> {
						context.assertTrue(CoverManager.steeringLevel(zombie) == 2,
								"The cover steering should keep the level it started with");
						CoverRules.Point waypoint = CoverManager.currentWaypoint(zombie);
						context.assertTrue(expectedHidden.equals(waypoint),
								"The zombie should choose the hidden point behind the pillar. Expected " + expectedHidden
										+ " but was " + waypoint);
						context.assertTrue(zombie.getTarget() == target, "Cover steering must not clear the target");
						waitFor(context, done, "the zombie to walk toward the hidden waypoint",
								() -> zombie.getX() < startX - 0.5, 160, () -> {
									context.assertTrue(zombie.getX() < startX - 0.5,
											"The zombie should move sideways toward the hidden point, not straight at the player. Moved from x="
													+ startX + " to x=" + zombie.getX());
									done.run();
									context.succeed();
								});
					});
		});
	}

	@GameTest(environment = LEVEL_TWO_DANGER, skyAccess = true, maxTicks = 360)
	public void zombieSkipsAHiddenWaypointInsideAnActiveDangerSpot(GameTestHelper context) {
		withConfig(context, Map.of("coverApproach", Map.of("enabled", true), "placeMemory",
				Map.of("placeMemoryRadius", 2, "placeMemoryRadiusHigh", 2)), done -> {
					setClock(context, MIDNIGHT_OF_DAY);
					Mob zombie = spawnZombie(context, MOB_POS);
					context.assertTrue(MobDifficulty.level(zombie) == 2,
							"Midnight of the first day should be level 2, not " + MobDifficulty.level(zombie));
					BlockPos origin = zombie.blockPosition();
					prepareArea(context, zombie, SEARCH_RADIUS);
					CoverRules.Point blockedHidden = new CoverRules.Point(origin.getX() - 4, origin.getY(),
							origin.getZ());
					killThreeZombiesNear(context, MOB_POS.offset(-4, 0, 0));
					buildPillar(context, origin.getX() + 3, origin.getY(), origin.getZ());
					ServerPlayer target = spawnTarget(context, zombie, 6, 0);
					zombie.setTarget(target);
					long now = context.getLevel().getServer().overworld().getGameTime();
					context.assertTrue(
							PlaceMemoryManager.isBlockedFor(zombie, 2, blockedHidden.x() + 0.5, blockedHidden.z() + 0.5,
									now),
							"An active zombie danger spot should cover the nearest hidden waypoint");
					CoverRules.Point expectedHidden = new CoverRules.Point(origin.getX() - 8, origin.getY(),
							origin.getZ());

					waitFor(context, done, "the zombie to start cover steering",
							() -> CoverManager.isCoverSteering(zombie), 100, () -> {
								CoverRules.Point waypoint = CoverManager.currentWaypoint(zombie);
								context.assertFalse(blockedHidden.equals(waypoint),
										"Cover steering must skip the waypoint inside the danger spot");
								context.assertTrue(expectedHidden.equals(waypoint),
										"The zombie should choose the next hidden point. Expected " + expectedHidden
												+ " but was " + waypoint);
								done.run();
								context.succeed();
							});
				});
	}

	private static void killThreeZombiesNear(GameTestHelper context, BlockPos spotPos) {
		Mob first = spawnZombie(context, spotPos);
		context.kill(first);
		Mob second = spawnZombie(context, spotPos.east());
		context.kill(second);
		Mob third = spawnZombie(context, spotPos.west());
		context.kill(third);
	}

	@GameTest(environment = OFF, skyAccess = true, maxTicks = 240)
	public void withCoverApproachOffTheZombieStaysPut(GameTestHelper context) {
		withCoverConfig(context, Map.of("enabled", false), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnZombie(context, MOB_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2");
			BlockPos origin = zombie.blockPosition();
			prepareArea(context, zombie, SEARCH_RADIUS);
			buildPillar(context, origin.getX() + 3, origin.getY(), origin.getZ());
			ServerPlayer target = spawnTarget(context, zombie, 6, 0);
			zombie.setTarget(target);
			double startX = zombie.getX();
			double startZ = zombie.getZ();

			context.runAfterDelay(100, () -> {
				try {
					context.assertFalse(CoverManager.isCoverSteering(zombie),
							"With cover approach off the zombie must not be steered");
					context.assertTrue(CoverManager.currentWaypoint(zombie) == null,
							"With cover approach off no waypoint should be kept");
					double moved = Math.hypot(zombie.getX() - startX, zombie.getZ() - startZ);
					context.assertTrue(moved < 0.25,
							"With cover approach off the zombie must not move by the mod. Moved " + moved + " blocks");
					done.run();
					context.succeed();
				} catch (Throwable t) {
					done.run();
					rethrow(t);
				}
			});
		});
	}

	@GameTest(environment = LEVEL_ONE, skyAccess = true, maxTicks = 240)
	public void atLevelOneTheZombieStaysPut(GameTestHelper context) {
		withCoverConfig(context, Map.of("enabled", true), done -> {
			setClock(context, NOON_OF_DAY);
			Mob zombie = spawnZombie(context, MOB_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 1, "Noon of the first day should be level 1, not "
					+ MobDifficulty.level(zombie));
			BlockPos origin = zombie.blockPosition();
			prepareArea(context, zombie, SEARCH_RADIUS);
			buildPillar(context, origin.getX() + 3, origin.getY(), origin.getZ());
			ServerPlayer target = spawnTarget(context, zombie, 6, 0);
			zombie.setTarget(target);
			double startX = zombie.getX();
			double startZ = zombie.getZ();

			context.runAfterDelay(100, () -> {
				try {
					context.assertFalse(CoverManager.isCoverSteering(zombie),
							"At level 1 the zombie must not be steered");
					context.assertTrue(CoverManager.currentWaypoint(zombie) == null,
							"At level 1 no waypoint should be kept");
					double moved = Math.hypot(zombie.getX() - startX, zombie.getZ() - startZ);
					context.assertTrue(moved < 0.25,
							"At level 1 the zombie must not move by the mod. Moved " + moved + " blocks");
					done.run();
					context.succeed();
				} catch (Throwable t) {
					done.run();
					rethrow(t);
				}
			});
		});
	}

	@GameTest(environment = STALL, skyAccess = true, maxTicks = 500)
	public void blockedZombieStopsSteeringAfterTheStallTimeAndResumesAfterTheCooldown(GameTestHelper context) {
		withCoverConfig(context, Map.of("enabled", true), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnZombie(context, MOB_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2");
			BlockPos origin = zombie.blockPosition();
			prepareArea(context, zombie, SEARCH_RADIUS);
			buildPillar(context, origin.getX() + 3, origin.getY(), origin.getZ());
			enclose(context, origin);
			ServerPlayer target = spawnTarget(context, zombie, 6, 0);
			zombie.setTarget(target);

			waitFor(context, done, "the enclosed zombie to start cover steering",
					() -> CoverManager.isCoverSteering(zombie), 120, () -> {
						long startedAt = context.getLevel().getServer().overworld().getGameTime();
						waitFor(context, done, "the blocked zombie to stop steering",
								() -> !CoverManager.isCoverSteering(zombie) && CoverManager.lastEnd(zombie) != null,
								160, () -> {
									long now = context.getLevel().getServer().overworld().getGameTime();
									CoverEnd end = CoverManager.lastEnd(zombie);
									context.assertTrue(now - startedAt >= 30,
											"Steering should last about the stall time before stopping: lasted "
													+ (now - startedAt));
									context.assertTrue(end == CoverEnd.STALLED || end == CoverEnd.UNREACHABLE,
											"A blocked waypoint should stall or be unreachable, not " + end);
									long cooldown = CoverManager.cooldownUntil(zombie);
									context.assertTrue(cooldown > now,
											"Stopping should start the cover cooldown: " + cooldown + " <= " + now);
									waitFor(context, done, "cover steering to resume after the cooldown",
											() -> CoverManager.isCoverSteering(zombie), 160, () -> {
												long resumed = context.getLevel().getServer().overworld()
														.getGameTime();
												context.assertTrue(resumed >= cooldown,
														"Cover steering must not resume before the cooldown ends: "
																+ resumed + " < " + cooldown);
												done.run();
												context.succeed();
											});
								});
					});
		});
	}

	private static Mob spawnZombie(GameTestHelper context, BlockPos pos) {
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, pos);
		try {
			var field = Mob.class.getDeclaredField("targetSelector");
			field.setAccessible(true);
			((GoalSelector) field.get(zombie)).removeAllGoals(goal -> true);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
		return zombie;
	}

	/**
	 * Builds a stone strip and cross around the zombie, clears feet and head space and gives
	 * every candidate column ground and air so the shared danger check sees safe standing
	 * points. Global block positions are used because the mob and mock player live at world
	 * positions.
	 */
	private static void prepareArea(GameTestHelper context, Mob mob, int radius) {
		ServerLevel level = context.getLevel();
		int y = (int) Math.floor(mob.getY());
		int mx = (int) Math.floor(mob.getX());
		int mz = (int) Math.floor(mob.getZ());
		for (int x = mx - radius - 1; x <= mx + radius + 1; x++) {
			for (int z = mz - 1; z <= mz + 1; z++) {
				groundAndClear(level, x, y, z);
			}
		}
		for (int z = mz - radius - 1; z <= mz + radius + 1; z++) {
			for (int x = mx - 1; x <= mx + 1; x++) {
				groundAndClear(level, x, y, z);
			}
		}
		for (CoverRules.Point point : CoverRules.candidatePoints(mx, y, mz, radius)) {
			groundAndClear(level, point.x(), y, point.z());
		}
	}

	private static void groundAndClear(ServerLevel level, int x, int y, int z) {
		BlockPos below = new BlockPos(x, y - 1, z);
		level.getChunkAt(below);
		level.setBlockAndUpdate(below, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
		level.setBlockAndUpdate(new BlockPos(x, y + 1, z), Blocks.AIR.defaultBlockState());
	}

	private static void buildPillar(GameTestHelper context, int x, int y, int z) {
		ServerLevel level = context.getLevel();
		level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(new BlockPos(x, y + 1, z), Blocks.STONE.defaultBlockState());
	}

	private static void enclose(GameTestHelper context, BlockPos center) {
		ServerLevel level = context.getLevel();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (dx == 0 && dz == 0) {
					continue;
				}
				level.setBlockAndUpdate(new BlockPos(center.getX() + dx, center.getY(), center.getZ() + dz),
						Blocks.STONE.defaultBlockState());
				level.setBlockAndUpdate(new BlockPos(center.getX() + dx, center.getY() + 1, center.getZ() + dz),
						Blocks.STONE.defaultBlockState());
			}
		}
	}

	private static ServerPlayer spawnTarget(GameTestHelper context, Mob near, double dx, double dz) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "cover-test-player");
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

	private static void withCoverConfig(GameTestHelper context, Map<String, Object> options, Scenario scenario) {
		withConfig(context, Map.of("coverApproach", options), scenario);
	}

	private static void withConfig(GameTestHelper context, Map<String, Map<String, Object>> groups,
			Scenario scenario) {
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
				for (Map.Entry<String, Map<String, Object>> group : groups.entrySet()) {
					JsonObject target = root.getAsJsonObject(group.getKey());
					if (target == null) {
						target = new JsonObject();
						root.add(group.getKey(), target);
					}
					for (Map.Entry<String, Object> entry : group.getValue().entrySet()) {
						if (entry.getValue() instanceof Boolean bool) {
							target.addProperty(entry.getKey(), bool);
						} else {
							target.addProperty(entry.getKey(), (Number) entry.getValue());
						}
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
				rethrow(e);
			}
		});
	}

	private static void rethrow(Throwable e) {
		if (e instanceof RuntimeException runtime) {
			throw runtime;
		}
		if (e instanceof Error error) {
			throw error;
		}
		throw new RuntimeException(e);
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
		waitFor(context, done, what, condition, maxTicks, then, () -> {
			done.run();
			context.assertTrue(false, "The game did not settle in time: waited for " + what);
		});
	}

	private static void waitFor(GameTestHelper context, Runnable done, String what, Supplier<Boolean> condition,
			int maxTicks, Runnable then, Runnable onGiveUp) {
		context.runAfterDelay(1, () -> {
			try {
				if (condition.get()) {
					then.run();
				} else if (maxTicks <= 1) {
					onGiveUp.run();
				} else {
					waitFor(context, done, what, condition, maxTicks - 1, then, onGiveUp);
				}
			} catch (Throwable t) {
				done.run();
				rethrow(t);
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
