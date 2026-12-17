package io.github.zbvirus.smartmobs.flee;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The pure hiding sight ray rule: an unloaded position stops the ray and counts as
 * visible, a blocking collider counts as hidden, barrier blocks are ignored and the
 * first stopping position wins. No Minecraft class is involved.
 */
class HideRayTest {
	@Test
	void aClearLoadedPositionLetsTheRayContinue() {
		assertEquals(HideRay.Step.CLEAR, HideRay.classify(true, false, false));
	}

	@Test
	void aBlockingColliderIsHidden() {
		assertEquals(HideRay.Step.BLOCKED, HideRay.classify(true, false, true));
		assertTrue(HideRay.hidden(HideRay.Step.BLOCKED));
	}

	@Test
	void aBarrierBlockIsIgnoredEvenIfItHasACollider() {
		assertEquals(HideRay.Step.CLEAR, HideRay.classify(true, true, true));
	}

	@Test
	void anUnloadedPositionStopsTheRayAsVisibleEvenIfABlockWouldBlock() {
		assertEquals(HideRay.Step.UNLOADED, HideRay.classify(false, false, true));
		assertFalse(HideRay.hidden(HideRay.Step.UNLOADED));
	}

	@Test
	void theFirstStoppingPositionWins() {
		assertEquals(HideRay.Step.BLOCKED,
				HideRay.firstStop(List.of(HideRay.Step.CLEAR, HideRay.Step.BLOCKED, HideRay.Step.UNLOADED)));
		assertEquals(HideRay.Step.UNLOADED,
				HideRay.firstStop(List.of(HideRay.Step.CLEAR, HideRay.Step.UNLOADED, HideRay.Step.BLOCKED)));
		assertEquals(HideRay.Step.CLEAR, HideRay.firstStop(List.of(HideRay.Step.CLEAR, HideRay.Step.CLEAR)));
		assertFalse(HideRay.hidden(HideRay.Step.CLEAR));
	}
}
