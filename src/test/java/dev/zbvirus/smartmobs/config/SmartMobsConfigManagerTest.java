package dev.zbvirus.smartmobs.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import dev.zbvirus.smartmobs.core.api.PerformanceProfile;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SmartMobsConfigManagerTest {
	@TempDir
	Path tempDir;

	private static SmartMobsConfig customConfig() {
		return new SmartMobsConfig(
				1,
				false,
				false,
				true,
				false,
				true,
				PerformanceProfile.HIGH,
				0.5,
				7,
				32.0,
				100,
				200,
				3000,
				4,
				1200,
				20.0,
				3,
				5,
				15);
	}

	@Test
	void persistsRoundTripAtomicallyAndNotifiesListeners() throws IOException {
		Path file = tempDir.resolve("smartmobs.json");
		SmartMobsConfigManager manager = new SmartMobsConfigManager(file);
		assertFalse(Files.exists(file));
		assertEquals(SmartMobsConfig.defaults(), manager.get());

		List<SmartMobsConfig> notifications = new ArrayList<>();
		manager.addListener(notifications::add);
		SmartMobsConfig custom = customConfig();
		SmartMobsConfig saved = manager.replace(custom);
		assertEquals(custom, saved);
		assertEquals(custom, manager.get());
		assertEquals(List.of(custom), notifications);
		assertTrue(Files.exists(file));

		try (Stream<Path> entries = Files.list(tempDir)) {
			List<Path> files = entries.toList();
			assertEquals(List.of(file), files, "atomic save must not leave temp files");
		}

		SmartMobsConfigManager reloaded = new SmartMobsConfigManager(file);
		assertEquals(SmartMobsConfig.defaults(), reloaded.get());
		assertEquals(custom, reloaded.reload());
		assertEquals(custom, reloaded.get());
	}

	@Test
	void malformedJsonIsBackedUpAndDefaultsRestored() throws IOException {
		Path file = tempDir.resolve("smartmobs.json");
		String broken = "{ this is not valid json";
		Files.writeString(file, broken, StandardCharsets.UTF_8);
		SmartMobsConfigManager manager = new SmartMobsConfigManager(file);
		List<SmartMobsConfig> notifications = new ArrayList<>();
		manager.addListener(notifications::add);

		SmartMobsConfig loaded = manager.reload();
		assertEquals(SmartMobsConfig.defaults(), loaded);
		assertEquals(SmartMobsConfig.defaults(), manager.get());
		assertEquals(List.of(SmartMobsConfig.defaults()), notifications);

		List<Path> backups;
		try (Stream<Path> entries = Files.list(tempDir)) {
			backups = entries.filter(path -> path.getFileName().toString().startsWith("smartmobs.json.broken-")
					&& path.getFileName().toString().endsWith(".bak")).toList();
		}
		assertEquals(1, backups.size());
		assertEquals(broken, Files.readString(backups.get(0), StandardCharsets.UTF_8));
		assertTrue(Files.exists(file));
		assertEquals(SmartMobsConfig.defaults(), new SmartMobsConfigManager(file).reload());
	}

	@Test
	void invalidTypedJsonIsBackedUpAndDefaultsRestored() throws IOException {
		Path file = tempDir.resolve("smartmobs.json");
		Files.writeString(file, "{\"masterEnabled\":\"yes\",\"performanceProfile\":\"turbo\"}",
				StandardCharsets.UTF_8);
		SmartMobsConfigManager manager = new SmartMobsConfigManager(file);

		assertEquals(SmartMobsConfig.defaults(), manager.reload());
		try (Stream<Path> entries = Files.list(tempDir)) {
			long backups = entries.filter(path -> path.getFileName().toString().endsWith(".bak")).count();
			assertEquals(1, backups);
		}
	}

	@Test
	void clampsOutOfRangeValuesAndDefaultsMissingFields() throws IOException {
		Path file = tempDir.resolve("smartmobs.json");
		Files.writeString(file, """
				{
				  "masterEnabled": false,
				  "performanceProfile": "HIGH",
				  "leaderSpawnMaxNaturalChance": 9.0,
				  "leaderSpawnMinNearbyMonsters": 0,
				  "leaderSpawnNeedRadius": 0.25,
				  "memoryAttackerGrudgeTicks": -10,
				  "memoryLastKnownTicks": -1,
				  "memoryDeathSiteMemoryTicks": 0,
				  "memoryDeathSiteTriggerCount": 0,
				  "memoryDeathSiteWindowTicks": 0,
				  "memoryDeathSiteRadius": 0.5,
				  "debugPermissionLevel": 99,
				  "debugMobStateCooldownTicks": -5,
				  "debugChatCooldownTicks": -9
				}
				""", StandardCharsets.UTF_8);
		SmartMobsConfigManager manager = new SmartMobsConfigManager(file);

		SmartMobsConfig loaded = manager.reload();
		SmartMobsConfig expected = SmartMobsConfig.sanitized(
				1, false, true, true, true, false, PerformanceProfile.HIGH,
				1.0, 1, 1.0, 0, 0, 1, 1, 1, 1.0, 4, 0, 0);
		assertEquals(expected, loaded);
		try (Stream<Path> entries = Files.list(tempDir)) {
			assertEquals(0, entries.filter(path -> path.getFileName().toString().endsWith(".bak")).count());
		}
	}

	@Test
	void reloadPicksUpExternalEditsAndNotifies() throws IOException {
		Path file = tempDir.resolve("smartmobs.json");
		SmartMobsConfigManager manager = new SmartMobsConfigManager(file);
		SmartMobsConfig first = customConfig();
		manager.replace(first);

		List<SmartMobsConfig> notifications = new ArrayList<>();
		manager.addListener(notifications::add);
		SmartMobsConfig edited = ConfigKeys.withValue(first, ConfigKeys.ANIMALS_ENABLED, "true");
		Files.writeString(file, ConfigCodec.toJson(edited), StandardCharsets.UTF_8);

		assertEquals(edited, manager.reload());
		assertEquals(edited, manager.get());
		assertEquals(List.of(edited), notifications);
	}

	@Test
	void missingFileReloadsDefaultsWithoutCreatingFile() throws IOException {
		Path file = tempDir.resolve("smartmobs.json");
		SmartMobsConfigManager manager = new SmartMobsConfigManager(file);
		List<SmartMobsConfig> notifications = new ArrayList<>();
		manager.addListener(notifications::add);

		assertEquals(SmartMobsConfig.defaults(), manager.reload());
		assertFalse(Files.exists(file));
		assertEquals(List.of(SmartMobsConfig.defaults()), notifications);
	}
}
