package dev.zbvirus.smartmobs.mc.special;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FinalReviewCreeperDefectRegressionTest {
	@Test
	void demolitionLiveTargetRejectsSpectatorAndInvalidStates() {
		assertTrue(CreeperDemolitionDriver.isLiveDemolitionTarget(true, false, false, true));
		// A player who switched to spectator is no longer a live demolition target even though
		// alive/removed/level checks alone would accept them.
		assertFalse(CreeperDemolitionDriver.isLiveDemolitionTarget(true, false, true, true));
		assertFalse(CreeperDemolitionDriver.isLiveDemolitionTarget(false, false, false, true));
		assertFalse(CreeperDemolitionDriver.isLiveDemolitionTarget(true, true, false, true));
		assertFalse(CreeperDemolitionDriver.isLiveDemolitionTarget(true, false, false, false));
	}
}
