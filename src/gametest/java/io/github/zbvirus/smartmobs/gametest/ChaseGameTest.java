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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;

import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;

/**
 * The giving-up mechanic on a real server. Each test sets its own clock and pressure level
 * and has its own test environment. The giving-up limits are made small through the config
 * (for example a 1 second time limit) so the tests stay short; each test holds the config
 * lock while it changes the file and restores it when it finishes.
 */
public class ChaseGameTest extends IsolatedGameTest {
	private static final String TIME_LIMIT = "smartmobs-gametest:give_up_time_limit";
	private static final String NEW_HIT = "smartmobs-gametest:give_up_new_hit";
	private static final String DISTANCE_LIMIT = "smartmobs-gametest:give_up_distance";
	private static final String COOLDOWN = "smartmobs-gametest:give_up_cooldown";
	private static final String LEVEL_FOUR = "smartmobs-gametest:give_up_level_four";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final long MIDNIGHT_OF_DAY_24 = 24 * MobDifficulty.TICKS_PER_DAY + MIDNIGHT_OF_DAY;
	private static final BlockPos ZOMBIE_POS = new BlockPos(4, 0, 4);

	@GameTest(environment = TIME_LIMIT, skyAccess = true, maxTicks = 1800)
	public void monsterChasingAPlayerGivesUpAfterTheTimeLimitAtLevelOne(GameTestHelper context) {
		withGiveUpConfig(context, Map.of("giveUpSeconds", 1, "giveUpCheckTicks", 2, "giveUpCooldownTicks", 0), done -> {
			setClock(context, NOON_OF_DAY);
			Mob zombie = spawnMonster(context, EntityTypes.SPIDER);
			context.assertTrue(MobDifficulty.level(zombie) == 1, "Noon of the first day should be level 1");
			Player player = spawnPlayer(context, zombie, 2, 0);
			zombie.setTarget(player);

			waitFor(context, done, "the tracker to see the chase", () -> ChaseManager.chaseStartTime(zombie) > 0, 200, () -> {
				long start = ChaseManager.chaseStartTime(zombie);
				context.assertTrue(zombie.getTarget() == player, "The chase should still be running when first seen");
				waitFor(context, done, "the monster to give up after the 1 second limit", () -> zombie.getTarget() == null, 200,
						() -> {
							long elapsed = context.getLevel().getServer().overworld().getGameTime() - start;
							context.assertTrue(elapsed >= 20,
									"The chase should last at least the 1 second limit, not " + elapsed + " ticks");
							done.run();
							context.succeed();
						});
			});
		});
	}

	@GameTest(environment = NEW_HIT, skyAccess = true, maxTicks = 1800)
	public void aNewHitResetsTheChaseTimer(GameTestHelper context) {
		withGiveUpConfig(context, Map.of("giveUpSeconds", 1, "giveUpCheckTicks", 2, "giveUpCooldownTicks", 0), done -> {
			setClock(context, NOON_OF_DAY);
			Mob zombie = spawnMonster(context, EntityTypes.SPIDER);
			context.assertTrue(MobDifficulty.level(zombie) == 1, "Noon of the first day should be level 1");
			Player player = spawnPlayer(context, zombie, 2, 0);
			zombie.setTarget(player);

			waitFor(context, done, "the tracker to see the chase", () -> ChaseManager.chaseStartTime(zombie) > 0, 200, () -> {
				long firstStart = ChaseManager.chaseStartTime(zombie);
				waitFor(context, done, "half of the first time limit to pass",
						() -> context.getLevel().getServer().overworld().getGameTime() >= firstStart + 10, 200, () -> {
							context.assertTrue(hit(context, zombie, player), "The new hit should land");
							long secondStart = ChaseManager.chaseStartTime(zombie);
							context.assertTrue(secondStart > firstStart,
									"The new hit should restart the chase timer: before " + firstStart + ", after " + secondStart);
							context.assertTrue(zombie.getTarget() == player,
									"The mob should still be chasing the player after the new hit");

							waitFor(context, done, "the original limit to pass while the restarted timer is still running",
									() -> context.getLevel().getServer().overworld().getGameTime() >= firstStart + 26, 200, () -> {
										context.assertTrue(zombie.getTarget() == player,
												"The reset chase must still be running past the original 1 second limit");
										waitFor(context, done, "the restarted timer to end the chase",
												() -> zombie.getTarget() == null, 200, () -> {
													long elapsed = context.getLevel().getServer().overworld().getGameTime()
															- secondStart;
													context.assertTrue(elapsed >= 20,
															"The restarted chase should last at least its own 1 second limit, not "
																	+ elapsed + " ticks");
													done.run();
													context.succeed();
												});
									});
						});
			});
		});
	}

	@GameTest(environment = DISTANCE_LIMIT, skyAccess = true, maxTicks = 1800)
	public void monsterGivesUpWhenTheTargetRunsBeyondTheDistanceLimit(GameTestHelper context) {
		withGiveUpConfig(context, Map.of("giveUpSeconds", 30, "giveUpDistance", 8, "giveUpCheckTicks", 2,
				"giveUpCooldownTicks", 0), done -> {
			setClock(context, NOON_OF_DAY);
			Mob zombie = spawnMonster(context, EntityTypes.SPIDER);
			context.assertTrue(MobDifficulty.level(zombie) == 1, "Noon of the first day should be level 1");
			Player player = spawnPlayer(context, zombie, 2, 0);
			zombie.setTarget(player);

			waitFor(context, done, "the tracker to see the chase", () -> ChaseManager.chaseStartTime(zombie) > 0, 200, () -> {
				context.assertTrue(zombie.getTarget() == player, "The chase should be running within the distance limit");
				player.teleportTo(zombie.getX() + 10, zombie.getY(), zombie.getZ());
				waitFor(context, done, "the monster to give up when the target is 10 blocks from the start",
						() -> zombie.getTarget() == null, 200, () -> {
							context.assertTrue(zombie.getTarget() == null,
									"The 10 block run is beyond the 8 block distance limit, so the chase should end");
							done.run();
							context.succeed();
						});
			});
		});
	}

