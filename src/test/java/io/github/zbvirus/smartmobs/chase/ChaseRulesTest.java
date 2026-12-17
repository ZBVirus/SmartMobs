package io.github.zbvirus.smartmobs.chase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * The pure giving-up rules: start and reset, time and distance limits per level, the level
 * kept for the chase, the cooldown and skipped types. No server is involved.
 */
class ChaseRulesTest {
	private static final ChaseTuning TUNING = new ChaseTuning(true, 30, 48, 60, 96, 120, 192, List.of(3, 4), 100, 20, 64,
			32, List.of("minecraft:wither", "minecraft:warden"));
	private static final UUID FIRST = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID SECOND = UUID.fromString("00000000-0000-0000-0000-000000000002");

	@Test
	void aChaseStartsWithTheMobPositionTheTargetTheLevelAndTheTime() {
		ChaseState state = ChaseRules.startChase(FIRST, 1.5, 64.0, -3.5, 2, 400);

		assertEquals(400, state.startTime());
		assertEquals(1.5, state.startX());
		assertEquals(64.0, state.startY());
		assertEquals(-3.5, state.startZ());
		assertEquals(FIRST, state.targetId());
		assertEquals(2, state.level());
		assertEquals(0, state.giveUpUntil());
		assertTrue(state.active());
		assertTrue(state.targets(FIRST));
		assertFalse(state.targets(SECOND));
	}

	@Test
	void aChaseRestartsOnANewHitOrATargetChangeAndAfterGivingUp() {
		ChaseState state = ChaseRules.startChase(FIRST, 0, 64, 0, 2, 100);

		assertFalse(ChaseRules.startsNewChase(state, FIRST, false), "the same target with no new hit continues the chase");
		assertTrue(ChaseRules.startsNewChase(state, SECOND, false), "a target change restarts the chase");
		assertTrue(ChaseRules.startsNewChase(state, FIRST, true), "a new hit restarts the chase");
		assertTrue(ChaseRules.startsNewChase(null, FIRST, false), "the first sight starts the chase");

		ChaseState cooling = state.givenUp(200);
		assertFalse(cooling.active());
		assertEquals(null, cooling.targetId());
		assertEquals(200, cooling.giveUpUntil());
		assertTrue(ChaseRules.startsNewChase(cooling, FIRST, false), "a new target after giving up is a new chase");

		ChaseState restarted = ChaseRules.startChase(SECOND, 5, 64, 5, 3, 150);
		assertEquals(150, restarted.startTime(), "the timer starts again");
		assertEquals(5, restarted.startX());
		assertEquals(3, restarted.level(), "the level is taken again at the new start");
		assertEquals(0, restarted.giveUpUntil(), "the cooldown is cleared");
		assertEquals(SECOND, restarted.targetId());
	}

	@Test
	void limitsFollowTheConfiguredLevelsWithBaseBelowTheFirstStep() {
		assertEquals(new ChaseRules.Limits(600, 48), ChaseRules.limitsFor(1, TUNING));
		assertEquals(new ChaseRules.Limits(600, 48), ChaseRules.limitsFor(2, TUNING));
		assertEquals(new ChaseRules.Limits(1200, 96), ChaseRules.limitsFor(3, TUNING));
		assertEquals(new ChaseRules.Limits(2400, 192), ChaseRules.limitsFor(4, TUNING));

		ChaseTuning custom = new ChaseTuning(true, 30, 48, 60, 96, 120, 192, List.of(2, 4), 100, 20, 64, 32, List.of());
		assertEquals(new ChaseRules.Limits(600, 48), ChaseRules.limitsFor(1, custom));
		assertEquals(new ChaseRules.Limits(1200, 96), ChaseRules.limitsFor(2, custom));
		assertEquals(new ChaseRules.Limits(1200, 96), ChaseRules.limitsFor(3, custom));
		assertEquals(new ChaseRules.Limits(2400, 192), ChaseRules.limitsFor(4, custom));
	}

