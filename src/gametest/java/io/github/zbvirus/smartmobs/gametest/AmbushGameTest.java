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
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import io.github.zbvirus.smartmobs.ambush.AmbushManager;
import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;

/**
 * Hide and ambush on a real server. Each test sets its own clock and pressure level and has
 * its own environment, and switches {@code ambush} options through the shared config test
 * lock. The creeper is spawned without free will and with the target selector cleared; a
 * manual navigation path toward the player stands in for a vanilla chase, so the mod's
 * holding still is visible against real movement. The player is a survival mock player in
 * the level whose head and body rotation are set to look at or away from the creeper.
 */
public class AmbushGameTest extends IsolatedGameTest {
	private static final String LEVEL_THREE = "smartmobs-gametest:ambush_level_three";
	private static final String LEVEL_TWO = "smartmobs-gametest:ambush_level_two";
	private static final String OFF = "smartmobs-gametest:ambush_off";
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final long LEVEL_THREE_MIDNIGHT = 8 * MobDifficulty.TICKS_PER_DAY + MIDNIGHT_OF_DAY;
	private static final BlockPos MOB_POS = new BlockPos(1, 0, 1);
	private static final float FACING_TOWARD_CREEPER = 135.0f;
	private static final float FACING_AWAY_FROM_CREEPER = -45.0f;

