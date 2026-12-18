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
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.dodge.DodgeManager;

/**
 * Dodging projectiles on a real server. Each test sets its own clock and pressure level,
 * has its own environment and switches {@code dodge.enabled} through the shared config test
 * lock. The zombies are spawned without free will and with the target selector cleared so
 * vanilla goals cannot move them. An arrow is spawned and aimed at the zombie with gravity
 * off so the straight prediction is deterministic; it does not depend on a player, though a
 * mock survival player is present so the per-player projectile query runs.
 */
public class DodgeGameTest extends IsolatedGameTest {
	private static final String LEVEL_TWO = "smartmobs-gametest:dodge_level_two";
	private static final String OFF = "smartmobs-gametest:dodge_off";
	private static final String LEVEL_ONE = "smartmobs-gametest:dodge_level_one";
	private static final String LEVEL_TWO_ARROW_AWAY = "smartmobs-gametest:dodge_level_two_arrow_away";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final BlockPos MOB_POS = new BlockPos(4, 0, 4);

	@GameTest(environment = LEVEL_TWO, skyAccess = true, maxTicks = 1800)
	public void zombieShotAtByAnArrowSidestepsAtLevelTwo(GameTestHelper context) {
		withDodgeConfig(context, certainDodge(true), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnZombie(context, MOB_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(zombie));
			prepareArea(context, zombie, 12);
			spawnPlayer(context, zombie, 0, 9);
			double startZ = zombie.getZ();
			context.runAfterDelay(5, () -> spawnArrowAimedAt(context, zombie));

			waitFor(context, done, "the zombie to start dodging", () -> DodgeManager.isDodging(zombie), 200, () -> {
				context.assertTrue(DodgeManager.dodgeLevel(zombie) == 2,
						"The dodge should keep the level it started with");
				waitFor(context, done, "the zombie to sidestep the arrow",
						() -> Math.abs(zombie.getZ() - startZ) >= 0.5, 200, () -> {
							context.assertTrue(Math.abs(zombie.getZ() - startZ) >= 0.5,
									"The zombie should move sideways, not stay in the arrow path. Moved from z="
											+ startZ + " to z=" + zombie.getZ());
							done.run();
							context.succeed();
						});
			});
		});
	}

	@GameTest(environment = OFF, skyAccess = true, maxTicks = 1800)
	public void withDodgeOffTheZombieDoesNotSideStep(GameTestHelper context) {
		withDodgeConfig(context, certainDodge(false), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnZombie(context, MOB_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2");
			prepareArea(context, zombie, 12);
			spawnPlayer(context, zombie, 0, 9);
			double startX = zombie.getX();
			double startZ = zombie.getZ();
			context.runAfterDelay(5, () -> {
				AbstractArrow arrow = spawnArrowAimedAt(context, zombie);
				GameTestWait.waitFor(context, "the arrow to pass the zombie without a dodge", () -> {
					context.assertFalse(DodgeManager.isDodging(zombie), "With dodge off the zombie must not dodge");
					context.assertTrue(Math.abs(zombie.getZ() - startZ) < 0.5,
							"With dodge off the zombie must not sidestep. Moved from z=" + startZ + " to z="
									+ zombie.getZ());
					return arrow.isRemoved() || !arrow.isAlive() || arrow.getX() >= zombie.getX()
							|| arrow.getDeltaMovement().lengthSqr() < 1.0e-6;
				}, 200, () -> {
					context.assertFalse(DodgeManager.isDodging(zombie), "With dodge off the zombie must not dodge");
					context.assertTrue(Math.abs(zombie.getZ() - startZ) < 0.5,
							"With dodge off the zombie must not sidestep. Moved from z=" + startZ + " to z="
									+ zombie.getZ());
					done.run();
					context.succeed();
				}, () -> {
					done.run();
					context.assertTrue(false, "The arrow did not pass the zombie in time");
				}, done);
			});
		});
	}

	@GameTest(environment = LEVEL_ONE, skyAccess = true, maxTicks = 1800)
	public void atLevelOneTheZombieDoesNotDodge(GameTestHelper context) {
		withDodgeConfig(context, certainDodge(true), done -> {
			setClock(context, NOON_OF_DAY);
			Mob zombie = spawnZombie(context, MOB_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 1, "Noon of the first day should be level 1, not "
					+ MobDifficulty.level(zombie));
			prepareArea(context, zombie, 12);
			spawnPlayer(context, zombie, 0, 9);
			double startX = zombie.getX();
			double startZ = zombie.getZ();
			context.runAfterDelay(5, () -> {
				AbstractArrow arrow = spawnArrowAimedAt(context, zombie);
				GameTestWait.waitFor(context, "the arrow to pass the zombie without a dodge", () -> {
					context.assertFalse(DodgeManager.isDodging(zombie), "At level 1 the zombie must not dodge");
					context.assertTrue(Math.abs(zombie.getZ() - startZ) < 0.5,
							"At level 1 the zombie must not sidestep. Moved from z=" + startZ + " to z=" + zombie.getZ());
					return arrow.isRemoved() || !arrow.isAlive() || arrow.getX() >= zombie.getX()
							|| arrow.getDeltaMovement().lengthSqr() < 1.0e-6;
				}, 200, () -> {
					context.assertFalse(DodgeManager.isDodging(zombie), "At level 1 the zombie must not dodge");
					context.assertTrue(Math.abs(zombie.getZ() - startZ) < 0.5,
							"At level 1 the zombie must not sidestep. Moved from z=" + startZ + " to z=" + zombie.getZ());
					done.run();
					context.succeed();
				}, () -> {
					done.run();
					context.assertTrue(false, "The arrow did not pass the zombie in time");
				}, done);
			});
		});
	}

	@GameTest(environment = LEVEL_TWO_ARROW_AWAY, skyAccess = true, maxTicks = 1800)
	public void anArrowFlyingAwayDoesNotMakeTheZombieDodge(GameTestHelper context) {
		withDodgeConfig(context, certainDodge(true), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombie = spawnZombie(context, MOB_POS);
			context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of the first day should be level 2");
			prepareArea(context, zombie, 12);
			spawnPlayer(context, zombie, 0, 9);
			double startX = zombie.getX();
			double startZ = zombie.getZ();
			context.runAfterDelay(5, () -> {
				spawnArrow(context, zombie.getX() + 1.0, zombie.getY() + 1.0, zombie.getZ(), 1.5, 0.0, 0.0);
				GameTestWait.holdsFor(context, 30, () -> {
					context.assertFalse(DodgeManager.isDodging(zombie),
							"An arrow flying away from the zombie must not make it dodge");
					double moved = Math.hypot(zombie.getX() - startX, zombie.getZ() - startZ);
					context.assertTrue(moved < 0.5,
							"An arrow flying away must not move the zombie. Moved " + moved);
				}, () -> {
					done.run();
					context.succeed();
				}, done);
			});
		});
	}

	private static Map<String, Object> certainDodge(boolean enabled) {
		return Map.of("enabled", enabled, "dodgeChance", 1.0, "dodgeChanceHigh", 1.0, "dodgeCooldownTicks", 0,
				"dodgeCheckTicks", 1);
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

	private static void prepareArea(GameTestHelper context, Mob mob, int radius) {
		ServerLevel level = context.getLevel();
		int y = (int) Math.floor(mob.getY());
		int mx = (int) Math.floor(mob.getX());
		int mz = (int) Math.floor(mob.getZ());
		for (int x = mx - radius; x <= mx + radius; x++) {
			for (int z = mz - radius; z <= mz + radius; z++) {
				BlockPos below = new BlockPos(x, y - 1, z);
				level.getChunkAt(below);
				level.setBlockAndUpdate(below, Blocks.STONE.defaultBlockState());
				level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
				level.setBlockAndUpdate(new BlockPos(x, y + 1, z), Blocks.AIR.defaultBlockState());
			}
		}
	}

	private static AbstractArrow spawnArrowAimedAt(GameTestHelper context, Mob zombie) {
		return spawnArrow(context, zombie.getX() - 4.0, zombie.getY() + 1.0, zombie.getZ(), 1.5, 0.0, 0.0);
	}

	private static AbstractArrow spawnArrow(GameTestHelper context, double x, double y, double z, double vx, double vy,
			double vz) {
		ServerLevel level = context.getLevel();
		Arrow arrow = new Arrow(level, x, y, z, new ItemStack(Items.ARROW), null);
		arrow.setNoGravity(true);
		arrow.setDeltaMovement(vx, vy, vz);
		level.addFreshEntity(arrow);
		return arrow;
	}

	private static ServerPlayer spawnPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "dodge-test-player");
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

	private static void withDodgeConfig(GameTestHelper context, Map<String, Object> options, Scenario scenario) {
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
				JsonObject dodge = root.getAsJsonObject("dodge");
				for (Map.Entry<String, Object> entry : options.entrySet()) {
					if (entry.getValue() instanceof Boolean bool) {
						dodge.addProperty(entry.getKey(), bool);
					} else {
						dodge.addProperty(entry.getKey(), (Number) entry.getValue());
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

	private static void waitFor(GameTestHelper context, Runnable done, String what,
			java.util.function.Supplier<Boolean> condition, int maxTicks, Runnable then) {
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
