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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;

/**
 * The herd alarm on a real server. Every test puts a wall between the animal that sees the
 * zombie and the herd, so the herd only moves because the alarm reached it, through the
 * wall. Most tests set the clock to midnight (level 2); the test of a flee start at level 1
 * sets noon. The two radius tests use their own test environments because they reload the
 * config with a smaller alarm radius.
 */
public class HerdAlarmGameTest {
	private static final String NOON = "smartmobs-gametest:noon";
	private static final String MIDNIGHT = "smartmobs-gametest:midnight";
	private static final String HERD_RADIUS = "smartmobs-gametest:herd_radius";
	private static final String HERD_CHAIN = "smartmobs-gametest:herd_chain";
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;

	private static final BlockPos FIRST_COW_POS = new BlockPos(2, 0, 2);
	private static final BlockPos ZOMBIE_POS = new BlockPos(2, 0, 1);
	private static final BlockPos HERD_POS = new BlockPos(4, 0, 2);

	@GameTest(environment = MIDNIGHT, skyAccess = true, maxTicks = 240)
	public void cowNearAFleeingCowAlsoMovesAway(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
		Mob firstCow = context.spawnWithNoFreeWill(EntityTypes.COW, FIRST_COW_POS);
		buildWall(context);
		Mob secondCow = context.spawnWithNoFreeWill(EntityTypes.COW, HERD_POS);
		spawnUnarmedPlayer(context, firstCow, 3, 3);
		context.assertTrue(MobDifficulty.level(firstCow) == 2, "Midnight should be level 2");

		double startDistance = secondCow.distanceTo(zombie);
		waitFor(context, "the alarmed cow to move away from the threat", () -> secondCow.distanceTo(zombie) > startDistance + 1.0, 140,
				() -> {
					context.assertTrue(secondCow.distanceTo(zombie) > startDistance + 1.0,
							"The alarmed cow should move away from the threat");
					context.succeed();
				});
	}

	@GameTest(environment = NOON, skyAccess = true, maxTicks = 240)
	public void animalStartingToFleeAtLevelOneDoesNotAlarmItsHerdMates(GameTestHelper context) {
		setClock(context, NOON_OF_DAY);
		Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
		Mob firstCow = context.spawnWithNoFreeWill(EntityTypes.COW, FIRST_COW_POS);
		buildWall(context);
		Mob secondCow = context.spawnWithNoFreeWill(EntityTypes.COW, HERD_POS);
		spawnUnarmedPlayer(context, firstCow, 3, 3);
		context.assertTrue(MobDifficulty.level(firstCow) == 1, "Noon of the first day should be level 1");

		double firstStartDistance = firstCow.distanceTo(zombie);
		double secondStartX = secondCow.getX();
		double secondStartZ = secondCow.getZ();
		context.runAfterDelay(100, () -> {
			context.assertTrue(firstCow.distanceTo(zombie) > firstStartDistance + 0.5,
					"The cow that sees the zombie should be fleeing at level 1. Distance from "
							+ firstStartDistance + " to " + firstCow.distanceTo(zombie));
			context.assertTrue(Math.hypot(secondCow.getX() - secondStartX, secondCow.getZ() - secondStartZ) < 0.5,
					"A level 1 flee start must not alarm the herd. The second cow moved from (" + secondStartX + ", "
							+ secondStartZ + ") to (" + secondCow.getX() + ", " + secondCow.getZ() + ")");
			context.succeed();
		});
	}

	@GameTest(environment = MIDNIGHT, skyAccess = true, maxTicks = 240)
	public void pigNearAFleeingCowDoesNotMove(GameTestHelper context) {
		setClock(context, MIDNIGHT_OF_DAY);
		context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
		Mob firstCow = context.spawnWithNoFreeWill(EntityTypes.COW, FIRST_COW_POS);
		buildWall(context);
		Mob pig = context.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(4, 0, 3));
		spawnUnarmedPlayer(context, firstCow, 3, 3);
		context.assertTrue(MobDifficulty.level(firstCow) == 2, "Midnight should be level 2");

