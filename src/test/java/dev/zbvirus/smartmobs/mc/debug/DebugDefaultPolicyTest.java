package dev.zbvirus.smartmobs.mc.debug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DebugDefaultPolicyTest {
	@Test
	void detectsOnlyRealDefaultToggles() {
		assertFalse(DebugDefaultPolicy.isChange(false, false));
		assertFalse(DebugDefaultPolicy.isChange(true, true));
		assertTrue(DebugDefaultPolicy.isChange(false, true));
		assertTrue(DebugDefaultPolicy.isChange(true, false));
	}

	@Test
	void onlyPlayersWhoseStateDiffersAreAffected() {
		assertTrue(DebugDefaultPolicy.affectsPlayer(false, true));
		assertFalse(DebugDefaultPolicy.affectsPlayer(true, true));
		assertTrue(DebugDefaultPolicy.affectsPlayer(true, false));
		assertFalse(DebugDefaultPolicy.affectsPlayer(false, false));
	}

	@Test
	void confirmationMessageNamesConfigDefaultAndDirection() {
		assertEquals("[SmartMobs] Debug enabled by config (debugDefault)",
				DebugDefaultPolicy.confirmationMessage(true));
		assertEquals("[SmartMobs] Debug disabled by config (debugDefault)",
				DebugDefaultPolicy.confirmationMessage(false));
	}
}
