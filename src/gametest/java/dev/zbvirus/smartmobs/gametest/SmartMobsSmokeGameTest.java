package dev.zbvirus.smartmobs.gametest;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/**
 * Minimal smoke test proving the Fabric GameTest pipeline is wired up.
 */
public final class SmartMobsSmokeGameTest {
	@GameTest
	public void helperLevelIsAvailable(GameTestHelper helper) {
		if (helper.getLevel() == null) {
			helper.fail("GameTest level must not be null");
			return;
		}
		helper.succeed();
	}
}
