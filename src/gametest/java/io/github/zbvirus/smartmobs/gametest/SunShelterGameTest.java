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
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.sun.SunShelterManager;
import io.github.zbvirus.smartmobs.sun.SunShelterState;

/**
 * Shelter from sunlight on a real server. Each test sets its own clock and pressure level
 * and uses its own test environment. A zombie with no goals is placed in the open, a
 * survival mock player next to it makes the per-player query find it, and the roof is built
 * inside the 8x8 test structure; the light engine's shadow is awaited before the zombie is
 * spawned, so the shade check is stable. The zombie is spawned with its goal and target
 * selectors cleared so nothing but the mod moves it.
 */
public class SunShelterGameTest extends IsolatedGameTest {
	private static final String LEVEL_TWO = "smartmobs-gametest:sun_shelter_level_two";
	private static final String LEVEL_ONE = "smartmobs-gametest:sun_shelter_level_one";
	private static final String LEVEL_TWO_NO_SHADE = "smartmobs-gametest:sun_shelter_no_shade";
	private static final long NOON_OF_DAY = 6000;
	private static final long DAY_EIGHT_NOON = 8 * MobDifficulty.TICKS_PER_DAY + NOON_OF_DAY;
	private static final BlockPos MOB_POS = new BlockPos(1, 0, 2);

	@GameTest(environment = LEVEL_TWO, skyAccess = true, maxTicks = 1800)
	public void burningZombieAtNoonAtLevelTwoMovesUnderTheRoof(GameTestHelper context) {
		buildRoof(context);
		waitFor(context, "the roof's shadow to settle",
				() -> !context.getLevel().canSeeSky(context.absolutePos(new BlockPos(5, 1, 2))), 200, () -> {
					setClock(context, DAY_EIGHT_NOON);
					Mob zombie = spawnZombie(context, MOB_POS);
					context.assertTrue(MobDifficulty.level(zombie) == 2, "Noon of day 8 should be level 2, not "
							+ MobDifficulty.level(zombie));
					spawnSurvivalPlayer(context, zombie, 0, -2);
					double startX = zombie.getX();
					double startZ = zombie.getZ();

					waitFor(context, "the shelter run to start", () -> SunShelterManager.isSheltering(zombie), 200,
							() -> {
								SunShelterState state = SunShelterManager.shelterState(zombie);
								context.assertTrue(state != null && state.level() == 2,
										"The shelter run should keep the level it started with");
								waitFor(context, "the zombie to reach the roof's shade and the run to end",
										() -> !SunShelterManager.isSheltering(zombie)
												&& !context.getLevel().canSeeSky(BlockPos.containing(zombie.getEyePosition())),
										220, () -> {
											BlockPos min = context.absolutePos(new BlockPos(4, 0, 0));
											BlockPos max = context.absolutePos(new BlockPos(7, 0, 4));
											context.assertFalse(
													context.getLevel().canSeeSky(
															BlockPos.containing(zombie.getEyePosition())),
													"The zombie should end up under the roof where sky light misses it");
											context.assertTrue(zombie.getX() >= min.getX()
													&& zombie.getX() <= max.getX() + 1
													&& zombie.getZ() >= min.getZ()
													&& zombie.getZ() <= max.getZ() + 1,
													"The zombie should be under the roof inside the test structure at ("
															+ zombie.getX() + ", " + zombie.getZ() + ")");
											context.assertTrue(zombie.getX() > startX + 1.5,
													"The zombie should have moved toward the roof. Moved from x=" + startX
															+ " to x=" + zombie.getX());
											context.assertTrue(Math.abs(zombie.getZ() - startZ) < 3.0,
													"The zombie should stay on its side of the structure toward the roof");
											context.succeed();
										});
							});
				});
	}

