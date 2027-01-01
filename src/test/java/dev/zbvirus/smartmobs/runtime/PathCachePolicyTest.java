package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class PathCachePolicyTest {
	@Test
	void minimumCooldownIsTwentyTicks() {
		assertEquals(20, PathCachePolicy.cooldownTicks(0));
		assertEquals(20, PathCachePolicy.cooldownTicks(-5));
		assertEquals(20, PathCachePolicy.cooldownTicks(1));
	}

	@Test
	void failureBackoffIsExponentialAndCapped() {
		assertEquals(20, PathCachePolicy.cooldownTicks(1));
		assertEquals(40, PathCachePolicy.cooldownTicks(2));
		assertEquals(80, PathCachePolicy.cooldownTicks(3));
		assertEquals(160, PathCachePolicy.cooldownTicks(4));
		assertEquals(320, PathCachePolicy.cooldownTicks(5));
		assertEquals(320, PathCachePolicy.cooldownTicks(50));
	}

	@Test
	void allowedTickRespectsLastPlanAndFailures() {
		assertTrue(PathCachePolicy.canPlan(0, -1, 0));
		assertEquals(0, PathCachePolicy.nextAllowedTick(-1, 0));
		assertEquals(120, PathCachePolicy.nextAllowedTick(100, 0));
		assertEquals(140, PathCachePolicy.nextAllowedTick(100, 2));
		assertFalse(PathCachePolicy.canPlan(119, 100, 0));
		assertTrue(PathCachePolicy.canPlan(120, 100, 0));
		assertTrue(PathCachePolicy.canPlan(140, 100, 2));
	}

	@Test
	void destinationToleranceAroundTwoBlocks() {
		Vec3 origin = new Vec3(0, 64, 0);
		assertFalse(PathCachePolicy.destinationChanged(origin, new Vec3(2.0, 64, 0)));
		assertTrue(PathCachePolicy.destinationChanged(origin, new Vec3(2.1, 64, 0)));
		assertTrue(PathCachePolicy.destinationChanged(null, origin));
		assertTrue(PathCachePolicy.destinationChanged(origin, null));
		assertTrue(PathCachePolicy.isReusableDestination(origin, new Vec3(0, 64, 1.9)));
	}

	@Test
	void replanAndDeferredStatusPolicyKeepsExistingPathUntilHardFailure() {
		assertTrue(PathCachePolicy.shouldAttemptReplan(true, true));
		assertFalse(PathCachePolicy.shouldAttemptReplan(true, false));
		assertFalse(PathCachePolicy.shouldAttemptReplan(false, true));

		assertTrue(PathCachePolicy.isDeferred(dev.zbvirus.smartmobs.core.api.PathStatus.PENDING));
		assertTrue(PathCachePolicy.isDeferred(dev.zbvirus.smartmobs.core.api.PathStatus.STALE));
		assertFalse(PathCachePolicy.isTerminalFailure(dev.zbvirus.smartmobs.core.api.PathStatus.PENDING));
		assertFalse(PathCachePolicy.isTerminalFailure(dev.zbvirus.smartmobs.core.api.PathStatus.STALE));
		assertFalse(PathCachePolicy.isTerminalFailure(dev.zbvirus.smartmobs.core.api.PathStatus.FOUND));
		assertFalse(PathCachePolicy.isTerminalFailure(dev.zbvirus.smartmobs.core.api.PathStatus.PARTIAL));

		assertTrue(PathCachePolicy.isTerminalFailure(dev.zbvirus.smartmobs.core.api.PathStatus.UNREACHABLE));
		assertTrue(PathCachePolicy.isTerminalFailure(dev.zbvirus.smartmobs.core.api.PathStatus.CANCELLED));
	}
}
