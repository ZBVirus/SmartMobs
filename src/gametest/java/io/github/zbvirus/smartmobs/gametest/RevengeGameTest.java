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
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.memory.MobMemory;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.sun.SunShelterManager;

/**
 * The revenge mechanic on a real server. Every test sets its own clock: noon of the first day
 * is level 1 on the empty test structure, midnight is level 2. The zombies are spawned
 * without AI so vanilla goals do not set a target behind the mechanic's back; the tests
 * check only what revenge itself does.
 */
public class RevengeGameTest extends IsolatedGameTest {
	private static final String NOON = "smartmobs-gametest:noon";
	private static final String MIDNIGHT = "smartmobs-gametest:midnight";
	private static final String RETREAT_REVENGE = "smartmobs-gametest:retreat_revenge";
	private static final String MIDNIGHT_HIT = "smartmobs-gametest:midnight_revenge_hit";
	private static final String MIDNIGHT_WALL = "smartmobs-gametest:midnight_revenge_wall";
	private static final String MIDNIGHT_RADIUS = "smartmobs-gametest:midnight_revenge_radius";
	private static final String MIDNIGHT_CREATIVE = "smartmobs-gametest:midnight_revenge_creative";
	private static final String MIDNIGHT_GRUDGE = "smartmobs-gametest:midnight_revenge_grudge";
	private static final String REVENGE_LEVEL_ONE = "smartmobs-gametest:revenge_level_one";
	private static final String REVENGE_SEARCH = "smartmobs-gametest:revenge_search";
	private static final String REVENGE_SHELTER = "smartmobs-gametest:revenge_shelter";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final long DAY_EIGHT_NOON = 8 * MobDifficulty.TICKS_PER_DAY + NOON_OF_DAY;
	private static final BlockPos ZOMBIE_POS = new BlockPos(4, 0, 4);
	private static final BlockPos SEARCH_MOB_POS = new BlockPos(1, 0, 3);
	private static final BlockPos SEARCH_WALL_POS = new BlockPos(3, 0, 3);
	private static final BlockPos SHELTER_MOB_POS = new BlockPos(1, 0, 2);

	@GameTest(environment = MIDNIGHT_HIT, skyAccess = true, maxTicks = 1800)
	public void monsterHitByPlayerTargetsItAtLevelTwo(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
		zombie.setNoAi(true);
		context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight should be level 2");
		Player player = spawnPlayer(context, zombie, 2, 0);

		context.assertTrue(hit(context, zombie, player), "The hit should land");
		context.assertTrue(zombie.getTarget() == player, "At level 2 the zombie should target the player at once");
		context.succeed();
	}

	@GameTest(environment = REVENGE_LEVEL_ONE, skyAccess = true, maxTicks = 1800)
	public void monsterHitByPlayerDoesNotTargetItAtLevelOne(GameTestHelper context) {
		setClock(context, NOON_OF_DAY);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
		zombie.setNoAi(true);
		context.assertTrue(MobDifficulty.level(zombie) == 1, "Noon of the first day should be level 1");
		Player player = spawnPlayer(context, zombie, 2, 0);

		context.assertTrue(hit(context, zombie, player), "The hit should land");
		context.assertTrue(zombie.getTarget() == null, "At level 1 the zombie should not be given a target");
		GameTestWait.holdsFor(context, 60, () -> context.assertTrue(zombie.getTarget() == null,
				"At level 1 nothing is re-acquired either"), context::succeed);
	}

	@GameTest(environment = MIDNIGHT_WALL, skyAccess = true, maxTicks = 1800)
	public void monsterDoesNotReacquireBehindAWallAndDoesWhenTheWallIsGone(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(2, 0, 4));
		zombie.setNoAi(true);
		context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight should be level 2");
		Player player = spawnPlayer(context, zombie, 4, 0);

		context.assertTrue(hit(context, zombie, player), "The hit should land");
		context.assertTrue(zombie.getTarget() == player, "The visible attacker should be targeted at once");

		for (int z = 0; z < 8; z++) {
			for (int y = 0; y <= 2; y++) {
				context.setBlock(new BlockPos(4, y, z), Blocks.STONE);
			}
		}
		zombie.setTarget(null);

