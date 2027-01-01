package dev.zbvirus.smartmobs.mc.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import org.junit.jupiter.api.Test;

class RangedPositionEpisodeRegressionTest {
	@Test
	void startIsLoggedOnlyOnceWhenADestinationIsActuallyChosen() {
		List<ChangeExplanation> recorded = new ArrayList<>();
		boolean active = false;
		active = RangedPositionGoal.recordRangedStartOnce(recorded::add, 100L, active,
				"ranged standoff repositioning started");
		assertTrue(active);
		assertEquals(1, recorded.size());
		assertEquals(ChangeDomain.RANGED, recorded.get(0).domain());
		assertEquals(ChangeCause.RANGED_REPOSITION_STARTED, recorded.get(0).cause());

		// Repeated start calls while the episode is active do not spam the change log.
		active = RangedPositionGoal.recordRangedStartOnce(recorded::add, 101L, active,
				"ranged standoff repositioning started");
		assertTrue(active);
		assertEquals(1, recorded.size());
	}

	@Test
	void nullDestinationAbortWithoutStartDoesNotEmitReleaseAndRetryIsThrottled() {
		List<ChangeExplanation> recorded = new ArrayList<>();
		// No destination was ever chosen, so episodeActive is still false on abort.
		assertFalse(RangedPositionGoal.recordReleaseEndOnce(null, 100L, false,
				"ranged repositioning episode ended"));
		assertTrue(recorded.isEmpty());

		long failureTick = 100L;
		int cooldown = RangedStandoffPolicy.NULL_DESTINATION_RETRY_COOLDOWN_TICKS;
		assertFalse(RangedStandoffPolicy.destinationRetryAllowed(failureTick, 100L, cooldown));
		assertFalse(RangedStandoffPolicy.destinationRetryAllowed(failureTick,
				100L + cooldown - 1L, cooldown));
		assertTrue(RangedStandoffPolicy.destinationRetryAllowed(failureTick, 100L + cooldown,
				cooldown));
	}
}
