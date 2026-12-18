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
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;

import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.reinforcements.LeaderManager;

/**
 * Mobbing: breaching obstacles on a real server. Each test sets its own clock and pressure
 * level and has its own environment and small arena: an obsidian floor and backstop, a
 * small wall between the creeper and the player, the creeper, a leader, two monsters sharing
 * the player target on the player's side with line of sight, and a survival mock player.
 * The creeper and other monsters are spawned without free will with their target selectors
 * cleared. The breach options are set through the shared config test lock.
 */
public class BreachGameTest extends IsolatedGameTest {
	private static final String LEVEL_TWO = "smartmobs-gametest:breach_level_two";
	private static final String LEVEL_ONE = "smartmobs-gametest:breach_level_one";
	private static final String NO_LEADER = "smartmobs-gametest:breach_no_leader";
	private static final String OBSIDIAN = "smartmobs-gametest:breach_obsidian";
	private static final String NO_GRIEFING = "smartmobs-gametest:breach_no_griefing";
	private static final String GIVE_UP = "smartmobs-gametest:give_up_breaching";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final BlockPos CREEPER_POS = new BlockPos(1, 0, 3);
	private static final BlockPos ZOMBIE_A_POS = new BlockPos(6, 0, 1);
	private static final BlockPos ZOMBIE_B_POS = new BlockPos(6, 0, 5);
	private static final BlockPos LEADER_POS = new BlockPos(7, 0, 6);
	private static final BlockPos WALL_LOWER = new BlockPos(4, 0, 3);

