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
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.formation.BattleLinesManager;
import io.github.zbvirus.smartmobs.reinforcements.LeaderManager;

/**
 * The front and back line formation on a real server. Each test sets its own clock and
 * pressure level and has its own test environment. The monsters are spawned without free
 * will and with the target selector cleared, so only the mod's navigation moves them. The
 * leader is a vanilla leader zombie made explicitly with the {@code leader_zombie_bonus}
 * modifier. A survival mock player is the shared target.
 */
public class BattleLinesGameTest extends IsolatedGameTest {
	private static final String LEVEL_TWO = "smartmobs-gametest:battle_lines_level_two";
	private static final String LEVEL_ONE = "smartmobs-gametest:battle_lines_level_one";
	private static final String NO_LEADER = "smartmobs-gametest:battle_lines_no_leader";
	private static final String COHESION_OFF = "smartmobs-gametest:battle_lines_cohesion_off";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final BlockPos ZOMBIE_A_POS = new BlockPos(4, 0, 3);
	private static final BlockPos ZOMBIE_B_POS = new BlockPos(4, 0, 5);
	private static final BlockPos SKELETON_POS = new BlockPos(6, 0, 5);
	private static final BlockPos LEADER_POS = new BlockPos(1, 0, 1);

	@GameTest(environment = LEVEL_TWO, skyAccess = true, maxTicks = 1800, padding = 16)
	public void skeletonHoldsBehindTheLineAndZombiesGroupAtLevelTwo(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob zombieA = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_A_POS);
		Mob zombieB = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_B_POS);
		Mob skeleton = spawnMonster(context, EntityTypes.SKELETON, SKELETON_POS);
		context.assertTrue(skeleton instanceof RangedAttackMob, "The skeleton should be a ranged monster");
		spawnLeader(context, LEADER_POS);
		context.assertTrue(MobDifficulty.level(zombieA) == 2, "Midnight of the first day should be level 2, not "
				+ MobDifficulty.level(zombieA));
		Player target = spawnSurvivalPlayer(context, zombieA, -3, 0);
		zombieA.setTarget(target);
		zombieB.setTarget(target);
		skeleton.setTarget(target);
		double startZombieAX = zombieA.getX();
		double startZombieAZ = zombieA.getZ();
		double startZombieBX = zombieB.getX();
		double startZombieBZ = zombieB.getZ();
		double startSkeletonX = skeleton.getX();
		double startSkeletonZ = skeleton.getZ();
		double startZombieGap = Math.hypot(zombieA.getX() - zombieB.getX(), zombieA.getZ() - zombieB.getZ());

		Runnable done = () -> {
		};
		waitFor(context, done, "the formation to take the skeleton and zombies", () -> BattleLinesManager.isInFormation(zombieA)
				&& BattleLinesManager.isInFormation(zombieB) && BattleLinesManager.isInFormation(skeleton), 200, () -> {
					context.assertTrue(BattleLinesManager.formationLevel(skeleton) == 2,
							"The formation should keep the level it started with");
					waitFor(context, done, "the skeleton to move behind the melee line and the zombies to group",
							() -> skeleton.getZ() < startSkeletonZ - 0.6
									&& Math.abs(skeleton.getX() - startSkeletonX) < startSkeletonZ - skeleton.getZ()
									&& Math.hypot(zombieA.getX() - startZombieAX, zombieA.getZ() - startZombieAZ) > 0.3
									&& Math.hypot(zombieB.getX() - startZombieBX, zombieB.getZ() - startZombieBZ) > 0.3
									&& Math.hypot(zombieA.getX() - zombieB.getX(), zombieA.getZ() - zombieB.getZ())
											< startZombieGap - 0.3,
							200, () -> {
								context.assertTrue(Math.abs(skeleton.getX() - startSkeletonX) < startSkeletonZ
										- skeleton.getZ(),
										"The skeleton should hold behind the zombie line, not walk straight at the target. Moves: dx="
												+ (skeleton.getX() - startSkeletonX) + ", dz="
												+ (skeleton.getZ() - startSkeletonZ));
								context.assertTrue(skeleton.getZ() < startSkeletonZ - 0.6,
										"The skeleton should move toward the standing point behind the nearest zombie. Moved z from "
												+ startSkeletonZ + " to " + skeleton.getZ());
								context.assertTrue(Math.hypot(zombieA.getX() - zombieB.getX(),
										zombieA.getZ() - zombieB.getZ()) < startZombieGap - 0.3,
										"The zombies should move toward the group centre rather than stand apart");
								context.assertTrue(zombieA.getTarget() == target && zombieB.getTarget() == target
										&& skeleton.getTarget() == target,
										"The formation must not clear the target");
								context.succeed();
							});
				});
	}

	@GameTest(environment = NO_LEADER, skyAccess = true, maxTicks = 1800)
	public void withoutALeaderTheModDoesNotMoveTheGroup(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob zombieA = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_A_POS);
		Mob zombieB = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_B_POS);
		Mob skeleton = spawnMonster(context, EntityTypes.SKELETON, SKELETON_POS);
		context.assertTrue(MobDifficulty.level(zombieA) == 2, "Midnight of the first day should be level 2, not "
				+ MobDifficulty.level(zombieA));
		Player target = spawnSurvivalPlayer(context, zombieA, -3, 0);
		zombieA.setTarget(target);
		zombieB.setTarget(target);
		skeleton.setTarget(target);
		double startAX = zombieA.getX();
		double startAZ = zombieA.getZ();
		double startBX = zombieB.getX();
		double startBZ = zombieB.getZ();
		double startSX = skeleton.getX();
		double startSZ = skeleton.getZ();

		GameTestWait.holdsFor(context, 100, () -> {
			context.assertFalse(BattleLinesManager.isInFormation(zombieA),
					"Without a leader a zombie must not be steered");
			context.assertFalse(BattleLinesManager.isInFormation(zombieB),
					"Without a leader a zombie must not be steered");
			context.assertFalse(BattleLinesManager.isInFormation(skeleton),
					"Without a leader a skeleton must not take a back line");
			context.assertTrue(Math.hypot(zombieA.getX() - startAX, zombieA.getZ() - startAZ) < 0.5,
					"Without a leader the zombie must not move by the mod");
			context.assertTrue(Math.hypot(zombieB.getX() - startBX, zombieB.getZ() - startBZ) < 0.5,
					"Without a leader the zombie must not move by the mod");
			context.assertTrue(Math.hypot(skeleton.getX() - startSX, skeleton.getZ() - startSZ) < 0.5,
					"Without a leader the skeleton must not move by the mod");
		}, context::succeed);
	}

	@GameTest(environment = LEVEL_ONE, skyAccess = true, maxTicks = 1800, padding = 16)
	public void levelOneTheGroupIsNotMovedByTheMod(GameTestHelper context) {
		setClock(context, NOON_OF_DAY);
		Mob zombieA = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_A_POS);
		Mob zombieB = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_B_POS);
		Mob skeleton = spawnMonster(context, EntityTypes.SKELETON, SKELETON_POS);
		spawnLeader(context, LEADER_POS);
		context.assertTrue(MobDifficulty.level(zombieA) == 1, "Noon of the first day should be level 1, not "
				+ MobDifficulty.level(zombieA));
		Player target = spawnSurvivalPlayer(context, zombieA, -3, 0);
		zombieA.setTarget(target);
		zombieB.setTarget(target);
		skeleton.setTarget(target);
		double startAX = zombieA.getX();
		double startAZ = zombieA.getZ();
		double startBX = zombieB.getX();
		double startBZ = zombieB.getZ();
		double startSX = skeleton.getX();
		double startSZ = skeleton.getZ();

		GameTestWait.holdsFor(context, 100, () -> {
			context.assertFalse(BattleLinesManager.isInFormation(zombieA), "At level 1 a zombie must not be steered");
			context.assertFalse(BattleLinesManager.isInFormation(zombieB), "At level 1 a zombie must not be steered");
			context.assertFalse(BattleLinesManager.isInFormation(skeleton), "At level 1 a skeleton must not take a back line");
			context.assertTrue(Math.hypot(zombieA.getX() - startAX, zombieA.getZ() - startAZ) < 0.5,
					"At level 1 the zombie must not move by the mod");
			context.assertTrue(Math.hypot(zombieB.getX() - startBX, zombieB.getZ() - startBZ) < 0.5,
					"At level 1 the zombie must not move by the mod");
			context.assertTrue(Math.hypot(skeleton.getX() - startSX, skeleton.getZ() - startSZ) < 0.5,
					"At level 1 the skeleton must not move by the mod");
		}, context::succeed);
	}

	@GameTest(environment = COHESION_OFF, skyAccess = true, maxTicks = 1800, padding = 16)
	public void meleeCohesionOffLeavesTheZombiesUngrouped(GameTestHelper context) {
		withBattleLinesConfig(context, Map.of("meleeCohesionEnabled", false), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob zombieA = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_A_POS);
			Mob zombieB = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_B_POS);
			Mob skeleton = spawnMonster(context, EntityTypes.SKELETON, SKELETON_POS);
			spawnLeader(context, LEADER_POS);
			context.assertTrue(MobDifficulty.level(zombieA) == 2, "Midnight of the first day should be level 2, not "
					+ MobDifficulty.level(zombieA));
			Player target = spawnSurvivalPlayer(context, zombieA, -3, 0);
			zombieA.setTarget(target);
			zombieB.setTarget(target);
			skeleton.setTarget(target);
			double startAX = zombieA.getX();
			double startAZ = zombieA.getZ();
			double startBX = zombieB.getX();
			double startBZ = zombieB.getZ();
			double startSX = skeleton.getX();
			double startSZ = skeleton.getZ();

			context.runAfterDelay(1, () -> {
				waitFor(context, done, "the skeleton to take a back line", () -> BattleLinesManager.isInFormation(skeleton), 200,
						() -> {
							waitFor(context, done, "the skeleton to move behind the zombies",
									() -> skeleton.getZ() < startSZ - 0.6
											&& Math.abs(skeleton.getX() - startSX) < startSZ - skeleton.getZ(), 200, () -> {
										context.assertFalse(BattleLinesManager.isInFormation(zombieA),
												"With melee cohesion off the zombie must not be grouped");
										context.assertFalse(BattleLinesManager.isInFormation(zombieB),
												"With melee cohesion off the zombie must not be grouped");
										context.assertTrue(Math.hypot(zombieA.getX() - startAX, zombieA.getZ() - startAZ) < 0.5,
												"With melee cohesion off the zombie must not move");
										context.assertTrue(Math.hypot(zombieB.getX() - startBX, zombieB.getZ() - startBZ) < 0.5,
												"With melee cohesion off the zombie must not move");
										context.assertTrue(Math.abs(skeleton.getX() - startSX) < startSZ - skeleton.getZ(),
												"The skeleton should still hold behind the melee line, not walk straight at the target");
										done.run();
										context.succeed();
									});
						});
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

	private static Mob spawnLeader(GameTestHelper context, BlockPos pos) {
		Zombie leader = (Zombie) spawnMonster(context, EntityTypes.ZOMBIE, pos);
		leader.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE)
				.addOrReplacePermanentModifier(new AttributeModifier(LeaderManager.LEADER_ZOMBIE_BONUS_ID, 0.75,
						AttributeModifier.Operation.ADD_VALUE));
		context.assertTrue(LeaderManager.isLeader(leader), "The spawned zombie should be a leader");
		return leader;
	}

	private static Player spawnSurvivalPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "battle-lines-test-player");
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

	private static void withBattleLinesConfig(GameTestHelper context, Map<String, Object> options, Scenario scenario) {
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
				JsonObject flank = root.getAsJsonObject("flank");
				if (flank != null) {
					flank.addProperty("enabled", false);
				}
				JsonObject battleLines = root.getAsJsonObject("battleLines");
				for (Map.Entry<String, Object> entry : options.entrySet()) {
					if (entry.getValue() instanceof Boolean bool) {
						battleLines.addProperty(entry.getKey(), bool);
					} else {
						battleLines.addProperty(entry.getKey(), (Number) entry.getValue());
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
