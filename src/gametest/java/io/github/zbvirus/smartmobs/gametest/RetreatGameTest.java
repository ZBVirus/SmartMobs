package io.github.zbvirus.smartmobs.gametest;

import java.util.function.Supplier;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;

import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;

/**
 * The retreat mechanic on a real server. Every test sets its own clock to pick the pressure
 * level: midnight of day 8 is level 3 on the empty test structure (world stage 2 and place
 * tier 2), and midnight of day 0 is level 2. The tests run at night so the zombie does not
 * burn. The monsters are spawned without free will so random wandering does not blur the
 * movement check, and the player hits them through the vanilla damage path.
 */
public class RetreatGameTest extends IsolatedGameTest {
	private static final String MIDNIGHT = "smartmobs-gametest:midnight";
	private static final String WOUNDED = "smartmobs-gametest:midnight_retreat_wounded";
	private static final String LEVEL_TWO = "smartmobs-gametest:midnight_retreat_level2";
	private static final String FULL_HEALTH = "smartmobs-gametest:midnight_retreat_full";
	private static final String COOLDOWN = "smartmobs-gametest:midnight_retreat_cooldown";
	private static final String RETREAT_COVER = "smartmobs-gametest:retreat_cover";
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final long LEVEL_THREE_MIDNIGHT = 8 * MobDifficulty.TICKS_PER_DAY + MIDNIGHT_OF_DAY;
	private static final BlockPos MOB_POS = new BlockPos(4, 0, 4);

	@GameTest(environment = WOUNDED, skyAccess = true, maxTicks = 1800)
	public void woundedMonsterRetreatsFromThePlayerAtLevelThree(GameTestHelper context) {
		setClock(context, LEVEL_THREE_MIDNIGHT);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, MOB_POS);
		context.assertTrue(MobDifficulty.level(zombie) == 3, "Midnight of day 8 should be level 3, not "
				+ MobDifficulty.level(zombie));
		ServerPlayer player = spawnPlayerNear(context, zombie, 2, 0);
		zombie.setTarget(player);
		zombie.setHealth(8.0F);
		hitByPlayer(context, zombie, player, 2.0F);
		context.assertTrue(zombie.getHealth() / zombie.getMaxHealth() < 0.35,
				"The hit should leave the monster below the health fraction, at " + zombie.getHealth());
		context.assertTrue(RetreatManager.isRetreating(zombie), "A wounded monster hit at level 3 should retreat");
		context.assertTrue(zombie.getTarget() == null, "Starting a retreat should clear the target");

