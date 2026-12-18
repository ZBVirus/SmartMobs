package io.github.zbvirus.smartmobs.gametest;

import java.util.UUID;
import java.util.function.Supplier;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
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
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;

import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.flank.FlankManager;
import io.github.zbvirus.smartmobs.reinforcements.LeaderManager;

/**
 * Flanking and encircling on a real server. Each test sets its own clock and pressure
 * level. The zombies are spawned without free will and with the target selector cleared,
 * so only the mod's navigation moves them. The leader is a vanilla leader zombie made
 * explicitly with the {@code leader_zombie_bonus} modifier. A survival mock player is the
 * shared target. Lateral offset is measured from each zombie's straight line to the
 * player at the start of the test.
 */
public class FlankGameTest extends IsolatedGameTest {
	private static final String LEVEL_TWO = "smartmobs-gametest:flank_level_two";
	private static final String LEVEL_ONE = "smartmobs-gametest:flank_level_one";
	private static final String NO_LEADER = "smartmobs-gametest:flank_no_leader";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final BlockPos ZOMBIE_A_POS = new BlockPos(4, 0, 4);
	private static final BlockPos ZOMBIE_B_POS = new BlockPos(5, 0, 5);
	private static final BlockPos ZOMBIE_C_POS = new BlockPos(3, 0, 6);
	private static final BlockPos LEADER_POS = new BlockPos(0, 0, 1);