	@Test
	void timeLimitEndsTheChaseAtItsLimitForTheLevelKeptAtTheStart() {
		ChaseTuning oneSecond = new ChaseTuning(true, 1, 48, 2, 96, 3, 192, List.of(3, 4), 100, 20, 64, 32, List.of());
		ChaseState base = ChaseRules.startChase(FIRST, 0, 64, 0, 2, 1000);

		assertFalse(ChaseRules.endsByTime(base, 1019, oneSecond), "one tick before the 1 second limit");
		assertTrue(ChaseRules.endsByTime(base, 1020, oneSecond), "the tick it reaches the 1 second limit");

		ChaseState high = ChaseRules.startChase(FIRST, 0, 64, 0, 3, 1000);
		assertFalse(ChaseRules.endsByTime(high, 1039, oneSecond));
		assertTrue(ChaseRules.endsByTime(high, 1040, oneSecond), "level 3 keeps the 2 second limit");

		ChaseState max = ChaseRules.startChase(FIRST, 0, 64, 0, 4, 1000);
		assertFalse(ChaseRules.endsByTime(max, 1059, oneSecond));
		assertTrue(ChaseRules.endsByTime(max, 1060, oneSecond), "level 4 keeps the 3 second limit");

		// The level is stored with the chase: even when the mob is level 4 later, the state
		// started at level 2 still uses the base limit.
		assertFalse(ChaseRules.endsByTime(base, 1020 - 1, oneSecond));
		assertTrue(ChaseRules.endsByTime(base, 1020, oneSecond));
	}

	@Test
	void distanceLimitIsMeasuredFromTheMobsPositionAtChaseStart() {
		ChaseTuning small = new ChaseTuning(true, 30, 8, 60, 16, 120, 32, List.of(3, 4), 100, 20, 64, 32, List.of());
		ChaseState state = ChaseRules.startChase(FIRST, 100, 64, -50, 1, 500);

		assertFalse(ChaseRules.endsByDistance(state, 108, 64, -50, small), "exactly at the distance limit is not farther");
		assertTrue(ChaseRules.endsByDistance(state, 108.01, 64, -50, small), "just beyond the distance limit from the start");
		assertTrue(ChaseRules.endsByDistance(state, 100, 64, -59, small), "farther along another axis");
		assertFalse(ChaseRules.givesUp(state, 103, 64, -50, 510, small), "within both limits");

		ChaseState high = ChaseRules.startChase(FIRST, 100, 64, -50, 3, 500);
		assertFalse(ChaseRules.endsByDistance(high, 115, 64, -50, small), "level 3 uses the 16 block limit");
		assertTrue(ChaseRules.endsByDistance(high, 117, 64, -50, small));
	}

	@Test
	void eitherLimitEndsTheChase() {
		ChaseState state = ChaseRules.startChase(FIRST, 0, 64, 0, 1, 100);
		assertTrue(ChaseRules.givesUp(state, 0, 64, 48.5, 110, TUNING), "distance ends it before the time does");
		assertTrue(ChaseRules.givesUp(state, 2, 64, 0, 700, TUNING), "time ends it while still close");
		assertFalse(ChaseRules.givesUp(state, 2, 64, 0, 699, TUNING));
	}