	@GameTest(environment = COOLDOWN, skyAccess = true, maxTicks = 1800)
	public void revengeDoesNotReacquireDuringTheGivingUpCooldown(GameTestHelper context) {
		withGiveUpConfig(context, Map.of("giveUpSeconds", 1, "giveUpDistance", 48, "giveUpCooldownTicks", 100,
				"giveUpCheckTicks", 2), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight should be level 2");
			Player player = spawnPlayer(context, zombie, 2, 0);
			context.assertTrue(hit(context, zombie, player), "The hit should land");
			context.assertTrue(zombie.getTarget() == player, "Revenge should target the visible attacker at level 2");

			waitFor(context, done, "the monster to give up after the 1 second limit", () -> zombie.getTarget() == null, 200,
					() -> {
						long giveUpUntil = ChaseManager.giveUpUntil(zombie);
						long now = context.getLevel().getServer().overworld().getGameTime();
						context.assertTrue(giveUpUntil > now, "Giving up should start the cooldown");
						context.assertTrue(now >= giveUpUntil - 100, "The cooldown should start when the monster gives up");

						waitFor(context, done, "the cooldown to be nearly over",
								() -> context.getLevel().getServer().overworld().getGameTime() >= giveUpUntil - 20, 200, () -> {
									context.assertTrue(zombie.getTarget() == null,
											"Revenge must not re-acquire the attacker during the cooldown");
									waitFor(context, done, "revenge to re-acquire after the cooldown",
											() -> zombie.getTarget() == player, 200, () -> {
												context.assertTrue(
														context.getLevel().getServer().overworld().getGameTime() >= giveUpUntil,
														"The attacker should not be re-acquired before the cooldown ends");
												done.run();
												context.succeed();
											});
								});
					});
		});
	}

	@GameTest(environment = LEVEL_FOUR, skyAccess = true, maxTicks = 1800)
	public void levelFourUsesTheLongerTimeLimit(GameTestHelper context) {
		withGiveUpConfig(context, Map.of("giveUpSeconds", 1, "giveUpSecondsHigh", 1, "giveUpSecondsMax", 3,
				"giveUpDistance", 48, "giveUpDistanceHigh", 96, "giveUpDistanceMax", 192, "giveUpCheckTicks", 2,
				"giveUpCooldownTicks", 0), done -> {
			setClock(context, MIDNIGHT_OF_DAY_24);
			Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE);
			context.assertTrue(MobDifficulty.level(zombie) == 4, "Midnight of day 24 should be level 4, not "
					+ MobDifficulty.level(zombie));
			Player player = spawnPlayer(context, zombie, 2, 0);
			zombie.setTarget(player);

			waitFor(context, done, "the tracker to see the chase", () -> ChaseManager.chaseStartTime(zombie) > 0, 200, () -> {
				long start = ChaseManager.chaseStartTime(zombie);
				waitFor(context, done, "1.5 seconds of the 3 second level 4 limit to pass",
						() -> context.getLevel().getServer().overworld().getGameTime() >= start + 30, 200, () -> {
							context.assertTrue(zombie.getTarget() == player,
									"At level 4 the 3 second limit is longer than the 1 second base limit");
							waitFor(context, done, "the monster to give up after the 3 second limit",
									() -> zombie.getTarget() == null, 200, () -> {
										long elapsed = context.getLevel().getServer().overworld().getGameTime() - start;
										context.assertTrue(elapsed >= 60,
												"The level 4 limit should be at least 3 seconds, not " + elapsed + " ticks");
										done.run();
										context.succeed();
									});
						});
			});
		});
	}

	private static Mob spawnMonster(GameTestHelper context, EntityType<? extends Mob> type) {
		Mob monster = context.spawnWithNoFreeWill(type, ZOMBIE_POS);
		monster.setNoAi(true);
		return monster;
	}

	private static boolean hit(GameTestHelper context, Mob mob, Player player) {
		return mob.hurtServer(context.getLevel(), context.getLevel().damageSources().playerAttack(player), 1.0F);
	}

	private static Player spawnPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "give-up-test-player");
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

	/**
	 * Holds the config lock, writes the given giveUp options into the config file and
	 * reloads it, runs the scenario, and releases the lock with the config restored when the
	 * scenario calls done. The scenario's asynchronous callbacks call done on success and an
	 * assertion failure also releases it, so the lock is never left held.
	 */
	private static void withGiveUpConfig(GameTestHelper context, Map<String, Object> options, Scenario scenario) {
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
				JsonObject giveUp = root.getAsJsonObject("giveUp");
				for (Map.Entry<String, Object> entry : options.entrySet()) {
					if (entry.getValue() instanceof Boolean bool) {
						giveUp.addProperty(entry.getKey(), bool);
					} else {
						giveUp.addProperty(entry.getKey(), (Number) entry.getValue());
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