	@GameTest(environment = LEVEL_TWO, skyAccess = true, maxTicks = 1800, padding = 16)
	public void threeZombiesWithALeaderApproachFromDifferentSides(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob zombieA = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_A_POS);
		Mob zombieB = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_B_POS);
		Mob zombieC = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_C_POS);
		spawnLeader(context, LEADER_POS);
		context.assertTrue(MobDifficulty.level(zombieA) == 2, "Midnight of the first day should be level 2, not "
				+ MobDifficulty.level(zombieA));
		Player target = spawnSurvivalPlayer(context, zombieA, 0, -3);
		zombieA.setTarget(target);
		zombieB.setTarget(target);
		zombieC.setTarget(target);

		double[] start = {
				zombieA.getX(), zombieA.getZ(),
				zombieB.getX(), zombieB.getZ(),
				zombieC.getX(), zombieC.getZ()
		};
		double startAx = target.getX();
		double startAz = target.getZ();

		Runnable done = () -> {
		};
		waitFor(context, done, "flanking to start", () -> FlankManager.isFlanking(zombieA)
				&& FlankManager.isFlanking(zombieB) && FlankManager.isFlanking(zombieC), 200, () -> {
					context.assertTrue(FlankManager.flankingLevel(zombieA) == 2
							&& FlankManager.flankingLevel(zombieB) == 2
							&& FlankManager.flankingLevel(zombieC) == 2,
							"Flanking should keep the level it started with");
					waitFor(context, done, "the three zombies to diverge laterally", () -> {
						double lateralB = lateral(zombieB, start, 2, startAx, startAz);
						double lateralC = lateral(zombieC, start, 4, startAx, startAz);
						return lateralB > 0.6 && lateralC < -0.6;
					}, 200, () -> {
						double lateralA = lateral(zombieA, start, 0, startAx, startAz);
						double lateralB = lateral(zombieB, start, 2, startAx, startAz);
						double lateralC = lateral(zombieC, start, 4, startAx, startAz);
						double spread = Math.max(lateralA, Math.max(lateralB, lateralC))
								- Math.min(lateralA, Math.min(lateralB, lateralC));
						context.assertTrue(spread > 1.2, "The three zombies should approach from different sides. Lateral offsets: "
								+ lateralA + ", " + lateralB + ", " + lateralC);
						context.assertTrue(lateralB > 0.6 && lateralC < -0.6,
								"The +90 and -90 flankers should take opposite sides of the straight line. Lateral offsets: "
										+ lateralA + ", " + lateralB + ", " + lateralC);
						context.assertTrue(zombieA.getTarget() == target && zombieB.getTarget() == target
								&& zombieC.getTarget() == target, "Flanking must not clear the target");
						context.succeed();
					});
				});
	}

	@GameTest(environment = NO_LEADER, skyAccess = true, maxTicks = 1800)
	public void withoutALeaderTheZombiesDoNotFlank(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob zombieA = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_A_POS);
		Mob zombieB = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_B_POS);
		Mob zombieC = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_C_POS);
		context.assertTrue(MobDifficulty.level(zombieA) == 2, "Midnight of the first day should be level 2, not "
				+ MobDifficulty.level(zombieA));
		Player target = spawnSurvivalPlayer(context, zombieA, 0, -3);
		zombieA.setTarget(target);
		zombieB.setTarget(target);
		zombieC.setTarget(target);
		double startAX = zombieA.getX();
		double startAZ = zombieA.getZ();
		double startBX = zombieB.getX();
		double startBZ = zombieB.getZ();
		double startCX = zombieC.getX();
		double startCZ = zombieC.getZ();

		GameTestWait.holdsFor(context, 120, () -> {
			context.assertFalse(FlankManager.isFlanking(zombieA), "Without a leader a zombie must not be steered");
			context.assertFalse(FlankManager.isFlanking(zombieB), "Without a leader a zombie must not be steered");
			context.assertFalse(FlankManager.isFlanking(zombieC), "Without a leader a zombie must not be steered");
			context.assertTrue(Math.hypot(zombieA.getX() - startAX, zombieA.getZ() - startAZ) < 0.5,
					"Without a leader the zombie must not move by the mod");
			context.assertTrue(Math.hypot(zombieB.getX() - startBX, zombieB.getZ() - startBZ) < 0.5,
					"Without a leader the zombie must not move by the mod");
			context.assertTrue(Math.hypot(zombieC.getX() - startCX, zombieC.getZ() - startCZ) < 0.5,
					"Without a leader the zombie must not move by the mod");
		}, context::succeed);
	}

	@GameTest(environment = LEVEL_ONE, skyAccess = true, maxTicks = 1800, padding = 16)
	public void levelOneNothingIsSteered(GameTestHelper context) {
		setClock(context, NOON_OF_DAY);
		Mob zombieA = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_A_POS);
		Mob zombieB = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_B_POS);
		Mob zombieC = spawnMonster(context, EntityTypes.ZOMBIE, ZOMBIE_C_POS);
		spawnLeader(context, LEADER_POS);
		context.assertTrue(MobDifficulty.level(zombieA) == 1, "Noon of the first day should be level 1, not "
				+ MobDifficulty.level(zombieA));
		Player target = spawnSurvivalPlayer(context, zombieA, 0, -3);
		zombieA.setTarget(target);
		zombieB.setTarget(target);
		zombieC.setTarget(target);
		double startAX = zombieA.getX();
		double startAZ = zombieA.getZ();
		double startBX = zombieB.getX();
		double startBZ = zombieB.getZ();
		double startCX = zombieC.getX();
		double startCZ = zombieC.getZ();

		GameTestWait.holdsFor(context, 120, () -> {
			context.assertFalse(FlankManager.isFlanking(zombieA), "At level 1 a zombie must not be steered");
			context.assertFalse(FlankManager.isFlanking(zombieB), "At level 1 a zombie must not be steered");
			context.assertFalse(FlankManager.isFlanking(zombieC), "At level 1 a zombie must not be steered");
			context.assertTrue(Math.hypot(zombieA.getX() - startAX, zombieA.getZ() - startAZ) < 0.5,
					"At level 1 the zombie must not move by the mod");
			context.assertTrue(Math.hypot(zombieB.getX() - startBX, zombieB.getZ() - startBZ) < 0.5,
					"At level 1 the zombie must not move by the mod");
			context.assertTrue(Math.hypot(zombieC.getX() - startCX, zombieC.getZ() - startCZ) < 0.5,
					"At level 1 the zombie must not move by the mod");
		}, context::succeed);
	}

	/**
	 * Signed perpendicular distance of the zombie from the straight line between the
	 * player's position and the zombie's starting position, positive to the +90 side.
	 */
	private static double lateral(Mob mob, double[] start, int index, double targetX, double targetZ) {
		double startX = start[index];
		double startZ = start[index + 1];
		double ux = startX - targetX;
		double uz = startZ - targetZ;
		double length = Math.hypot(ux, uz);
		ux /= length;
		uz /= length;
		double perpX = -uz;
		double perpZ = ux;
		return (mob.getX() - targetX) * perpX + (mob.getZ() - targetZ) * perpZ;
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
		GameProfile profile = new GameProfile(UUID.randomUUID(), "flank-test-player");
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

	private static void waitFor(GameTestHelper context, Runnable done, String what, Supplier<Boolean> condition,
			int maxTicks, Runnable then) {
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
