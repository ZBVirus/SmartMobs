package dev.zbvirus.smartmobs.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import dev.zbvirus.smartmobs.core.api.PerformanceProfile;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import org.junit.jupiter.api.Test;

class ConfigKeysTest {
	@Test
	void exposesSupportedKeysAndRoundTripsDefaults() {
		List<String> keys = ConfigKeys.supportedKeys();
		assertEquals(18, keys.size());
		assertTrue(keys.contains(ConfigKeys.MASTER_ENABLED));
		assertTrue(keys.contains(ConfigKeys.DEBUG_CHAT_COOLDOWN_TICKS));
		assertFalse(ConfigKeys.isSupported("schemaVersion"));
		SmartMobsConfig defaults = SmartMobsConfig.defaults();
		for (String key : keys) {
			String value = ConfigKeys.getValue(defaults, key);
			assertEquals(defaults, ConfigKeys.withValue(defaults, key, value), "round-trip " + key);
			assertEquals(defaults, ConfigKeys.withValueClamped(defaults, key, value), "clamped round-trip " + key);
		}
	}

	@Test
	void strictSetUpdatesSingleFieldAndValidates() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults();
		assertFalse(ConfigKeys.withValue(defaults, ConfigKeys.MASTER_ENABLED, "false").masterEnabled());
		assertEquals(PerformanceProfile.HIGH,
				ConfigKeys.withValue(defaults, ConfigKeys.PERFORMANCE_PROFILE, "high").performanceProfile());
		assertEquals(0.5,
				ConfigKeys.withValue(defaults, ConfigKeys.LEADER_SPAWN_MAX_NATURAL_CHANCE, "0.5")
						.leaderSpawnMaxNaturalChance());
		assertEquals(4,
				ConfigKeys.withValue(defaults, ConfigKeys.DEBUG_PERMISSION_LEVEL, "4").debugPermissionLevel());

		assertThrows(IllegalArgumentException.class, () -> ConfigKeys.withValue(defaults, "unknown", "1"));
		assertThrows(IllegalArgumentException.class,
				() -> ConfigKeys.withValue(defaults, ConfigKeys.MASTER_ENABLED, "yes"));
		assertThrows(IllegalArgumentException.class,
				() -> ConfigKeys.withValue(defaults, ConfigKeys.PERFORMANCE_PROFILE, "turbo"));
		assertThrows(IllegalArgumentException.class,
				() -> ConfigKeys.withValue(defaults, ConfigKeys.LEADER_SPAWN_MAX_NATURAL_CHANCE, "1.5"));
		assertThrows(IllegalArgumentException.class,
				() -> ConfigKeys.withValue(defaults, ConfigKeys.LEADER_SPAWN_MAX_NATURAL_CHANCE, "NaN"));
		assertThrows(IllegalArgumentException.class,
				() -> ConfigKeys.withValue(defaults, ConfigKeys.LEADER_SPAWN_MIN_NEARBY_MONSTERS, "0"));
		assertThrows(IllegalArgumentException.class,
				() -> ConfigKeys.withValue(defaults, ConfigKeys.LEADER_SPAWN_NEED_RADIUS, "0.5"));
		assertThrows(IllegalArgumentException.class,
				() -> ConfigKeys.withValue(defaults, ConfigKeys.MEMORY_ATTACKER_GRUDGE_TICKS, "-1"));
		assertThrows(IllegalArgumentException.class,
				() -> ConfigKeys.withValue(defaults, ConfigKeys.DEBUG_CHAT_COOLDOWN_TICKS, "abc"));
		assertThrows(IllegalArgumentException.class,
				() -> ConfigKeys.withValue(defaults, ConfigKeys.DEBUG_PERMISSION_LEVEL, "5"));
	}

	@Test
	void screenClampedSetClampsFiniteRangesAndRejectsTypes() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults();
		assertEquals(1.0, ConfigKeys.withValueClamped(defaults,
				ConfigKeys.LEADER_SPAWN_MAX_NATURAL_CHANCE, "9").leaderSpawnMaxNaturalChance());
		assertEquals(0.0, ConfigKeys.withValueClamped(defaults,
				ConfigKeys.LEADER_SPAWN_MAX_NATURAL_CHANCE, "-3").leaderSpawnMaxNaturalChance());
		assertEquals(1, ConfigKeys.withValueClamped(defaults,
				ConfigKeys.LEADER_SPAWN_MIN_NEARBY_MONSTERS, "0").leaderSpawnMinNearbyMonsters());
		assertEquals(1.0, ConfigKeys.withValueClamped(defaults,
				ConfigKeys.LEADER_SPAWN_NEED_RADIUS, "0.2").leaderSpawnNeedRadius());
		assertEquals(0, ConfigKeys.withValueClamped(defaults,
				ConfigKeys.DEBUG_MOB_STATE_COOLDOWN_TICKS, "-5").debugMobStateCooldownTicks());
		assertEquals(4, ConfigKeys.withValueClamped(defaults,
				ConfigKeys.DEBUG_PERMISSION_LEVEL, "99").debugPermissionLevel());
		assertThrows(IllegalArgumentException.class,
				() -> ConfigKeys.withValueClamped(defaults, ConfigKeys.MEMORY_DEATH_SITE_WINDOW_TICKS, "nope"));
		assertThrows(IllegalArgumentException.class,
				() -> ConfigKeys.withValueClamped(defaults, ConfigKeys.LEADER_SPAWN_NEED_RADIUS, "Infinity"));
	}
}
