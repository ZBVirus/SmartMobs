package io.github.zbvirus.smartmobs.gametest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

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
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;

import io.github.zbvirus.smartmobs.config.ConfigLoader;
import io.github.zbvirus.smartmobs.difficulty.Difficulty;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.difficulty.PlaceFacts;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.memory.MobMemory;

/**
 * The difficulty adapter on a real server: the facts it reads for a mob and the level it
 * stores. Each test that changes the clock or the config runs in its own test environment,
 * so that it does not disturb the others: environments are batches, and batches run one
 * after another. The Nether and the End are not visited; their tiers are covered by the
 * unit tests of the pure difficulty rule.
 */
public class DifficultyGameTest {
	private static final String NOON = "smartmobs-gametest:noon";
	private static final String MIDNIGHT = "smartmobs-gametest:midnight";
	private static final String DAY_7 = "smartmobs-gametest:day_7";
	private static final String DAY_100 = "smartmobs-gametest:day_100";
	private static final BlockPos MOB_POS = new BlockPos(3, 0, 3);

	@GameTest(environment = NOON, skyAccess = true, setupTicks = 2)
	public void mobInDaylightIsTierOne(GameTestHelper context) {
		Mob mob = spawnCow(context);
		PlaceFacts facts = MobDifficulty.facts(mob);

		context.assertTrue(facts.day(), "It should be day in the noon environment, but the facts say night");
		context.assertTrue(facts.skyLight(), "Sky light should reach a mob on the empty test structure");
		context.assertTrue(!facts.lateGameStructure(), "The test structure is not a late-game structure");
		context.assertTrue(Difficulty.placeTier(facts) == 1, "A mob in daylight should be in tier 1, but its facts are " + facts);

		MobMemory memory = MemoryStore.memory(mob);
		context.assertTrue(MobDifficulty.level(mob) == 1, "A mob on the daylight surface of a new world should be level 1");
		context.assertTrue(memory.pressureLevel() == 1 && memory.placeTier() == 1, "The record should hold level 1 and tier 1");
		context.assertTrue(memory.levelTime() == mob.level().getGameTime(), "The record should hold when the level was computed");
		context.assertTrue(MobDifficulty.gameDay(mob.level()) == 0, "The noon environment should be day 0");
		context.succeed();
	}

	@GameTest(environment = MIDNIGHT, skyAccess = true, setupTicks = 2)
	public void mobAtNightIsTierTwo(GameTestHelper context) {
		Mob mob = spawnCow(context);
		PlaceFacts facts = MobDifficulty.facts(mob);

		context.assertTrue(!facts.day(), "It should be night in the midnight environment, but the facts say day");
		context.assertTrue(facts.skyLight(), "Sky light still reaches the mob at night");
		context.assertTrue(Difficulty.placeTier(facts) == 2, "A mob at night should be in tier 2, but its facts are " + facts);

		context.assertTrue(MobDifficulty.level(mob) == 2, "A mob on the surface at night of a new world should be level 2");
		context.succeed();
	}

	@GameTest(environment = NOON, skyAccess = true, setupTicks = 2)
	public void mobUnderARoofIsTierTwoInDaylight(GameTestHelper context) {
		Mob mob = spawnCow(context);
		buildRoof(context);

		context.runAfterDelay(2, () -> {
			PlaceFacts facts = MobDifficulty.facts(mob);

			context.assertTrue(facts.day(), "It should be day under the roof");
			context.assertTrue(!facts.skyLight(), "Sky light should not reach a mob under a stone roof");
			context.assertTrue(Difficulty.placeTier(facts) == 2, "A mob under a roof should be in tier 2, but its facts are " + facts);
			context.assertTrue(MobDifficulty.level(mob) == 2, "A mob under a roof should be level 2 in a new world");
			context.succeed();
		});
	}

	@GameTest(environment = NOON, skyAccess = true, setupTicks = 2, maxTicks = 220)
	public void levelIsRecomputedAfterLevelRefreshTicksAndNotBefore(GameTestHelper context) {
		Mob mob = spawnCow(context);
		MobMemory memory = MemoryStore.memory(mob);
		long computedAt = mob.level().getGameTime();

		context.assertTrue(MobDifficulty.level(mob) == 1, "The mob starts in daylight at level 1");
		buildRoof(context);

		context.runAfterDelay(1, () -> context.assertTrue(MobDifficulty.level(mob) == 1,
				"One tick after the roof was built the cached level is still used"));

		context.runAfterDelay(199, () -> {
			long now = mob.level().getGameTime();
			context.assertTrue(now - computedAt < 200, "The test slipped past the refresh interval: " + (now - computedAt) + " ticks");
			context.assertTrue(MobDifficulty.level(mob) == 1, "One tick before levelRefreshTicks the level must not be recomputed");
			context.assertTrue(memory.levelTime() == computedAt, "The record must still hold the first computation time");
		});

		context.runAfterDelay(200, () -> {
			long now = mob.level().getGameTime();
			context.assertTrue(now - computedAt >= 200, "Fewer than levelRefreshTicks have passed: " + (now - computedAt));
			context.assertTrue(MobDifficulty.level(mob) == 2, "After levelRefreshTicks the level must be computed again from the roof");
			context.assertTrue(memory.levelTime() >= computedAt + 200, "The record must hold the new computation time");
			context.succeed();
		});
	}

