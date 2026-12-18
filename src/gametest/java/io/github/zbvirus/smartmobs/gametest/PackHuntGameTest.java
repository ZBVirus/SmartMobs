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
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;

import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.pack.PackHuntManager;
import io.github.zbvirus.smartmobs.pack.PackHuntRules;

/**
 * Pack hunting on a real server. Each test sets its own clock and pressure level. The
 * wolves, sheep and mock survival player are spawned in the test; the nearer wolf is
 * spawned without free will and with its target selector cleared so only the mod moves it,
 * and the other wolf keeps its vanilla melee chase with its target selector cleared. The
 * cut-off point is checked to lie on the far side of the sheep from the other wolf, and
 * the nearer wolf is checked to move laterally off the straight line to the sheep.
 */
public class PackHuntGameTest extends IsolatedGameTest {
	private static final String LEVEL_TWO = "smartmobs-gametest:pack_hunt_level_two";
	private static final String LEVEL_ONE = "smartmobs-gametest:pack_hunt_level_one";
	private static final String LEVEL_TWO_LONE = "smartmobs-gametest:pack_hunt_lone";
	private static final String LEVEL_TWO_TAMED = "smartmobs-gametest:pack_hunt_tamed";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final BlockPos SHEEP_POS = new BlockPos(3, 0, 4);
	private static final BlockPos NEAR_WOLF_POS = new BlockPos(2, 0, 1);
	private static final BlockPos FAR_WOLF_POS = new BlockPos(0, 0, 6);

	@GameTest(environment = LEVEL_TWO, skyAccess = true, maxTicks = 1800)
	public void twoWildWolvesCutOffTheSheepAndTheOtherChases(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob sheep = context.spawnWithNoFreeWill(EntityTypes.SHEEP, SHEEP_POS);
		Mob nearWolf = spawnControlledWolf(context, NEAR_WOLF_POS);
		Mob farWolf = spawnChasingWolf(context, FAR_WOLF_POS);
		farWolf.setNoAi(true);
		context.assertTrue(MobDifficulty.level(nearWolf) == 2, "Midnight of the first day should be level 2, not "
				+ MobDifficulty.level(nearWolf));
		Player player = spawnSurvivalPlayer(context, sheep, 2, -2);
		nearWolf.setTarget(sheep);
		farWolf.setTarget(sheep);
		double startNearX = nearWolf.getX();
		double startNearZ = nearWolf.getZ();
		double startFarX = farWolf.getX();
		double startFarZ = farWolf.getZ();
		double sheepX = sheep.getX();
		double sheepZ = sheep.getZ();
		double startFarDistance = Math.hypot(farWolf.getX() - sheepX, farWolf.getZ() - sheepZ);

		Runnable done = () -> {
		};
		waitFor(context, done, "the nearer wolf to take the cut-off role", () -> PackHuntManager.isCuttingOff(nearWolf),
				200, () -> {
					context.assertTrue(PackHuntManager.cuttingOffLevel(nearWolf) == 2,
							"The cut-off should keep the level it started with");
					PackHuntRules.Point point = PackHuntManager.cutOffPoint(nearWolf);
					context.assertTrue(point != null, "The cut-off wolf should have a safe cut-off point");
					double pointDistance = Math.hypot(point.x() - sheep.getX(), point.z() - sheep.getZ());
					context.assertTrue(Math.abs(pointDistance - 4.0) < 0.75,
							"The cut-off point should lie the intercept distance from the sheep, was " + pointDistance);
					double awayX = sheep.getX() - startFarX;
					double awayZ = sheep.getZ() - startFarZ;
					double toPointX = point.x() - sheep.getX();
					double toPointZ = point.z() - sheep.getZ();
					context.assertTrue(awayX * toPointX + awayZ * toPointZ > 0.0,
							"The cut-off point should lie on the far side of the sheep from the other wolf. Expected away ("
									+ awayX + ", " + awayZ + "), point offset (" + toPointX + ", " + toPointZ + ")");
					context.assertFalse(PackHuntManager.isCuttingOff(farWolf),
							"The other wolf must keep its normal chase and not be steered");
					context.assertTrue(nearWolf.getTarget() == sheep && farWolf.getTarget() == sheep,
							"Pack hunting must not set or clear a target");
					farWolf.setNoAi(false);
					waitFor(context, done, "the cut-off wolf to move laterally and the other wolf to chase", () -> {
						double lateral = lateral(nearWolf, startNearX, startNearZ, sheepX, sheepZ);
						double pointNow = Math.hypot(nearWolf.getX() - point.x(), nearWolf.getZ() - point.z());
						double startPoint = Math.hypot(startNearX - point.x(), startNearZ - point.z());
						double farDistance = Math.hypot(farWolf.getX() - sheep.getX(), farWolf.getZ() - sheep.getZ());
						return Math.abs(lateral) > 0.35 && pointNow < startPoint - 0.4 && farDistance < startFarDistance - 0.25;
					}, 400, () -> {
						double lateral = lateral(nearWolf, startNearX, startNearZ, sheepX, sheepZ);
						double farDistance = Math.hypot(farWolf.getX() - sheep.getX(), farWolf.getZ() - sheep.getZ());
						context.assertTrue(Math.abs(lateral) > 0.35,
								"The nearer wolf should move off the straight line to the sheep toward the far side. Lateral: "
										+ lateral);
						context.assertTrue(farDistance < startFarDistance - 0.25,
								"The other wolf should keep chasing the sheep. Distance went from " + startFarDistance
										+ " to " + farDistance);
						context.assertFalse(PackHuntManager.isCuttingOff(farWolf),
								"The chasing wolf must still not be steered");
						context.assertTrue(nearWolf.getTarget() == sheep && farWolf.getTarget() == sheep,
								"Pack hunting must not set or clear a target");
						context.succeed();
					});
				});
	}