	@GameTest(environment = LEVEL_THREE, skyAccess = true, maxTicks = 360)
	public void watchedCreeperHoldsStillAtLevelThreeThenMovesWhenLookedAway(GameTestHelper context) {
		withAmbushConfig(context, enabledOptions(), done -> {
			setClock(context, LEVEL_THREE_MIDNIGHT);
			Creeper creeper = spawnCreeper(context);
			buildPlatform(context, creeper.getX(), creeper.getY(), creeper.getZ());
			context.assertTrue(MobDifficulty.level(creeper) == 3, "Midnight of day 8 should be level 3, not "
					+ MobDifficulty.level(creeper));
			ServerPlayer target = spawnTarget(context, creeper, 6, 6, FACING_TOWARD_CREEPER);
			context.assertTrue(creeper.isLookingAtMe(target, 0.25, false, false, new double[] {creeper.getEyeY()}),
					"The player should be looking at the creeper before the test starts");
			creeper.setTarget(target);
			context.assertTrue(creeper.getTarget() == target, "The creeper target should be the mock player");
			context.assertTrue(ConfigManager.config().get(ConfigOptions.AMBUSH_ENABLED),
					"The test config should enable ambush");
			waitFor(context, done, "the creeper to start stalking", () -> {
				if (creeper.getTarget() != target) {
					throw new AssertionError("Target lost while waiting: targetRaw="
							+ (creeper.getTargetUnchecked() == target) + " targetAlive=" + target.isAlive()
							+ " targetRemoved=" + target.isRemoved() + " targetCreative=" + target.isCreative()
							+ " targetSpectator=" + target.isSpectator() + " invulnerable="
							+ target.getAbilities().invulnerable + " canAttack=" + creeper.canAttack(target)
							+ " canBeSeen=" + target.canBeSeenAsEnemy() + " difficulty="
							+ creeper.level().getDifficulty() + " enabled="
							+ ConfigManager.config().get(ConfigOptions.AMBUSH_ENABLED) + " level="
							+ MobDifficulty.level(creeper) + " dist=" + creeper.distanceTo(target));
				}
				return AmbushManager.isStalking(creeper);
			}, 120, () -> {
				context.assertTrue(AmbushManager.stalkerLevel(creeper) == 3,
						"The ambush should keep the level it started with");
				context.assertTrue(AmbushManager.isWatched(creeper), "The stalker should be watched while the player looks at it");
				waitFor(context, done, "the creeper to land on the platform", creeper::onGround, 20, () -> {
				double watchedX = creeper.getX();
				double watchedZ = creeper.getZ();
				context.assertTrue(creeper.getNavigation().moveTo(target.getX(), target.getY(), target.getZ(), 1.0),
						"The test navigation should find a path to the player");
				context.runAfterDelay(60, () -> {
					try {
						context.assertTrue(AmbushManager.isStalking(creeper),
								"The creeper should still be stalking while watched");
						double moved = Math.hypot(creeper.getX() - watchedX, creeper.getZ() - watchedZ);
						context.assertTrue(moved < 0.75,
								"A watched creeper must hold still instead of closing in. Moved " + moved + " blocks");
						double watchedDistance = horizontalDistance(creeper, target);
						setRotation(target, FACING_AWAY_FROM_CREEPER);
						waitFor(context, done, "the creeper to move toward the player after the player looks away", () -> {
							double distance = horizontalDistance(creeper, target);
							return distance < watchedDistance - 1.0;
						}, 140, () -> {
							double movedNow = Math.hypot(creeper.getX() - watchedX, creeper.getZ() - watchedZ);
							context.assertTrue(movedNow > 0.8,
									"An unwatched creeper should approach the player. Moved " + movedNow + " blocks");
							context.assertTrue(creeper.getX() > watchedX + 0.4,
									"The creeper should move toward the player behind them. Moved from x=" + watchedX + " to x="
											+ creeper.getX());
							context.assertTrue(creeper.getTarget() == target, "The ambush must never clear the target");
							done.run();
							context.succeed();
						});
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
			}, () -> {
				done.run();
				context.assertTrue(false, "The creeper did not start stalking: enabled="
						+ ConfigManager.config().get(ConfigOptions.AMBUSH_ENABLED) + " chance="
						+ ConfigManager.config().get(ConfigOptions.AMBUSH_CHANCE) + " min="
						+ ConfigManager.config().get(ConfigOptions.AMBUSH_MIN_DISTANCE) + " max="
						+ ConfigManager.config().get(ConfigOptions.AMBUSH_MAX_DISTANCE) + " check="
						+ ConfigManager.config().get(ConfigOptions.AMBUSH_CHECK_TICKS) + " level="
						+ MobDifficulty.level(creeper) + " target=" + (creeper.getTarget() == target) + " dist="
						+ creeper.distanceTo(target) + " alive=" + creeper.isAlive() + " lastEnd=" + AmbushManager.lastEnd(creeper) + " pos=("
						+ creeper.getX() + ", " + creeper.getY() + ", " + creeper.getZ() + ")");
			});
		});
	}

	@GameTest(environment = LEVEL_TWO, skyAccess = true, maxTicks = 300)
	public void atLevelTwoWatchedCreeperDoesNotHoldStill(GameTestHelper context) {
		withAmbushConfig(context, enabledOptions(), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Creeper creeper = spawnCreeper(context);
			buildPlatform(context, creeper.getX(), creeper.getY(), creeper.getZ());
			context.assertTrue(MobDifficulty.level(creeper) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(creeper));
			ServerPlayer target = spawnTarget(context, creeper, 6, 6, FACING_TOWARD_CREEPER);
			creeper.setTarget(target);
			context.assertTrue(creeper.getTarget() == target, "The creeper target should be the mock player");
			context.assertTrue(ConfigManager.config().get(ConfigOptions.AMBUSH_ENABLED),
					"The test config should enable ambush");
			waitFor(context, done, "the creeper to land on the platform", creeper::onGround, 20, () -> {
			context.assertTrue(creeper.getNavigation().moveTo(target.getX(), target.getY(), target.getZ(), 1.0),
					"The test navigation should find a path to the player at (" + target.getX() + ", " + target.getY()
							+ ", " + target.getZ() + ") from (" + creeper.getX() + ", " + creeper.getY() + ", "
							+ creeper.getZ() + ")");
			afterDelay(context, done, 25, () -> {
				context.assertFalse(AmbushManager.isStalking(creeper),
						"At level 2 the creeper must not become a stalker");
				double startX = creeper.getX();
				double startDistance = horizontalDistance(creeper, target);
				context.assertTrue(startDistance > 4.0,
						"The test needs room to observe movement, distance was " + startDistance);
				waitFor(context, done, "the unmodified creeper to close in at level 2",
						() -> creeper.getX() > startX + 0.6 && horizontalDistance(creeper, target) < startDistance - 0.6,
						140, () -> {
							context.assertFalse(AmbushManager.isStalking(creeper),
									"At level 2 the creeper must not become a stalker");
							context.assertTrue(creeper.getX() > startX + 0.6,
									"At level 2 the watched creeper should keep closing in, not hold still. Moved from x="
											+ startX + " to x=" + creeper.getX());
							done.run();
							context.succeed();
						}, () -> {
							done.run();
							context.assertTrue(false, "At level 2 the creeper did not move in time: from (" + startX
									+ ", " + creeper.getZ() + ") to (" + creeper.getX() + ", " + creeper.getZ()
									+ "), target at (" + target.getX() + ", " + target.getZ() + "), nav done="
									+ creeper.getNavigation().isDone());
						});
			});
			});
		});
	}

	@GameTest(environment = OFF, skyAccess = true, maxTicks = 300)
	public void withAmbushOffWatchedCreeperDoesNotHoldStill(GameTestHelper context) {
		withAmbushConfig(context, Map.of("enabled", false), done -> {
			setClock(context, LEVEL_THREE_MIDNIGHT);
			Creeper creeper = spawnCreeper(context);
			buildPlatform(context, creeper.getX(), creeper.getY(), creeper.getZ());
			context.assertTrue(MobDifficulty.level(creeper) == 3, "Midnight of day 8 should be level 3, not "
					+ MobDifficulty.level(creeper));
			ServerPlayer target = spawnTarget(context, creeper, 6, 6, FACING_TOWARD_CREEPER);
			creeper.setTarget(target);
			context.assertTrue(creeper.getTarget() == target, "The creeper target should be the mock player");
			waitFor(context, done, "the creeper to land on the platform", creeper::onGround, 20, () -> {
			context.assertTrue(creeper.getNavigation().moveTo(target.getX(), target.getY(), target.getZ(), 1.0),
					"The test navigation should find a path to the player at (" + target.getX() + ", " + target.getY()
							+ ", " + target.getZ() + ") from (" + creeper.getX() + ", " + creeper.getY() + ", "
							+ creeper.getZ() + ")");
			afterDelay(context, done, 25, () -> {
				context.assertFalse(AmbushManager.isStalking(creeper),
						"With ambush off the creeper must not become a stalker");
				double startX = creeper.getX();
				double startDistance = horizontalDistance(creeper, target);
				context.assertTrue(startDistance > 4.0,
						"The test needs room to observe movement, distance was " + startDistance);
				waitFor(context, done, "the unmodified creeper to close in with the mechanic off",
						() -> creeper.getX() > startX + 0.6 && horizontalDistance(creeper, target) < startDistance - 0.6,
						140, () -> {
							context.assertFalse(AmbushManager.isStalking(creeper),
									"With ambush off the creeper must not become a stalker");
							context.assertTrue(creeper.getX() > startX + 0.6,
									"With ambush off the watched creeper should keep closing in, not hold still. Moved from x="
											+ startX + " to x=" + creeper.getX());
							done.run();
							context.succeed();
						}, () -> {
							done.run();
							context.assertTrue(false, "With ambush off the creeper did not move in time: from (" + startX
									+ ", " + creeper.getZ() + ") to (" + creeper.getX() + ", " + creeper.getZ()
									+ "), target at (" + target.getX() + ", " + target.getZ() + "), nav done="
									+ creeper.getNavigation().isDone());
						});
			});
			});
		});
	}

	private static Map<String, Object> enabledOptions() {
		return Map.of("enabled", true, "ambushMinDistance", 4, "ambushChance", 1.0, "ambushChanceHigh", 1.0,
				"ambushCheckTicks", 2);
	}

	private static Creeper spawnCreeper(GameTestHelper context) {
		Mob mob = context.spawnWithNoFreeWill(EntityTypes.CREEPER, MOB_POS);
		try {
			var field = Mob.class.getDeclaredField("targetSelector");
			field.setAccessible(true);
			((GoalSelector) field.get(mob)).removeAllGoals(goal -> true);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
		return (Creeper) mob;
	}

	private static void buildPlatform(GameTestHelper context, double centerX, double centerY, double centerZ) {
		ServerLevel level = context.getLevel();
		int baseY = (int) Math.floor(centerY);
		// Keep the platform inside this test's own 8x8 structure bounds (relative 0..7 in x and z)
		// so neighbouring game tests in the grid never share blocks or entities.
		int minX = (int) Math.floor(centerX) - 1;
		int maxX = (int) Math.floor(centerX) + 6;
		int minZ = (int) Math.floor(centerZ) - 1;
		int maxZ = (int) Math.floor(centerZ) + 6;
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				level.getChunkAt(new BlockPos(x, baseY, z));
				level.setBlockAndUpdate(new BlockPos(x, baseY - 1, z), Blocks.STONE.defaultBlockState());
				for (int dy = 0; dy <= 2; dy++) {
					level.setBlockAndUpdate(new BlockPos(x, baseY + dy, z), Blocks.AIR.defaultBlockState());
				}
			}
		}
	}

	private static ServerPlayer spawnTarget(GameTestHelper context, Mob near, double dx, double dz, float yaw) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "ambush-test-player");
		ClientInformation information = ClientInformation.createDefault();
		ServerPlayer player = new TestPlayer(server, level, profile, information, GameType.SURVIVAL);
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
		GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
		player.onUpdateAbilities();
		player.teleportTo(near.getX() + dx, near.getY(), near.getZ() + dz);
		setRotation(player, yaw);
		return player;
	}

	private static void setRotation(ServerPlayer player, float yaw) {
		player.setYRot(yaw);
		player.setYHeadRot(yaw);
		player.setXRot(0.0f);
		player.setDeltaMovement(0.0, 0.0, 0.0);
	}

	private static double horizontalDistance(Mob a, ServerPlayer b) {
		double dx = a.getX() - b.getX();
		double dz = a.getZ() - b.getZ();
		return Math.hypot(dx, dz);
	}

	private interface Scenario {
		void run(Runnable done) throws Exception;
	}

	private static void withAmbushConfig(GameTestHelper context, Map<String, Object> options, Scenario scenario) {
		ConfigTestLock.acquire(context, () -> {
			Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
			String original = null;
			String[] originalRef = new String[1];
			AtomicBoolean restored = new AtomicBoolean();
			Runnable done = () -> {
				if (restored.compareAndSet(false, true)) {
					try {
						cleanupPlayers(context);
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
				JsonObject ambush = root.getAsJsonObject("ambush");
				for (Map.Entry<String, Object> entry : options.entrySet()) {
					if (entry.getValue() instanceof Boolean bool) {
						ambush.addProperty(entry.getKey(), bool);
					} else {
						ambush.addProperty(entry.getKey(), (Number) entry.getValue());
					}
				}
				Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
				reloadConfig(context);
				scenario.run(done);
			} catch (Throwable e) {
				try {
					if (original != null && !restored.get()) {
						cleanupPlayers(context);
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

	private static void cleanupPlayers(GameTestHelper context) {
		MinecraftServer server = context.getLevel().getServer();
		for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
			if ("ambush-test-player".equals(player.getGameProfile().name())) {
				server.getPlayerList().remove(player);
			}
		}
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

	private static void afterDelay(GameTestHelper context, Runnable done, int ticks, Runnable action) {
		context.runAfterDelay(ticks, () -> {
			try {
				action.run();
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
