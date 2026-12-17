package io.github.zbvirus.smartmobs.gametest;

import java.util.function.Supplier;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;

/**
 * The flee mechanic on a real server. Every test sets its own clock: noon of the first day
 * is level 1 on the empty test structure, midnight is level 2. A mock server player puts
 * the animal inside the bounded box the mechanic queries around each player. The animals
 * are spawned without free will so random wandering does not blur the movement check.
 */
public class FleeGameTest {
	private static final String NOON = "smartmobs-gametest:noon";
	private static final String MIDNIGHT = "smartmobs-gametest:midnight";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final BlockPos ANIMAL_POS = new BlockPos(4, 0, 4);

	@GameTest(environment = MIDNIGHT, skyAccess = true, maxTicks = 240)
	public void animalNearAnArmedPlayerFleesAtLevelTwo(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob cow = context.spawnWithNoFreeWill(EntityTypes.COW, ANIMAL_POS);
		context.assertTrue(MobDifficulty.level(cow) == 2, "Midnight should be level 2");
		ServerPlayer player = spawnPlayer(context, cow, 2, 0);
		player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));

		double startX = cow.getX();
		fleeAwayFrom(context, cow, startX, startX - 1.0, "the armed player");
	}

	@GameTest(environment = NOON, skyAccess = true, maxTicks = 240)
	public void animalNearAnArmedPlayerDoesNotFleeAtLevelOne(GameTestHelper context) {
		setClock(context, NOON_OF_DAY);
		Mob cow = context.spawnWithNoFreeWill(EntityTypes.COW, ANIMAL_POS);
		context.assertTrue(MobDifficulty.level(cow) == 1, "Noon of the first day should be level 1");
		ServerPlayer player = spawnPlayer(context, cow, 2, 0);
		player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));

		double startX = cow.getX();
		context.runAfterDelay(80, () -> {
			context.assertTrue(cow.getX() > startX - 0.5, "At level 1 the animal must not flee. Moved from x=" + startX
					+ " to x=" + cow.getX());
			context.succeed();
		});
	}

	@GameTest(environment = MIDNIGHT, skyAccess = true, maxTicks = 240)
	public void animalFleesFromAVisibleMonster(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob cow = context.spawnWithNoFreeWill(EntityTypes.COW, ANIMAL_POS);
		context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(6, 0, 4));
		spawnPlayer(context, cow, 0, 2);

		double startX = cow.getX();
		fleeAwayFrom(context, cow, startX, startX - 1.0, "the visible zombie");
	}

	@GameTest(environment = MIDNIGHT, skyAccess = true, maxTicks = 240)
	public void animalDoesNotFleeFromAMonsterBehindAWall(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob cow = context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(2, 0, 4));
		context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(6, 0, 4));
		for (int z = 0; z < 8; z++) {
			for (int y = 0; y <= 2; y++) {
				context.setBlock(new BlockPos(4, y, z), Blocks.STONE);
			}
		}
		spawnPlayer(context, cow, 0, 2);

		double startX = cow.getX();
		context.runAfterDelay(80, () -> {
			context.assertTrue(cow.getX() > startX - 0.5, "A monster behind a wall must not be seen. Moved from x=" + startX
					+ " to x=" + cow.getX());
			context.succeed();
		});
	}

	@GameTest(environment = MIDNIGHT, skyAccess = true, maxTicks = 240)
	public void tamedWolfDoesNotFleeFromItsOwner(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Animal wolf = context.spawnWithNoFreeWill(EntityTypes.WOLF, ANIMAL_POS);
		ServerPlayer player = spawnPlayer(context, wolf, 2, 0);
		TamableAnimal tamable = (TamableAnimal) wolf;
		tamable.setTame(true, false);
		tamable.setOwner(player);
		player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
		context.assertTrue(tamable.isTame() && tamable.isOwnedBy(player), "The wolf should be tamed by the mock player");

		double startX = wolf.getX();
		context.runAfterDelay(80, () -> {
			context.assertTrue(wolf.getX() > startX - 0.5, "A tamed wolf must not flee from its owner. Moved from x="
					+ startX + " to x=" + wolf.getX());
			context.succeed();
		});
	}

	private static void fleeAwayFrom(GameTestHelper context, Mob animal, double startX, double targetX, String threat) {
		waitFor(context, "the animal to flee from " + threat, () -> animal.getX() < targetX, 120, () -> {
			context.assertTrue(animal.getX() < startX - 1.0, "The animal should move away from " + threat);
			context.succeed();
		});
	}

	private static ServerPlayer spawnPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		ServerPlayer player = context.makeMockServerPlayerInLevel();
		player.teleportTo(near.getX() + dx, near.getY(), near.getZ() + dz);
		return player;
	}

	/**
	 * Sets the overworld clock and brings the level's sky brightness up to date, copying the
	 * pattern of {@link DifficultyGameTest}: each test sets the clock itself in the step in
	 * which it reads the time of day.
	 */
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
