package io.github.zbvirus.smartmobs.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.flee.HidePoint;
import io.github.zbvirus.smartmobs.kiting.KitingManager;
import io.github.zbvirus.smartmobs.kiting.KitingRules;

/**
 * Keeping distance on a real server. Each test sets its own clock and has its own
 * environment, and switches {@code kiting.enabled} through the shared config test lock.
 * The skeletons are spawned without free will and with the target selector cleared so
 * vanilla goals cannot move them or replace the target the test sets. The target is the
 * mock server player in the level. A short stone platform is placed under the expected
 * path so pathfinding has real ground.
 */
public class KitingGameTest extends IsolatedGameTest {
	private static final String LEVEL_TWO = "smartmobs-gametest:kiting_level_two";
	private static final String OFF = "smartmobs-gametest:kiting_off";
	private static final String LEVEL_ONE = "smartmobs-gametest:kiting_level_one";
	private static final String LAVA = "smartmobs-gametest:kiting_lava";
	private static final String CAP = "smartmobs-gametest:kiting_cap_level_two";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final BlockPos MOB_POS = new BlockPos(4, 0, 4);

	@GameTest(environment = LEVEL_TWO, skyAccess = true, maxTicks = 1800)
	public void skeletonMovesAwayToTheMaximumDistanceAtLevelTwo(GameTestHelper context) {
		withKitingConfig(context, Map.of("enabled", true, "rangedMaxDistance", 6), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob skeleton = spawnSkeleton(context, MOB_POS);
			context.assertTrue(MobDifficulty.level(skeleton) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(skeleton));
			ServerPlayer target = spawnTarget(context, skeleton, 2, 0);
			skeleton.setTarget(target);
			List<HidePoint.Point> candidates = HidePoint.candidates(skeleton.getX(), skeleton.getZ(), target.getX(),
					target.getZ(), 6.0);
			buildCorridor(context, skeleton, new HidePoint.Point(skeleton.getX(), skeleton.getZ()), candidates.get(0));

			double startX = skeleton.getX();
			double startDistance = horizontalDistance(skeleton, target);
			context.assertTrue(startDistance < 4.0, "The target should start closer than the minimum distance");

			waitFor(context, done, "the skeleton to start kiting", () -> KitingManager.isKiting(skeleton), 200, () -> {
				context.assertTrue(KitingManager.kitingLevel(skeleton) == 2,
						"The kiting move should keep the level it started with");
				context.assertTrue(skeleton.getTarget() == target, "Kiting must not clear the target");
				waitFor(context, done, "the skeleton to move away to the maximum distance",
						() -> horizontalDistance(skeleton, target) >= 5.0, 200, () -> {
							double distance = horizontalDistance(skeleton, target);
							context.assertTrue(distance >= 5.0 && distance <= 7.0,
									"The skeleton should end near the maximum distance of 6, not " + distance);
							context.assertTrue(skeleton.getX() < startX - 2.5,
									"The skeleton should move away from the target. Moved from x=" + startX + " to x="
											+ skeleton.getX());
							GameTestWait.holdsFor(context, 80, () -> {
								double after = horizontalDistance(skeleton, target);
								context.assertTrue(after <= 7.5,
										"The skeleton must not kite beyond the maximum distance, ended at " + after);
							}, () -> {
								done.run();
								context.succeed();
							}, done);
						});
			});
		});
	}

	@GameTest(environment = OFF, skyAccess = true, maxTicks = 1800)
	public void withKitingOffTheSkeletonDoesNotMove(GameTestHelper context) {
		withKitingConfig(context, Map.of("enabled", false), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob skeleton = spawnSkeleton(context, MOB_POS);
			context.assertTrue(MobDifficulty.level(skeleton) == 2, "Midnight of the first day should be level 2");
			ServerPlayer target = spawnTarget(context, skeleton, 2, 0);
			skeleton.setTarget(target);

			double startX = skeleton.getX();
			double startZ = skeleton.getZ();
			GameTestWait.holdsFor(context, 120, () -> {
				context.assertFalse(KitingManager.isKiting(skeleton), "With kiting off the skeleton must not kite");
				double moved = Math.hypot(skeleton.getX() - startX, skeleton.getZ() - startZ);
				context.assertTrue(moved < 0.5,
						"With kiting off the skeleton must not move by the mod. Moved " + moved + " blocks");
			}, () -> {
				done.run();
				context.succeed();
			}, done);
		});
	}

	@GameTest(environment = LEVEL_ONE, skyAccess = true, maxTicks = 1800)
	public void atLevelOneTheSkeletonDoesNotMove(GameTestHelper context) {
		withKitingConfig(context, Map.of("enabled", true), done -> {
			setClock(context, NOON_OF_DAY);
			Mob skeleton = spawnSkeleton(context, MOB_POS);
			context.assertTrue(MobDifficulty.level(skeleton) == 1, "Noon of the first day should be level 1, not "
					+ MobDifficulty.level(skeleton));
			ServerPlayer target = spawnTarget(context, skeleton, 2, 0);
			skeleton.setTarget(target);

			double startX = skeleton.getX();
			double startZ = skeleton.getZ();
			GameTestWait.holdsFor(context, 120, () -> {
				context.assertFalse(KitingManager.isKiting(skeleton), "At level 1 the skeleton must not kite");
				double moved = Math.hypot(skeleton.getX() - startX, skeleton.getZ() - startZ);
				context.assertTrue(moved < 0.5,
						"At level 1 the skeleton must not move by the mod. Moved " + moved + " blocks");
			}, () -> {
				done.run();
				context.succeed();
			}, done);
		});
	}

	@GameTest(environment = LAVA, skyAccess = true, maxTicks = 1800)
	public void skeletonBesideLavaDoesNotBackIntoIt(GameTestHelper context) {
		withKitingConfig(context, Map.of("enabled", true, "rangedMaxDistance", 6), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob skeleton = spawnSkeleton(context, MOB_POS);
			context.assertTrue(MobDifficulty.level(skeleton) == 2, "Midnight of the first day should be level 2");
			ServerPlayer target = spawnTarget(context, skeleton, 2, 0);
			skeleton.setTarget(target);

			List<HidePoint.Point> candidates = HidePoint.candidates(skeleton.getX(), skeleton.getZ(), target.getX(),
					target.getZ(), 6.0);
			HidePoint.Point straight = candidates.get(0);
			HidePoint.Point safe = candidates.get(1);
			buildCorridor(context, skeleton, new HidePoint.Point(skeleton.getX(), skeleton.getZ()), safe);
			buildCorridor(context, skeleton, straight, straight);
			ServerLevel level = context.getLevel();
			int y = (int) Math.floor(skeleton.getY());
			int lavaX = (int) Math.floor(straight.x());
			int lavaZ = (int) Math.floor(straight.z());
			level.setBlockAndUpdate(new BlockPos(lavaX, y, lavaZ), Blocks.LAVA.defaultBlockState());
			level.setBlockAndUpdate(new BlockPos(lavaX, y + 1, lavaZ), Blocks.LAVA.defaultBlockState());

			double startZ = skeleton.getZ();
			waitFor(context, done, "the skeleton to choose its kiting destination",
					() -> KitingManager.kitingTarget(skeleton) != null, 200, () -> {
						KitingRules.Destination chosen = KitingManager.kitingTarget(skeleton);
						assertNotPoint("The skeleton must not choose the lava destination", chosen, straight);
						assertPoint("The skeleton should choose the next safe candidate", safe, chosen);

						waitFor(context, done, "the skeleton to move sideways toward the safe candidate",
								() -> skeleton.getZ() < startZ - 0.5, 200, () -> {
									context.assertTrue(skeleton.getZ() < startZ - 0.5,
											"The skeleton should move sideways, not into the lava. Moved from z=" + startZ
													+ " to z=" + skeleton.getZ());
									BlockPos feet = new BlockPos((int) Math.floor(skeleton.getX()),
											(int) Math.floor(skeleton.getY()), (int) Math.floor(skeleton.getZ()));
									context.assertFalse(level.getBlockState(feet).is(Blocks.LAVA),
											"The skeleton must not stand in lava");
									done.run();
									context.succeed();
								});
					});
		});
	}

	@GameTest(environment = CAP, skyAccess = true, maxTicks = 1800)
	public void activeKiterDoesNotConsumeTheCapForANewArcher(GameTestHelper context) {
		withKitingConfig(context, Map.of("enabled", true, "maxAffectedArchers", 1, "kitingCheckTicks", 2,
				"rangedMaxDistance", 12, "rangedKiteSpeed", 0.5), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			BlockPos activePos = new BlockPos(1, 0, 2);
			trapCell(context, activePos);
			Mob active = spawnSkeleton(context, activePos);
			context.assertTrue(MobDifficulty.level(active) == 2, "Midnight of the first day should be level 2");
			ServerPlayer target = spawnTarget(context, active, 2, 0);
			active.setTarget(target);

			waitFor(context, done, "the first skeleton to start kiting", () -> KitingManager.isKiting(active), 200,
					() -> {
						Mob second = spawnSkeleton(context, new BlockPos(6, 0, 2));
						second.setTarget(target);
						waitFor(context, done,
								"the second skeleton to start kiting even though the active kiter is closer",
								() -> KitingManager.isKiting(second), 80, () -> {
									context.assertTrue(KitingManager.isKiting(active),
											"The first skeleton should still be kiting");
									done.run();
									context.succeed();
								});
					});
		});
	}

	private static void trapCell(GameTestHelper context, BlockPos cell) {
		for (int y = 0; y <= 2; y++) {
			context.setBlock(new BlockPos(cell.getX() - 1, y, cell.getZ()), Blocks.STONE);
			context.setBlock(new BlockPos(cell.getX() + 1, y, cell.getZ()), Blocks.STONE);
			context.setBlock(new BlockPos(cell.getX(), y, cell.getZ() - 1), Blocks.STONE);
			context.setBlock(new BlockPos(cell.getX(), y, cell.getZ() + 1), Blocks.STONE);
		}
	}

	private static Mob spawnSkeleton(GameTestHelper context, BlockPos pos) {
		Mob skeleton = context.spawnWithNoFreeWill(EntityTypes.SKELETON, pos);
		// No free will clears the goal selector; clear the target selector too so vanilla
		// cannot replace or clear the target this test sets.
		try {
			var field = Mob.class.getDeclaredField("targetSelector");
			field.setAccessible(true);
			((GoalSelector) field.get(skeleton)).removeAllGoals(goal -> true);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
		return skeleton;
	}

	/**
	 * A survival mock player in the level. The mock player of
	 * {@link GameTestHelper#makeMockServerPlayerInLevel()} reports creative mode, which
	 * {@code Mob.setTarget} rejects.
	 */
	private static ServerPlayer spawnTarget(GameTestHelper context, Mob near, double dx, double dz) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "kiting-test-player");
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

	/**
	 * Builds a narrow stone corridor three blocks wide along the expected path and
	 * clears its feet and head space. The chunks along the way are loaded first so
	 * pathfinding can reach the destination even across a chunk border.
	 */
	private static void buildCorridor(GameTestHelper context, Mob mob, HidePoint.Point from, HidePoint.Point to) {
		ServerLevel level = context.getLevel();
		int y = (int) Math.floor(mob.getY());
		Set<Long> columns = new HashSet<>();
		double dx = to.x() - from.x();
		double dz = to.z() - from.z();
		int steps = Math.max(1, (int) Math.ceil(Math.hypot(dx, dz) * 3.0));
		for (int i = 0; i <= steps; i++) {
			double t = i / (double) steps;
			int cx = (int) Math.floor(from.x() + dx * t);
			int cz = (int) Math.floor(from.z() + dz * t);
			for (int ox = -1; ox <= 1; ox++) {
				for (int oz = -1; oz <= 1; oz++) {
					int x = cx + ox;
					int z = cz + oz;
					columns.add(((long) x << 32) ^ (z & 0xffffffffL));
				}
			}
		}
		for (long key : columns) {
			int x = (int) (key >> 32);
			int z = (int) key;
			BlockPos below = new BlockPos(x, y - 1, z);
			level.getChunkAt(below);
			level.setBlockAndUpdate(below, Blocks.STONE.defaultBlockState());
			level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(new BlockPos(x, y + 1, z), Blocks.AIR.defaultBlockState());
		}
	}

	private static double horizontalDistance(Mob a, ServerPlayer b) {
		double dx = a.getX() - b.getX();
		double dz = a.getZ() - b.getZ();
		return Math.hypot(dx, dz);
	}

	private static void assertPoint(String message, HidePoint.Point expected, KitingRules.Destination actual) {
		if (Math.abs(expected.x() - actual.x()) > 1.0e-6 || Math.abs(expected.z() - actual.z()) > 1.0e-6) {
			throw new AssertionError(message + ". Expected (" + expected.x() + ", " + expected.z() + ") but was ("
					+ actual.x() + ", " + actual.z() + ")");
		}
	}

	private static void assertNotPoint(String message, KitingRules.Destination actual, HidePoint.Point unexpected) {
		if (Math.abs(unexpected.x() - actual.x()) <= 1.0e-6 && Math.abs(unexpected.z() - actual.z()) <= 1.0e-6) {
			throw new AssertionError(message + ": (" + actual.x() + ", " + actual.z() + ")");
		}
	}

	private interface Scenario {
		void run(Runnable done) throws Exception;
	}

	private static void withKitingConfig(GameTestHelper context, Map<String, Object> options, Scenario scenario) {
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
				JsonObject kiting = root.getAsJsonObject("kiting");
				for (Map.Entry<String, Object> entry : options.entrySet()) {
					if (entry.getValue() instanceof Boolean bool) {
						kiting.addProperty(entry.getKey(), bool);
					} else {
						kiting.addProperty(entry.getKey(), (Number) entry.getValue());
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
