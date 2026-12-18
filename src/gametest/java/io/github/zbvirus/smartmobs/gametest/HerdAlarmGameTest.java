package io.github.zbvirus.smartmobs.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;

/**
 * The herd alarm on a real server. The tests put a wall between the animal that sees the
 * zombie and the herd, so the herd only moves because the alarm reached it: the first ring
 * reaches through the wall by distance, and the chain then travels between herd-mates that
 * can see each other. Most tests set the clock to midnight (level 2); the test of a flee
 * start at level 1 sets noon. The radius and chain tests use their own test environments
 * because they reload the config with a smaller alarm radius.
 */
public class HerdAlarmGameTest extends IsolatedGameTest {
	private static final String NOON = "smartmobs-gametest:noon";
	private static final String MIDNIGHT = "smartmobs-gametest:midnight";
	private static final String HERD_RADIUS = "smartmobs-gametest:herd_radius";
	private static final String HERD_CHAIN = "smartmobs-gametest:herd_chain";
	private static final String HERD_CHAIN_WALL = "smartmobs-gametest:herd_chain_wall";
	private static final String HERD_CHAIN_FIVE = "smartmobs-gametest:herd_chain_five";
	private static final String HERD_ALARM_COW = "smartmobs-gametest:herd_alarm_cow";
	private static final String HERD_ALARM_SOUNDS = "smartmobs-gametest:herd_alarm_sounds";
	private static final String HERD_ALARM_PIG = "smartmobs-gametest:herd_alarm_pig";
	private static final String HERD_ALARM_LEVEL_ONE = "smartmobs-gametest:herd_alarm_level_one";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;

	private static final BlockPos FIRST_COW_POS = new BlockPos(2, 0, 2);
	private static final BlockPos ZOMBIE_POS = new BlockPos(2, 0, 1);
	private static final BlockPos HERD_POS = new BlockPos(4, 0, 2);

	@GameTest(environment = HERD_ALARM_COW, skyAccess = true, maxTicks = 1800)
	public void cowNearAFleeingCowAlsoMovesAway(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
		Mob firstCow = context.spawnWithNoFreeWill(EntityTypes.COW, FIRST_COW_POS);
		buildWallAt(context, 3);
		Mob secondCow = context.spawnWithNoFreeWill(EntityTypes.COW, HERD_POS);
		spawnUnarmedPlayer(context, firstCow, 3, 3);
		context.assertTrue(MobDifficulty.level(firstCow) == 2, "Midnight should be level 2");

		double startDistance = secondCow.distanceTo(zombie);
		waitFor(context, "the alarmed cow to move away from the threat", () -> secondCow.distanceTo(zombie) > startDistance + 1.0, 200,
				() -> {
					context.assertTrue(secondCow.distanceTo(zombie) > startDistance + 1.0,
							"The alarmed cow should move away from the threat");
					context.succeed();
				});
	}

