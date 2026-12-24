package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.PerformanceProfile;
import org.junit.jupiter.api.Test;

class SchedulerPolicyTest {
	private static final UUID A = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID B = UUID.fromString("00000000-0000-0000-0000-000000000002");

	@Test
	void balancedDefaultsMatchFrozenPlan() {
		assertEquals(10, SchedulerPolicy.decisionInterval(PerformanceProfile.BALANCED));
		assertEquals(64, SchedulerPolicy.decisionBudget(PerformanceProfile.BALANCED));
		assertEquals(8, SchedulerPolicy.pathBudget(PerformanceProfile.BALANCED));
		assertEquals(16, SchedulerPolicy.emergencyBudget(PerformanceProfile.BALANCED));
	}

	@Test
	void profilesScaleConservatively() {
		assertTrue(SchedulerPolicy.decisionInterval(PerformanceProfile.LOW)
				> SchedulerPolicy.decisionInterval(PerformanceProfile.BALANCED));
		assertTrue(SchedulerPolicy.decisionInterval(PerformanceProfile.BALANCED)
				> SchedulerPolicy.decisionInterval(PerformanceProfile.HIGH));
		assertTrue(SchedulerPolicy.decisionBudget(PerformanceProfile.LOW)
				< SchedulerPolicy.decisionBudget(PerformanceProfile.BALANCED));
		assertTrue(SchedulerPolicy.decisionBudget(PerformanceProfile.HIGH)
				> SchedulerPolicy.decisionBudget(PerformanceProfile.BALANCED));
		assertTrue(SchedulerPolicy.pathBudget(PerformanceProfile.LOW)
				< SchedulerPolicy.pathBudget(PerformanceProfile.BALANCED));
		assertTrue(SchedulerPolicy.pathBudget(PerformanceProfile.HIGH)
				> SchedulerPolicy.pathBudget(PerformanceProfile.BALANCED));
	}

	@Test
	void lodClassificationAndScaling() {
		assertEquals(SchedulerPolicy.Lod.NEAR, SchedulerPolicy.lodFor(0.0));
		assertEquals(SchedulerPolicy.Lod.NEAR, SchedulerPolicy.lodFor(32.0));
		assertEquals(SchedulerPolicy.Lod.MID, SchedulerPolicy.lodFor(32.1));
		assertEquals(SchedulerPolicy.Lod.MID, SchedulerPolicy.lodFor(64.0));
		assertEquals(SchedulerPolicy.Lod.DORMANT, SchedulerPolicy.lodFor(64.1));
		assertEquals(SchedulerPolicy.Lod.DORMANT, SchedulerPolicy.lodFor(Double.POSITIVE_INFINITY));
		assertEquals(10, SchedulerPolicy.effectiveInterval(PerformanceProfile.BALANCED,
				SchedulerPolicy.Lod.NEAR));
		assertEquals(20, SchedulerPolicy.effectiveInterval(PerformanceProfile.BALANCED,
				SchedulerPolicy.Lod.MID));
		assertEquals(40, SchedulerPolicy.effectiveInterval(PerformanceProfile.BALANCED,
				SchedulerPolicy.Lod.DORMANT));
	}

	@Test
	void staggerOffsetIsDeterministicPerUuidAndInterval() {
		for (int interval : new int[] {5, 10, 20, 40}) {
			int offset = SchedulerPolicy.staggerOffset(A, interval);
			assertTrue(offset >= 0 && offset < interval);
			assertEquals(offset, SchedulerPolicy.staggerOffset(A, interval));
		}
		assertEquals(0, SchedulerPolicy.staggerOffset(A, 1));
	}

	@Test
	void dueTicksAreOnePerIntervalAndNextDueAdvances() {
		int interval = 10;
		int dueCount = 0;
		for (long tick = 0; tick < 100; tick++) {
			if (SchedulerPolicy.isDue(tick, A, interval)) {
				dueCount++;
			}
		}
		assertEquals(10, dueCount);
		long next = SchedulerPolicy.nextDueAfter(0, A, interval);
		assertTrue(next > 0 && next <= interval);
		assertTrue(SchedulerPolicy.isDue(next, A, interval));
		assertFalse(SchedulerPolicy.isDue(next - 1, A, interval));
		long after = SchedulerPolicy.nextDueAtOrAfter(next, A, interval);
		assertEquals(next, after);
		assertEquals(next + interval, SchedulerPolicy.nextDueAfter(next, A, interval));
	}

	@Test
	void differentUuidsSpreadAcrossOffsets() {
		Set<Integer> offsets = new HashSet<>();
		for (int i = 0; i < 200; i++) {
			UUID id = new UUID(0x1234567890ABCDEFL, i);
			offsets.add(SchedulerPolicy.staggerOffset(id, 10));
		}
		assertTrue(offsets.size() > 1);
	}

	@Test
	void adaptiveIntervalKeepsTypicalPopulationsAtBaseInterval() {
		// 640 near brains at budget 64 exactly fit 10-tick decisions.
		assertEquals(10, SchedulerPolicy.adaptiveInterval(PerformanceProfile.BALANCED,
				SchedulerPolicy.Lod.NEAR, 640));
		assertEquals(10, SchedulerPolicy.adaptiveInterval(PerformanceProfile.BALANCED,
				SchedulerPolicy.Lod.NEAR, 320));
		assertEquals(20, SchedulerPolicy.adaptiveInterval(PerformanceProfile.BALANCED,
				SchedulerPolicy.Lod.MID, 200));
		assertEquals(40, SchedulerPolicy.adaptiveInterval(PerformanceProfile.BALANCED,
				SchedulerPolicy.Lod.DORMANT, 50));
		assertEquals(10, SchedulerPolicy.adaptiveInterval(PerformanceProfile.BALANCED,
				SchedulerPolicy.Lod.NEAR, 0));
	}

	@Test
	void adaptiveIntervalSpreadsLargePopulationsWithinBudget() {
		for (PerformanceProfile profile : PerformanceProfile.values()) {
			int budget = SchedulerPolicy.decisionBudget(profile);
			int interval = SchedulerPolicy.adaptiveInterval(profile, SchedulerPolicy.Lod.NEAR, 4096);
			assertTrue(interval >= SchedulerPolicy.effectiveInterval(profile, SchedulerPolicy.Lod.NEAR));
			// Worst-case due demand per tick stays within the normal decision budget.
			assertTrue(4096.0 / interval <= budget + 1.0e-9,
					"profile " + profile + " interval " + interval + " exceeds budget " + budget);
		}
		assertEquals(11, SchedulerPolicy.adaptiveInterval(PerformanceProfile.BALANCED,
				SchedulerPolicy.Lod.NEAR, 641));
		assertEquals(16, SchedulerPolicy.adaptiveInterval(PerformanceProfile.BALANCED,
				SchedulerPolicy.Lod.NEAR, 1000, 64));
		assertEquals(20, SchedulerPolicy.adaptiveInterval(PerformanceProfile.BALANCED,
				SchedulerPolicy.Lod.MID, 1000, 64));
	}
}
