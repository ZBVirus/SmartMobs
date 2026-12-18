package io.github.zbvirus.smartmobs.gametest;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTestHelper;

import io.github.zbvirus.smartmobs.SmartMobs;
import io.github.zbvirus.smartmobs.Startup;

/**
 * Runs inside a headless dedicated server that has the mod loaded.
 */
public class SmartMobsGameTest extends IsolatedGameTest {
	private static final String SMOKE = "smartmobs-gametest:smoke";
	@GameTest(environment = SMOKE, maxTicks = 1800)
	public void modIsLoaded(GameTestHelper context) {
		context.assertTrue(FabricLoader.getInstance().isModLoaded(SmartMobs.MOD_ID), "Mod '" + SmartMobs.MOD_ID + "' is not loaded");
		context.succeed();
	}

	@GameTest(environment = SMOKE, maxTicks = 1800)
	public void startupHookRan(GameTestHelper context) {
		context.assertTrue(Startup.hasStarted(), "The server entrypoint did not run before the game tests");
		context.succeed();
	}

	@GameTest(environment = SMOKE, maxTicks = 1800)
	public void startupHookUsedTheModVersion(GameTestHelper context) {
		String actual = Startup.startedVersion().orElse("");
		String expected = SmartMobs.version();

		context.assertTrue(actual.equals(expected), "Startup ran with version '" + actual + "' but fabric.mod.json declares '" + expected + "'");
		context.succeed();
	}
}