	@GameTest(environment = HERD_ALARM_SOUNDS, skyAccess = true, maxTicks = 1800)
	public void herdAlarmAtLevelTwoRunsWithAlarmSoundsEnabled(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		ConfigTestLock.acquire(context, () -> {
			Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
			String original = null;
			try {
				original = Files.readString(file, StandardCharsets.UTF_8);
				setAlarmSoundsEnabled(context, file, true);
				Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
				Mob firstCow = context.spawnWithNoFreeWill(EntityTypes.COW, FIRST_COW_POS);
				buildWallAt(context, 3);
				Mob secondCow = context.spawnWithNoFreeWill(EntityTypes.COW, HERD_POS);
				spawnUnarmedPlayer(context, firstCow, 3, 3);
				context.assertTrue(MobDifficulty.level(firstCow) == 2, "Midnight should be level 2");

				double startDistance = secondCow.distanceTo(zombie);
				waitWhen(context, file, original, "the alarmed cow to move away from the threat",
						() -> secondCow.distanceTo(zombie) > startDistance + 0.5, () -> {
							context.assertTrue(secondCow.distanceTo(zombie) > startDistance + 0.5,
									"The herd alarm should still run with alarm sounds enabled and without an error");
						});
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

	@GameTest(environment = HERD_ALARM_LEVEL_ONE, skyAccess = true, maxTicks = 1800)
	public void animalStartingToFleeAtLevelOneDoesNotAlarmItsHerdMates(GameTestHelper context) {
		setClock(context, NOON_OF_DAY);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
		Mob firstCow = context.spawnWithNoFreeWill(EntityTypes.COW, FIRST_COW_POS);
		buildWallAt(context, 3);
		Mob secondCow = context.spawnWithNoFreeWill(EntityTypes.COW, HERD_POS);
		spawnUnarmedPlayer(context, firstCow, 3, 3);
		context.assertTrue(MobDifficulty.level(firstCow) == 1, "Noon of the first day should be level 1");

		double firstStartDistance = firstCow.distanceTo(zombie);
		double secondStartX = secondCow.getX();
		double secondStartZ = secondCow.getZ();
		GameTestWait.waitFor(context, "the cow that sees the zombie to flee at level 1", () -> {
			double secondMove = Math.hypot(secondCow.getX() - secondStartX, secondCow.getZ() - secondStartZ);
			context.assertTrue(secondMove < 0.5,
					"A level 1 flee start must not alarm the herd. The second cow moved from (" + secondStartX + ", "
							+ secondStartZ + ") to (" + secondCow.getX() + ", " + secondCow.getZ() + ")");
			return firstCow.distanceTo(zombie) > firstStartDistance + 0.5;
		}, 400, () -> {
			context.assertTrue(firstCow.distanceTo(zombie) > firstStartDistance + 0.5,
					"The cow that sees the zombie should be fleeing at level 1. Distance from "
							+ firstStartDistance + " to " + firstCow.distanceTo(zombie));
			context.assertTrue(Math.hypot(secondCow.getX() - secondStartX, secondCow.getZ() - secondStartZ) < 0.5,
					"A level 1 flee start must not alarm the herd. The second cow moved from (" + secondStartX + ", "
							+ secondStartZ + ") to (" + secondCow.getX() + ", " + secondCow.getZ() + ")");
			context.succeed();
		});
	}

	@GameTest(environment = HERD_ALARM_PIG, skyAccess = true, maxTicks = 1800)
	public void pigNearAFleeingCowDoesNotMove(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
		Mob firstCow = context.spawnWithNoFreeWill(EntityTypes.COW, FIRST_COW_POS);
		buildWallAt(context, 3);
		Mob pig = context.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(4, 0, 3));
		spawnUnarmedPlayer(context, firstCow, 3, 3);
		context.assertTrue(MobDifficulty.level(firstCow) == 2, "Midnight should be level 2");

		double firstCowStartZ = firstCow.getZ();
		double pigStartX = pig.getX();
		double pigStartZ = pig.getZ();
		GameTestWait.waitFor(context, "the cow that sees the zombie to flee", () -> {
			double pigMove = Math.hypot(pig.getX() - pigStartX, pig.getZ() - pigStartZ);
			context.assertTrue(pigMove < 0.5,
					"A pig is not of the cow's type and must not be alarmed. Moved from (" + pigStartX + ", " + pigStartZ
							+ ") to (" + pig.getX() + ", " + pig.getZ() + ")");
			return firstCow.getZ() > firstCowStartZ + 0.5;
		}, 400, () -> {
			context.assertTrue(firstCow.getZ() > firstCowStartZ + 0.5,
					"The cow that sees the zombie should be fleeing. Moved from z=" + firstCowStartZ + " to z=" + firstCow.getZ());
			context.assertTrue(Math.hypot(pig.getX() - pigStartX, pig.getZ() - pigStartZ) < 0.5,
					"A pig is not of the cow's type and must not be alarmed. Moved from (" + pigStartX + ", " + pigStartZ
							+ ") to (" + pig.getX() + ", " + pig.getZ() + ")");
			context.succeed();
		});
	}

	@GameTest(environment = HERD_RADIUS, skyAccess = true, maxTicks = 1800)
	public void animalOutsideTheAlarmRadiusDoesNotMove(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		withHerdAlarmRadius(context, 3, (file, original) -> {
			Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
			Mob firstCow = context.spawnWithNoFreeWill(EntityTypes.COW, FIRST_COW_POS);
			buildWallAt(context, 3);
			Mob nearCow = context.spawnWithNoFreeWill(EntityTypes.COW, HERD_POS);
			buildWallAt(context, 5);
			Mob farCow = context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(6, 0, 6));
			spawnUnarmedPlayer(context, firstCow, 3, 3);
			context.assertTrue(MobDifficulty.level(firstCow) == 2, "Midnight should be level 2");
			context.assertTrue(firstCow.distanceToSqr(farCow) > 9.0, "The far cow should be outside the 3 block radius");
			context.assertTrue(firstCow.distanceToSqr(nearCow) <= 9.0, "The near cow should be inside the 3 block radius");

			double nearStart = nearCow.distanceTo(zombie);
			double farStartX = farCow.getX();
			double farStartZ = farCow.getZ();
			waitWhen(context, file, original, "the near cow inside the radius to move away", () -> {
				double farMove = Math.hypot(farCow.getX() - farStartX, farCow.getZ() - farStartZ);
				context.assertTrue(farMove < 0.5,
						"A cow outside the alarm radius with no line of sight to a herd-mate must not move. Moved from ("
								+ farStartX + ", " + farStartZ + ") to (" + farCow.getX() + ", " + farCow.getZ() + ")");
				return nearCow.distanceTo(zombie) - nearStart > 0.5;
			}, () -> {
				double nearMove = nearCow.distanceTo(zombie) - nearStart;
				double farMove = Math.hypot(farCow.getX() - farStartX, farCow.getZ() - farStartZ);
				context.assertTrue(nearMove > 0.5, "The cow inside the radius should be alarmed and move away");
				context.assertTrue(farMove < 0.5, "A cow outside the alarm radius with no line of sight to a herd-mate "
						+ "must not move. Moved from (" + farStartX + ", " + farStartZ + ") to (" + farCow.getX() + ", "
						+ farCow.getZ() + ")");
			});
		});
	}

	@GameTest(environment = HERD_CHAIN, skyAccess = true, maxTicks = 1800)
	public void alarmChainsToAVisibleCowBeyondTheFirstRadius(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		withHerdAlarmRadius(context, 3, (file, original) -> {
			Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
			Mob firstCow = context.spawnWithNoFreeWill(EntityTypes.COW, FIRST_COW_POS);
			buildWallAt(context, 3);
			Mob secondCow = context.spawnWithNoFreeWill(EntityTypes.COW, HERD_POS);
			Mob thirdCow = context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(6, 0, 2));
			spawnUnarmedPlayer(context, firstCow, 3, 3);
			context.assertTrue(MobDifficulty.level(firstCow) == 2, "Midnight should be level 2");
			context.assertTrue(firstCow.distanceToSqr(secondCow) <= 9.0, "The second cow should be inside the radius");
			context.assertTrue(secondCow.distanceToSqr(thirdCow) <= 144.0,
					"The third cow should be inside the second cow's hop distance");
			context.assertTrue(firstCow.distanceToSqr(thirdCow) > 9.0,
					"The third cow should be outside the first cow's radius");

			double firstStart = firstCow.distanceTo(zombie);
			double secondStart = secondCow.distanceTo(zombie);
			double thirdStart = thirdCow.distanceTo(zombie);
			waitWhen(context, file, original, "the chain to alarm the third cow",
					() -> firstCow.distanceTo(zombie) - firstStart > 0.5
							&& secondCow.distanceTo(zombie) - secondStart > 0.5
							&& thirdCow.distanceTo(zombie) - thirdStart > 0.5, () -> {
								double firstMove = firstCow.distanceTo(zombie) - firstStart;
								double secondMove = secondCow.distanceTo(zombie) - secondStart;
								double thirdMove = thirdCow.distanceTo(zombie) - thirdStart;
								context.assertTrue(firstMove > 0.5, "The cow that sees the zombie should move away from it");
								context.assertTrue(secondMove > 0.5, "The alarmed cow should move away from the threat");
								context.assertTrue(thirdMove > 0.5,
										"The third cow should be alarmed along the line-of-sight chain and move away. Move: "
												+ thirdMove);
							});
		});
	}

	@GameTest(environment = HERD_CHAIN_WALL, skyAccess = true, maxTicks = 1800)
	public void alarmDoesNotCrossAWallBetweenHerdMates(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		withHerdAlarmRadius(context, 3, (file, original) -> {
			Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
			Mob firstCow = context.spawnWithNoFreeWill(EntityTypes.COW, FIRST_COW_POS);
			buildWallAt(context, 3);
			Mob secondCow = context.spawnWithNoFreeWill(EntityTypes.COW, HERD_POS);
			buildWallAt(context, 5);
			Mob thirdCow = context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(6, 0, 2));
			spawnUnarmedPlayer(context, firstCow, 3, 3);
			context.assertTrue(MobDifficulty.level(firstCow) == 2, "Midnight should be level 2");
			context.assertTrue(firstCow.distanceToSqr(thirdCow) > 9.0,
					"The third cow should be outside the first cow's radius");

			double secondStart = secondCow.distanceTo(zombie);
			double thirdStartX = thirdCow.getX();
			double thirdStartZ = thirdCow.getZ();
			waitWhen(context, file, original, "the second cow to be alarmed by the first ring", () -> {
				double thirdMove = Math.hypot(thirdCow.getX() - thirdStartX, thirdCow.getZ() - thirdStartZ);
				context.assertTrue(thirdMove < 0.5,
						"The wall must block the chain, so the third cow must stay put. Moved from (" + thirdStartX + ", "
								+ thirdStartZ + ") to (" + thirdCow.getX() + ", " + thirdCow.getZ() + ")");
				return secondCow.distanceTo(zombie) - secondStart > 0.5;
			}, () -> {
				double secondMove = secondCow.distanceTo(zombie) - secondStart;
				double thirdMove = Math.hypot(thirdCow.getX() - thirdStartX, thirdCow.getZ() - thirdStartZ);
				context.assertTrue(secondMove > 0.5, "The second cow should be alarmed by the first ring");
				context.assertTrue(thirdMove < 0.5,
						"The wall must block the chain, so the third cow must stay put. Moved from (" + thirdStartX + ", "
								+ thirdStartZ + ") to (" + thirdCow.getX() + ", " + thirdCow.getZ() + ")");
			});
		});
	}

