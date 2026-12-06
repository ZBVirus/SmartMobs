package io.github.zbvirus.smartmobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.slf4j.helpers.NOPLogger;

/**
 * Runs the startup hook with a no-op logger. No server is involved; the game
 * tests in {@code src/gametest} cover the hook running inside a real server.
 */
class StartupTest {
	@Test
	void startupMessageContainsNameAndVersion() {
		assertEquals("Smart Mobs 0.0.0 loaded", Startup.startupMessage(VersionInfo.parse("0.0.0")));
		assertEquals("Smart Mobs 1.2.3-beta.1 loaded", Startup.startupMessage(VersionInfo.parse("1.2.3-beta.1")));
	}

	@Test
	void startRecordsTheVersion() {
		Startup.start("0.0.0", NOPLogger.NOP_LOGGER);

		assertTrue(Startup.hasStarted());
		assertEquals(Optional.of("0.0.0"), Startup.startedVersion());
	}

	@Test
	void startRejectsMalformedVersionWithoutRecordingIt() {
		Optional<String> versionBefore = Startup.startedVersion();

		assertThrows(IllegalArgumentException.class, () -> Startup.start("not-a-version", NOPLogger.NOP_LOGGER));

		assertEquals(versionBefore, Startup.startedVersion());
	}
}