	@Test
	void theCooldownBlocksRevengeUntilItsEndAndRecordsDropAfterIt() {
		assertEquals(200, ChaseRules.cooldownEnd(100, TUNING));
		assertTrue(ChaseRules.inCooldown(200, 100), "the cooldown is active at its start");
		assertTrue(ChaseRules.inCooldown(200, 199), "one tick before the end");
		assertFalse(ChaseRules.inCooldown(200, 200), "the cooldown ends exactly at its end");
		assertFalse(ChaseRules.inCooldown(0, 100), "no cooldown is never active");

		ChaseTuning none = new ChaseTuning(true, 30, 48, 60, 96, 120, 192, List.of(3, 4), 0, 20, 64, 32, List.of());
		assertEquals(100, ChaseRules.cooldownEnd(100, none), "a zero cooldown ends at once");
		assertFalse(ChaseRules.inCooldown(100, 100));

		assertTrue(ChaseRules.keepsCooldown(200, 199), "a cooling record is kept");
		assertFalse(ChaseRules.keepsCooldown(200, 200));
		assertFalse(ChaseRules.shouldDrop(true, 200, 150), "a record with a target is kept");
		assertFalse(ChaseRules.shouldDrop(false, 200, 150), "a cooling record is kept");
		assertTrue(ChaseRules.shouldDrop(false, 200, 200), "a record with no target drops when the cooldown ends");
		assertTrue(ChaseRules.shouldDrop(false, 0, 100), "a record with no target and no cooldown drops at once");
	}

	@Test
	void skippedTypesAreNotTrackedAndTheMechanicOffTracksNothing() {
		assertTrue(ChaseRules.trackable("minecraft:zombie", TUNING));
		assertFalse(ChaseRules.trackable("minecraft:wither", TUNING));
		assertFalse(ChaseRules.trackable("minecraft:warden", TUNING));
		assertTrue(ChaseRules.trackable("minecraft:zombified_piglin", TUNING), "not skipped in this tuning");

		ChaseTuning fromRevenge = new ChaseTuning(true, 30, 48, 60, 96, 120, 192, List.of(3, 4), 100, 20, 64, 32,
				List.of("minecraft:wither", "minecraft:warden", "minecraft:zombified_piglin"));
		assertFalse(ChaseRules.trackable("minecraft:zombified_piglin", fromRevenge));

		ChaseTuning disabled = new ChaseTuning(false, 30, 48, 60, 96, 120, 192, List.of(3, 4), 100, 20, 64, 32, List.of());
		assertFalse(ChaseRules.trackable("minecraft:zombie", disabled));
		assertFalse(ChaseRules.trackable("minecraft:wither", disabled));
	}

	@Test
	void theTuningRejectsInvalidOptions() {
		List<String> none = List.of();
		assertThrows(IllegalArgumentException.class,
				() -> new ChaseTuning(true, 30, 48, 60, 96, 120, 192, List.of(4, 4), 100, 20, 64, 32, none));
		assertThrows(IllegalArgumentException.class,
				() -> new ChaseTuning(true, 30, 48, 60, 96, 120, 192, List.of(2), 100, 20, 64, 32, none));
		assertThrows(IllegalArgumentException.class,
				() -> new ChaseTuning(true, 0, 48, 60, 96, 120, 192, List.of(3, 4), 100, 20, 64, 32, none));
		assertThrows(IllegalArgumentException.class,
				() -> new ChaseTuning(true, 30, 0, 60, 96, 120, 192, List.of(3, 4), 100, 20, 64, 32, none));
		assertThrows(IllegalArgumentException.class,
				() -> new ChaseTuning(true, 30, 48, 60, 96, 120, 192, List.of(3, 4), -1, 20, 64, 32, none));
		assertThrows(IllegalArgumentException.class,
				() -> new ChaseTuning(true, 30, 48, 60, 96, 120, 192, List.of(3, 4), 100, 1, 64, 32, none));
		assertThrows(IllegalArgumentException.class,
				() -> new ChaseTuning(true, 30, 48, 60, 96, 120, 192, List.of(3, 4), 100, 201, 64, 32, none));
		assertThrows(IllegalArgumentException.class,
				() -> new ChaseTuning(true, 30, 48, 60, 96, 120, 192, List.of(3, 4), 100, 20, 0, 32, none));
		assertThrows(IllegalArgumentException.class,
				() -> new ChaseTuning(true, 30, 48, 60, 96, 120, 192, List.of(3, 4), 100, 20, 64, 0, none));
	}
}