	@GameTest(environment = LEVEL_TWO_LONE, skyAccess = true, maxTicks = 1800)
	public void aSingleWolfAloneIsNotSteered(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob sheep = context.spawnWithNoFreeWill(EntityTypes.SHEEP, SHEEP_POS);
		Mob wolf = spawnControlledWolf(context, NEAR_WOLF_POS);
		context.assertTrue(MobDifficulty.level(wolf) == 2, "Midnight of the first day should be level 2, not "
				+ MobDifficulty.level(wolf));
		spawnSurvivalPlayer(context, sheep, 2, -2);
		wolf.setTarget(sheep);
		double startX = wolf.getX();
		double startZ = wolf.getZ();

		GameTestWait.holdsFor(context, 120, () -> {
			context.assertFalse(PackHuntManager.isCuttingOff(wolf), "A lone wolf must not be steered as a pack");
			context.assertTrue(Math.hypot(wolf.getX() - startX, wolf.getZ() - startZ) < 0.5,
					"A lone wolf must not move by the mod");
			context.assertTrue(wolf.getTarget() == sheep, "A lone wolf keeps its target");
		}, context::succeed);
	}

	@GameTest(environment = LEVEL_ONE, skyAccess = true, maxTicks = 1800)
	public void atLevelOneNothingIsSteered(GameTestHelper context) {
		setClock(context, NOON_OF_DAY);
		Mob sheep = context.spawnWithNoFreeWill(EntityTypes.SHEEP, SHEEP_POS);
		Mob nearWolf = spawnControlledWolf(context, NEAR_WOLF_POS);
		Mob farWolf = spawnControlledWolf(context, FAR_WOLF_POS);
		context.assertTrue(MobDifficulty.level(nearWolf) == 1, "Noon of the first day should be level 1, not "
				+ MobDifficulty.level(nearWolf));
		spawnSurvivalPlayer(context, sheep, 2, -2);
		nearWolf.setTarget(sheep);
		farWolf.setTarget(sheep);
		double startNearX = nearWolf.getX();
		double startNearZ = nearWolf.getZ();
		double startFarX = farWolf.getX();
		double startFarZ = farWolf.getZ();

		GameTestWait.holdsFor(context, 120, () -> {
			context.assertFalse(PackHuntManager.isCuttingOff(nearWolf), "At level 1 no wolf must be steered");
			context.assertFalse(PackHuntManager.isCuttingOff(farWolf), "At level 1 no wolf must be steered");
			context.assertTrue(Math.hypot(nearWolf.getX() - startNearX, nearWolf.getZ() - startNearZ) < 0.5,
					"At level 1 the wolf must not move by the mod");
			context.assertTrue(Math.hypot(farWolf.getX() - startFarX, farWolf.getZ() - startFarZ) < 0.5,
					"At level 1 the wolf must not move by the mod");
		}, context::succeed);
	}

