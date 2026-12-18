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
 * The retreating-to-recover mechanic of MECHANICS.md section 4.5 on a real server. Each
 * test sets its own clock and test environment to pick its pressure level: midnight of day
 * 24 is level 4 on the empty test structure (world stage 3 and place tier 2), and midnight
 * of day 8 is level 3. The tests run at night so the zombie does not burn, spawn the mob
 * without free will and drive the damage through the vanilla player hit path.
 */
public class RecoverGameTest extends IsolatedGameTest {
	private static final String LEVEL_FOUR = "smartmobs-gametest:recover_level_four";
	private static final String LEVEL_THREE = "smartmobs-gametest:recover_level_three";
	private static final String NEW_HIT = "smartmobs-gametest:recover_new_hit";
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final long LEVEL_THREE_MIDNIGHT = 8 * MobDifficulty.TICKS_PER_DAY + MIDNIGHT_OF_DAY;
	private static final long LEVEL_FOUR_MIDNIGHT = 24 * MobDifficulty.TICKS_PER_DAY + MIDNIGHT_OF_DAY;
	private static final BlockPos MOB_POS = new BlockPos(4, 0, 4);

	@GameTest(environment = LEVEL_FOUR, skyAccess = true, maxTicks = 1800)
	public void woundedMonsterRecoversOutOfSightAtLevelFour(GameTestHelper context) {
		setClock(context, LEVEL_FOUR_MIDNIGHT);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, MOB_POS);
		context.assertTrue(MobDifficulty.level(zombie) == 4, "Midnight of day 24 should be level 4, not "
				+ MobDifficulty.level(zombie));
		ServerPlayer player = spawnPlayerNear(context, zombie, 0, -2);
		buildPillarAt(context, zombie, 1, -1);
		zombie.setHealth(8.0F);
		hitByPlayer(context, zombie, player, 2.0F);
		context.assertTrue(zombie.getHealth() / zombie.getMaxHealth() < 0.35,
				"The hit should leave the monster below the retreat health fraction, at " + zombie.getHealth());
		context.assertTrue(RetreatManager.isRetreating(zombie), "A wounded monster hit at level 4 should retreat");
		context.assertTrue(zombie.getTarget() == null, "Starting a retreat should clear the target");