	@GameTest(environment = DAY_7, skyAccess = true, setupTicks = 2)
	public void worldStageFollowsTheGameDay(GameTestHelper context) {
		ServerLevel level = context.getLevel();
		Mob mob = spawnCow(context);

		context.assertTrue(MobDifficulty.gameDay(level) == 7, "The environment should be day 7, not day " + MobDifficulty.gameDay(level));
		assertLevel(context, mob, 7, 1, "day 7, the day before stage 2");
		assertLevel(context, mob, 8, 2, "day 8, the first day of stage 2");
		assertLevel(context, mob, 23, 2, "day 23");
		assertLevel(context, mob, 24, 3, "day 24, the first day of stage 3");
		assertLevel(context, mob, 47, 3, "day 47");
		assertLevel(context, mob, 48, 4, "day 48, the first day of stage 4");
		assertLevel(context, mob, 500, 4, "day 500");
		context.succeed();
	}

	@GameTest(environment = DAY_100, skyAccess = true, setupTicks = 2)
	public void worldStageFollowsTheConfig(GameTestHelper context) throws Exception {
		Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
		String original = Files.readString(file, StandardCharsets.UTF_8);
		Mob mob = spawnCow(context);

		try {
			context.assertTrue(MobDifficulty.gameDay(context.getLevel()) == 100, "The environment should be day 100");
			assertStageForDays(context, mob, file, "[101, 102, 103]", 1, "the world has not reached stage 2");
			assertStageForDays(context, mob, file, "[100, 101, 102]", 2, "day 100 is the first day of stage 2");
			assertStageForDays(context, mob, file, "[50, 100, 150]", 3, "day 100 is the first day of stage 3");
			assertStageForDays(context, mob, file, "[8, 24, 48]", 4, "the default days");
		} finally {
			Files.writeString(file, original, StandardCharsets.UTF_8);
			reloadConfig(context);
		}

		context.assertTrue(MemoryStore.memory(mob).placeTier() == 1, "The mob is on the daylight surface");
		context.succeed();
	}

	private void assertStageForDays(GameTestHelper context, Mob mob, Path file, String days, int expectedStage, String why) throws Exception {
		var root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
		root.getAsJsonObject("general").add("worldStageDays", JsonParser.parseString(days));
		Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
		reloadConfig(context);

		MobMemory memory = MemoryStore.memory(mob);
		memory.clearLevel();
		int level = MobDifficulty.level(mob);
		context.assertTrue(level == expectedStage, "With worldStageDays " + days + ", " + why + ", a mob in tier 1 should be level "
				+ expectedStage + " on day 100, but it is level " + level);
	}

	/** Runs the reload command of the server console and checks that it reported no correction. */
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

	/** Moves the clock to noon of the game day, drops the cached level and checks the level of the mob in tier 1. */
	private static void assertLevel(GameTestHelper context, Mob mob, long gameDay, int expectedLevel, String why) {
		ServerLevel level = (ServerLevel) mob.level();
		level.getServer().clockManager().setTotalTicks(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD),
				gameDay * MobDifficulty.TICKS_PER_DAY + 6000);
		context.assertTrue(MobDifficulty.gameDay(level) == gameDay, "The clock should be on day " + gameDay);

		MobMemory memory = MemoryStore.memory(mob);
		memory.clearLevel();
		int actual = MobDifficulty.level(mob);
		context.assertTrue(actual == expectedLevel, "On " + why + " a mob in tier 1 should be level " + expectedLevel + ", not " + actual);
	}

	private static Mob spawnCow(GameTestHelper context) {
		return context.spawnWithNoFreeWill(EntityTypes.COW, MOB_POS);
	}

	/** A stone roof over the whole test structure, three blocks above its floor. */
	private static void buildRoof(GameTestHelper context) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				context.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
			}
		}
	}
}
