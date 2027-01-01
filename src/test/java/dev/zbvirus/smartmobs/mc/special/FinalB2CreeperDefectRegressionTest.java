package dev.zbvirus.smartmobs.mc.special;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import org.junit.jupiter.api.Test;

class FinalB2CreeperDefectRegressionTest {
	private final MobProfileRegistry registry = MobProfileRegistry.vanillaDefaults();
	private final ResolvedProfile creeper = ProtectionPolicy.wild(
			registry.resolve("minecraft:creeper"));
	private final RuleSnapshot griefing = new RuleSnapshot(true, true, Difficulty.NORMAL, 0);
	private final RuleSnapshot peaceful = new RuleSnapshot(true, true, Difficulty.PEACEFUL, 0);

	private static SmartMobsConfig config(boolean master, boolean monsters) {
		SmartMobsConfig d = SmartMobsConfig.defaults();
		return new SmartMobsConfig(d.schemaVersion(), master, d.animalsEnabled(), monsters,
				d.leadersEnabled(), d.debugDefault(), d.performanceProfile(),
				d.leaderSpawnMaxNaturalChance(), d.leaderSpawnMinNearbyMonsters(),
				d.leaderSpawnNeedRadius(), d.memoryAttackerGrudgeTicks(), d.memoryLastKnownTicks(),
				d.memoryDeathSiteMemoryTicks(), d.memoryDeathSiteTriggerCount(),
				d.memoryDeathSiteWindowTicks(), d.memoryDeathSiteRadius(), d.debugPermissionLevel(),
				d.debugMobStateCooldownTicks(), d.debugChatCooldownTicks());
	}

	@Test
	void liveConfigAndPeacefulPredicateRejectCreeperDemolition() {
		SmartMobsConfig defaults = SmartMobsConfig.defaults();
		assertTrue(CreeperDemolitionPolicy.runtimeAllowsDemolition(defaults, creeper, griefing));
		assertTrue(CreeperDemolitionPolicy.canExecute(creeper, griefing, defaults, true, false, true,
				false, true));

		// Master disable defuses immediately at the head guard predicate.
		SmartMobsConfig masterDisabled = config(false, true);
		assertFalse(CreeperDemolitionPolicy.runtimeAllowsDemolition(masterDisabled, creeper, griefing));
		assertFalse(CreeperDemolitionPolicy.canExecute(creeper, griefing, masterDisabled, true, false,
				true, false, true));

		// Monster category disable defuses immediately.
		SmartMobsConfig monstersDisabled = config(true, false);
		assertFalse(CreeperDemolitionPolicy.runtimeAllowsDemolition(monstersDisabled, creeper,
				griefing));
		assertFalse(CreeperDemolitionPolicy.canExecute(creeper, griefing, monstersDisabled, true,
				false, true, false, true));

		// Peaceful flip defuses immediately even with config enabled.
		assertFalse(CreeperDemolitionPolicy.runtimeAllowsDemolition(defaults, creeper, peaceful));
		assertFalse(CreeperDemolitionPolicy.canExecute(creeper, peaceful, true, false, true, false,
				true));
		assertFalse(CreeperDemolitionPolicy.canExecute(creeper, peaceful, defaults, true, false, true,
				false, true));
	}

	@Test
	void markerOwnedSwellAbortWithoutPrimingStillRecordsDefused() {
		// Live creeper present: cancelled swell is the transition even when priming flag is false.
		assertTrue(CreeperDemolitionPolicy.shouldRecordDefused(true, false, true));
		assertTrue(CreeperDemolitionPolicy.shouldRecordDefused(true, true, true));
		assertFalse(CreeperDemolitionPolicy.shouldRecordDefused(true, false, false));
		// Headless state clear keeps the prior priming-only logging semantics.
		assertTrue(CreeperDemolitionPolicy.shouldRecordDefused(false, true, false));
		assertFalse(CreeperDemolitionPolicy.shouldRecordDefused(false, false, false));
	}
}