		GameTestWait.holdsFor(context, 60, () -> context.assertTrue(zombie.getTarget() == null,
				"A player behind a wall must not be re-acquired"), () -> {
			for (int z = 0; z < 8; z++) {
				for (int y = 0; y <= 2; y++) {
					context.setBlock(new BlockPos(4, y, z), Blocks.AIR);
				}
			}
			waitFor(context, "the zombie to re-acquire the visible player", () -> zombie.getTarget() == player, 200,
					() -> context.succeed());
		});
	}

	@GameTest(environment = MIDNIGHT_RADIUS, skyAccess = true, maxTicks = 1800)
	public void monsterDoesNotReacquireAPlayerFarBeyondTheRadius(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
		zombie.setNoAi(true);
		context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight should be level 2");
		Player player = spawnPlayer(context, zombie, 2, 0);

		context.assertTrue(hit(context, zombie, player), "The hit should land");
		context.assertTrue(zombie.getTarget() == player, "The visible attacker should be targeted at once");

		player.setNoGravity(true);
		player.setPos(zombie.getX(), zombie.getY() + 40, zombie.getZ());
		context.assertTrue(zombie.hasLineOfSight(player), "The player 40 blocks up should still be in clear sight");
		zombie.setTarget(null);

		GameTestWait.holdsFor(context, 60, () -> context.assertTrue(zombie.getTarget() == null,
				"A player 40 blocks away is beyond the 32 block radius"), context::succeed);
	}

	@GameTest(environment = MIDNIGHT_CREATIVE, skyAccess = true, maxTicks = 1800)
	public void creativePlayerIsNeverTargeted(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
		zombie.setNoAi(true);
		context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight should be level 2");
		Player player = spawnPlayer(context, zombie, 2, 0, GameType.CREATIVE);
		context.assertTrue(player.isCreative(), "The mock player should be creative");

		context.assertTrue(hit(context, zombie, player), "The hit should land");
		context.assertTrue(zombie.getTarget() == null, "A creative player must never be targeted on the hit");
		GameTestWait.holdsFor(context, 60, () -> context.assertTrue(zombie.getTarget() == null,
				"A creative player must never be re-acquired either"), context::succeed);
	}

	@GameTest(environment = MIDNIGHT_GRUDGE, skyAccess = true, maxTicks = 1800)
	public void grudgeEndsAfterItsMemoryTime(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
		zombie.setNoAi(true);
		context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight should be level 2");
		Player player = spawnPlayer(context, zombie, 2, 0);

		context.assertTrue(hit(context, zombie, player), "The hit should land");
		long hitTime = context.getLevel().getGameTime();
		long memoryTicks = 45L * 20L;
		zombie.setTarget(null);

		boolean[] sawReacquire = {false};
		clearTargetUntil(context, zombie, player, hitTime + memoryTicks + 20, sawReacquire, () -> {
			GameTestWait.holdsFor(context, 60, () -> {
				context.assertTrue(sawReacquire[0],
						"The zombie should have re-acquired the visible player before the grudge ended");
				context.assertTrue(zombie.getTarget() == null,
						"After 45 seconds the grudge should end and the player should not be re-acquired");
			}, context::succeed);
		});
	}

	@GameTest(environment = RETREAT_REVENGE, skyAccess = true, maxTicks = 1800)
	public void retreatingMonsterIsNotRetargetedByRevenge(GameTestHelper context) {
		setClock(context, 8 * MobDifficulty.TICKS_PER_DAY + MIDNIGHT_OF_DAY);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
		zombie.setNoAi(true);
		context.assertTrue(MobDifficulty.level(zombie) == 3, "Midnight of day 8 should be level 3");
		Player player = spawnPlayer(context, zombie, 2, 0);
		zombie.setHealth(5.0F);

		context.assertTrue(hit(context, zombie, player), "The first hit should land");
		context.assertTrue(RetreatManager.isRetreating(zombie), "A wounded monster at level 3 should retreat");
		context.assertTrue(zombie.getTarget() == null, "A retreat clears the target");

		waitFor(context, "the vanilla damage cooldown to pass while the monster still retreats",
				() -> zombie.damageCooldownTime <= 0 && RetreatManager.isRetreating(zombie), 200, () -> {
					context.assertTrue(RetreatManager.isRetreating(zombie), "The retreat should still be running");
					player.teleportTo(zombie.getX() + 2, zombie.getY(), zombie.getZ());
					context.assertTrue(hit(context, zombie, player), "The second hit should land");
					context.assertTrue(zombie.getTarget() == null,
							"Revenge must not target a retreating monster on the hit");
					context.assertTrue(RetreatManager.isRetreating(zombie),
							"The retreat should still be running after the hit");
					context.succeed();
				});
	}

	@GameTest(environment = REVENGE_SEARCH, skyAccess = true, padding = 16, maxTicks = 1800)
	public void searchingMonsterIsNotRetargetedByRevenge(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE, SEARCH_MOB_POS);
		context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight should be level 2");
		ServerLevel level = context.getLevel();
		BlockPos wall = context.absolutePos(SEARCH_WALL_POS);
		for (int y = 0; y <= 2; y++) {
			level.setBlockAndUpdate(new BlockPos(wall.getX(), wall.getY() + y, wall.getZ()),
					Blocks.STONE.defaultBlockState());
		}

		Player attacker = spawnPlayer(context, zombie, 3, 0);
		attacker.teleportTo(wall.getX() + 1.5, zombie.getY(), wall.getZ() + 0.5);
		context.assertFalse(zombie.hasLineOfSight(attacker), "The wall should hide the attacker");
		context.assertTrue(hit(context, zombie, attacker), "The hit should land");
		context.assertTrue(MemoryStore.memory(zombie).grudgeLevel() > 0, "The hit should record a grudge");

		Player lost = spawnPlayer(context, zombie, -1, -2);
		zombie.setTarget(lost);
		waitFor(context, "the chase tracker to record the lost target", () -> {
			MobMemory memory = MemoryStore.memory(zombie);
			long now = level.getServer().overworld().getGameTime();
			return memory.lastSeenPosition(now, 30L * 20L) != null
					&& lost.getUUID().equals(memory.lastSeenTarget());
		}, 200, () -> {
			context.getLevel().getServer().getPlayerList().remove((ServerPlayer) lost);
			zombie.setTarget(null);
			waitFor(context, "the search to start", () -> SearchManager.isSearching(zombie), 200, () -> {
				attacker.teleportTo(zombie.getX(), zombie.getY(), zombie.getZ() + 2.0);
				context.assertTrue(zombie.hasLineOfSight(attacker), "The attacker should be visible again");
				GameTestWait.holdsFor(context, 40, () -> {
					context.assertTrue(zombie.getTarget() == null,
							"Revenge must not re-target a monster that is searching");
					context.assertTrue(SearchManager.isSearching(zombie),
							"The search must keep running while the attacker is visible");
				}, () -> {
					context.getLevel().getServer().getPlayerList().remove((ServerPlayer) attacker);
					context.succeed();
				});
			});
		});
	}

	@GameTest(environment = REVENGE_SHELTER, skyAccess = true, padding = 16, maxTicks = 1800)
	public void shelteringMonsterIsNotRetargetedByRevenge(GameTestHelper context) {
		buildRoof(context);
		trapZombie(context);
		waitFor(context, "the roof's shadow to settle",
				() -> !context.getLevel().canSeeSky(context.absolutePos(new BlockPos(5, 1, 2))), 200, () -> {
					setClock(context, DAY_EIGHT_NOON);
					Mob zombie = spawnMonster(context, EntityTypes.ZOMBIE, SHELTER_MOB_POS);
					context.assertTrue(MobDifficulty.level(zombie) == 2, "Noon of day 8 should be level 2");
					Player attacker = spawnPlayer(context, zombie, 2.5, 0.5);
					context.assertFalse(zombie.hasLineOfSight(attacker), "The cell wall should hide the attacker");
					context.assertTrue(hit(context, zombie, attacker), "The hit should land");
					context.assertTrue(MemoryStore.memory(zombie).grudgeLevel() > 0, "The hit should record a grudge");
					context.assertTrue(zombie.getTarget() == null, "The hidden attacker must not be targeted");

					waitFor(context, "the zombie to start sheltering from the sun",
							() -> SunShelterManager.isSheltering(zombie), 200, () -> {
								attacker.teleportTo(zombie.getX(), zombie.getY() + 4.0, zombie.getZ());
								context.assertTrue(zombie.hasLineOfSight(attacker),
										"The attacker above the trapped zombie should be visible");
								GameTestWait.holdsFor(context, 30, () -> {
									context.assertTrue(zombie.getTarget() == null,
											"Revenge must not re-target a monster that is sheltering from the sun");
									context.assertTrue(SunShelterManager.isSheltering(zombie),
											"The sun shelter run must keep running");
								}, () -> {
									context.getLevel().getServer().getPlayerList().remove((ServerPlayer) attacker);
									context.succeed();
								});
							});
				});
	}

	private static void buildRoof(GameTestHelper context) {
		for (int x = 4; x <= 7; x++) {
			for (int z = 0; z <= 4; z++) {
				context.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
			}
		}
	}

	private static void trapZombie(GameTestHelper context) {
		for (int y = 0; y <= 2; y++) {
			context.setBlock(new BlockPos(0, y, 2), Blocks.STONE);
			context.setBlock(new BlockPos(2, y, 2), Blocks.STONE);
			context.setBlock(new BlockPos(1, y, 1), Blocks.STONE);
			context.setBlock(new BlockPos(1, y, 3), Blocks.STONE);
		}
	}

	private static Mob spawnMonster(GameTestHelper context, EntityType<? extends Mob> type, BlockPos pos) {
		Mob mob = context.spawnWithNoFreeWill(type, pos);
		try {
			var field = Mob.class.getDeclaredField("targetSelector");
			field.setAccessible(true);
			((GoalSelector) field.get(mob)).removeAllGoals(goal -> true);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
		return mob;
	}

	private static void clearTargetUntil(GameTestHelper context, Mob zombie, Player player, long clearUntil,
			boolean[] sawReacquire, Runnable then) {
		long wait = Math.max(400, clearUntil - context.getLevel().getGameTime() + 200);
		GameTestWait.waitFor(context, "the grudge memory time to pass", () -> {
			if (zombie.getTarget() == player) {
				sawReacquire[0] = true;
			}
			if (context.getLevel().getGameTime() < clearUntil) {
				zombie.setTarget(null);
				return false;
			}
			return true;
		}, (int) wait, then);
	}

	private static boolean hit(GameTestHelper context, Mob mob, Player player) {
		return mob.hurtServer(context.getLevel(), context.getLevel().damageSources().playerAttack(player), 1.0F);
	}

	private static Player spawnPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		return spawnPlayer(context, near, dx, dz, GameType.SURVIVAL);
	}

	private static Player spawnPlayer(GameTestHelper context, Mob near, double dx, double dz, GameType mode) {
		ServerLevel level = context.getLevel();
		MinecraftServer server = level.getServer();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "revenge-test-player");
		ClientInformation information = ClientInformation.createDefault();
		ServerPlayer player = new TestPlayer(server, level, profile, information, mode);
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
		mode.updatePlayerAbilities(player.getAbilities());
		player.onUpdateAbilities();
		player.teleportTo(near.getX() + dx, near.getY(), near.getZ() + dz);
		return player;
	}

	/**
	 * A player in the level with a configurable game mode. The mock player of
	 * {@link GameTestHelper#makeMockServerPlayerInLevel()} reports creative mode, which is
	 * never a target of revenge, so these tests need their own mock player.
	 */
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

	/** Sets the overworld clock and updates the sky brightness, as in FleeGameTest and DifficultyGameTest. */
	private static void setClock(GameTestHelper context, long clockTicks) {
		ServerLevel level = context.getLevel();
		level.getServer().clockManager().setTotalTicks(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD), clockTicks);
		level.environmentAttributes().invalidateTickCache();
		level.updateSkyBrightness();
		context.assertTrue(level.getOverworldClockTime() == clockTicks, "The clock should be at " + clockTicks + ", not "
				+ level.getOverworldClockTime());
	}

	private static void waitFor(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks, Runnable then) {
		context.runAfterDelay(1, () -> {
			if (condition.get()) {
				then.run();
			} else if (maxTicks <= 1) {
				context.assertTrue(false, "The game did not settle in time: waited for " + what);
			} else {
				waitFor(context, what, condition, maxTicks - 1, then);
			}
		});
	}
}
