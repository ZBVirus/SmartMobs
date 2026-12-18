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
import net.minecraft.world.level.GameType;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;

/**
 * Strength in numbers on a real server. Each test sets its own clock and pressure level and
 * has its own test environment. The monsters are spawned without free will and with the
 * target selector cleared so vanilla goals do not set a target or move them behind the
 * mechanic's back. The players are survival mock players, because the mock player of
 * {@link GameTestHelper#makeMockServerPlayerInLevel()} reports creative mode and creative
 * players do not count. The tests that need the monster to walk to a point inside the small
 * test structure shorten {@code numbersBackoffDistance} through the config and restore it
 * when they finish.
 */
public class NumbersGameTest {
	private static final String LEVEL_TWO = "smartmobs-gametest:numbers_level_two";
	private static final String LEVEL_ONE = "smartmobs-gametest:numbers_level_one";
	private static final String PACK = "smartmobs-gametest:numbers_pack_level_two";
	private static final String OTHER_LEVEL_TWO = "smartmobs-gametest:numbers_other_type_level_two";
	private static final String OTHER_LEVEL_FOUR = "smartmobs-gametest:numbers_other_type_level_four";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final long MIDNIGHT_OF_DAY_24 = 24 * MobDifficulty.TICKS_PER_DAY + MIDNIGHT_OF_DAY;
	private static final BlockPos MOB_POS = new BlockPos(4, 0, 4);