		double startX = zombie.getX();
		waitFor(context, "the monster to move away from the player", () -> zombie.getX() < startX - 1.0, 200, () -> {
			context.assertTrue(zombie.getX() < startX - 1.0,
					"The monster should move away from the player. Moved from x=" + startX + " to x=" + zombie.getX());
			context.assertTrue(zombie.getTarget() == null, "The target must stay cleared while the retreat runs");
			context.succeed();
		});
	}

	@GameTest(environment = LEVEL_TWO, skyAccess = true, maxTicks = 1800)
	public void woundedMonsterDoesNotRetreatAtLevelTwo(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, MOB_POS);
		context.assertTrue(MobDifficulty.level(zombie) == 2, "Midnight of day 0 should be level 2, not "
				+ MobDifficulty.level(zombie));
		ServerPlayer player = spawnPlayerNear(context, zombie, 2, 0);
		zombie.setHealth(8.0F);
		hitByPlayer(context, zombie, player, 2.0F);
		context.assertTrue(zombie.getHealth() / zombie.getMaxHealth() < 0.35,
				"The hit should leave the monster below the health fraction, at " + zombie.getHealth());
		context.assertFalse(RetreatManager.isRetreating(zombie), "At level 2 the hit must not start a retreat");

		// The vanilla hit knocks the monster back; let the knockback settle before measuring.
		waitFor(context, "the knockback to settle",
				() -> Math.abs(zombie.getDeltaMovement().x) < 0.01 && Math.abs(zombie.getDeltaMovement().z) < 0.01,
				200, () -> {
					double startX = zombie.getX();
					GameTestWait.holdsFor(context, 40, () -> {
						context.assertFalse(RetreatManager.isRetreating(zombie),
								"At level 2 the hit must not start a retreat");
						context.assertTrue(zombie.getX() > startX - 0.5,
								"At level 2 the monster must not move away. Moved from x=" + startX + " to x="
										+ zombie.getX());
					}, context::succeed);
				});
	}

	@GameTest(environment = FULL_HEALTH, skyAccess = true, maxTicks = 1800)
	public void fullHealthMonsterDoesNotRetreat(GameTestHelper context) {
		setClock(context, LEVEL_THREE_MIDNIGHT);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, MOB_POS);
		context.assertTrue(MobDifficulty.level(zombie) == 3, "Midnight of day 8 should be level 3, not "
				+ MobDifficulty.level(zombie));
		ServerPlayer player = spawnPlayerNear(context, zombie, 2, 0);
		hitByPlayer(context, zombie, player, 2.0F);
		context.assertTrue(zombie.getHealth() / zombie.getMaxHealth() >= 0.35,
				"The hit should leave the monster at or above the health fraction, at " + zombie.getHealth());
		context.assertFalse(RetreatManager.isRetreating(zombie), "A monster at full health must not retreat");

		// The vanilla hit knocks the monster back; let the knockback settle before measuring.
		waitFor(context, "the knockback to settle",
				() -> Math.abs(zombie.getDeltaMovement().x) < 0.01 && Math.abs(zombie.getDeltaMovement().z) < 0.01,
				200, () -> {
					double startX = zombie.getX();
					GameTestWait.holdsFor(context, 40, () -> {
						context.assertFalse(RetreatManager.isRetreating(zombie),
								"A monster at full health must not retreat");
						context.assertTrue(zombie.getX() > startX - 0.5,
								"A monster at full health must not move away. Moved from x=" + startX + " to x="
										+ zombie.getX());
					}, context::succeed);
				});
	}

	@GameTest(environment = COOLDOWN, skyAccess = true, maxTicks = 1800)
	public void monsterRetreatsAgainOnlyAfterTheCooldown(GameTestHelper context) {
		setClock(context, LEVEL_THREE_MIDNIGHT);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, MOB_POS);
		context.assertTrue(MobDifficulty.level(zombie) == 3, "Midnight of day 8 should be level 3, not "
				+ MobDifficulty.level(zombie));
		ServerPlayer player = spawnPlayerNear(context, zombie, 2, 0);
		zombie.setHealth(8.0F);
		hitByPlayer(context, zombie, player, 2.0F);
		context.assertTrue(RetreatManager.isRetreating(zombie), "The first hit should start a retreat");

		waitFor(context, "the first retreat to end", () -> !RetreatManager.isRetreating(zombie), 200, () -> {
			long cooldownEnd = RetreatManager.nextRetreatStart(zombie);
			context.assertTrue(cooldownEnd > 0, "The retreat end should record the cooldown start");
			// Wait for vanilla's damage cooldown, then hit well inside the retreat cooldown.
			waitFor(context, "the vanilla damage cooldown", () -> zombie.damageCooldownTime <= 0, 200, () -> {
				long hitTime = context.getLevel().getServer().overworld().getGameTime();
				context.assertTrue(hitTime < cooldownEnd,
						"The second hit should happen inside the retreat cooldown, at " + hitTime + " before " + cooldownEnd);
				placePlayerNear(player, zombie, 2, 0);
				hitByPlayer(context, zombie, player, 1.0F);
				context.assertTrue(zombie.getHealth() / zombie.getMaxHealth() < 0.35,
						"The monster should still be below the health fraction");
				context.assertFalse(RetreatManager.isRetreating(zombie),
						"The second hit is inside the cooldown, so it must not start another retreat");

				// Wait until the cooldown recorded by the retreat end has passed, and the
				// vanilla damage cooldown allows the next hit, instead of guessing ticks.
				waitFor(context, "the retreat cooldown to pass",
						() -> context.getLevel().getServer().overworld().getGameTime() >= cooldownEnd
								&& zombie.damageCooldownTime <= 0,
						320, () -> {
							placePlayerNear(player, zombie, 2, 0);
							hitByPlayer(context, zombie, player, 1.0F);
							context.assertTrue(RetreatManager.isRetreating(zombie),
									"Once the cooldown has passed, the hit should start another retreat");
							context.succeed();
						});
			});
		});
	}

	@GameTest(environment = RETREAT_COVER, skyAccess = true, maxTicks = 1800)
	public void retreatingMonsterRunsBehindCoverInsteadOfStraightAway(GameTestHelper context) {
		setClock(context, LEVEL_THREE_MIDNIGHT);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, MOB_POS);
		context.assertTrue(MobDifficulty.level(zombie) == 3, "Midnight of day 8 should be level 3, not "
				+ MobDifficulty.level(zombie));
		ServerPlayer player = spawnPlayerNear(context, zombie, 0, -2);
		buildPillarAt(context, zombie, 1, -1);
		zombie.setHealth(8.0F);
		double startX = zombie.getX();
		double startZ = zombie.getZ();
		hitByPlayer(context, zombie, player, 2.0F);
		context.assertTrue(zombie.getHealth() / zombie.getMaxHealth() < 0.35,
				"The hit should leave the monster below the health fraction, at " + zombie.getHealth());
		context.assertTrue(RetreatManager.isRetreating(zombie), "A wounded monster hit at level 3 should retreat");
		context.assertTrue(zombie.getTarget() == null, "Starting a retreat should clear the target");

		waitFor(context, "the monster to reach cover the player cannot see through",
				() -> !player.hasLineOfSight(zombie) && zombie.getX() > startX + 0.5 && zombie.getZ() > startZ + 0.5, 200,
				() -> {
					context.assertFalse(player.hasLineOfSight(zombie),
							"The retreating monster should end up behind cover, hidden from the player");
					context.assertTrue(zombie.getX() > startX + 0.5 && zombie.getZ() > startZ + 0.5,
							"The monster should have retreated sideways to the hidden point, not straight away. Moved from ("
									+ startX + ", " + startZ + ") to (" + zombie.getX() + ", " + zombie.getZ() + ")");
					context.assertTrue(zombie.getTarget() == null, "The target must stay cleared while the retreat runs");
					context.succeed();
				});
	}

	/**
	 * A stone pillar, three blocks high, in the test structure at a world block offset from
	 * the mob, matching the player and mob which are placed in world coordinates.
	 */
	private static void buildPillarAt(GameTestHelper context, Mob mob, int dx, int dz) {
		int x = (int) Math.floor(mob.getX()) + dx;
		int y = (int) Math.floor(mob.getY());
		int z = (int) Math.floor(mob.getZ()) + dz;
		for (int dy = 0; dy <= 2; dy++) {
			context.getLevel().setBlockAndUpdate(new BlockPos(x, y + dy, z), Blocks.STONE.defaultBlockState());
		}
	}

	private static void hitByPlayer(GameTestHelper context, Mob mob, ServerPlayer player, float amount) {
		boolean hurt = mob.hurtServer(context.getLevel(), context.getLevel().damageSources().playerAttack(player),
				amount);
		context.assertTrue(hurt, "The player's hit should land on the monster (health " + mob.getHealth() + ", alive "
				+ mob.isAlive() + ", removed " + mob.isRemoved() + ")");
	}

	private static ServerPlayer spawnPlayerNear(GameTestHelper context, Mob near, double dx, double dz) {
		ServerPlayer player = context.makeMockServerPlayerInLevel();
		placePlayerNear(player, near, dx, dz);
		return player;
	}

	private static void placePlayerNear(ServerPlayer player, Mob near, double dx, double dz) {
		player.teleportTo(near.getX() + dx, near.getY(), near.getZ() + dz);
	}

	private static void setClock(GameTestHelper context, long clockTicks) {
		ServerLevel level = context.getLevel();
		level.getServer().clockManager().setTotalTicks(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD), clockTicks);
		level.environmentAttributes().invalidateTickCache();
		level.updateSkyBrightness();
		context.assertTrue(level.getOverworldClockTime() == clockTicks, "The clock should be at " + clockTicks + ", not "
				+ level.getOverworldClockTime());
	}

	private static void waitFor(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks, Runnable then) {
		waitFor(context, what, condition, maxTicks, then,
				() -> context.assertTrue(false, "The game did not settle in time: waited for " + what));
	}

	private static void waitFor(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks,
			Runnable then, Runnable onGiveUp) {
		context.runAfterDelay(1, () -> {
			if (condition.get()) {
				then.run();
			} else if (maxTicks <= 1) {
				onGiveUp.run();
			} else {
				waitFor(context, what, condition, maxTicks - 1, then, onGiveUp);
			}
		});
	}
}
