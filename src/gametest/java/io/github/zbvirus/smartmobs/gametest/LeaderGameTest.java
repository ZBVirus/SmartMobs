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
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.reinforcements.LeaderManager;

/**
 * Leader command and leader targeting on a real server. A leader zombie commands from a
 * distance: it never takes a player target, keeps a band of leaderKeepDistance to
 * leaderKeepDistance + leaderFollowBand from the nearest visible player, and still counts
 * as a leader for alerts within the reinforcement radius. Ordinary zombies are untouched.
 * Tests that change the config hold the shared config lock and restore the file.
 */
public class LeaderGameTest extends IsolatedGameTest {
	private static final String LEVEL_TWO = "smartmobs-gametest:leader_level_two";
	private static final String ORDINARY_LEVEL_TWO = "smartmobs-gametest:leader_ordinary_level_two";
	private static final String HIT_LEVEL_TWO = "smartmobs-gametest:leader_hit_level_two";
	private static final String ALERT_STRENGTH = "smartmobs-gametest:leader_alert_strength";
	private static final String ALERT_COOLDOWN = "smartmobs-gametest:leader_alert_cooldown";
	private static final String TARGET_LEVEL_TWO = "smartmobs-gametest:leader_target_level_two";
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final BlockPos LEADER_POS = new BlockPos(4, 0, 4);
	private static final BlockPos VICTIM_POS = new BlockPos(3, 0, 3);
	private static final BlockPos RESPONDER_A_POS = new BlockPos(4, 0, 3);
	private static final BlockPos RESPONDER_B_POS = new BlockPos(5, 0, 3);
	private static final BlockPos LEADER_ALERT_POS = new BlockPos(3, 0, 5);

