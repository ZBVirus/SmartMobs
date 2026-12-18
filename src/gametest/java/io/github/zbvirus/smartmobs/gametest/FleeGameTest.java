package io.github.zbvirus.smartmobs.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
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

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;

/**
 * The flee mechanic on a real server. Every test sets its own clock: noon of the first day
 * is level 1 on the empty test structure, where the base flee behaviour runs, and midnight
 * is level 2. A mock server player puts
 * the animal inside the bounded box the mechanic queries around each player. The animals
 * are spawned without free will so random wandering does not blur the movement check.
 */
public class FleeGameTest extends IsolatedGameTest {
	private static final String NOON = "smartmobs-gametest:noon";
	private static final String MIDNIGHT = "smartmobs-gametest:midnight";
	private static final String HIDE_OFF = "smartmobs-gametest:flee_hide_off";
	private static final String FLEE_ARMED_MIDNIGHT = "smartmobs-gametest:flee_armed_midnight";
	private static final String FLEE_MONSTER = "smartmobs-gametest:flee_monster";
	private static final String FLEE_WALL = "smartmobs-gametest:flee_wall";
	private static final String FLEE_TAMED_WOLF = "smartmobs-gametest:flee_tamed_wolf";
	private static final String FLEE_ARMED_NOON = "smartmobs-gametest:flee_armed_noon";
	private static final String FLEE_COVER_NOON = "smartmobs-gametest:flee_cover_noon";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final BlockPos ANIMAL_POS = new BlockPos(4, 0, 4);