	@GameTest(environment = LEVEL_TWO, skyAccess = true, maxTicks = 300)
	public void loneMonsterBacksAwayFromThreePlayersAtLevelTwo(GameTestHelper context) {
		withNumbersConfig(context, Map.of("numbersBackoffDistance", 4), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE, MOB_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(zombie));
			spawnSurvivalPlayer(context, zombie, 2, 0);
			spawnSurvivalPlayer(context, zombie, 2, 1);
			spawnSurvivalPlayer(context, zombie, 2, -1);
			double startX = zombie.getX();

			waitFor(context, done, "the lone monster to back off", () -> NumbersManager.isBackingOff(zombie), 80, () -> {
				context.assertTrue(NumbersManager.backoffLevel(zombie) == 2,
						"The backoff should keep the level it started with");
				context.assertTrue(zombie.getTarget() == null, "Starting a backoff should clear the target");
				waitFor(context, done, "the monster to move away from the three players",
						() -> zombie.getX() < startX - 0.8, 100, () -> {
							context.assertTrue(zombie.getX() < startX - 0.8,
									"The lone monster should move away from the players. Moved from x=" + startX + " to x="
											+ zombie.getX());
							context.assertTrue(zombie.getTarget() == null,
									"The target must stay cleared while backing off");
							done.run();
							context.succeed();
						});
			});
		});
	}

	@GameTest(environment = LEVEL_ONE, skyAccess = true, maxTicks = 200)
	public void levelOneMonsterDoesNotBackOff(GameTestHelper context) {
		setClock(context, NOON_OF_DAY);
		Mob spider = spawnMonster(context, EntityTypes.SPIDER, MOB_POS);
		context.assertTrue(MobDifficulty.level(spider) == 1, "Noon of the first day should be level 1, not "
				+ MobDifficulty.level(spider));
		spawnSurvivalPlayer(context, spider, 2, 0);
		spawnSurvivalPlayer(context, spider, 2, 1);
		spawnSurvivalPlayer(context, spider, 2, -1);
		double startX = spider.getX();

		context.runAfterDelay(80, () -> {
			context.assertFalse(NumbersManager.isBackingOff(spider), "At level 1 a monster must not back off");
			context.assertTrue(spider.getX() > startX - 0.5,
					"At level 1 the monster must not move away. Moved from x=" + startX + " to x=" + spider.getX());
			context.succeed();
		});
	}

	@GameTest(environment = PACK, skyAccess = true, maxTicks = 200)
	public void packOfThreeMonstersStandsItsGroundAgainstFourPlayers(GameTestHelper context) {
		withNumbersConfig(context, Map.of("numbersBackoffDistance", 4), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob first = spawnMonster(context, EntityTypes.ZOMBIE, new BlockPos(3, 0, 3));
			Mob second = spawnMonster(context, EntityTypes.ZOMBIE, new BlockPos(4, 0, 4));
			Mob third = spawnMonster(context, EntityTypes.ZOMBIE, new BlockPos(5, 0, 3));
			context.assertTrue(MobDifficulty.level(first) == 2, "Midnight of the first day should be level 2");
			spawnSurvivalPlayer(context, first, 0, -2);
			spawnSurvivalPlayer(context, first, -1, -2);
			spawnSurvivalPlayer(context, first, 1, -2);
			spawnSurvivalPlayer(context, first, 0, -3);
			double firstX = first.getX();
			double firstZ = first.getZ();
			double secondX = second.getX();
			double secondZ = second.getZ();
			double thirdX = third.getX();
			double thirdZ = third.getZ();

			context.runAfterDelay(30, () -> {
				try {
					context.assertFalse(NumbersManager.isBackingOff(first),
							"A pack of three monsters facing four players should stand its ground");
					context.assertFalse(NumbersManager.isBackingOff(second),
							"A pack of three monsters facing four players should stand its ground");
					context.assertFalse(NumbersManager.isBackingOff(third),
							"A pack of three monsters facing four players should stand its ground");
					context.assertTrue(Math.hypot(first.getX() - firstX, first.getZ() - firstZ) < 0.5,
							"The pack must not move away");
					context.assertTrue(Math.hypot(second.getX() - secondX, second.getZ() - secondZ) < 0.5,
							"The pack must not move away");
					context.assertTrue(Math.hypot(third.getX() - thirdX, third.getZ() - thirdZ) < 0.5,
							"The pack must not move away");
					done.run();
					context.succeed();
				} catch (Throwable t) {
					done.run();
					throw t;
				}
			});
		});
	}

	@GameTest(environment = OTHER_LEVEL_TWO, skyAccess = true, maxTicks = 300)
	public void anotherMonsterTypeIsNotCountedAsAnAllyAtLevelTwo(GameTestHelper context) {
		withNumbersConfig(context, Map.of("numbersBackoffDistance", 4), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE, MOB_POS);
			Mob firstSkeleton = spawnMonster(context, EntityTypes.SKELETON, new BlockPos(4, 0, 3));
			Mob secondSkeleton = spawnMonster(context, EntityTypes.SKELETON, new BlockPos(4, 0, 5));
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2");
			spawnSurvivalPlayer(context, zombie, 2, 0);
			spawnSurvivalPlayer(context, zombie, 2, 1);
			spawnSurvivalPlayer(context, zombie, 2, -1);
			double startX = zombie.getX();

			waitFor(context, done, "the zombie to back off from the three players", () -> NumbersManager.isBackingOff(zombie),
					80, () -> {
						context.assertFalse(NumbersManager.isBackingOff(firstSkeleton),
								"The skeletons are allies of each other and stand against the three players");
						context.assertFalse(NumbersManager.isBackingOff(secondSkeleton),
								"The skeletons are allies of each other and stand against the three players");
						waitFor(context, done, "the zombie to move away from the three players",
								() -> zombie.getX() < startX - 0.8, 100, () -> {
									context.assertTrue(zombie.getX() < startX - 0.8,
											"At level 2 the skeletons do not count as the zombie's allies, so it backs off. Moved from x="
													+ startX + " to x=" + zombie.getX());
									done.run();
									context.succeed();
								});
					});
		});
	}

	@GameTest(environment = OTHER_LEVEL_FOUR, skyAccess = true, maxTicks = 200)
	public void anotherMonsterTypeCountsAsAnAllyAtLevelFour(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY_24);
		Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE, MOB_POS);
		Mob firstSkeleton = spawnMonster(context, EntityTypes.SKELETON, new BlockPos(4, 0, 3));
		Mob secondSkeleton = spawnMonster(context, EntityTypes.SKELETON, new BlockPos(4, 0, 5));
		context.assertTrue(MobDifficulty.level(zombie) == 4, "Midnight of day 24 should be level 4, not "
				+ MobDifficulty.level(zombie));
		spawnSurvivalPlayer(context, zombie, 2, 0);
		spawnSurvivalPlayer(context, zombie, 2, 1);
		spawnSurvivalPlayer(context, zombie, 2, -1);
		double startX = zombie.getX();

		context.runAfterDelay(80, () -> {
			context.assertFalse(NumbersManager.isBackingOff(zombie),
					"At level 4 the skeletons count as allies, so the zombie stands against three players");
			context.assertFalse(NumbersManager.isBackingOff(firstSkeleton),
					"At level 4 the other monsters count as allies, so the skeletons stand");
			context.assertFalse(NumbersManager.isBackingOff(secondSkeleton),
					"At level 4 the other monsters count as allies, so the skeletons stand");
			context.assertTrue(zombie.getX() > startX - 0.5,
					"The zombie must not move away when it stands its ground. Moved from x=" + startX + " to x="
							+ zombie.getX());
			context.succeed();
		});
	}

	@GameTest(environment = "smartmobs-gametest:numbers_chance_zero", skyAccess = true, maxTicks = 360)
	public void backOffChanceZeroNeverStartsABackoffAndRetryRollsAgainAfterTheWindow(GameTestHelper context) {
		withNumbersConfig(context, Map.of("backOffChance", 0.0, "numbersBackoffDistance", 4), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE, MOB_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(zombie));
			ServerPlayer first = spawnSurvivalPlayer(context, zombie, 2, 0);
			ServerPlayer second = spawnSurvivalPlayer(context, zombie, 2, 1);
			ServerPlayer third = spawnSurvivalPlayer(context, zombie, 2, -1);
			double startX = zombie.getX();
			Runnable finish = () -> {
				zombie.discard();
				MinecraftServer server = context.getLevel().getServer();
				for (ServerPlayer spawned : List.of(first, second, third)) {
					server.getPlayerList().remove(spawned);
				}
				done.run();
			};

			context.runAfterDelay(80, () -> {
				try {
					context.assertFalse(NumbersManager.isBackingOff(zombie),
							"With numbers.backOffChance 0 a monster must not back off");
					context.assertTrue(Math.abs(zombie.getX() - startX) < 0.6,
							"With numbers.backOffChance 0 a monster must not move away. Moved from x=" + startX
									+ " to x=" + zombie.getX());

					GameTestConfig.apply(context, Map.of("numbers", Map.of("backOffChance", 1.0)));
					waitFor(context, finish, "the monster to back off once the chance is restored",
							() -> NumbersManager.isBackingOff(zombie), 100, () -> {
								context.assertTrue(NumbersManager.backoffLevel(zombie) == 2,
										"The retried backoff should keep the level it started with");
								finish.run();
								context.succeed();
							});
				} catch (Throwable t) {
					finish.run();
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
		// The no-free-will spawn removes the migration goals but not the target selector;
		// clear it too so vanilla does not set a target behind the mechanic.
		try {
			var field = Mob.class.getDeclaredField("targetSelector");
			field.setAccessible(true);
			((net.minecraft.world.entity.ai.goal.GoalSelector) field.get(mob)).removeAllGoals(goal -> true);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
		return mob;
	}

	private static ServerPlayer spawnSurvivalPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "numbers-test-player");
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
