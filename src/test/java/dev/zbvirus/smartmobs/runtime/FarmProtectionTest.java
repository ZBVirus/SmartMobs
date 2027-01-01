package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FarmProtectionTest {
	@Test
	void cleanStateAllowsSmartGoal() {
		assertTrue(FarmProtection.canRunSmartGoal(FarmProtection.MobState.none()));
	}

	@Test
	void eachProtectedStateBlocksSmartGoal() {
		assertFalse(FarmProtection.canRunSmartGoal(
				new FarmProtection.MobState(true, false, false, false, false, false, false, false, false)));
		assertFalse(FarmProtection.canRunSmartGoal(
				new FarmProtection.MobState(false, true, false, false, false, false, false, false, false)));
		assertFalse(FarmProtection.canRunSmartGoal(
				new FarmProtection.MobState(false, false, true, false, false, false, false, false, false)));
		assertFalse(FarmProtection.canRunSmartGoal(
				new FarmProtection.MobState(false, false, false, true, false, false, false, false, false)));
		assertFalse(FarmProtection.canRunSmartGoal(
				new FarmProtection.MobState(false, false, false, false, true, false, false, false, false)));
		assertFalse(FarmProtection.canRunSmartGoal(
				new FarmProtection.MobState(false, false, false, false, false, true, false, false, false)));
		assertFalse(FarmProtection.canRunSmartGoal(
				new FarmProtection.MobState(false, false, false, false, false, false, true, false, false)));
		assertFalse(FarmProtection.canRunSmartGoal(
				new FarmProtection.MobState(false, false, false, false, false, false, false, true, false)));
		assertFalse(FarmProtection.canRunSmartGoal(
				new FarmProtection.MobState(false, false, false, false, false, false, false, false, true)));
	}

	@Test
	void raidSpawnerAndProtectedGoalStatesBlockSmartGoal() {
		FarmProtection.MobState clean = FarmProtection.MobState.none();
		assertTrue(FarmProtection.canRunSmartGoal(clean, false, false, false));
		assertFalse(FarmProtection.canRunSmartGoal(clean, true, false, false));
		assertFalse(FarmProtection.canRunSmartGoal(clean, false, true, false));
		assertFalse(FarmProtection.canRunSmartGoal(clean, false, false, true));
		assertTrue(FarmProtection.isProtectedVanillaState(clean, true, false, false));
	}

	@Test
	void protectedVanillaGoalAndVillagerBehaviorPredicates() {
		assertTrue(FarmProtection.isProtectedGoalClass("BreedGoal"));
		assertTrue(FarmProtection.isProtectedGoalClass("TemptGoal"));
		assertTrue(FarmProtection.isProtectedGoalClass("ForNonPathfinders"));
		assertTrue(FarmProtection.isProtectedGoalClass("FollowParentGoal"));
		assertTrue(FarmProtection.isProtectedGoalClass("FollowOwnerGoal"));
		assertTrue(FarmProtection.isProtectedGoalClass("SitWhenOrderedToGoal"));
		assertTrue(FarmProtection.isProtectedGoalClass("TradeWithPlayerGoal"));
		assertTrue(FarmProtection.isProtectedGoalClass("PathfindToRaidGoal"));
		assertFalse(FarmProtection.isProtectedGoalClass("RandomStrollGoal"));
		assertFalse(FarmProtection.isProtectedGoalClass("MeleeAttackGoal"));
		assertFalse(FarmProtection.isProtectedGoalClass(null));

		assertTrue(FarmProtection.isProtectedVillagerBehavior("HarvestFarmland"));
		assertTrue(FarmProtection.isProtectedVillagerBehavior("ShowTradesToPlayer"));
		assertTrue(FarmProtection.isProtectedVillagerBehavior("CelebrateVillagersSurvivedRaid"));
		assertFalse(FarmProtection.isProtectedVillagerBehavior("RandomStroll"));
		assertFalse(FarmProtection.isProtectedVillagerBehavior(""));
	}
}
