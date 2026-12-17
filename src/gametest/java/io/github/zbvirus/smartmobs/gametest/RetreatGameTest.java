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

import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;

/**
 * The retreat mechanic on a real server. Every test sets its own clock to pick the pressure
 * level: midnight of day 8 is level 3 on the empty test structure (world stage 2 and place
 * tier 2), and midnight of day 0 is level 2. The tests run at night so the zombie does not
 * burn. The monsters are spawned without free will so random wandering does not blur the
 * movement check, and the player hits them through the vanilla damage path.
 */
public class RetreatGameTest {
	private static final String MIDNIGHT = "smartmobs-gametest:midnight";
	private static final String WOUNDED = "smartmobs-gametest:midnight_retreat_wounded";
	private static final String LEVEL_TWO = "smartmobs-gametest:midnight_retreat_level2";
	private static final String FULL_HEALTH = "smartmobs-gametest:midnight_retreat_full";
	private static final String COOLDOWN = "smartmobs-gametest:midnight_retreat_cooldown";
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final long LEVEL_THREE_MIDNIGHT = 8 * MobDifficulty.TICKS_PER_DAY + MIDNIGHT_OF_DAY;
	private static final BlockPos MOB_POS = new BlockPos(4, 0, 4);

	@GameTest(environment = WOUNDED, skyAccess = true, maxTicks = 200)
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
		waitFor(context, "the monster to move away from the player", () -> zombie.getX() < startX - 1.0, 40, () -> {
			context.assertTrue(zombie.getX() < startX - 1.0,
					"The monster should move away from the player. Moved from x=" + startX + " to x=" + zombie.getX());
			context.assertTrue(zombie.getTarget() == null, "The target must stay cleared while the retreat runs");
			context.succeed();
		});
	}

	@GameTest(environment = LEVEL_TWO, skyAccess = true, maxTicks = 120)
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
		context.runAfterDelay(20, () -> {
			double startX = zombie.getX();
			context.runAfterDelay(15, () -> {
				context.assertFalse(RetreatManager.isRetreating(zombie), "At level 2 the hit must not start a retreat");
				context.assertTrue(zombie.getX() > startX - 0.5,
						"At level 2 the monster must not move away. Moved from x=" + startX + " to x=" + zombie.getX());
				context.succeed();
			});
		});
	}

	@GameTest(environment = FULL_HEALTH, skyAccess = true, maxTicks = 140)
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
		context.runAfterDelay(20, () -> {
			double startX = zombie.getX();
			context.runAfterDelay(15, () -> {
				context.assertFalse(RetreatManager.isRetreating(zombie), "A monster at full health must not retreat");
				context.assertTrue(zombie.getX() > startX - 0.5,
						"A monster at full health must not move away. Moved from x=" + startX + " to x=" + zombie.getX());
				context.succeed();
			});
		});
	}

	@GameTest(environment = COOLDOWN, skyAccess = true, maxTicks = 500)
	public void monsterRetreatsAgainOnlyAfterTheCooldown(GameTestHelper context) {
		setClock(context, LEVEL_THREE_MIDNIGHT);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, MOB_POS);
		context.assertTrue(MobDifficulty.level(zombie) == 3, "Midnight of day 8 should be level 3, not "
				+ MobDifficulty.level(zombie));
		ServerPlayer player = spawnPlayerNear(context, zombie, 2, 0);
		zombie.setHealth(8.0F);
		hitByPlayer(context, zombie, player, 2.0F);
		context.assertTrue(RetreatManager.isRetreating(zombie), "The first hit should start a retreat");

		waitFor(context, "the first retreat to end", () -> !RetreatManager.isRetreating(zombie), 120, () -> {
			// Wait past the vanilla damage cooldown of the first hit, then hit inside the retreat cooldown.
			context.runAfterDelay(25, () -> {
				placePlayerNear(player, zombie, 2, 0);
				hitByPlayer(context, zombie, player, 1.0F);
				context.assertTrue(zombie.getHealth() / zombie.getMaxHealth() < 0.35,
						"The monster should still be below the health fraction");
				context.assertFalse(RetreatManager.isRetreating(zombie),
						"The second hit is inside the cooldown, so it must not start another retreat");

				// The cooldown is 220 ticks from the interval check that ends the retreat, so leave
				// more than that after the second hit.
				context.runAfterDelay(240, () -> {
					placePlayerNear(player, zombie, 2, 0);
					hitByPlayer(context, zombie, player, 1.0F);
					context.assertTrue(RetreatManager.isRetreating(zombie),
							"Once the cooldown has passed, the hit should start another retreat");
					context.succeed();
				});
			});
		});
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
