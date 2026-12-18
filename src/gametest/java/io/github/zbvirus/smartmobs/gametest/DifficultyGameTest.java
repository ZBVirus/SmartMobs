package io.github.zbvirus.smartmobs.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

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
 * stores. Every test changes the clock, so each runs in its own test environment:
 * environments are batches, and batches run one after another. A test sets the clock in
 * the step in which it reads the time of day, because the clock an environment sets has
 * moved on by the time the test runs (see {@link #setClock}), and a test that depends on
 * the light waits until the light has settled (see {@link #waitFor}). The Nether and the End
 * are not visited; their tiers are covered by the unit tests of the pure difficulty rule.
 */
public class DifficultyGameTest extends IsolatedGameTest {
	private static final String NOON = "smartmobs-gametest:noon";
	private static final String MIDNIGHT = "smartmobs-gametest:midnight";
	private static final String DAY_7 = "smartmobs-gametest:day_7";
	private static final String DAY_100 = "smartmobs-gametest:day_100";
	private static final String NOON_ROOF = "smartmobs-gametest:noon_roof";
	private static final String NOON_REFRESH = "smartmobs-gametest:noon_refresh";
	private static final BlockPos MOB_POS = new BlockPos(3, 0, 3);
	/** Times of the Overworld clock of the first game day. */
	private static final long NOON_OF_DAY = 6000;
	private static final long MIDNIGHT_OF_DAY = 18000;
	private static final long DAY_100_NOON = 100 * MobDifficulty.TICKS_PER_DAY + NOON_OF_DAY;

	@GameTest(environment = NOON, skyAccess = true, maxTicks = 1800)
	public void mobInDaylightIsTierOne(GameTestHelper context) {
		Mob mob = spawnCow(context);
		setTimeOfDay(context, mob, NOON_OF_DAY);
		PlaceFacts facts = MobDifficulty.facts(mob);

		context.assertTrue(facts.day(), "It should be day at noon, but the facts say night. " + timeFacts(context));
		context.assertTrue(facts.skyLight(), "Sky light should reach a mob on the empty test structure");
		context.assertTrue(!facts.lateGameStructure(), "The test structure is not a late-game structure");
		context.assertTrue(Difficulty.placeTier(facts) == 1, "A mob in daylight should be in tier 1, but its facts are " + facts);

		MobMemory memory = MemoryStore.memory(mob);
		context.assertTrue(MobDifficulty.level(mob) == 1, "A mob on the daylight surface of a new world should be level 1");
		context.assertTrue(memory.pressureLevel() == 1 && memory.placeTier() == 1, "The record should hold level 1 and tier 1");
		context.assertTrue(memory.levelTime() == mob.level().getGameTime(), "The record should hold when the level was computed");
		context.assertTrue(MobDifficulty.gameDay(mob.level()) == 0, "Noon of the first day should be day 0");
		context.succeed();
	}

	@GameTest(environment = MIDNIGHT, skyAccess = true, maxTicks = 1800)
	public void mobAtNightIsTierTwo(GameTestHelper context) {
		Mob mob = spawnCow(context);
		setTimeOfDay(context, mob, MIDNIGHT_OF_DAY);
		PlaceFacts facts = MobDifficulty.facts(mob);

		context.assertTrue(!facts.day(), "It should be night at midnight, but the facts say day. " + timeFacts(context));
		context.assertTrue(facts.skyLight(), "Sky light still reaches the mob at night");
		context.assertTrue(Difficulty.placeTier(facts) == 2, "A mob at night should be in tier 2, but its facts are " + facts);
		context.assertTrue(MobDifficulty.level(mob) == 2, "A mob on the surface at night of a new world should be level 2");
		context.succeed();
	}

	@GameTest(environment = NOON_ROOF, skyAccess = true, maxTicks = 1800)
	public void mobUnderARoofIsTierTwoInDaylight(GameTestHelper context) {
		Mob mob = spawnCow(context);
		buildRoof(context);

		// The light engine computes the shadow of the roof in the ticks after the blocks are placed.
		waitFor(context, "the shadow of the roof", () -> !skyLightReaches(context, mob), 200, () -> {
			setTimeOfDay(context, mob, NOON_OF_DAY);
			PlaceFacts facts = MobDifficulty.facts(mob);

			context.assertTrue(facts.day(), "It should be day under the roof at noon. " + timeFacts(context));
			context.assertTrue(!facts.skyLight(), "Sky light should not reach a mob under a stone roof");
			context.assertTrue(Difficulty.placeTier(facts) == 2, "A mob under a roof should be in tier 2, but its facts are " + facts);
			context.assertTrue(MobDifficulty.level(mob) == 2, "A mob under a roof should be level 2 in a new world");
			context.succeed();
		});
	}

	@GameTest(environment = NOON_REFRESH, skyAccess = true, maxTicks = 1800)
	public void levelIsRecomputedAfterLevelRefreshTicksAndNotBefore(GameTestHelper context) {
		Mob mob = spawnCow(context);
		MobMemory memory = MemoryStore.memory(mob);
		setTimeOfDay(context, mob, NOON_OF_DAY);

		context.assertTrue(MobDifficulty.level(mob) == 1, "The mob starts in daylight at level 1");
		long computedAt = memory.levelTime();
		buildRoof(context);

		waitFor(context, "the shadow of the roof", () -> !skyLightReaches(context, mob), 200, () -> {
			long shadowAt = mob.level().getGameTime();
			context.assertTrue(shadowAt - computedAt < 200, "The shadow took " + (shadowAt - computedAt)
					+ " ticks, which is not shorter than levelRefreshTicks");
			checkRefresh(context, mob, memory, computedAt);
		});
	}

	/**
	 * Checks the level on every tick from the settled roof: while fewer than
	 * {@code levelRefreshTicks} have passed since the computation it is still the old one, and
	 * from then on it is computed again. The clock is set again before the level is read, so
	 * that the new level comes from the roof and not from the time having moved on.
	 */
	private static void checkRefresh(GameTestHelper context, Mob mob, MobMemory memory, long computedAt) {
		long age = mob.level().getGameTime() - computedAt;
		if (age < 200) {
			context.assertTrue(MobDifficulty.level(mob) == 1, age + " ticks after the computation, before levelRefreshTicks, the level is "
					+ MobDifficulty.level(mob));
			context.assertTrue(memory.levelTime() == computedAt, "The record must still hold the first computation time");
			context.runAfterDelay(1, () -> checkRefresh(context, mob, memory, computedAt));
		} else {
			setTimeOfDay(context, mob, NOON_OF_DAY);
			int level = MobDifficulty.level(mob);
			context.assertTrue(level == 2, age + " ticks after the computation, with the roof in place, the level is " + level);
			context.assertTrue(memory.levelTime() >= computedAt + 200, "The record must hold the new computation time");
			context.succeed();
		}
	}

	@GameTest(environment = DAY_7, skyAccess = true, maxTicks = 1800)
	public void worldStageFollowsTheGameDay(GameTestHelper context) {
		Mob mob = spawnCow(context);

		assertLevel(context, mob, 7, 1, "day 7, the day before stage 2");
		assertLevel(context, mob, 8, 2, "day 8, the first day of stage 2");
		assertLevel(context, mob, 23, 2, "day 23");
		assertLevel(context, mob, 24, 3, "day 24, the first day of stage 3");
		assertLevel(context, mob, 47, 3, "day 47");
		assertLevel(context, mob, 48, 4, "day 48, the first day of stage 4");
		assertLevel(context, mob, 500, 4, "day 500");
		context.succeed();
	}

	@GameTest(environment = DAY_100, skyAccess = true, maxTicks = 1800)
	public void worldStageFollowsTheConfig(GameTestHelper context) {
		ConfigTestLock.acquire(context, () -> {
			Path file = ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir());
			Mob mob = spawnCow(context);
			String original;
			try {
				original = Files.readString(file, StandardCharsets.UTF_8);
			} catch (IOException e) {
				ConfigTestLock.release();
				throw new IllegalStateException("The config file could not be read", e);
			}

			try {
				try {
					setClock(context, mob, DAY_100_NOON);
					assertStageForDays(context, mob, file, "[101, 102, 103]", 1, "the world has not reached stage 2");
					assertStageForDays(context, mob, file, "[100, 101, 102]", 2, "day 100 is the first day of stage 2");
					assertStageForDays(context, mob, file, "[50, 100, 150]", 3, "day 100 is the first day of stage 3");
					assertStageForDays(context, mob, file, "[8, 24, 48]", 4, "the default days");
				} catch (IOException e) {
					throw new RuntimeException(e);
				}
			} finally {
				try {
					try {
						Files.writeString(file, original, StandardCharsets.UTF_8);
					} catch (IOException e) {
						throw new RuntimeException(e);
					}
					reloadConfig(context);
				} finally {
					ConfigTestLock.release();
				}
			}

			context.succeed();
		});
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

	/** Writes the game days into the config file, reloads it and checks the stage of the mob on day 100. */
	private static void assertStageForDays(GameTestHelper context, Mob mob, Path file, String days, int expectedStage, String why)
			throws IOException {
		var root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
		root.getAsJsonObject("general").add("worldStageDays", JsonParser.parseString(days));
		Files.writeString(file, root.toString(), StandardCharsets.UTF_8);
		reloadConfig(context);

		setClock(context, mob, DAY_100_NOON);
		MobMemory memory = MemoryStore.memory(mob);
		memory.clearLevel();
		int level = MobDifficulty.level(mob);
		context.assertTrue(level == expectedStage, "With worldStageDays " + days + ", " + why + ", a mob in tier 1 should be level "
				+ expectedStage + " on day 100, but it is level " + level);
	}

	/** Moves the clock to noon of the game day, drops the cached level and checks the level of the mob in tier 1. */
	private static void assertLevel(GameTestHelper context, Mob mob, long gameDay, int expectedLevel, String why) {
		setClock(context, mob, gameDay * MobDifficulty.TICKS_PER_DAY + NOON_OF_DAY);
		context.assertTrue(MobDifficulty.gameDay(mob.level()) == gameDay, "The clock should be on day " + gameDay);

		MobMemory memory = MemoryStore.memory(mob);
		memory.clearLevel();
		int actual = MobDifficulty.level(mob);
		context.assertTrue(actual == expectedLevel, "On " + why + " a mob in tier 1 should be level " + expectedLevel + ", not " + actual);
	}

	/**
	 * Sets the overworld clock and brings the level's sky brightness up to date with it. The
	 * test environments set the clock when their batch starts, but on a fast or unthrottled
	 * server the clock has moved on by the time the test reads it, so each test sets the
	 * clock itself, in the step in which it reads. The level refreshes its sky brightness
	 * once per tick; without the refresh the test would read the time of day of the tick before.
	 */
	private static void setClock(GameTestHelper context, Mob mob, long clockTicks) {
		ServerLevel level = (ServerLevel) mob.level();
		level.getServer().clockManager().setTotalTicks(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD), clockTicks);
		level.environmentAttributes().invalidateTickCache();
		level.updateSkyBrightness();
		context.assertTrue(level.getOverworldClockTime() == clockTicks, "The clock should be at " + clockTicks + ", not "
				+ level.getOverworldClockTime());
	}

	/** Sets the clock to the given time of the first game day. */
	private static void setTimeOfDay(GameTestHelper context, Mob mob, long timeOfDay) {
		setClock(context, mob, timeOfDay);
	}

	/** Whether the sky light at the block of the mob's eyes is full. This does not depend on the time of day. */
	private static boolean skyLightReaches(GameTestHelper context, Mob mob) {
		return mob.level().canSeeSky(BlockPos.containing(mob.getEyePosition()));
	}

	/**
	 * Waits for the game to settle: runs the check on every tick and continues once it holds.
	 * The light engine computes the shadow of placed blocks in the ticks after they are
	 * placed, so a fixed number of ticks is not enough. The test fails if the condition has
	 * not held after {@code maxTicks} ticks. Every step schedules a new runnable, because the
	 * framework keys its schedule by the runnable.
	 */
	private static void waitFor(GameTestHelper context, String what, Supplier<Boolean> condition, int maxTicks, Runnable then) {
		context.runAfterDelay(1, () -> {
			if (condition.get()) {
				then.run();
			} else if (maxTicks <= 1) {
				context.assertTrue(false, "The game did not settle in time: waited for " + what + ". " + timeFacts(context));
			} else {
				waitFor(context, what, condition, maxTicks - 1, then);
			}
		});
	}

	/** Diagnostic values for a failure message. */
	private static String timeFacts(GameTestHelper context) {
		ServerLevel level = context.getLevel();
		return "clock=" + level.getOverworldClockTime() + " game=" + level.getGameTime() + " darken=" + level.getSkyDarken();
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
