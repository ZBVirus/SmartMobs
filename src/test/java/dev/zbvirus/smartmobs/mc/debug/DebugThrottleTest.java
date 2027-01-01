package dev.zbvirus.smartmobs.mc.debug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class DebugThrottleTest {
	private static final UUID PLAYER_A = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID PLAYER_B = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private static final UUID MOB_A = UUID.fromString("00000000-0000-0000-0000-000000000101");
	private static final UUID MOB_B = UUID.fromString("00000000-0000-0000-0000-000000000102");

	@Test
	void entityMessagesAreThrottledPerPlayerAndMob() {
		DebugThrottle throttle = new DebugThrottle();
		assertTrue(throttle.allowEntityMessage(PLAYER_A, MOB_A, 100, 20));
		assertFalse(throttle.allowEntityMessage(PLAYER_A, MOB_A, 110, 20));
		assertFalse(throttle.allowEntityMessage(PLAYER_A, MOB_A, 119, 20));
		assertTrue(throttle.allowEntityMessage(PLAYER_A, MOB_A, 120, 20));
		assertTrue(throttle.allowEntityMessage(PLAYER_A, MOB_B, 110, 20));
		assertTrue(throttle.allowEntityMessage(PLAYER_B, MOB_A, 110, 20));
	}

	@Test
	void chatIsThrottledPerPlayer() {
		DebugThrottle throttle = new DebugThrottle();
		assertTrue(throttle.allowChat(PLAYER_A, 10, 40));
		assertFalse(throttle.allowChat(PLAYER_A, 49, 40));
		assertTrue(throttle.allowEntityMessage(PLAYER_A, MOB_A, 49, 20));
		assertTrue(throttle.allowChat(PLAYER_B, 49, 40));
		assertTrue(throttle.allowChat(PLAYER_A, 50, 40));
	}

	@Test
	void zeroOrNegativeCooldownAlwaysAllows() {
		DebugThrottle throttle = new DebugThrottle();
		assertTrue(throttle.allowEntityMessage(PLAYER_A, MOB_A, 5, 0));
		assertTrue(throttle.allowEntityMessage(PLAYER_A, MOB_A, 5, 0));
		assertTrue(throttle.allowChat(PLAYER_A, 5, -3));
		assertTrue(throttle.allowChat(PLAYER_A, 5, -3));
	}

	@Test
	void timeGoingBackwardsAllowsAndResetsCooldown() {
		DebugThrottle throttle = new DebugThrottle();
		assertTrue(throttle.allowEntityMessage(PLAYER_A, MOB_A, 200, 20));
		assertTrue(throttle.allowEntityMessage(PLAYER_A, MOB_A, 5, 20));
		assertFalse(throttle.allowEntityMessage(PLAYER_A, MOB_A, 10, 20));
		assertTrue(throttle.allowEntityMessage(PLAYER_A, MOB_A, 25, 20));
	}

	@Test
	void clearPlayerOnlyClearsThatPlayer() {
		DebugThrottle throttle = new DebugThrottle();
		assertTrue(throttle.allowEntityMessage(PLAYER_A, MOB_A, 100, 20));
		assertTrue(throttle.allowEntityMessage(PLAYER_B, MOB_A, 100, 20));
		assertTrue(throttle.allowChat(PLAYER_A, 100, 40));
		assertTrue(throttle.allowChat(PLAYER_B, 100, 40));

		throttle.clearPlayer(PLAYER_A);
		assertTrue(throttle.allowEntityMessage(PLAYER_A, MOB_A, 101, 20));
		assertFalse(throttle.allowEntityMessage(PLAYER_B, MOB_A, 101, 20));
		assertTrue(throttle.allowChat(PLAYER_A, 101, 40));
		assertFalse(throttle.allowChat(PLAYER_B, 101, 40));

		throttle.clearAll();
		assertTrue(throttle.allowEntityMessage(PLAYER_B, MOB_A, 101, 20));
		assertTrue(throttle.allowChat(PLAYER_B, 101, 40));
	}

	@Test
	void pruneExpiresOldEntriesAndRespectsCaps() {
		DebugThrottle throttle = new DebugThrottle();
		assertTrue(throttle.allowEntityMessage(PLAYER_A, MOB_A, 100, 20));
		assertTrue(throttle.allowEntityMessage(PLAYER_A, MOB_B, 100, 20));
		assertTrue(throttle.allowChat(PLAYER_A, 100, 40));
		assertTrue(throttle.allowChat(PLAYER_B, 100, 40));
		assertEquals(2, throttle.entityEntryCount());
		assertEquals(2, throttle.chatEntryCount());

		assertEquals(0, throttle.prune(110));
		assertEquals(2, throttle.prune(120));
		assertEquals(0, throttle.entityEntryCount());
		assertEquals(2, throttle.chatEntryCount());
		assertEquals(2, throttle.prune(140));
		assertEquals(0, throttle.chatEntryCount());
	}

	@Test
	void entityMapIsHardCappedWhenManyEntitiesAreActive() {
		DebugThrottle throttle = new DebugThrottle();
		int total = DebugThrottle.MAX_ENTITY_ENTRIES + 50;
		for (int i = 0; i < total; i++) {
			UUID mob = new UUID(0xABCDL, i);
			assertTrue(throttle.allowEntityMessage(PLAYER_A, mob, 1000 + i, 5000));
		}
		assertTrue(throttle.entityEntryCount() <= DebugThrottle.MAX_ENTITY_ENTRIES,
				"entity throttle map must stay bounded, was " + throttle.entityEntryCount());
		assertTrue(throttle.entityEntryCount() > 0);
	}
}
