package io.github.zbvirus.smartmobs.debug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The pure debug rules: line formatting, mechanic filter, chat radius and the shared chat
 * cooldown. No Minecraft class or server is involved.
 */
class DebugRulesTest {
	@Test
	void theLineNamesTheMobPositionAndDetail() {
		assertEquals("Zombie (312, 64, -88): search", DebugRules.line("Zombie", 312, 64, -88, "search"));
	}

	@Test
	void aPassingRollShowsNoRetryAndAFailingRollShowsTheWait() {
		assertEquals("search roll 0.42/0.85 -> pass (no retry)",
				DebugRules.rollDetail("search", 0.42, 0.85, true, false, 60));
		assertEquals("gather roll 0.70/0.70 -> fail (retry 60t)",
				DebugRules.rollDetail("gather", 0.70, 0.70, false, true, 60));
	}

	@Test
	void anEmptyMechanicListAllowsEveryMechanic() {
		assertTrue(DebugRules.mechanicAllowed(List.of(), "search"));
		assertTrue(DebugRules.mechanicAllowed(null, "search"));
	}

	@Test
	void theMechanicFilterMatchesCaseInsensitivelyAndIgnoresSurroundingSpaces() {
		List<String> mechanics = List.of("Search", " BREACH ", "plain entry");

		assertTrue(DebugRules.mechanicAllowed(mechanics, "search"));
		assertTrue(DebugRules.mechanicAllowed(mechanics, "breach"));
		assertTrue(DebugRules.mechanicAllowed(mechanics, "plain entry"));
		assertFalse(DebugRules.mechanicAllowed(mechanics, "gather"));
	}

	@Test
	void theChatRadiusIncludesItsEdgeAndExcludesPointsBeyondIt() {
		assertTrue(DebugRules.withinChatRadius(32.0 * 32.0, 32));
		assertTrue(DebugRules.withinChatRadius(0.0, 4));
		assertFalse(DebugRules.withinChatRadius(32.0 * 32.0 + 0.001, 32));
		assertFalse(DebugRules.withinChatRadius(17.0, 4));
	}

	@Test
	void theSharedChatCooldownBlocksUntilItsEndAndZeroTicksNeverBlocks() {
		long next = DebugRules.nextChatAllowed(100, 20);

		assertEquals(120, next);
		assertFalse(DebugRules.chatCooldownReady(119, next));
		assertTrue(DebugRules.chatCooldownReady(120, next));
		assertTrue(DebugRules.chatCooldownReady(121, next));

		long noCooldown = DebugRules.nextChatAllowed(100, 0);
		assertEquals(100, noCooldown);
		assertTrue(DebugRules.chatCooldownReady(100, noCooldown));
	}

	@Test
	void aNegativeCooldownIsTreatedAsZero() {
		assertEquals(100, DebugRules.nextChatAllowed(100, -5));
	}
}