		double firstCowStartZ = firstCow.getZ();
		double pigStartX = pig.getX();
		double pigStartZ = pig.getZ();
		context.runAfterDelay(100, () -> {
			context.assertTrue(firstCow.getZ() > firstCowStartZ + 0.5,
					"The cow that sees the zombie should be fleeing. Moved from z=" + firstCowStartZ + " to z=" + firstCow.getZ());
			context.assertTrue(Math.hypot(pig.getX() - pigStartX, pig.getZ() - pigStartZ) < 0.5,
					"A pig is not of the cow's type and must not be alarmed. Moved from (" + pigStartX + ", " + pigStartZ
							+ ") to (" + pig.getX() + ", " + pig.getZ() + ")");
			context.succeed();
		});
	}

	@GameTest(environment = HERD_RADIUS, skyAccess = true, maxTicks = 240)
	public void animalOutsideTheAlarmRadiusDoesNotMove(GameTestHelper context) throws IOException {
		setClock(context, MIDNIGHT_OF_DAY);
		Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
		String original = Files.readString(file, StandardCharsets.UTF_8);
		try {
			setHerdAlarmRadius(context, file, 3);

			Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
			Mob firstCow = context.spawnWithNoFreeWill(EntityTypes.COW, FIRST_COW_POS);
			buildWall(context);
			Mob nearCow = context.spawnWithNoFreeWill(EntityTypes.COW, HERD_POS);
			Mob farCow = context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(6, 0, 6));
			spawnUnarmedPlayer(context, firstCow, 3, 3);
			context.assertTrue(MobDifficulty.level(firstCow) == 2, "Midnight should be level 2");
			context.assertTrue(firstCow.distanceToSqr(farCow) > 9.0, "The far cow should be outside the 3 block radius");
			context.assertTrue(firstCow.distanceToSqr(nearCow) <= 9.0, "The near cow should be inside the 3 block radius");

			double nearStart = nearCow.distanceTo(zombie);
			double farStartX = farCow.getX();
			double farStartZ = farCow.getZ();
			context.runAfterDelay(100, () -> {
				double nearMove = nearCow.distanceTo(zombie) - nearStart;
				double farMove = Math.hypot(farCow.getX() - farStartX, farCow.getZ() - farStartZ);
				double farX = farCow.getX();
				double farZ = farCow.getZ();
				restoreConfig(context, file, original);
				context.assertTrue(nearMove > 0.5, "The cow inside the radius should be alarmed and move away");
				context.assertTrue(farMove < 0.5, "A cow outside the alarm radius must not move. Moved from (" + farStartX
						+ ", " + farStartZ + ") to (" + farX + ", " + farZ + ")");
				context.succeed();
			});
		} catch (IOException | RuntimeException | Error e) {
			restoreConfig(context, file, original);
			throw e;
		}
	}

	@GameTest(environment = HERD_CHAIN, skyAccess = true, maxTicks = 240)
	public void alarmedAnimalDoesNotAlarmBeyondOneRadius(GameTestHelper context) throws IOException {
		setClock(context, MIDNIGHT_OF_DAY);
		Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
		String original = Files.readString(file, StandardCharsets.UTF_8);
		try {
			setHerdAlarmRadius(context, file, 3);

			Mob zombie = context.spawnWithNoFreeWill(EntityTypes.ZOMBIE, ZOMBIE_POS);
			Mob firstCow = context.spawnWithNoFreeWill(EntityTypes.COW, FIRST_COW_POS);
			buildWall(context);
			Mob alarmedCow = context.spawnWithNoFreeWill(EntityTypes.COW, HERD_POS);
			Mob thirdCow = context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(6, 0, 2));
			spawnUnarmedPlayer(context, firstCow, 3, 3);
			context.assertTrue(MobDifficulty.level(firstCow) == 2, "Midnight should be level 2");
			context.assertTrue(firstCow.distanceToSqr(alarmedCow) <= 9.0, "The alarmed cow should be inside the radius");
			context.assertTrue(alarmedCow.distanceToSqr(thirdCow) <= 9.0,
					"The third cow should be inside the alarmed cow's radius");
			context.assertTrue(firstCow.distanceToSqr(thirdCow) > 9.0, "The third cow should be outside the first cow's radius");

			double alarmedStart = alarmedCow.distanceTo(zombie);
			double thirdStartX = thirdCow.getX();
			double thirdStartZ = thirdCow.getZ();
			context.runAfterDelay(100, () -> {
				double alarmedMove = alarmedCow.distanceTo(zombie) - alarmedStart;
				double thirdMove = Math.hypot(thirdCow.getX() - thirdStartX, thirdCow.getZ() - thirdStartZ);
				double thirdX = thirdCow.getX();
				double thirdZ = thirdCow.getZ();
				restoreConfig(context, file, original);
				context.assertTrue(alarmedMove > 0.5, "The alarmed cow should move away from the threat");
				context.assertTrue(thirdMove < 0.5,
						"An alarmed cow must not alarm another cow, so the third cow must stay put. Moved from ("
								+ thirdStartX + ", " + thirdStartZ + ") to (" + thirdX + ", " + thirdZ + ")");
				context.succeed();
			});
		} catch (IOException | RuntimeException | Error e) {
			restoreConfig(context, file, original);
			throw e;
		}
	}

	/** A stone wall between the cow that sees the zombie (x 0..2) and the herd (x 4..7). */
	private static void buildWall(GameTestHelper context) {
		for (int z = 0; z < 8; z++) {
			for (int y = 0; y <= 2; y++) {
				context.setBlock(new BlockPos(3, y, z), Blocks.STONE);
			}
		}
	}

	private static ServerPlayer spawnUnarmedPlayer(GameTestHelper context, Mob near, double dx, double dz) {
		ServerPlayer player = context.makeMockServerPlayerInLevel();
		player.teleportTo(near.getX() + dx, near.getY(), near.getZ() + dz);
		return player;
	}

	private static void setClock(GameTestHelper context, long clockTicks) {
		ServerLevel level = context.getLevel();
		level.getServer().clockManager().setTotalTicks(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD), clockTicks);
		level.updateSkyBrightness();
		context.assertTrue(level.getOverworldClockTime() == clockTicks, "The clock should be at " + clockTicks + ", not "
				+ level.getOverworldClockTime());
	}

	private static void setHerdAlarmRadius(GameTestHelper context, Path file, int radius) throws IOException {
		JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
		root.getAsJsonObject("herdAlarm").addProperty("herdAlarmRadius", radius);
		Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
		reloadConfig(context);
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
