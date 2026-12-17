package io.github.zbvirus.smartmobs.memory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import net.minecraft.core.BlockPos;

/**
 * The expiry rules of the memory record. The record stores game times and never reads a
 * clock, so no server is involved.
 */
class MobMemoryTest {
	private static final UUID ATTACKER = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private static final BlockPos POSITION = new BlockPos(10, 20, 30);

	@Test
	void aNewRecordRemembersNothing() {
		MobMemory memory = new MobMemory();

		assertNull(memory.attacker(0, 100));
		assertEquals(0, memory.attackerTime());
		assertNull(memory.lastSeenPosition(0, 100));
		assertEquals(0, memory.lastSeenTime());
		assertEquals(MobMemory.NO_LEVEL, memory.pressureLevel());
		assertEquals(MobMemory.NO_LEVEL, memory.placeTier());
		assertEquals(0, memory.levelTime());
		assertTrue(memory.levelExpired(0, 200));
		assertTrue(memory.retreatAllowed(0));
		assertEquals(0, memory.nextAlarmTime());
		assertTrue(memory.alarmAllowed(0));
		assertEquals(MobMemory.NO_LEVEL, memory.grudgeLevel());
	}

	@Test
	void theAttackerIsRememberedUntilTheMemoryExpires() {
		MobMemory memory = new MobMemory();
		memory.rememberAttacker(ATTACKER, 1000);

		assertEquals(ATTACKER, memory.attacker(1000, 900));
		assertEquals(ATTACKER, memory.attacker(1899, 900), "one tick before the end");
		assertNull(memory.attacker(1900, 900), "the memory ends the tick it reaches its lifetime");
		assertNull(memory.attacker(5000, 900));
		assertEquals(1000, memory.attackerTime());
	}

	@Test
	void theLastSeenPositionIsRememberedUntilTheMemoryExpires() {
		MobMemory memory = new MobMemory();
		memory.rememberLastSeen(POSITION, 50);

		assertEquals(POSITION, memory.lastSeenPosition(149, 100));
		assertNull(memory.lastSeenPosition(150, 100));
		assertEquals(50, memory.lastSeenTime());
	}

	@Test
	void theLastSeenTargetIsKeptAlongsideThePositionAndCleared() {
		MobMemory memory = new MobMemory();
		memory.rememberLastSeen(POSITION, ATTACKER, 50);
		assertEquals(ATTACKER, memory.lastSeenTarget());
		assertEquals(POSITION, memory.lastSeenPosition(50, 100));

		memory.rememberLastSeen(POSITION, 60);
		assertNull(memory.lastSeenTarget(), "the two-argument form does not name a target");
		assertEquals(POSITION, memory.lastSeenPosition(60, 100));

		memory.rememberLastSeen(POSITION, ATTACKER, 70);
		memory.forgetLastSeen();
		assertNull(memory.lastSeenTarget());
	}

	@Test
	void aSecondAttackerReplacesTheFirstAndRestartsTheMemory() {
		MobMemory memory = new MobMemory();
		memory.rememberAttacker(ATTACKER, 100);
		memory.rememberAttacker(OTHER, 160);

		assertEquals(OTHER, memory.attacker(160, 100));
		assertEquals(OTHER, memory.attacker(199, 100), "one tick before the first attacker's memory would have ended");
		assertEquals(OTHER, memory.attacker(200, 100), "the first attacker's memory ended, the second one replaced it");
		assertEquals(OTHER, memory.attacker(259, 100));
		assertNull(memory.attacker(260, 100), "the second one has expired");
		assertEquals(160, memory.attackerTime());
	}

	@Test
	void forgettingRemovesTheEntry() {
		MobMemory memory = new MobMemory();
		memory.rememberAttacker(ATTACKER, 100);
		memory.rememberLastSeen(POSITION, 100);
		memory.forgetAttacker();
		memory.forgetLastSeen();

		assertNull(memory.attacker(100, 900));
		assertEquals(0, memory.attackerTime());
		assertNull(memory.lastSeenPosition(100, 900));
		assertEquals(0, memory.lastSeenTime());
	}

	@Test
	void aZeroLifetimeExpiresTheEntryAtOnce() {
		MobMemory memory = new MobMemory();
		memory.rememberAttacker(ATTACKER, 100);

		assertNull(memory.attacker(100, 0));
	}

	@Test
	void aGameTimeBeforeTheEntryWasSetDoesNotExpireIt() {
		MobMemory memory = new MobMemory();
		memory.rememberAttacker(ATTACKER, 1000);

		assertEquals(ATTACKER, memory.attacker(999, 10));
		assertEquals(ATTACKER, memory.attacker(0, 10));
	}

	@ParameterizedTest(name = "rejects a lifetime of {0}")
	@MethodSource("negativeNumbers")
	void negativeLifetimesAndTimesAreRejected(long bad) {
		MobMemory memory = new MobMemory();
		memory.rememberAttacker(ATTACKER, 100);

		assertThrows(IllegalArgumentException.class, () -> memory.attacker(100, bad));
		assertThrows(IllegalArgumentException.class, () -> memory.rememberAttacker(ATTACKER, bad));
		assertThrows(IllegalArgumentException.class, () -> memory.rememberLastSeen(POSITION, bad));
		assertThrows(IllegalArgumentException.class, () -> memory.storeLevel(1, 1, bad));
		assertThrows(IllegalArgumentException.class, () -> memory.setNextRetreatStart(bad));
		assertThrows(IllegalArgumentException.class, () -> memory.setNextAlarmTime(bad));
		assertThrows(IllegalArgumentException.class, () -> memory.setGrudgeAgeStep(bad));
	}