	@GameTest(environment = LEVEL_TWO_TAMED, skyAccess = true, maxTicks = 1800)
	public void aTamedWolfIsNotSteered(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob sheep = context.spawnWithNoFreeWill(EntityTypes.SHEEP, SHEEP_POS);
		Mob firstWolf = spawnControlledWolf(context, NEAR_WOLF_POS);
		Mob secondWolf = spawnControlledWolf(context, FAR_WOLF_POS);
		((TamableAnimal) firstWolf).setTame(true, false);
		((TamableAnimal) secondWolf).setTame(true, false);
		context.assertTrue(((TamableAnimal) firstWolf).isTame() && ((TamableAnimal) secondWolf).isTame(),
				"The wolves should be tamed");
		context.assertTrue(MobDifficulty.level(firstWolf) == 2, "Midnight of the first day should be level 2, not "
				+ MobDifficulty.level(firstWolf));
		spawnSurvivalPlayer(context, sheep, 2, -2);
		firstWolf.setTarget(sheep);
		secondWolf.setTarget(sheep);
		double startFirstX = firstWolf.getX();
		double startFirstZ = firstWolf.getZ();
		double startSecondX = secondWolf.getX();
		double startSecondZ = secondWolf.getZ();

		GameTestWait.holdsFor(context, 120, () -> {
			context.assertFalse(PackHuntManager.isCuttingOff(firstWolf), "A tamed wolf must never join a pack");
			context.assertFalse(PackHuntManager.isCuttingOff(secondWolf), "A tamed wolf must never join a pack");
			context.assertTrue(Math.hypot(firstWolf.getX() - startFirstX, firstWolf.getZ() - startFirstZ) < 0.5,
					"A tamed wolf must not move by the mod");
			context.assertTrue(Math.hypot(secondWolf.getX() - startSecondX, secondWolf.getZ() - startSecondZ) < 0.5,
					"A tamed wolf must not move by the mod");
		}, context::succeed);
	}

	/** Signed perpendicular distance from the straight line from the start point to the sheep. */
	private static double lateral(Mob mob, double startX, double startZ, double preyX, double preyZ) {
		double ux = preyX - startX;
		double uz = preyZ - startZ;
		double length = Math.hypot(ux, uz);
		ux /= length;
		uz /= length;
		double perpX = -uz;
		double perpZ = ux;
		return (mob.getX() - preyX) * perpX + (mob.getZ() - preyZ) * perpZ;
	}

	/** A wolf with no goals at all and an empty target selector, so only the mod's navigation moves it. */
	private static Mob spawnControlledWolf(GameTestHelper context, BlockPos pos) {
		Mob wolf = context.spawnWithNoFreeWill(EntityTypes.WOLF, pos);
		clearTargetSelector(wolf);
		return wolf;
	}

	/** A wolf that keeps its vanilla melee attack goal but cannot choose another target. */
	private static Mob spawnChasingWolf(GameTestHelper context, BlockPos pos) {
		Mob wolf = context.spawn(EntityTypes.WOLF, pos);
		clearTargetSelector(wolf);
		return wolf;
	}

	private static void clearTargetSelector(Mob mob) {
		try {
			var field = Mob.class.getDeclaredField("targetSelector");
			field.setAccessible(true);
			((net.minecraft.world.entity.ai.goal.GoalSelector) field.get(mob)).removeAllGoals(goal -> true);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}

	private static Player spawnSurvivalPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "pack-hunt-test-player");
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