	@GameTest(environment = HERD_CHAIN_FIVE, skyAccess = true, maxTicks = 1800)
	public void alarmChainsAlongFiveCowsInALine(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		withHerdAlarmRadius(context, 2, (file, original) -> {
			Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
			Mob firstCow = context.spawnWithNoFreeWill(EntityTypes.COW, FIRST_COW_POS);
			buildWallAt(context, 3);
			List<Mob> herd = new ArrayList<>();
			herd.add(context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(4, 0, 2)));
			herd.add(context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(4, 0, 4)));
			herd.add(context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(4, 0, 6)));
			herd.add(context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(5, 0, 6)));
			spawnUnarmedPlayer(context, firstCow, 3, 3);
			context.assertTrue(MobDifficulty.level(firstCow) == 2, "Midnight should be level 2");
			context.assertTrue(firstCow.distanceToSqr(herd.get(0)) <= 4.0,
					"The first herd-mate should be inside the first radius");
			context.assertTrue(firstCow.distanceToSqr(herd.get(1)) > 4.0,
					"The later cows should be beyond the first radius");

			List<Double> startDistances = new ArrayList<>();
			startDistances.add((double) firstCow.distanceTo(zombie));
			for (Mob cow : herd) {
				startDistances.add((double) cow.distanceTo(zombie));
			}
			waitWhen(context, file, original, "the chain to reach the last cow", () -> {
				if (firstCow.distanceTo(zombie) - startDistances.get(0) <= 0.5) {
					return false;
				}
				for (int i = 0; i < herd.size(); i++) {
					if (herd.get(i).distanceTo(zombie) - startDistances.get(i + 1) <= 0.5) {
						return false;
					}
				}
				return true;
			}, () -> {
				context.assertTrue(firstCow.distanceTo(zombie) - startDistances.get(0) > 0.5,
						"The cow that sees the zombie should move away from it");
				for (int i = 0; i < herd.size(); i++) {
					Mob cow = herd.get(i);
					double move = cow.distanceTo(zombie) - startDistances.get(i + 1);
					context.assertTrue(move > 0.5, "Cow " + (i + 2) + " should be reached by the chain and move away. Move: "
							+ move);
				}
			});
		});
	}

	/** Runs a test body while the herd alarm radius is changed, restoring the file and lock afterwards. */
	private static void withHerdAlarmRadius(GameTestHelper context, int radius, ConfigBody body) {
		ConfigTestLock.acquire(context, () -> {
			Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
			String original = null;
			try {
				original = Files.readString(file, StandardCharsets.UTF_8);
				setHerdAlarmRadius(context, file, radius);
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

	private static void waitWhen(GameTestHelper context, Path file, String original, String what,
			Supplier<Boolean> condition, Runnable assertions) {
		AtomicBoolean restored = new AtomicBoolean();
		Runnable finish = () -> {
			if (restored.compareAndSet(false, true)) {
				try {
					restoreConfig(context, file, original);
				} finally {
					ConfigTestLock.release();
				}
			}
		};
		GameTestWait.waitFor(context, what, condition, 400, () -> {
			try {
				assertions.run();
				context.succeed();
			} finally {
				finish.run();
			}
		}, () -> {
			finish.run();
			context.assertTrue(false, "The game did not settle in time: waited for " + what);
		}, finish);
	}

	@FunctionalInterface
	private interface ConfigBody {
		void run(Path file, String original) throws Exception;
	}

	/** A stone wall across the whole test structure at the given x, three blocks high. */
	private static void buildWallAt(GameTestHelper context, int x) {
		for (int z = 0; z < 8; z++) {
			for (int y = 0; y <= 2; y++) {
				context.setBlock(new BlockPos(x, y, z), Blocks.STONE);
			}
		}
	}

	private static ServerPlayer spawnUnarmedPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		ServerPlayer player = context.makeMockServerPlayerInLevel();
		player.teleportTo(near.getX() + dx, near.getY(), near.getZ() + dz);
		return player;
	}

	private static void setClock(GameTestHelper context, long clockTicks) {
		ServerLevel level = context.getLevel();
		level.getServer().clockManager().setTotalTicks(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD), clockTicks);
		level.environmentAttributes().invalidateTickCache();
		level.updateSkyBrightness();
		context.assertTrue(level.getOverworldClockTime() == clockTicks, "The clock should be at " + clockTicks + ", not "
				+ level.getOverworldClockTime());
	}

	private static void setAlarmSoundsEnabled(GameTestHelper context, Path file, boolean enabled) throws IOException {
		JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
		root.getAsJsonObject("alarmSounds").addProperty("enabled", enabled);
		Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
		reloadConfig(context);
	}

	private static void setHerdAlarmRadius(GameTestHelper context, Path file, int radius) throws IOException {
		JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
		root.getAsJsonObject("herdAlarm").addProperty("herdAlarmRadius", radius);
		Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
		reloadConfig(context);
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

	private static void waitFor(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks, Runnable then) {
		context.runAfterDelay(1, () -> {
			if (condition.get()) {
				then.run();
			} else if (maxTicks <= 1) {
				context.assertTrue(false, "The game did not settle in time: waited for " + what);
			} else {
				waitFor(context, what, condition, maxTicks - 1, then);
			}
		});
	}
}