	@GameTest(environment = LEVEL_ONE, skyAccess = true, maxTicks = 1800)
	public void levelOneZombieIsNotSteeredToTheRoofByTheMod(GameTestHelper context) {
		buildRoof(context);
		waitFor(context, "the roof's shadow to settle",
				() -> !context.getLevel().canSeeSky(context.absolutePos(new BlockPos(5, 1, 2))), 200, () -> {
					setClock(context, NOON_OF_DAY);
					Mob zombie = spawnZombie(context, MOB_POS);
					context.assertTrue(MobDifficulty.level(zombie) == 1, "Noon of the first day should be level 1, not "
							+ MobDifficulty.level(zombie));
					spawnSurvivalPlayer(context, zombie, 0, -2);
					double startX = zombie.getX();

					GameTestWait.holdsFor(context, 160, () -> {
						context.assertFalse(SunShelterManager.isSheltering(zombie),
								"At level 1 the mod must not start a shelter run");
						context.assertTrue(SunShelterManager.shelterState(zombie) == null,
								"At level 1 the mod must keep no shelter state");
						context.assertTrue(zombie.getX() < startX + 0.5,
								"At level 1 the zombie must not move toward the roof. Moved from x=" + startX + " to x="
										+ zombie.getX());
					}, context::succeed);
				});
	}

	@GameTest(environment = LEVEL_TWO_NO_SHADE, skyAccess = true, maxTicks = 1800)
	public void burningZombieWithNoShadeWithinRangeIsNotSteered(GameTestHelper context) {
		setClock(context, DAY_EIGHT_NOON);
		Mob zombie = spawnZombie(context, new BlockPos(4, 0, 4));
		context.assertTrue(MobDifficulty.level(zombie) == 2, "Noon of day 8 should be level 2, not "
				+ MobDifficulty.level(zombie));
		spawnSurvivalPlayer(context, zombie, 0, -2);
		double startX = zombie.getX();

		GameTestWait.holdsFor(context, 160, () -> {
			context.assertFalse(SunShelterManager.isSheltering(zombie),
					"With no shade or water in range the mod must not start a shelter run");
			context.assertTrue(SunShelterManager.shelterState(zombie) == null,
					"With no shelter point the mod must keep no shelter state");
			context.assertTrue(zombie.getX() < startX + 0.5,
					"The zombie must not be steered with no shade in range. Moved from x=" + startX + " to x="
							+ zombie.getX());
		}, context::succeed);
	}

	/** A stone roof over the right half of the test structure, three blocks above the floor. */
	private static void buildRoof(GameTestHelper context) {
		for (int x = 4; x <= 7; x++) {
			for (int z = 0; z <= 4; z++) {
				context.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
			}
		}
	}

	private static Mob spawnZombie(GameTestHelper context, BlockPos pos) {
		Mob mob = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, pos);
		// The no-free-will spawn removes the goal selector but not the target selector;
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
		GameProfile profile = new GameProfile(UUID.randomUUID(), "sun-shelter-test-player");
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

	private static void setClock(GameTestHelper context, long clockTicks) {
		ServerLevel level = context.getLevel();
		level.getServer().clockManager().setTotalTicks(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD), clockTicks);
		level.environmentAttributes().invalidateTickCache();
		level.updateSkyBrightness();
		context.assertTrue(level.getOverworldClockTime() == clockTicks, "The clock should be at " + clockTicks + ", not "
				+ level.getOverworldClockTime());
	}

	/**
	 * Runs the check on every tick until the condition holds, then continues, or until the
	 * tick budget is used, then gives up. Every step schedules a new runnable because the
	 * framework keys its schedule by the runnable.
	 */
	private static void waitFor(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks,
			Runnable then) {
		context.runAfterDelay(1, () -> waitForStep(context, what, condition, maxTicks, then));
	}

	private static void waitForStep(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks,
			Runnable then) {
		if (condition.get()) {
			then.run();
		} else if (maxTicks <= 1) {
			context.assertTrue(false, "The game did not settle in time: waited for " + what);
		} else {
			context.runAfterDelay(1, () -> waitForStep(context, what, condition, maxTicks - 1, then));
		}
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
