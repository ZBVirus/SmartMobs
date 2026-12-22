package io.github.zbvirus.smartmobs.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * The shared decision roll: pass and fail, the retry window, expiry, oldest-first eviction,
 * unload cleanup and per-server isolation. No Minecraft class is involved.
 */
class DecisionRollsTest {
	private static final UUID MOB_A = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID MOB_B = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private static final UUID MOB_C = UUID.fromString("00000000-0000-0000-0000-000000000003");

	@Test
	void aRollAtLeastOnePassesAndClearsAnyRetry() {
		Object server = new Object();

		assertTrue(DecisionRolls.roll(server, MOB_A, "mechanic", 1.0, 100, 60, 16, () -> 0.99));
		assertEquals(0, DecisionRolls.trackedCount(server));
	}

	@Test
	void aFailedRollSetsARetryWindowAndExpiryAllowsTheNextRoll() {
		Object server = new Object();
		assertFalse(DecisionRolls.roll(server, MOB_A, "mechanic", 0.0, 100, 60, 16, () -> 0.0));
		assertEquals(1, DecisionRolls.trackedCount(server));

		// Inside the retry window the roll is blocked even when the chance is certain.
		assertFalse(DecisionRolls.roll(server, MOB_A, "mechanic", 1.0, 159, 60, 16, () -> 0.0));
		// At the retry time the roll runs again and a certain chance passes and clears it.
		assertTrue(DecisionRolls.roll(server, MOB_A, "mechanic", 1.0, 160, 60, 16, () -> 0.0));
		assertEquals(0, DecisionRolls.trackedCount(server));
	}

	@Test
	void aMidChanceUsesTheSuppliedRandomSource() {
		Object server = new Object();

		assertTrue(DecisionRolls.roll(server, MOB_A, "mechanic", 0.5, 0, 60, 16, () -> 0.49));
		assertFalse(DecisionRolls.roll(server, MOB_B, "mechanic", 0.5, 0, 60, 16, () -> 0.5));
	}

	@Test
	void differentMechanicsForOneMobHaveSeparateRetries() {
		Object server = new Object();

		assertFalse(DecisionRolls.roll(server, MOB_A, "search.start", 0.0, 0, 60, 16, () -> 0.0));
		assertTrue(DecisionRolls.roll(server, MOB_A, "patrol.start", 1.0, 10, 60, 16, () -> 0.0));
		assertFalse(DecisionRolls.roll(server, MOB_A, "search.start", 1.0, 10, 60, 16, () -> 0.0));
	}

	@Test
	void theOldestEntryIsEvictedWhenTheMapIsFull() {
		Object server = new Object();

		assertFalse(DecisionRolls.roll(server, MOB_A, "mechanic", 0.0, 0, 60, 2, () -> 0.0));
		assertFalse(DecisionRolls.roll(server, MOB_B, "mechanic", 0.0, 0, 60, 2, () -> 0.0));
		assertEquals(2, DecisionRolls.trackedCount(server));

		// A third failure evicts the oldest entry, mob A.
		assertFalse(DecisionRolls.roll(server, MOB_C, "mechanic", 0.0, 1, 60, 2, () -> 0.0));
		assertEquals(2, DecisionRolls.trackedCount(server));

		assertTrue(DecisionRolls.roll(server, MOB_A, "mechanic", 1.0, 2, 60, 2, () -> 0.0),
				"the evicted mob A must be allowed to roll again at once");
		assertFalse(DecisionRolls.roll(server, MOB_B, "mechanic", 1.0, 2, 60, 2, () -> 0.0),
				"the newer mob B must still be waiting for its retry time");
	}

	@Test
	void unloadingAMobRemovesAllOfItsEntries() {
		Object server = new Object();

		assertFalse(DecisionRolls.roll(server, MOB_A, "mechanic.one", 0.0, 0, 60, 16, () -> 0.0));
		assertFalse(DecisionRolls.roll(server, MOB_A, "mechanic.two", 0.0, 0, 60, 16, () -> 0.0));
		assertFalse(DecisionRolls.roll(server, MOB_B, "mechanic.one", 0.0, 0, 60, 16, () -> 0.0));
		assertEquals(3, DecisionRolls.trackedCount(server));

		DecisionRolls.remove(server, MOB_A);

		assertEquals(1, DecisionRolls.trackedCount(server));
		assertTrue(DecisionRolls.roll(server, MOB_A, "mechanic.one", 1.0, 1, 60, 16, () -> 0.0));
		assertFalse(DecisionRolls.roll(server, MOB_B, "mechanic.one", 1.0, 1, 60, 16, () -> 0.0));
	}

	@Test
	void serversHaveIndependentMemoryAndStoppingOneResetsIt() {
		Object serverA = new Object();
		Object serverB = new Object();

		assertFalse(DecisionRolls.roll(serverA, MOB_A, "mechanic", 0.0, 0, 60, 16, () -> 0.0));
		assertTrue(DecisionRolls.roll(serverB, MOB_A, "mechanic", 1.0, 0, 60, 16, () -> 0.0),
				"another server must not see the retry of the first");

		DecisionRolls.drop(serverA);

		assertEquals(0, DecisionRolls.trackedCount(serverA));
		assertTrue(DecisionRolls.roll(serverA, MOB_A, "mechanic", 1.0, 1, 60, 16, () -> 0.0),
				"after the server stop the retry memory is gone");
	}

	@Test
	void theOutcomeReportsTheRolledValueAndWhetherARetryWasSet() {
		Object server = new Object();

		DecisionRolls.RollOutcome passed = DecisionRolls.rollOutcome(server, MOB_A, "mechanic", 0.5, 0, 60, 16,
				() -> 0.49);
		assertTrue(passed.passed());
		assertFalse(passed.inRetryWindow());
		assertEquals(0.49, passed.rolled());
		assertFalse(passed.retrySet());

		DecisionRolls.RollOutcome failed = DecisionRolls.rollOutcome(server, MOB_B, "mechanic", 0.5, 0, 60, 16,
				() -> 0.75);
		assertFalse(failed.passed());
		assertFalse(failed.inRetryWindow());
		assertEquals(0.75, failed.rolled());
		assertTrue(failed.retrySet());
	}

	@Test
	void aRollInTheRetryWindowReportsNoActualRoll() {
		Object server = new Object();

		DecisionRolls.rollOutcome(server, MOB_A, "mechanic", 0.0, 0, 60, 16, () -> 0.0);
		DecisionRolls.RollOutcome blocked = DecisionRolls.rollOutcome(server, MOB_A, "mechanic", 0.5, 30, 60, 16,
				() -> 0.1);

		assertFalse(blocked.passed());
		assertTrue(blocked.inRetryWindow(), "a retry-window return must be marked so nothing is traced");
		assertFalse(blocked.retrySet());
	}

	@Test
	void aFailedRollWithZeroChanceStillRecordsTheRetryTime() {
		Object server = new Object();

		assertFalse(DecisionRolls.roll(server, MOB_A, "mechanic", 0.0, 0, 60, 16, () -> 0.0));
		assertFalse(DecisionRolls.roll(server, MOB_A, "mechanic", 1.0, 59, 60, 16, () -> 0.0));
		assertTrue(DecisionRolls.roll(server, MOB_A, "mechanic", 1.0, 60, 60, 16, () -> 0.0));
	}
}