	static Stream<Long> negativeNumbers() {
		return Stream.of(-1L, Long.MIN_VALUE);
	}

	@Test
	void nullValuesAreRejected() {
		MobMemory memory = new MobMemory();

		assertThrows(NullPointerException.class, () -> memory.rememberAttacker(null, 100));
		assertThrows(NullPointerException.class, () -> memory.rememberLastSeen(null, 100));
	}

	@Test
	void theLevelIsStoredWithItsTierAndTime() {
		MobMemory memory = new MobMemory();
		memory.storeLevel(3, 2, 400);

		assertEquals(3, memory.pressureLevel());
		assertEquals(2, memory.placeTier());
		assertEquals(400, memory.levelTime());
	}

	@Test
	void theLevelExpiresAfterTheRefreshInterval() {
		MobMemory memory = new MobMemory();
		memory.storeLevel(1, 1, 1000);

		assertFalse(memory.levelExpired(1000, 200));
		assertFalse(memory.levelExpired(1199, 200), "one tick before the interval ends");
		assertTrue(memory.levelExpired(1200, 200));
		assertTrue(memory.levelExpired(1000, 0), "a refresh interval of zero always refreshes");
		assertFalse(memory.levelExpired(999, 200), "a game time before the computation");
	}

	@Test
	void clearingTheLevelMakesTheNextRequestComputeItAgain() {
		MobMemory memory = new MobMemory();
		memory.storeLevel(4, 4, 100);
		memory.clearLevel();

		assertEquals(MobMemory.NO_LEVEL, memory.pressureLevel());
		assertEquals(MobMemory.NO_LEVEL, memory.placeTier());
		assertEquals(0, memory.levelTime());
		assertTrue(memory.levelExpired(100, 200));
	}

	@ParameterizedTest(name = "rejects the level {0}")
	@MethodSource("levelsOutsideTheRange")
	void levelsOutsideTheRangeAreRejected(int bad) {
		MobMemory memory = new MobMemory();

		assertThrows(IllegalArgumentException.class, () -> memory.storeLevel(bad, 1, 100));
		assertThrows(IllegalArgumentException.class, () -> memory.storeLevel(1, bad, 100));
	}

	static Stream<Integer> levelsOutsideTheRange() {
		return Stream.of(MobMemory.NO_LEVEL, -1, 5, Integer.MAX_VALUE);
	}

	@Test
	void theNextRetreatStartGatesTheRetreat() {
		MobMemory memory = new MobMemory();
		assertTrue(memory.retreatAllowed(0), "a mob that never retreated may retreat");

		memory.setNextRetreatStart(500);
		assertFalse(memory.retreatAllowed(499));
		assertTrue(memory.retreatAllowed(500));
		assertEquals(500, memory.nextRetreatStart());
	}

	@Test
	void theNextAlarmTimeGatesTheAlarm() {
		MobMemory memory = new MobMemory();
		assertTrue(memory.alarmAllowed(0), "a mob that was never alarmed may be alarmed");

		memory.setNextAlarmTime(500);
		assertFalse(memory.alarmAllowed(499));
		assertTrue(memory.alarmAllowed(500));
		assertEquals(500, memory.nextAlarmTime());
	}

	@Test
	void theGrudgeLevelIsKeptUntilItIsSetAgain() {
		MobMemory memory = new MobMemory();
		memory.setGrudgeLevel(3);

		assertEquals(3, memory.grudgeLevel());
		memory.setGrudgeLevel(MobMemory.NO_LEVEL);
		assertEquals(MobMemory.NO_LEVEL, memory.grudgeLevel());
	}

	@ParameterizedTest(name = "rejects the grudge level {0}")
	@ValueSource(ints = {-1, 5, Integer.MAX_VALUE})
	void grudgeLevelsOutsideTheRangeAreRejected(int bad) {
		MobMemory memory = new MobMemory();

		assertThrows(IllegalArgumentException.class, () -> memory.setGrudgeLevel(bad));
	}

	@Test
	void theGrudgeAgeStepIsOffByDefaultAndCanBeSet() {
		MobMemory memory = new MobMemory();
		assertEquals(0, memory.grudgeAgeStep());
		memory.setGrudgeAgeStep(11);
		assertEquals(11, memory.grudgeAgeStep());

		assertThrows(IllegalArgumentException.class, () -> memory.setGrudgeAgeStep(-1));
	}

	@ParameterizedTest(name = "expired({0}, {1}, {2}) is {3}")
	@MethodSource("expiryCases")
	void theExpiryRule(long setTime, long now, long lifetime, boolean expected) {
		assertEquals(expected, MobMemory.expired(setTime, now, lifetime));
	}

	static Stream<Arguments> expiryCases() {
		return Stream.of(
				Arguments.of(100, 100, 10, false),   // just set
				Arguments.of(100, 109, 10, false),  // last tick
				Arguments.of(100, 110, 10, true),   // first expired tick
				Arguments.of(100, 1000, 10, true),
				Arguments.of(100, 100, 0, true),    // zero lifetime
				Arguments.of(100, 99, 10, false),   // clock moved back
				Arguments.of(100, 0, 10, false),
				Arguments.of(0, 0, 1, false),
				Arguments.of(0, 1, 1, true),
				Arguments.of(Long.MAX_VALUE - 1, Long.MAX_VALUE, 1, true) // no overflow
		);
	}
}