	@GameTest(environment = FLEE_ARMED_MIDNIGHT, skyAccess = true, maxTicks = 1800)
	public void animalNearAnArmedPlayerFleesAtLevelTwo(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob cow = context.spawnWithNoFreeWill(EntityTypes.COW, ANIMAL_POS);
		context.assertTrue(MobDifficulty.level(cow) == 2, "Midnight should be level 2");
		ServerPlayer player = spawnPlayer(context, cow, 2, 0);
		player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));

		double startX = cow.getX();
		fleeAwayFrom(context, cow, startX, startX - 1.0, "the armed player");
	}

	@GameTest(environment = FLEE_ARMED_NOON, skyAccess = true, maxTicks = 1800)
	public void animalNearAnArmedPlayerFleesAtLevelOne(GameTestHelper context) {
		setClock(context, NOON_OF_DAY);
		Mob cow = context.spawnWithNoFreeWill(EntityTypes.COW, ANIMAL_POS);
		context.assertTrue(MobDifficulty.level(cow) == 1, "Noon of the first day should be level 1");
		ServerPlayer player = spawnPlayer(context, cow, 2, 0);
		player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));

		double startX = cow.getX();
		fleeAwayFrom(context, cow, startX, startX - 1.0, "the armed player at level 1");
	}

	@GameTest(environment = FLEE_MONSTER, skyAccess = true, maxTicks = 1800)
	public void animalFleesFromAVisibleMonster(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob cow = context.spawnWithNoFreeWill(EntityTypes.COW, ANIMAL_POS);
		context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(6, 0, 4));
		spawnPlayer(context, cow, 0, 2);

		double startX = cow.getX();
		fleeAwayFrom(context, cow, startX, startX - 1.0, "the visible zombie");
	}

	@GameTest(environment = FLEE_WALL, skyAccess = true, maxTicks = 1800)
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
		GameTestWait.holdsFor(context, 100, () -> context.assertTrue(cow.getX() > startX - 0.5,
				"A monster behind a wall must not be seen. Moved from x=" + startX + " to x=" + cow.getX()),
				context::succeed);
	}

	@GameTest(environment = FLEE_TAMED_WOLF, skyAccess = true, maxTicks = 1800)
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
		GameTestWait.holdsFor(context, 100, () -> context.assertTrue(wolf.getX() > startX - 0.5,
				"A tamed wolf must not flee from its owner. Moved from x=" + startX + " to x=" + wolf.getX()),
				context::succeed);
	}

	@GameTest(environment = FLEE_COVER_NOON, skyAccess = true, maxTicks = 1800)
	public void animalFleesBehindCoverInsteadOfStraightAway(GameTestHelper context) {
		setClock(context, NOON_OF_DAY);
		Mob cow = context.spawnWithNoFreeWill(EntityTypes.COW, ANIMAL_POS);
		context.assertTrue(MobDifficulty.level(cow) == 1, "Noon of the first day should be level 1");
		ServerPlayer player = spawnPlayer(context, cow, 0, -2);
		player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
		buildPillarAt(context, cow, 1, -1);
		double startX = cow.getX();
		double startZ = cow.getZ();

		waitFor(context, "the cow to reach cover the player cannot see through",
				() -> !player.hasLineOfSight(cow) && cow.getX() > startX + 0.5 && cow.getZ() > startZ + 0.5, 200,
				() -> {
					context.assertFalse(player.hasLineOfSight(cow),
							"The fleeing cow should end up behind cover, hidden from the player");
					context.assertTrue(cow.getX() > startX + 0.5 && cow.getZ() > startZ + 0.5,
							"The cow should have run sideways to the hidden point, not straight away. Moved from ("
									+ startX + ", " + startZ + ") to (" + cow.getX() + ", " + cow.getZ() + ")");
					context.succeed();
				});
	}

	@GameTest(environment = HIDE_OFF, skyAccess = true, maxTicks = 1800)
	public void animalWithHidingOffRunsStraightAway(GameTestHelper context) {
		ConfigTestLock.acquire(context, () -> {
			Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
			String original = null;
			try {
				original = Files.readString(file, StandardCharsets.UTF_8);
				JsonObject root = JsonParser.parseString(original).getAsJsonObject();
				root.getAsJsonObject("flee").addProperty("tryToHide", false);
				Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
				reloadConfig(context);

				setClock(context, NOON_OF_DAY);
				Mob cow = context.spawnWithNoFreeWill(EntityTypes.COW, ANIMAL_POS);
				context.assertTrue(MobDifficulty.level(cow) == 1, "Noon of the first day should be level 1");
				ServerPlayer player = spawnPlayer(context, cow, 0, -2);
				player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
				buildPillarAt(context, cow, 1, -1);
				double startX = cow.getX();
				double startZ = cow.getZ();
				String savedOriginal = original;
				waitFor(context, "the cow to run straight away from the player", () -> cow.getZ() > startZ + 0.5, 200,
						() -> {
							try {
								context.assertTrue(cow.getZ() > startZ + 0.5,
										"The cow should run straight away from the player. Moved from z=" + startZ + " to z="
												+ cow.getZ());
								context.assertTrue(Math.abs(cow.getX() - startX) < 0.75,
										"With hiding off the cow should run straight away, not sideways. Moved from x=" + startX
												+ " to x=" + cow.getX());
								context.assertTrue(player.hasLineOfSight(cow),
										"Running straight away keeps the cow in the open, visible to the player");
								context.succeed();
							} finally {
								try {
									restoreConfig(context, file, savedOriginal);
								} finally {
									ConfigTestLock.release();
								}
							}
						},
						() -> {
							try {
								restoreConfig(context, file, savedOriginal);
							} finally {
								ConfigTestLock.release();
							}
							context.assertTrue(false, "The cow did not run straight away in time. At (" + cow.getX() + ", "
									+ cow.getZ() + ")");
						});
			} catch (Throwable e) {
				try {
					if (original != null) {
						restoreConfig(context, file, original);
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

	private static void fleeAwayFrom(GameTestHelper context, Mob animal, double startX, double targetX, String threat) {
		waitFor(context, "the animal to flee from " + threat, () -> animal.getX() < targetX, 200, () -> {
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
