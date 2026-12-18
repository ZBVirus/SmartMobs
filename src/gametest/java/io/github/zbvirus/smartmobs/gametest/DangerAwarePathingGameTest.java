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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.flee.FleeManager;
import io.github.zbvirus.smartmobs.flee.HidePoint;

/**
 * Danger-aware pathing on a real server. An animal next to a lava pool runs to the safe
 * candidate instead of the straight-away point that lies in lava, and with
 * {@code safePathing.enabled} off it picks the old straight-away destination exactly. Each
 * test sets its own clock and has its own environment.
 */
public class DangerAwarePathingGameTest extends IsolatedGameTest {
	private static final String LAVA = "smartmobs-gametest:safe_pathing_lava";
	private static final String SAFE_PATH_OFF = "smartmobs-gametest:safe_pathing_off";
	private static final long NOON_OF_DAY = 6000;
	private static final double FLEE_DISTANCE = 10.0;
	private static final BlockPos ANIMAL_POS = new BlockPos(4, 0, 4);

	@GameTest(environment = LAVA, skyAccess = true, maxTicks = 1800)
	public void fleeingAnimalRunsToTheSafeCandidateInsteadOfIntoTheLava(GameTestHelper context) {
		setClock(context, NOON_OF_DAY);
		Mob cow = context.spawnWithNoFreeWill(EntityTypes.COW, ANIMAL_POS);
		context.assertTrue(MobDifficulty.level(cow) == 1, "Noon of the first day should be level 1");
		ServerPlayer player = spawnPlayer(context, cow, 2, 0);
		player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));

		List<HidePoint.Point> candidates = prepareHazards(context, cow, player);
		double startZ = cow.getZ();

		waitFor(context, "the cow to choose its escape point", () -> FleeManager.fleeTarget(cow) != null, 200, () -> {
			HidePoint.Point target = FleeManager.fleeTarget(cow);
			HidePoint.Point straight = candidates.get(0);
			HidePoint.Point safe = candidates.get(1);
			assertNotPoint("The cow must not choose the lava destination", target, straight);
			assertPoint("The cow should choose the next safe candidate", safe, target);

			waitFor(context, "the cow to move toward the safe candidate", () -> cow.getZ() < startZ - 0.5, 200, () -> {
				context.assertTrue(cow.getZ() < startZ - 0.5,
						"The cow should move sideways toward the safe candidate, not into the lava. Moved from z=" + startZ
								+ " to z=" + cow.getZ());
				context.succeed();
			});
		});
	}

	@GameTest(environment = SAFE_PATH_OFF, skyAccess = true, maxTicks = 1800)
	public void withSafePathingOffTheOldLavaDestinationIsChosen(GameTestHelper context) {
		ConfigTestLock.acquire(context, () -> {
			Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
			String original = null;
			try {
				original = Files.readString(file, StandardCharsets.UTF_8);
				JsonObject root = JsonParser.parseString(original).getAsJsonObject();
				root.getAsJsonObject("safePathing").addProperty("enabled", false);
				Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
				reloadConfig(context);

				setClock(context, NOON_OF_DAY);
				Mob cow = context.spawnWithNoFreeWill(EntityTypes.COW, ANIMAL_POS);
				context.assertTrue(MobDifficulty.level(cow) == 1, "Noon of the first day should be level 1");
				ServerPlayer player = spawnPlayer(context, cow, 2, 0);
				player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));

				List<HidePoint.Point> candidates = prepareHazards(context, cow, player);
				String savedOriginal = original;
				waitFor(context, "the cow to choose the old escape point", () -> FleeManager.fleeTarget(cow) != null, 200,
						() -> {
							try {
								HidePoint.Point target = FleeManager.fleeTarget(cow);
								assertPoint("With safe pathing off the old straight-away destination is chosen exactly",
										candidates.get(0), target);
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
							context.assertTrue(false, "The cow did not choose an escape point in time");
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
	 * Builds the destination columns of all seven candidates with a stone ground below and
	 * clear feet and head, then fills the straight-away candidate with lava. Global coordinates
	 * are used because the cow and the mock player live at world positions.
	 */
	private static List<HidePoint.Point> prepareHazards(GameTestHelper context, Mob cow, ServerPlayer player) {
		List<HidePoint.Point> candidates = HidePoint.candidates(cow.getX(), cow.getZ(), player.getX(), player.getZ(),
				FLEE_DISTANCE);
		ServerLevel level = context.getLevel();
		int y = (int) Math.floor(cow.getY());
		for (HidePoint.Point candidate : candidates) {
			int x = (int) Math.floor(candidate.x());
			int z = (int) Math.floor(candidate.z());
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					level.setBlockAndUpdate(new BlockPos(x + dx, y - 1, z + dz), Blocks.STONE.defaultBlockState());
				}
			}
			level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(new BlockPos(x, y + 1, z), Blocks.AIR.defaultBlockState());
		}

		HidePoint.Point straight = candidates.get(0);
		int lavaX = (int) Math.floor(straight.x());
		int lavaZ = (int) Math.floor(straight.z());
		level.setBlockAndUpdate(new BlockPos(lavaX, y, lavaZ), Blocks.LAVA.defaultBlockState());
		level.setBlockAndUpdate(new BlockPos(lavaX, y + 1, lavaZ), Blocks.LAVA.defaultBlockState());
		return candidates;
	}

	private static void assertPoint(String message, HidePoint.Point expected, HidePoint.Point actual) {
		if (Math.abs(expected.x() - actual.x()) > 1.0e-6 || Math.abs(expected.z() - actual.z()) > 1.0e-6) {
			throw new AssertionError(message + ". Expected (" + expected.x() + ", " + expected.z() + ") but was ("
					+ actual.x() + ", " + actual.z() + ")");
		}
	}

	private static void assertNotPoint(String message, HidePoint.Point actual, HidePoint.Point unexpected) {
		if (Math.abs(unexpected.x() - actual.x()) <= 1.0e-6 && Math.abs(unexpected.z() - actual.z()) <= 1.0e-6) {
			throw new AssertionError(message + ": (" + actual.x() + ", " + actual.z() + ")");
		}
	}

	private static ServerPlayer spawnPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		ServerPlayer player = context.makeMockServerPlayerInLevel();
		player.teleportTo(near.getX() + dx, near.getY(), near.getZ() + dz);
		return player;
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

	private static void restoreConfig(GameTestHelper context, Path file, String original) {
		try {
			Files.writeString(file, original, StandardCharsets.UTF_8);
			reloadConfig(context);
		} catch (IOException e) {
			throw new IllegalStateException("The config file could not be restored", e);
		}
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