	@GameTest(environment = LEVEL_TWO, skyAccess = true, maxTicks = 1800, padding = 16)
	public void leaderWithPlayerTargetLosesItAndKeepsDistanceAtLevelTwo(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob leader = spawnLeader(context, LEADER_POS);
		context.assertTrue(MobDifficulty.level(leader) == 2, "Midnight of the first day should be level 2, not "
				+ MobDifficulty.level(leader));
		ServerPlayer player = spawnSurvivalPlayer(context, leader, -4, 0);
		buildFloor(context, player.getX(), player.getY(), player.getZ(), 16);
		ServerLevel level = context.getLevel();
		int chunkX = ((int) Math.floor(player.getX())) >> 4;
		int chunkZ = ((int) Math.floor(player.getZ())) >> 4;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				level.setChunkForced(chunkX + dx, chunkZ + dz, true);
			}
		}
		Runnable cleanup = () -> {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					level.setChunkForced(chunkX + dx, chunkZ + dz, false);
				}
			}
			removePlayer(context, player);
			leader.discard();
		};
		leader.setTarget(player);
		context.assertTrue(leader.getTarget() == player, "The leader should start with the player target");

		waitFor(context, "the leader to lose the player target and keep its distance", () -> {
			double distance = horizontalDistance(leader, player);
			return leader.getTarget() == null && distance >= 8.0 && distance <= 14.5;
		}, 600, () -> {
			double distance = horizontalDistance(leader, player);
			context.assertTrue(distance >= 8.0 && distance <= 14.5,
					"The leader should hold about 10 to 14 blocks away, at " + distance);
			context.assertTrue(leader.getTarget() == null, "A leader must not keep a player target");
			GameTestWait.holdsFor(context, 60, () -> {
				double later = horizontalDistance(leader, player);
				context.assertTrue(leader.getTarget() == null, "The leader must stay without a target");
				context.assertTrue(later >= 8.0 && later <= 15.0,
						"The leader should stay around 10 to 14 blocks away, at " + later);
			}, () -> {
				cleanup.run();
				context.succeed();
			}, cleanup);
		}, () -> {
			cleanup.run();
			context.assertTrue(false, "The leader did not settle in time: target=" + leader.getTarget()
					+ " distance=" + horizontalDistance(leader, player) + " leader=" + leader.position()
					+ " player=" + player.position() + " onGround=" + leader.onGround()
					+ " navDone=" + leader.getNavigation().isDone() + " path="
					+ (leader.getNavigation().getPath() == null ? "null"
							: leader.getNavigation().getPath().getTarget())
					+ " leaderFlag=" + LeaderManager.isLeader(leader));
		});
	}

	@GameTest(environment = TARGET_LEVEL_TWO, skyAccess = true, maxTicks = 1800, padding = 16)
	public void leaderLosesAPlayerTargetItAcquiredAndDoesNotDamageThePlayer(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob leader = spawnLeader(context, LEADER_POS);
		context.assertTrue(MobDifficulty.level(leader) == 2, "Midnight of the first day should be level 2");
		ServerPlayer player = spawnSurvivalPlayer(context, leader, 2, 0);
		buildFloor(context, player.getX(), player.getY(), player.getZ(), 8);
		leader.setTarget(player);
		context.assertTrue(leader.getTarget() == player, "The leader should start with the player target");
		float startHealth = player.getHealth();

		GameTestWait.waitFor(context, "the leader to lose the target it just acquired", () -> leader.getTarget() == null,
				60, () -> GameTestWait.holdsFor(context, 60, () -> {
					context.assertTrue(leader.getTarget() == null,
							"A leader with vanilla target goals must not keep or re-acquire a player target");
					context.assertTrue(player.getHealth() >= startHealth,
							"A leader must not damage the player. Health went from " + startHealth + " to "
									+ player.getHealth());
				}, () -> {
					removePlayer(context, player);
					context.succeed();
				}, () -> removePlayer(context, player)), () -> {
					removePlayer(context, player);
					context.assertTrue(false, "The leader did not lose its target in time: " + leader.getTarget());
				});
	}

	@GameTest(environment = ORDINARY_LEVEL_TWO, skyAccess = true, maxTicks = 1800, padding = 16)
	public void ordinaryZombieStillAttacksNormally(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		ServerLevel level = context.getLevel();
		Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
		context.assertTrue(zombie != null, "The ordinary zombie should be created");
		Vec3 absolute = context.absoluteVec(Vec3.atBottomCenterOf(LEADER_POS));
		zombie.snapTo(absolute.x, absolute.y, absolute.z, 0.0F, 0.0F);
		context.assertTrue(level.addFreshEntity(zombie), "The ordinary zombie should be added to the world");
		ServerPlayer player = spawnSurvivalPlayer(context, zombie, -3, 0);
		buildFloor(context, player.getX(), player.getY(), player.getZ(), 12);
		zombie.setTarget(player);

		waitFor(context, "the ordinary zombie to attack the player", () -> zombie.getTarget() == player
				&& player.getHealth() < player.getMaxHealth(), 200, () -> {
			context.assertTrue(zombie.getTarget() == player,
					"An ordinary zombie must keep its player target and attack normally");
			context.assertTrue(player.getHealth() < player.getMaxHealth(), "The player should have been hit");
			removePlayer(context, player);
			context.succeed();
		});
	}

	@GameTest(environment = HIT_LEVEL_TWO, skyAccess = true, maxTicks = 1800, padding = 16)
	public void hitOnALeaderDoesNotMakeItTargetThePlayerBack(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob leader = spawnLeader(context, LEADER_POS);
		ServerPlayer player = spawnSurvivalPlayer(context, leader, -2, 0);
		buildFloor(context, player.getX(), player.getY(), player.getZ(), 10);
		context.assertTrue(leader.getTarget() == null, "The leader starts without a target");

		context.assertTrue(leader.hurtServer(context.getLevel(),
				context.getLevel().damageSources().playerAttack(player), 1.0F), "The hit should land");
		context.assertTrue(leader.getTarget() == null, "A hit on a leader must not make it target the player");
		context.assertTrue(LeaderManager.isLeader(leader), "The leader should keep working as a leader");
		GameTestWait.holdsFor(context, 60, () -> {
			context.assertTrue(leader.getTarget() == null, "The leader must not re-acquire the player later");
			context.assertTrue(LeaderManager.isLeader(leader), "The leader should stay a leader while alive");
		}, () -> {
			removePlayer(context, player);
			context.succeed();
		}, () -> removePlayer(context, player));
	}

	@GameTest(environment = ALERT_STRENGTH, skyAccess = true, maxTicks = 1800, padding = 16)
	public void leaderTenBlocksFromAHitStillStrengthensTheAlert(GameTestHelper context) {
		withConfig(context, Map.of("reinforcements", Map.of(
				"reinforcementChance", 1.0,
				"reinforcementChanceHigh", 1.0,
				"reinforcementChanceNoLeader", 1.0,
				"leaderChance", 0.0)), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			Mob victim = spawnMonster(context, EntityTypes.SKELETON, VICTIM_POS);
			List<Mob> skeletons = new ArrayList<>();
			skeletons.add(victim);
			int[][] offsets = {{1, 0}, {2, 0}, {0, 1}, {1, 1}, {2, 1}, {0, 2}, {1, 2}, {2, 2}};
			for (int[] offset : offsets) {
				skeletons.add(spawnMonster(context, EntityTypes.SKELETON,
						new BlockPos(3 + offset[0], 0, 3 + offset[1])));
			}
			ServerPlayer player = spawnSurvivalPlayer(context, victim, 0, -2);
			buildFloor(context, player.getX(), player.getY(), player.getZ(), 14);
			Mob leader = spawnLeaderAt(context, victim.getX() + 10.0, player.getY(), victim.getZ());
			context.assertTrue(horizontalDistance(leader, victim) >= 9.9 && horizontalDistance(leader, victim) <= 10.1,
					"The leader should be 10 blocks from the hit");
			context.assertTrue(MobDifficulty.level(victim) == 2, "Midnight should be level 2");

			context.assertTrue(hit(context, victim, player), "The hit should land");
			int alerted = countSkeletonsTargeting(skeletons, victim, player);
			context.assertTrue(alerted == 6,
					"A leader 10 blocks from the hit should strengthen the alert to the cap of 6, not " + alerted);
			done.run();
			context.succeed();
		});
	}

	@GameTest(environment = ALERT_COOLDOWN, skyAccess = true, maxTicks = 1800, padding = 16)
	public void aSecondHitWithinTheLeaderCooldownAlertsNobodyAndAfterItAlertsAgain(GameTestHelper context) {
		withConfig(context, Map.of("reinforcements", Map.of(
				"reinforcementChance", 1.0,
				"reinforcementChanceHigh", 1.0,
				"reinforcementChanceNoLeader", 1.0,
				"leaderChance", 0.0,
				"leaderAlertCooldownTicks", 60)), done -> {
			setClock(context, MIDNIGHT_OF_DAY);
			spawnLeaderStatic(context, LEADER_ALERT_POS);
			Mob victim = spawnMonster(context, EntityTypes.ZOMBIE, VICTIM_POS);
			Mob victimTwo = spawnMonster(context, EntityTypes.ZOMBIE, new BlockPos(2, 0, 3));
			Mob responderA = spawnMonster(context, EntityTypes.ZOMBIE, RESPONDER_A_POS);
			ServerPlayer player = spawnSurvivalPlayer(context, victim, 0, -2);
			buildFloor(context, player.getX(), player.getY(), player.getZ(), 10);
			context.assertTrue(MobDifficulty.level(victim) == 2, "Midnight should be level 2");

			context.assertTrue(hit(context, victim, player), "The first hit should land");
			context.assertTrue(responderA.getTarget() == player,
					"The first hit should alert a nearby same-type monster with the leader");

			Mob responderB = spawnMonster(context, EntityTypes.ZOMBIE, RESPONDER_B_POS);
			context.assertTrue(hit(context, victimTwo, player), "The second hit should land");
			long now = context.getLevel().getServer().overworld().getGameTime();
			context.assertTrue(responderB.getTarget() == null,
					"A hit near the leader within its cooldown must alert nobody");
			context.assertTrue(MemoryStore.memory(responderB).attacker(now, 45L * 20L) == null,
					"A hit near the leader within its cooldown must not even remember the attacker");

			long cooldownStarted = context.getLevel().getServer().overworld().getGameTime();
			waitFor(context, "the leader alert cooldown to pass",
					() -> context.getLevel().getServer().overworld().getGameTime() >= cooldownStarted + 75, 300, () -> {
						try {
							context.assertTrue(hit(context, victimTwo, player), "The third hit should land");
							context.assertTrue(responderB.getTarget() == player,
									"After the leader cooldown ends a hit should alert the group again");
							done.run();
							context.succeed();
						} catch (Throwable t) {
							done.run();
							rethrow(t);
						} finally {
							removePlayer(context, player);
						}
					}, () -> {
						done.run();
						removePlayer(context, player);
						context.assertTrue(false, "The leader alert cooldown did not pass in time");
					});
		});
	}

	private static Mob spawnLeader(GameTestHelper context, BlockPos pos) {
		ServerLevel level = context.getLevel();
		Zombie leader = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
		context.assertTrue(leader != null, "The leader should be created");
		leader.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE)
				.addOrReplacePermanentModifier(new AttributeModifier(LeaderManager.LEADER_ZOMBIE_BONUS_ID, 0.75,
						AttributeModifier.Operation.ADD_VALUE));
		Vec3 absolute = context.absoluteVec(Vec3.atBottomCenterOf(pos));
		leader.snapTo(absolute.x, absolute.y, absolute.z, 0.0F, 0.0F);
		context.assertTrue(level.addFreshEntity(leader), "The leader should be added to the world");
		context.assertTrue(LeaderManager.isLeader(leader), "The spawned zombie should be a leader");
		return leader;
	}

	private static Mob spawnLeaderStatic(GameTestHelper context, BlockPos pos) {
		Mob mob = spawnLeader(context, pos);
		mob.setNoAi(true);
		return mob;
	}

	private static Mob spawnLeaderAt(GameTestHelper context, double x, double y, double z) {
		ServerLevel level = context.getLevel();
		Zombie leader = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
		context.assertTrue(leader != null, "The leader should be created");
		leader.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE)
				.addOrReplacePermanentModifier(new AttributeModifier(LeaderManager.LEADER_ZOMBIE_BONUS_ID, 0.75,
						AttributeModifier.Operation.ADD_VALUE));
		leader.snapTo(x, y, z, 0.0F, 0.0F);
		context.assertTrue(level.addFreshEntity(leader), "The leader should be added to the world");
		context.assertTrue(LeaderManager.isLeader(leader), "The spawned zombie should be a leader");
		return leader;
	}

	private static Mob spawnMonster(GameTestHelper context, EntityType<? extends Mob> type, BlockPos pos) {
		Mob mob = context.spawnWithNoFreeWill(type, pos);
		clearTargetSelector(mob);
		return mob;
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

	private static boolean hit(GameTestHelper context, Mob mob, Player player) {
		return mob.hurtServer(context.getLevel(), context.getLevel().damageSources().playerAttack(player), 1.0F);
	}

	private static int countSkeletonsTargeting(List<Mob> mobs, Mob victim, Player player) {
		int count = 0;
		for (Mob mob : mobs) {
			if (mob != victim && mob.getTarget() == player) {
				count++;
			}
		}
		return count;
	}

	private static void buildFloor(GameTestHelper context, double px, double py, double pz, int radius) {
		ServerLevel level = context.getLevel();
		int y = (int) Math.floor(py);
		int cx = (int) Math.floor(px);
		int cz = (int) Math.floor(pz);
		for (int x = cx - radius; x <= cx + radius; x++) {
			for (int z = cz - radius; z <= cz + radius; z++) {
				BlockPos below = new BlockPos(x, y - 1, z);
				level.getChunkAt(below);
				level.setBlockAndUpdate(below, Blocks.STONE.defaultBlockState());
				for (int clear = 0; clear <= 4; clear++) {
					level.setBlockAndUpdate(new BlockPos(x, y + clear, z), Blocks.AIR.defaultBlockState());
				}
			}
		}
	}

	private static double horizontalDistance(Mob leader, LivingEntity other) {
		return Math.hypot(leader.getX() - other.getX(), leader.getZ() - other.getZ());
	}

	private static ServerPlayer spawnSurvivalPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "leader-test-player");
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

	private static void removePlayer(GameTestHelper context, ServerPlayer player) {
		if (player != null) {
			context.getLevel().getServer().getPlayerList().remove(player);
		}
	}

	private interface Scenario {
		void run(Runnable done) throws Exception;
	}

	private static void withConfig(GameTestHelper context, Map<String, Map<String, Object>> groups,
			Scenario scenario) {
		ConfigTestLock.acquire(context, () -> {
			Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
			String original;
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
						restoreConfig(context, file, originalRef[0]);
					}
				} catch (RuntimeException ignored) {
				} finally {
					ConfigTestLock.release();
				}
				rethrow(e);
			}
		});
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
		context.assertTrue(
				feedback.stream().anyMatch(message -> message.equals("Smart Mobs config reloaded: 0 corrections")),
				"The reload did not read a valid file. Feedback: " + feedback);
	}

	private static void setClock(GameTestHelper context, long clockTicks) {
		ServerLevel level = context.getLevel();
		level.getServer().clockManager().setTotalTicks(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD),
				clockTicks);
		level.environmentAttributes().invalidateTickCache();
		level.updateSkyBrightness();
		context.assertTrue(level.getOverworldClockTime() == clockTicks,
				"The clock should be at " + clockTicks + ", not " + level.getOverworldClockTime());
	}

	private static void waitFor(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks,
			Runnable then) {
		waitFor(context, what, condition, maxTicks, then, () -> context.assertTrue(false,
				"The game did not settle in time: waited for " + what));
	}

	private static void waitFor(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks,
			Runnable then, Runnable onGiveUp) {
		context.runAfterDelay(1, () -> {
			try {
				if (condition.get()) {
					then.run();
				} else if (maxTicks <= 1) {
					onGiveUp.run();
				} else {
					waitFor(context, what, condition, maxTicks - 1, then, onGiveUp);
				}
			} catch (Throwable t) {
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