	@GameTest(environment = LEVEL_TWO, skyAccess = true, padding = 16, maxTicks = 1800)
	public void withLeaderAndGroupCreeperBreachesWoodenWallAtLevelTwo(GameTestHelper context) {
		withBreachTest(context, done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			buildArena(context, Blocks.OAK_PLANKS);
			Creeper creeper = spawnCreeper(context);
			context.assertTrue(MobDifficulty.level(creeper) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(creeper));
			Player target = spawnTarget(context, creeper);
			creeper.setTarget(target);
			spawnGroup(context, target);
			spawnLeader(context);
			BlockPos wall = context.absolutePos(WALL_LOWER);
			ServerLevel level = context.getLevel();

			waitFor(context, done, "the creeper to start breaching under the leader's order",
					() -> BreachManager.isBreaching(creeper), 200, () -> {
						context.assertTrue(BreachManager.breachingLevel(creeper) == 2,
								"The breaching order should keep the level it started with");
						context.assertTrue(creeper.getTarget() == target,
								"The breaching order must not clear the creeper's target");
						waitFor(context, done, "the creeper's fuse to blow the wooden wall",
								() -> level.getBlockState(wall).isAir(), 300, () -> {
									context.assertTrue(level.getBlockState(wall).isAir(),
											"The wooden wall block should be gone after the creeper's explosion");
									done.run();
									context.succeed();
								});
					});
		});
	}

	@GameTest(environment = NO_LEADER, skyAccess = true, maxTicks = 1800)
	public void withoutALeaderNothingBreachesAndTheWallStands(GameTestHelper context) {
		withBreachTest(context, done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			buildArena(context, Blocks.OAK_PLANKS);
			Creeper creeper = spawnCreeper(context);
			context.assertTrue(MobDifficulty.level(creeper) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(creeper));
			Player target = spawnTarget(context, creeper);
			creeper.setTarget(target);
			spawnGroup(context, target);
			BlockPos wall = context.absolutePos(WALL_LOWER);
			ServerLevel level = context.getLevel();
			double startX = creeper.getX();

			GameTestWait.holdsFor(context, 160, () -> {
				context.assertFalse(BreachManager.isBreaching(creeper),
						"Without a leader the creeper must not be breaching");
				context.assertFalse(creeper.isIgnited(), "Without a leader the creeper must not light its fuse");
				context.assertTrue(level.getBlockState(wall).is(Blocks.OAK_PLANKS),
						"Without a leader the wooden wall must stand");
				context.assertTrue(Math.abs(creeper.getX() - startX) < 0.5,
						"Without a leader the creeper must not be steered toward the wall");
			}, () -> {
				done.run();
				context.succeed();
			}, done);
		});
	}

	@GameTest(environment = LEVEL_ONE, skyAccess = true, padding = 16, maxTicks = 1800)
	public void levelOneNothingBreachesAndTheWallStands(GameTestHelper context) {
		withBreachTest(context, done -> {
			setClock(context, NOON_OF_DAY);
			buildArena(context, Blocks.OAK_PLANKS);
			Creeper creeper = spawnCreeper(context);
			context.assertTrue(MobDifficulty.level(creeper) == 1, "Noon of the first day should be level 1, not "
					+ MobDifficulty.level(creeper));
			Player target = spawnTarget(context, creeper);
			creeper.setTarget(target);
			spawnGroup(context, target);
			spawnLeader(context);
			BlockPos wall = context.absolutePos(WALL_LOWER);
			ServerLevel level = context.getLevel();

			GameTestWait.holdsFor(context, 160, () -> {
				context.assertFalse(BreachManager.isBreaching(creeper),
						"At level 1 the creeper must not be breaching");
				context.assertFalse(creeper.isIgnited(), "At level 1 the creeper must not light its fuse");
				context.assertTrue(level.getBlockState(wall).is(Blocks.OAK_PLANKS),
						"At level 1 the wooden wall must stand");
			}, () -> {
				done.run();
				context.succeed();
			}, done);
		});
	}

	@GameTest(environment = NO_GRIEFING, skyAccess = true, padding = 16, maxTicks = 1800)
	public void withMobGriefingOffNothingBreachesAndTheWallStands(GameTestHelper context) {
		withBreachTest(context, done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			ServerLevel level = context.getLevel();
			MinecraftServer server = level.getServer();
			level.getGameRules().set(GameRules.MOB_GRIEFING, false, server);
			buildArena(context, Blocks.OAK_PLANKS);
			Creeper creeper = spawnCreeper(context);
			context.assertTrue(MobDifficulty.level(creeper) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(creeper));
			Player target = spawnTarget(context, creeper);
			creeper.setTarget(target);
			spawnGroup(context, target);
			spawnLeader(context);
			BlockPos wall = context.absolutePos(WALL_LOWER);

			Runnable restoreGriefing = () -> level.getGameRules().set(GameRules.MOB_GRIEFING, true, server);
			GameTestWait.holdsFor(context, 160, () -> {
				context.assertFalse(BreachManager.isBreaching(creeper),
						"With mobGriefing off the creeper must not be breaching");
				context.assertFalse(creeper.isIgnited(),
						"With mobGriefing off the creeper must not light its fuse");
				context.assertTrue(level.getBlockState(wall).is(Blocks.OAK_PLANKS),
						"With mobGriefing off the wooden wall must stand");
			}, () -> {
				restoreGriefing.run();
				done.run();
				context.succeed();
			}, () -> {
				restoreGriefing.run();
				done.run();
			});
		});
	}

	@GameTest(environment = OBSIDIAN, skyAccess = true, padding = 16, maxTicks = 1800)
	public void anObsidianWallIsNotAttacked(GameTestHelper context) {
		withBreachTest(context, done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			buildArena(context, Blocks.OBSIDIAN);
			Creeper creeper = spawnCreeper(context);
			context.assertTrue(MobDifficulty.level(creeper) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(creeper));
			Player target = spawnTarget(context, creeper);
			creeper.setTarget(target);
			spawnGroup(context, target);
			spawnLeader(context);
			BlockPos wall = context.absolutePos(WALL_LOWER);
			ServerLevel level = context.getLevel();

			GameTestWait.holdsFor(context, 160, () -> {
				context.assertFalse(BreachManager.isBreaching(creeper),
						"A wall above the blast-resistance limit must not be attacked");
				context.assertFalse(creeper.isIgnited(),
						"The creeper must not light its fuse for an obsidian wall");
				context.assertTrue(level.getBlockState(wall).is(Blocks.OBSIDIAN),
						"The obsidian wall must stand");
			}, () -> {
				done.run();
				context.succeed();
			}, done);
		});
	}

	@GameTest(environment = GIVE_UP, skyAccess = true, padding = 16, maxTicks = 1800)
	public void breachingCreeperIsNotGivenUp(GameTestHelper context) {
		withConfig(context, Map.of(
				"giveUp", Map.of("giveUpSeconds", 1, "giveUpCheckTicks", 2, "giveUpCooldownTicks", 100),
				"breach", Map.of("breachCheckTicks", 2, "breachSpeed", 0.5, "breachMinGroup", 1),
				"numbers", Map.of("enabled", false),
				"leader", Map.of("enabled", false)), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			buildArena(context, Blocks.OAK_PLANKS);
			Creeper creeper = spawnCreeper(context);
			creeper.setNoAi(true);
			context.assertTrue(MobDifficulty.level(creeper) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(creeper));
			Player target = spawnTarget(context, creeper);
			creeper.setTarget(target);
			// A skipped monster on the player's side provides the line of sight to the player for the
			// breach target position without being tracked by giving up or counting as a group member.
			Mob witness = context.spawnWithNoFreeWill(EntityTypes.ZOMBIFIED_PIGLIN, new BlockPos(6, 0, 2));
			clearTargetSelector(witness);
			witness.setTarget(target);
			spawnLeader(context);

			waitFor(context, done, "the creeper to start breaching under the leader's order",
					() -> BreachManager.isBreaching(creeper), 200, () -> GameTestWait.holdsFor(context, 24, () -> {
						context.assertTrue(creeper.getTarget() == target,
								"Giving up must not clear a breaching creeper's target");
						context.assertTrue(BreachManager.isBreaching(creeper),
								"The breaching order must keep running while the creeper is breaching");
						long now = context.getLevel().getServer().overworld().getGameTime();
						context.assertFalse(ChaseManager.isGivingUp(creeper, now),
								"A breaching creeper must not be given up by the chase tracker");
					}, () -> {
						done.run();
						context.succeed();
					}, done));
		});
	}

	/**
	 * Clears the 8x8 test area, lays an obsidian floor and a small backstop behind the
	 * creeper, and builds a three-wide two-high wall at relative x=4, z=2..4.
	 */
	private static void buildArena(GameTestHelper context, Block wallBlock) {
		ServerLevel level = context.getLevel();
		for (int x = 0; x <= 7; x++) {
			for (int z = 0; z <= 7; z++) {
				BlockPos below = context.absolutePos(new BlockPos(x, -1, z));
				level.getChunkAt(below);
				level.setBlockAndUpdate(below, Blocks.OBSIDIAN.defaultBlockState());
				for (int y = 0; y <= 3; y++) {
					level.setBlockAndUpdate(context.absolutePos(new BlockPos(x, y, z)),
							Blocks.AIR.defaultBlockState());
				}
			}
		}
		for (int z = 2; z <= 4; z++) {
			for (int y = 0; y <= 2; y++) {
				level.setBlockAndUpdate(context.absolutePos(new BlockPos(0, y, z)), Blocks.OBSIDIAN.defaultBlockState());
			}
			for (int y = 0; y <= 1; y++) {
				level.setBlockAndUpdate(context.absolutePos(new BlockPos(4, y, z)), wallBlock.defaultBlockState());
			}
		}
	}

	private static Creeper spawnCreeper(GameTestHelper context) {
		Mob mob = context.spawnWithNoFreeWill(EntityTypes.CREEPER, CREEPER_POS);
		clearTargetSelector(mob);
		return (Creeper) mob;
	}

	private static void spawnGroup(GameTestHelper context, Player target) {
		Mob zombieA = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_A_POS);
		Mob zombieB = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_B_POS);
		clearTargetSelector(zombieA);
		clearTargetSelector(zombieB);
		zombieA.setTarget(target);
		zombieB.setTarget(target);
		context.assertTrue(zombieA.getTarget() == target && zombieB.getTarget() == target,
				"The group monsters should share the player target");
	}

	private static void spawnLeader(GameTestHelper context) {
		Mob mob = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, LEADER_POS);
		clearTargetSelector(mob);
		Zombie leader = (Zombie) mob;
		leader.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE)
				.addOrReplacePermanentModifier(new AttributeModifier(LeaderManager.LEADER_ZOMBIE_BONUS_ID, 0.75,
						AttributeModifier.Operation.ADD_VALUE));
		context.assertTrue(LeaderManager.isLeader(leader), "The spawned zombie should be a leader");
	}

	private static void clearTargetSelector(Mob mob) {
		try {
			var field = Mob.class.getDeclaredField("targetSelector");
			field.setAccessible(true);
			((GoalSelector) field.get(mob)).removeAllGoals(goal -> true);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}

	private static Player spawnTarget(GameTestHelper context, Mob near) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "breach-test-player");
		ClientInformation information = ClientInformation.createDefault();
		ServerPlayer player = new TestPlayer(server, level, profile, information, GameType.SURVIVAL);
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
		GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
		player.onUpdateAbilities();
		player.teleportTo(near.getX() + 5.0, near.getY(), near.getZ());
		return player;
	}

	private interface Scenario {
		void run(Runnable done) throws Exception;
	}

	private static void withBreachTest(GameTestHelper context, Scenario scenario) {
		AtomicBoolean cleaned = new AtomicBoolean();
		Runnable done = () -> {
			if (cleaned.compareAndSet(false, true)) {
				cleanupPlayers(context);
			}
		};
		try {
			scenario.run(done);
		} catch (Throwable e) {
			done.run();
			rethrow(e);
		}
	}

	private static void withConfig(GameTestHelper context, Map<String, Map<String, Object>> groups, Scenario scenario) {
		ConfigTestLock.acquire(context, () -> {
			Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
			String[] originalRef = new String[1];
			AtomicBoolean restored = new AtomicBoolean();
			Runnable done = () -> {
				if (restored.compareAndSet(false, true)) {
					try {
						restoreConfig(context, file, originalRef[0]);
					} finally {
						ConfigTestLock.release();
						cleanupPlayers(context);
					}
				}
			};
			try {
				originalRef[0] = Files.readString(file, StandardCharsets.UTF_8);
				JsonObject root = JsonParser.parseString(originalRef[0]).getAsJsonObject();
				for (Map.Entry<String, Map<String, Object>> group : groups.entrySet()) {
					JsonObject object = root.getAsJsonObject(group.getKey());
					for (Map.Entry<String, Object> entry : group.getValue().entrySet()) {
						if (entry.getValue() instanceof Boolean bool) {
							object.addProperty(entry.getKey(), bool);
						} else {
							object.addProperty(entry.getKey(), (Number) entry.getValue());
						}
					}
				}
				Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
				reloadConfig(context);
				scenario.run(done);
			} catch (Throwable e) {
				try {
					if (originalRef[0] != null && !restored.get()) {
						restoreConfigQuietly(file, originalRef[0]);
					}
				} finally {
					ConfigTestLock.release();
					cleanupPlayers(context);
				}
				rethrow(e);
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

	private static void cleanupPlayers(GameTestHelper context) {
		MinecraftServer server = context.getLevel().getServer();
		for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
			if ("breach-test-player".equals(player.getGameProfile().name())) {
				server.getPlayerList().remove(player);
			}
		}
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

	private static void rethrow(Throwable t) {
		if (t instanceof RuntimeException runtime) {
			throw runtime;
		}
		if (t instanceof Error error) {
			throw error;
		}
		throw new RuntimeException(t);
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
