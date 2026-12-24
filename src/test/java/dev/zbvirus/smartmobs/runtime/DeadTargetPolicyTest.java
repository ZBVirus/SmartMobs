package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DeadTargetPolicyTest {
	@Test
	void tombstoneOutlivesLongestMemoryTtlWithMargin() {
		assertEquals(2440, DeadTargetPolicy.ttlTicks(2400, 900));
		assertEquals(940, DeadTargetPolicy.ttlTicks(200, 900));
		assertEquals(40, DeadTargetPolicy.ttlTicks(0, 0));
		assertTrue(DeadTargetPolicy.ttlTicks(2400, 900) > Math.max(2400, 900));
	}

	@Test
	void liveSameLevelEntityClearsUuidReuseTombstone() {
		assertTrue(DeadTargetPolicy.clearsTombstone(true, true, false, true));
		assertFalse(DeadTargetPolicy.clearsTombstone(false, true, false, true));
		assertFalse(DeadTargetPolicy.clearsTombstone(true, false, false, true));
		assertFalse(DeadTargetPolicy.clearsTombstone(true, true, true, true));
		assertFalse(DeadTargetPolicy.clearsTombstone(true, true, false, false));
	}

	@Test
	void tombstoneExpiryBoundaryIsInclusiveAndNeverRevivesEarly() {
		int ttl = DeadTargetPolicy.ttlTicks(2400, 900);
		assertTrue(DeadTargetPolicy.isDead(100, 100, ttl));
		assertTrue(DeadTargetPolicy.isDead(100, 100 + ttl, ttl));
		assertFalse(DeadTargetPolicy.isDead(100, 101 + ttl, ttl));
		// A clock reset before the recorded death tick keeps the target dead.
		assertTrue(DeadTargetPolicy.isDead(100, 50, ttl));
	}
}
