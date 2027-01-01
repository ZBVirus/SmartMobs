package dev.zbvirus.smartmobs.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.zbvirus.smartmobs.core.api.PerformanceProfile;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import org.junit.jupiter.api.Test;

class SmartMobsConfigTest {
	@Test
	void defaultsMatchSettledValues() {
		SmartMobsConfig config = SmartMobsConfig.defaults();
		assertEquals(1, config.schemaVersion());
		assertTrue(config.masterEnabled());
		assertTrue(config.animalsEnabled());
		assertTrue(config.monstersEnabled());
		assertTrue(config.leadersEnabled());
		assertFalse(config.debugDefault());
		assertEquals(PerformanceProfile.BALANCED, config.performanceProfile());
		assertEquals(0.25, config.leaderSpawnMaxNaturalChance());
		assertEquals(4, config.leaderSpawnMinNearbyMonsters());
		assertEquals(24.0, config.leaderSpawnNeedRadius());
		assertEquals(2400, config.memoryAttackerGrudgeTicks());
		assertEquals(900, config.memoryLastKnownTicks());
		assertEquals(72000, config.memoryDeathSiteMemoryTicks());
		assertEquals(3, config.memoryDeathSiteTriggerCount());
		assertEquals(6000, config.memoryDeathSiteWindowTicks());
		assertEquals(16.0, config.memoryDeathSiteRadius());
		assertEquals(2, config.debugPermissionLevel());
		assertEquals(20, config.debugMobStateCooldownTicks());
		assertEquals(40, config.debugChatCooldownTicks());
	}

	@Test
	void rejectsInvalidValues() {
		assertThrows(IllegalArgumentException.class, () -> config(0, 0.25, 4, 24, 2400, 900, 72000, 3, 6000, 16, 2, 20, 40));
		assertThrows(IllegalArgumentException.class, () -> config(1, 1.5, 4, 24, 2400, 900, 72000, 3, 6000, 16, 2, 20, 40));
		assertThrows(IllegalArgumentException.class, () -> config(1, 0.25, 0, 24, 2400, 900, 72000, 3, 6000, 16, 2, 20, 40));
		assertThrows(IllegalArgumentException.class, () -> config(1, 0.25, 4, 24, -1, 900, 72000, 3, 6000, 16, 2, 20, 40));
		assertThrows(IllegalArgumentException.class, () -> config(1, 0.25, 4, 24, 2400, 900, 72000, 3, 6000, 16, 5, 20, 40));
	}

	@Test
	void clampedRepairsOutOfRangeValues() {
		SmartMobsConfig clamped = SmartMobsConfig.sanitized(0, true, true, true, true, false,
				PerformanceProfile.BALANCED, 2.0, 0, 0.0, -5, -5, 0, 0, 0, 0.0, 9, -1, -1);
		assertEquals(SmartMobsConfig.defaults(), SmartMobsConfig.defaults().clamped());
		assertEquals(1, clamped.schemaVersion());
		assertEquals(1.0, clamped.leaderSpawnMaxNaturalChance());
		assertEquals(1, clamped.leaderSpawnMinNearbyMonsters());
		assertEquals(1.0, clamped.leaderSpawnNeedRadius());
		assertEquals(0, clamped.memoryAttackerGrudgeTicks());
		assertEquals(0, clamped.memoryLastKnownTicks());
		assertEquals(1, clamped.memoryDeathSiteMemoryTicks());
		assertEquals(1, clamped.memoryDeathSiteTriggerCount());
		assertEquals(1, clamped.memoryDeathSiteWindowTicks());
		assertEquals(1.0, clamped.memoryDeathSiteRadius());
		assertEquals(4, clamped.debugPermissionLevel());
		assertEquals(0, clamped.debugMobStateCooldownTicks());
		assertEquals(0, clamped.debugChatCooldownTicks());
	}

	private static SmartMobsConfig config(int schema, double chance, int minMonsters, double needRadius,
			int grudge, int lastKnown, int deathMemory, int trigger, int window, double deathRadius,
			int permission, int mobCooldown, int chatCooldown) {
		return new SmartMobsConfig(schema, true, true, true, true, false, PerformanceProfile.BALANCED,
				chance, minMonsters, needRadius, grudge, lastKnown, deathMemory, trigger, window, deathRadius,
				permission, mobCooldown, chatCooldown);
	}
}
