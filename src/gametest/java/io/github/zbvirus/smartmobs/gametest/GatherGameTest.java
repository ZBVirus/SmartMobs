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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.SwellGoal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.numbers.GatherTuning;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;

/**
 * Strength-in-numbers gathering on a real server. Each test sets its own clock and level
 * and changes {@code numbers} options through the shared config test lock. Melee monsters
 * are spawned without free will with the target selector cleared, so only the mod and the
 * test's own movement move them. The players are survival mock players. A stone floor is
 * placed so the hold step back can use real navigation.
 */
public class GatherGameTest extends IsolatedGameTest {
	private static final String GROUP_LEVEL_TWO = "smartmobs-gametest:gather_group_level_two";
	private static final String LONE_LEVEL_TWO = "smartmobs-gametest:gather_lone_level_two";
	private static final String CREEPER_LEVEL_TWO = "smartmobs-gametest:gather_creeper_level_two";
	private static final String LEVEL_ONE = "smartmobs-gametest:gather_level_one";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final BlockPos MOB_POS = new BlockPos(4, 0, 4);

	@GameTest(environment = GROUP_LEVEL_TWO, skyAccess = true, maxTicks = 420)
	public void nearestZombieHoldsForTheSecondAndBothAttackOnArrival(GameTestHelper context) {
		withNumbersConfig(context, Map.of("numbersGatherWaitTicks", 220, "numbersGatherWaitTicksHigh", 220), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob first = spawnMonster(context, EntityTypes.ZOMBIE, MOB_POS);
			Mob second = spawnMonster(context, EntityTypes.ZOMBIE, MOB_POS);
			context.assertTrue(MobDifficulty.level(first) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(first));
			ServerPlayer player = spawnSurvivalPlayer(context, first, 2, 0);
			double px = player.getX();
			double py = player.getY();
			double pz = player.getZ();
			buildFloor(context, px, py, pz);
			first.teleportTo(px - 4.0, py, pz);
			second.teleportTo(px, py, pz + 10.0);
			first.setTarget(player);
			second.setTarget(player);
			context.assertTrue(first.getTarget() == player, "The first zombie target should be the mock player");
			context.assertTrue(second.getTarget() == player, "The second zombie target should be the mock player");

			waitFor(context, done, "the nearest zombie to wait for its ally", () -> NumbersManager.isWaiting(first), 100,
					() -> {
						context.assertTrue(NumbersManager.waitingLevel(first) == 2,
								"The wait should keep the level it started with");
						context.assertTrue(first.getTarget() == null, "Starting a wait should clear the target");
						context.assertFalse(NumbersManager.isWaiting(second),
								"The approaching zombie is not at the player yet and should not wait");
						context.assertTrue(second.getTarget() == player,
								"The approaching zombie should keep its target while it comes");
						waitFor(context, done, "the waiting zombie to step back to the hold distance", () -> {
							double distance = horizontalDistance(first, player);
							return NumbersManager.isWaiting(first) && distance >= 5.0 && distance <= 7.5;
						}, 120, () -> {
							double heldDistance = horizontalDistance(first, player);
							context.assertTrue(heldDistance >= 5.0 && heldDistance <= 7.5,
									"The waiting zombie should hold about 6 blocks from the player, at " + heldDistance);
							context.assertTrue(first.getTarget() == null, "The target must stay cleared while waiting");
							approach(context, done, second, player, 5.2, 120, () -> {
								waitFor(context, done, "both zombies to have the target again after the second arrives",
										() -> first.getTarget() == player && second.getTarget() == player
												&& !NumbersManager.isWaiting(first)
												&& !NumbersManager.isWaiting(second),
										100, () -> {
											context.assertTrue(first.getTarget() == player,
													"The first zombie should get its target back once the group is ready");
											context.assertTrue(second.getTarget() == player,
													"The second zombie should keep its target on arrival");
											done.run();
											context.succeed();
										});
							});
						}, () -> {
							done.run();
							context.assertTrue(false, "The waiting zombie did not step back to the hold distance: wait="
									+ NumbersManager.isWaiting(first) + " level=" + NumbersManager.waitingLevel(first)
									+ " dist=" + horizontalDistance(first, player) + " target=" + first.getTarget()
									+ " secondWait=" + NumbersManager.isWaiting(second) + " secondDist="
									+ horizontalDistance(second, player));
						});
					}, () -> {
						done.run();
						GatherTuning tuning = GatherTuning.from(ConfigManager.config());
						context.assertTrue(false, "The nearest zombie did not wait: wait="
								+ NumbersManager.isWaiting(first) + " level=" + MobDifficulty.level(first) + " dist="
								+ horizontalDistance(first, player) + " target=" + first.getTarget() + " secondWait="
								+ NumbersManager.isWaiting(second) + " secondDist="
								+ horizontalDistance(second, player) + " secondTarget=" + second.getTarget()
								+ " lastEnd=" + NumbersManager.lastGatherEnd(first) + " gatherEnabled="
								+ tuning.enabled() + " levels=" + tuning.levels() + " radius=" + tuning.radius()
								+ " hold=" + tuning.holdDistance());
					});
		});
	}

	@GameTest(environment = LONE_LEVEL_TWO, skyAccess = true, maxTicks = 240)
	public void loneMonsterWithNoOtherAllyAttacksAtOnce(GameTestHelper context) {
		withNumbersConfig(context, Map.of(), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE, MOB_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(zombie));
			ServerPlayer player = spawnSurvivalPlayer(context, zombie, 2, 0);
			double px = player.getX();
			double py = player.getY();
			double pz = player.getZ();
			buildFloor(context, px, py, pz);
			zombie.teleportTo(px - 3.0, py, pz);
			zombie.setTarget(player);

			context.runAfterDelay(70, () -> {
				try {
					context.assertFalse(NumbersManager.isWaiting(zombie),
							"A lone monster with no other ally near the player must never wait");
					context.assertTrue(zombie.getTarget() == player,
							"A lone monster should keep attacking the player at once");
					context.assertTrue(horizontalDistance(zombie, player) < 5.0,
							"A lone monster must not step back to wait. Distance: " + horizontalDistance(zombie, player));
					done.run();
					context.succeed();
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
		});
	}

	@GameTest(environment = CREEPER_LEVEL_TWO, skyAccess = true, maxTicks = 420)
	public void creeperWaitsOutsideSixBlocksWithoutSwellingWhileZombieComes(GameTestHelper context) {
		withNumbersConfig(context, Map.of("numbersGatherWaitTicks", 220, "numbersGatherWaitTicksHigh", 220), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Creeper creeper = spawnCreeper(context, MOB_POS);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE, MOB_POS);
			context.assertTrue(MobDifficulty.level(creeper) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(creeper));
			ServerPlayer player = spawnSurvivalPlayer(context, creeper, 2, 0);
			double px = player.getX();
			double py = player.getY();
			double pz = player.getZ();
			buildFloor(context, px, py, pz);
			creeper.teleportTo(px - 4.0, py, pz);
			zombie.teleportTo(px, py, pz + 10.0);
			creeper.setTarget(player);
			zombie.setTarget(player);
			context.assertTrue(creeper.getTarget() == player, "The creeper target should be the mock player");
			context.assertTrue(zombie.getTarget() == player, "The zombie target should be the mock player");

			waitFor(context, done, "the creeper to wait for the zombie", () -> NumbersManager.isWaiting(creeper), 100,
					() -> {
						context.assertTrue(NumbersManager.waitingLevel(creeper) == 2,
								"The wait should keep the level it started with");
						context.assertTrue(creeper.getTarget() == null, "Starting a wait should clear the creeper target");
						context.assertFalse(NumbersManager.isWaiting(zombie),
								"The approaching zombie should not wait yet");
						context.assertTrue(zombie.getTarget() == player,
								"The approaching zombie should keep its target while it comes");
						waitFor(context, done, "the creeper to step back outside six blocks", () -> {
							double distance = horizontalDistance(creeper, player);
							return NumbersManager.isWaiting(creeper) && distance >= 5.0 && distance <= 7.5;
						}, 120, () -> {
							double heldDistance = horizontalDistance(creeper, player);
							context.assertTrue(heldDistance >= 5.0 && heldDistance <= 7.5,
									"The waiting creeper should hold about 6 blocks from the player, at " + heldDistance);
							context.assertTrue(creeper.getTarget() == null,
									"The creeper target must stay cleared while waiting");
							context.assertTrue(creeper.getSwellDir() <= 0,
									"A waiting creeper must not start swelling. Swell dir: " + creeper.getSwellDir());
							context.assertTrue(creeper.getSwelling(0.0f) < 0.05f,
									"A waiting creeper must not have swelled. Swelling: " + creeper.getSwelling(0.0f));
							done.run();
							context.succeed();
						}, () -> {
							done.run();
							context.assertTrue(false, "The waiting creeper did not step back outside six blocks: wait="
									+ NumbersManager.isWaiting(creeper) + " level="
									+ NumbersManager.waitingLevel(creeper) + " dist="
									+ horizontalDistance(creeper, player) + " target=" + creeper.getTarget()
									+ " lastEnd=" + NumbersManager.lastGatherEnd(creeper) + " alive="
									+ creeper.isAlive() + " swell=" + creeper.getSwellDir() + " playerHealth="
									+ player.getHealth());
						});
					}, () -> {
						done.run();
						context.assertTrue(false, "The creeper did not wait for the zombie: wait="
								+ NumbersManager.isWaiting(creeper) + " level=" + MobDifficulty.level(creeper)
								+ " target=" + creeper.getTarget() + " dist="
								+ horizontalDistance(creeper, player) + " zombieWait="
								+ NumbersManager.isWaiting(zombie) + " zombieTarget=" + zombie.getTarget()
								+ " lastEnd=" + NumbersManager.lastGatherEnd(creeper) + " alive=" + creeper.isAlive()
								+ " swell=" + creeper.getSwellDir() + " playerHealth=" + player.getHealth());
					});
		});
	}

	@GameTest(environment = LEVEL_ONE, skyAccess = true, maxTicks = 240)
	public void atLevelOneNoMonsterWaits(GameTestHelper context) {
		withNumbersConfig(context, Map.of(), done -> {
			setClock(context, NOON_OF_DAY);
			Mob first = spawnMonster(context, EntityTypes.ZOMBIE, MOB_POS);
			Mob second = spawnMonster(context, EntityTypes.ZOMBIE, MOB_POS);
			context.assertTrue(MobDifficulty.level(first) == 1, "Noon of the first day should be level 1, not "
					+ MobDifficulty.level(first));
			ServerPlayer player = spawnSurvivalPlayer(context, first, 2, 0);
			double px = player.getX();
			double py = player.getY();
			double pz = player.getZ();
			buildFloor(context, px, py, pz);
			first.teleportTo(px - 4.0, py, pz);
			second.teleportTo(px, py, pz + 10.0);
			first.setTarget(player);
			second.setTarget(player);

			context.runAfterDelay(80, () -> {
				try {
					context.assertFalse(NumbersManager.isWaiting(first), "At level 1 no zombie may wait");
					context.assertFalse(NumbersManager.isWaiting(second), "At level 1 no zombie may wait");
					context.assertTrue(first.getTarget() == player, "At level 1 the first zombie keeps its target");
					context.assertTrue(second.getTarget() == player, "At level 1 the second zombie keeps its target");
					done.run();
					context.succeed();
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
		});
	}

	private static Mob spawnMonster(GameTestHelper context, EntityType<? extends Mob> type, BlockPos pos) {
		Mob mob = context.spawnWithNoFreeWill(type, pos);
		try {
			var field = Mob.class.getDeclaredField("targetSelector");
			field.setAccessible(true);
			((net.minecraft.world.entity.ai.goal.GoalSelector) field.get(mob)).removeAllGoals(goal -> true);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
		return mob;
	}

	/** Spawns a creeper with its vanilla swell goal but no target selector or movement goals. */
	private static Creeper spawnCreeper(GameTestHelper context, BlockPos pos) {
		Creeper creeper = context.spawnWithNoFreeWill(EntityTypes.CREEPER, pos);
		creeper.getGoalSelector().addGoal(2, new SwellGoal(creeper));
		try {
			var field = Mob.class.getDeclaredField("targetSelector");
			field.setAccessible(true);
			((net.minecraft.world.entity.ai.goal.GoalSelector) field.get(creeper)).removeAllGoals(goal -> true);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
		return creeper;
	}

	private static ServerPlayer spawnSurvivalPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "gather-test-player");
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

	/** Builds a clear stone platform around the player so the hold navigation has real ground. */
	private static void buildFloor(GameTestHelper context, double px, double py, double pz) {
		ServerLevel level = context.getLevel();
		int y = (int) Math.floor(py);
		int cx = (int) Math.floor(px);
		int cz = (int) Math.floor(pz);
		for (int x = cx - 12; x <= cx + 12; x++) {
			for (int z = cz - 12; z <= cz + 12; z++) {
				BlockPos below = new BlockPos(x, y - 1, z);
				level.getChunkAt(below);
				level.setBlockAndUpdate(below, Blocks.STONE.defaultBlockState());
				for (int clear = 0; clear <= 9; clear++) {
					level.setBlockAndUpdate(new BlockPos(x, y + clear, z), Blocks.AIR.defaultBlockState());
				}
			}
		}
	}

	/** Moves the test mob toward the player until it is inside the stop distance. */
	private static void approach(GameTestHelper context, Runnable done, Mob mob, ServerPlayer player,
			double stopDistance, int maxTicks, Runnable whenArrived) {
		context.runAfterDelay(1, () -> {
			try {
				double distance = horizontalDistance(mob, player);
				if (distance <= stopDistance) {
					whenArrived.run();
					return;
				}
				if (maxTicks <= 0) {
					done.run();
					context.assertTrue(false, "The approaching mob did not arrive in time. Distance: "
							+ horizontalDistance(mob, player) + " target=" + mob.getTarget());
					return;
				}
				double step = Math.min(0.35, distance - stopDistance + 0.1);
				double ux = (player.getX() - mob.getX()) / distance;
				double uz = (player.getZ() - mob.getZ()) / distance;
				mob.teleportTo(mob.getX() + ux * step, mob.getY(), mob.getZ() + uz * step);
				approach(context, done, mob, player, stopDistance, maxTicks - 1, whenArrived);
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

	private static double horizontalDistance(Mob a, ServerPlayer b) {
		return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
	}

	private interface Scenario {
		void run(Runnable done) throws Exception;
	}

	private static void withNumbersConfig(GameTestHelper context, Map<String, Object> options, Scenario scenario) {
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
				JsonObject numbers = root.getAsJsonObject("numbers");
				for (Map.Entry<String, Object> entry : options.entrySet()) {
					if (entry.getValue() instanceof Boolean bool) {
						numbers.addProperty(entry.getKey(), bool);
					} else {
						numbers.addProperty(entry.getKey(), (Number) entry.getValue());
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
