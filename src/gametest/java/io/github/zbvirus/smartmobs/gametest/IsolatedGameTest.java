package io.github.zbvirus.smartmobs.gametest;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.CustomTestMethodInvoker;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.gamerules.GameRules;

import io.github.zbvirus.smartmobs.memory.MemoryStore;

/**
 * Base class for every game test. Before each test method runs it removes everything an
 * earlier test could have left behind: the mock players (the game test framework never
 * removes them, they stay online and keep chunks loaded), the mobs and other entities
 * spawned by earlier tests, the shared memory store, a config file left changed by a test
 * that timed out while holding the config lock, and a mobGriefing rule left off.
 *
 * <p>Tests must not share a batch when they can see each other's entities or world state;
 * each test that depends on its surroundings has its own test environment, and test
 * environments are batches. Cleanup at the start of the next test therefore runs with no
 * other test active.
 */
public abstract class IsolatedGameTest implements CustomTestMethodInvoker {
	@Override
	public void invokeTestMethod(GameTestHelper context, Method method) throws ReflectiveOperationException {
		reset(context);
		try {
			method.invoke(this, context);
		} catch (InvocationTargetException e) {
			Throwable cause = e.getTargetException();
			if (cause instanceof RuntimeException runtime) {
				throw runtime;
			}
			if (cause instanceof Error error) {
				throw error;
			}
			throw new RuntimeException(cause);
		}
	}

	private static void reset(GameTestHelper context) {
		ConfigTestLock.restoreIfLeaked(context);

		MinecraftServer server = context.getLevel().getServer();
		// The leader mechanic rolls an extra leader chance for fresh zombies at Normal or
		// Hard difficulty. The tests promote their leaders explicitly with the vanilla
		// modifier, so keep the server on Easy and make that random roll impossible.
		server.setDifficulty(Difficulty.EASY, true);
		for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
			server.getPlayerList().remove(player);
		}
		for (ServerLevel level : server.getAllLevels()) {
			List<Entity> entities = new ArrayList<>();
			level.getAllEntities().forEach(entities::add);
			for (Entity entity : entities) {
				if (!(entity instanceof Player) && !entity.isRemoved()) {
					entity.discard();
				}
			}
			level.getGameRules().set(GameRules.MOB_GRIEFING, true, server);
			// A rainy or thundering sky changes sky light, which the pressure-level tests
			// read through isBrightOutside(). The game test world is reused between runs, so
			// clear the saved weather too and stop the weather cycle during the tests.
			level.getGameRules().set(GameRules.ADVANCE_WEATHER, false, server);
			level.resetWeatherCycle();
			level.setRainLevel(0.0F);
			level.setThunderLevel(0.0F);
			level.updateSkyBrightness();
		}
		MemoryStore.of(server).clear();
	}
}