		waitFor(context, "the retreat to end and recovery to start",
				() -> RetreatManager.isRecovering(zombie), 200, () -> {
					context.assertTrue(zombie.isAlive(), "The monster should still be alive while recovering");
					context.assertTrue(RetreatManager.isRecovering(zombie),
							"A wounded monster at level 4 should recover after its retreat duration");
					context.assertTrue(RetreatManager.isRetreating(zombie),
							"Recovery counts as retreating so other behaviours do not move the monster");
					context.assertTrue(zombie.getTarget() == null,
							"The target must stay cleared when recovery starts");
					long endTime = RetreatManager.recoveryEndTime(zombie);
					context.assertTrue(endTime > 0, "An active recovery must report its end time");

					waitFor(context, "the recovering monster to stay out of the player's sight",
							() -> !RetreatManager.isRecovering(zombie) || !player.hasLineOfSight(zombie), 200, () -> {
								context.assertTrue(RetreatManager.isRecovering(zombie),
										"The recovery should still be running while the monster hides");
								context.assertFalse(player.hasLineOfSight(zombie),
										"The recovering monster should be out of the player's sight");
								context.assertTrue(zombie.getTarget() == null,
										"The target must stay cleared during recovery");

								GameTestWait.holdsFor(context, 60, () -> {
									long now = context.getLevel().getServer().overworld().getGameTime();
									context.assertTrue(now < endTime,
											"The check should fall inside the recovery time: " + now + " >= " + endTime);
									context.assertTrue(RetreatManager.isRecovering(zombie),
											"The monster must stay recovering until its recovery time runs out");
									context.assertTrue(zombie.getTarget() == null,
											"The monster must not re-target during recovery");
									context.assertFalse(player.hasLineOfSight(zombie),
											"The monster should stay out of sight while recovering");
								}, () -> {
									waitFor(context, "the recovery to end by its duration",
											() -> !RetreatManager.isRecovering(zombie), 240, () -> {
												long endNow = context.getLevel().getServer().overworld()
														.getGameTime();
												context.assertTrue(endNow >= endTime,
														"The recovery must last until its duration: " + endNow + " < "
																+ endTime);
												context.assertTrue(endNow <= endTime + 20,
														"The recovery should end on the next interval after its duration: "
																+ endNow + " > " + endTime + " + 20");
												long nextRetreat = RetreatManager.nextRetreatStart(zombie);
												context.assertTrue(nextRetreat >= endTime + 140,
														"The level 4 retreat cooldown should start when recovery ends: "
																+ nextRetreat);
												context.assertTrue(nextRetreat <= endTime + 160,
														"The cooldown should follow the recovery end closely: " + nextRetreat);
												context.succeed();
											});
								});
							});
				});
	}

	@GameTest(environment = LEVEL_THREE, skyAccess = true, maxTicks = 1800)
	public void woundedMonsterAtLevelThreeDoesNotRecover(GameTestHelper context) {
		setClock(context, LEVEL_THREE_MIDNIGHT);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, MOB_POS);
		context.assertTrue(MobDifficulty.level(zombie) == 3, "Midnight of day 8 should be level 3, not "
				+ MobDifficulty.level(zombie));
		ServerPlayer player = spawnPlayerNear(context, zombie, 2, 0);
		zombie.setHealth(8.0F);
		hitByPlayer(context, zombie, player, 2.0F);
		context.assertTrue(zombie.getHealth() / zombie.getMaxHealth() < 0.35,
				"The hit should leave the monster below the retreat health fraction, at " + zombie.getHealth());
		context.assertTrue(RetreatManager.isRetreating(zombie), "A wounded monster hit at level 3 should retreat");
		context.assertTrue(zombie.getTarget() == null, "Starting a retreat should clear the target");

		waitFor(context, "the level 3 retreat to end without a recovery",
				() -> !RetreatManager.isRetreating(zombie), 200, () -> {
					context.assertFalse(RetreatManager.isRecovering(zombie),
							"At level 3 the retreat must end without a recovery");
					context.assertTrue(zombie.getTarget() == null,
							"The target must stay cleared after the retreat ends");
					context.assertTrue(RetreatManager.nextRetreatStart(zombie) > 0,
							"The retreat cooldown should start when the retreat ends without recovery");
					GameTestWait.holdsFor(context, 60, () -> {
						context.assertFalse(RetreatManager.isRecovering(zombie),
								"Level 3 must not recover later either");
						context.assertFalse(RetreatManager.isRetreating(zombie),
								"The level 3 monster should not start another retreat without a new hit");
					}, context::succeed);
				});
	}

	@GameTest(environment = NEW_HIT, skyAccess = true, maxTicks = 1800)
	public void aNewHitDuringRecoveryStartsANormalReactionAtOnce(GameTestHelper context) {
		setClock(context, LEVEL_FOUR_MIDNIGHT);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, MOB_POS);
		context.assertTrue(MobDifficulty.level(zombie) == 4, "Midnight of day 24 should be level 4, not "
				+ MobDifficulty.level(zombie));
		ServerPlayer player = spawnPlayerNear(context, zombie, 2, 0);
		zombie.setHealth(5.0F);
		hitByPlayer(context, zombie, player, 2.0F);
		context.assertTrue(zombie.getHealth() / zombie.getMaxHealth() < 0.35,
				"The hit should leave the monster below the retreat health fraction, at " + zombie.getHealth());
		context.assertTrue(RetreatManager.isRetreating(zombie), "A wounded monster hit at level 4 should retreat");

		waitFor(context, "the monster to recover and the vanilla damage cooldown to pass",
				() -> RetreatManager.isRecovering(zombie) && zombie.damageCooldownTime <= 0, 200, () -> {
					context.assertTrue(RetreatManager.isRecovering(zombie),
							"The monster should be recovering before the new hit");
					context.assertTrue(zombie.getTarget() == null,
							"The target should be clear during recovery");
					player.teleportTo(zombie.getX() + 2.0, zombie.getY(), zombie.getZ());
					hitByPlayer(context, zombie, player, 1.0F);
					context.assertFalse(RetreatManager.isRecovering(zombie),
							"A new hit from a living attacker should end the recovery at once");
					context.assertTrue(RetreatManager.isRetreating(zombie),
							"A new hit during recovery should restart the normal reaction and a new retreat");
					context.assertTrue(zombie.getTarget() == null,
							"The new retreat clears the target");

					GameTestWait.holdsFor(context, 30, () -> {
						context.assertFalse(RetreatManager.isRecovering(zombie),
								"The recovery must not resume after the new hit");
						context.assertTrue(RetreatManager.isRetreating(zombie),
								"The new retreat should still be running a few ticks later");
						context.assertTrue(zombie.getTarget() == null,
								"The new retreat keeps the target clear");
					}, context::succeed);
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
		player.teleportTo(near.getX() + dx, near.getY(), near.getZ() + dz);
		return player;
	}

	private static void setClock(GameTestHelper context, long clockTicks) {
		ServerLevel level = context.getLevel();
		level.getServer().clockManager().setTotalTicks(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD),
				clockTicks);
		level.environmentAttributes().invalidateTickCache();
		level.updateSkyBrightness();
		context.assertTrue(level.getOverworldClockTime() == clockTicks, "The clock should be at " + clockTicks + ", not "
				+ level.getOverworldClockTime());
	}

	private static void waitFor(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks,
			Runnable then) {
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
