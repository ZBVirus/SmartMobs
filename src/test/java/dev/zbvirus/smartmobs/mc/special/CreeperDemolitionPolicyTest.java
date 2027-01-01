package dev.zbvirus.smartmobs.mc.special;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import org.junit.jupiter.api.Test;

class CreeperDemolitionPolicyTest {
	private final MobProfileRegistry registry = MobProfileRegistry.vanillaDefaults();
	private final ResolvedProfile creeper = ProtectionPolicy.wild(registry.resolve("minecraft:creeper"));
	private final ResolvedProfile zombie = ProtectionPolicy.wild(registry.resolve("minecraft:zombie"));
	private final RuleSnapshot griefing = new RuleSnapshot(true, true, Difficulty.NORMAL, 0);
	private final RuleSnapshot noGriefing = new RuleSnapshot(false, true, Difficulty.NORMAL, 0);

	@Test
	void requiresLeaderFollowAndGameruleAndObstacleAndTarget() {
		assertTrue(CreeperDemolitionPolicy.canExecute(creeper, griefing, true, false, true, false, true));
		assertFalse(CreeperDemolitionPolicy.canExecute(creeper, noGriefing, true, false, true, false, true));
		assertFalse(CreeperDemolitionPolicy.canExecute(creeper, griefing, false, false, true, false, true));
		assertFalse(CreeperDemolitionPolicy.canExecute(creeper, griefing, true, true, true, false, true));
		assertFalse(CreeperDemolitionPolicy.canExecute(creeper, griefing, true, false, false, false, true));
		assertFalse(CreeperDemolitionPolicy.canExecute(creeper, griefing, true, false, true, true, true));
		assertFalse(CreeperDemolitionPolicy.canExecute(creeper, griefing, true, false, true, false, false));
		assertFalse(CreeperDemolitionPolicy.canExecute(zombie, griefing, true, false, true, false, true));
		assertFalse(CreeperDemolitionPolicy.canExecute(ProtectionPolicy.tame(creeper.base(),
				java.util.UUID.fromString("00000000-0000-0000-0000-000000000001")),
				griefing, true, false, true, false, true));
		assertFalse(CreeperDemolitionPolicy.canExecute(ProtectionPolicy.neutral(creeper.base()), griefing, true,
				false, true, false, true));
	}

	@Test
	void deadOrUnloadedLeaderBlocksDemolitionGateBeforeLockOrPathing() {
		assertTrue(CreeperDemolitionPolicy.isLeaderAliveForDemolition(true, false, true, true, false));
		// Unloaded leader: no loaded entity reference.
		assertFalse(CreeperDemolitionPolicy.isLeaderAliveForDemolition(true, false, false, false, false));
		// Dead leader.
		assertFalse(CreeperDemolitionPolicy.isLeaderAliveForDemolition(true, false, true, false, false));
		// Removed leader.
		assertFalse(CreeperDemolitionPolicy.isLeaderAliveForDemolition(true, false, true, true, true));
		// Self leader or absent leader group.
		assertFalse(CreeperDemolitionPolicy.isLeaderAliveForDemolition(true, true, true, true, false));
		assertFalse(CreeperDemolitionPolicy.isLeaderAliveForDemolition(false, false, false, false, false));
	}

	@Test
	void firstSolidWalksRayAndRespectsBounds() {
		Vec3 from = new Vec3(0, 0.5, 0);
		Vec3 to = new Vec3(10, 0.5, 0);
		Optional<Vec3> hit = CreeperDemolitionPolicy.firstSolid(from, to, 0.5, 24, 12.0,
				p -> p.x() >= 3.2);
		assertTrue(hit.isPresent());
		assertEquals(3.5, hit.get().x(), 1.0e-9);

		// Sample cap stops before the solid region.
		assertTrue(CreeperDemolitionPolicy.firstSolid(from, to, 0.5, 3, 12.0, p -> p.x() >= 3.2).isEmpty());
		// Max distance stops before the solid region.
		assertTrue(CreeperDemolitionPolicy.firstSolid(from, to, 0.5, 24, 3.0, p -> p.x() >= 3.2).isEmpty());
		// Degenerate ray and invalid parameters.
		assertTrue(CreeperDemolitionPolicy.firstSolid(from, from, 0.5, 24, 12.0, p -> true).isEmpty());
		assertTrue(CreeperDemolitionPolicy.firstSolid(from, to, 0.0, 24, 12.0, p -> true).isEmpty());
	}

	@Test
	void primeRangeUsesBoundedDistance() {
		assertTrue(CreeperDemolitionPolicy.withinPrimeRange(new Vec3(0, 0, 0), new Vec3(2, 0, 0), 2.6));
		assertFalse(CreeperDemolitionPolicy.withinPrimeRange(new Vec3(0, 0, 0), new Vec3(3, 0, 0), 2.6));
	}

	@Test
	void dwellHoldAndVerifyConstantsMatchSettledValues() {
		assertEquals(2.6, CreeperDemolitionPolicy.PRIME_RANGE, 1.0e-9);
		assertEquals(3.0, CreeperDemolitionPolicy.PRIME_HOLD_RANGE, 1.0e-9);
		assertEquals(10, CreeperDemolitionPolicy.CREEPER_VERIFY_INTERVAL_TICKS);
		assertEquals(10, CreeperDemolitionPolicy.CREEPER_PRIME_DWELL_TICKS);
		assertEquals(10, CreeperDemolitionPolicy.CREEPER_RELEASE_DWELL_TICKS);
		assertTrue(CreeperDemolitionPolicy.withinHoldRange(new Vec3(2.9, 0, 0), new Vec3(0, 0, 0)));
		assertFalse(CreeperDemolitionPolicy.withinHoldRange(new Vec3(3.1, 0, 0), new Vec3(0, 0, 0)));
	}

	@Test
	void additiveHoldRangeAndDwellConstantsPreservePrimeRange() {
		assertEquals(2.6, CreeperDemolitionPolicy.PRIME_RANGE, 1e-9);
		assertEquals(3.0, CreeperDemolitionPolicy.PRIME_HOLD_RANGE, 1e-9);
		assertEquals(10, CreeperDemolitionPolicy.CREEPER_VERIFY_INTERVAL_TICKS);
		assertEquals(10, CreeperDemolitionPolicy.CREEPER_PRIME_DWELL_TICKS);
		assertEquals(10, CreeperDemolitionPolicy.CREEPER_RELEASE_DWELL_TICKS);
		assertTrue(CreeperDemolitionPolicy.withinHoldRange(new Vec3(0, 0, 0), new Vec3(3.0, 0, 0)));
		assertFalse(CreeperDemolitionPolicy.withinHoldRange(new Vec3(0, 0, 0), new Vec3(3.01, 0, 0)));
	}
}
