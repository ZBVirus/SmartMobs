package io.github.zbvirus.smartmobs.flee;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The pure danger-aware destination selection: dangerous candidates are skipped, hiding
 * prefers a hidden safe candidate, all-dangerous falls back to straight away, the drop
 * limit boundary and the old choice when the check is off. No Minecraft class is involved.
 */
class SafePathTest {
	private static final int COUNT = HidePoint.CANDIDATE_COUNT;

	private static boolean[] dangerousAt(int... indices) {
		boolean[] dangerous = new boolean[COUNT];
		for (int index : indices) {
			dangerous[index] = true;
		}
		return dangerous;
	}

	private static boolean[] hiddenAt(int index) {
		boolean[] hidden = new boolean[COUNT];
		hidden[index] = true;
		return hidden;
	}

	@Test
	void aDangerousCandidateIsSkippedAndTheNextIsChosen() {
		assertEquals(1, SafePath.chooseIndex(COUNT, false, null, true, dangerousAt(0)));
		assertEquals(2, SafePath.chooseIndex(COUNT, false, null, true, dangerousAt(0, 1)));
		assertEquals(4, SafePath.chooseIndex(COUNT, false, null, true, dangerousAt(0, 1, 2, 3)));
		assertEquals(0, SafePath.chooseIndex(COUNT, false, null, true, dangerousAt(1, 2, 3, 4, 5, 6)),
				"straight away is still chosen when it is the only safe candidate");
	}

	@Test
	void theHiddenPreferenceIsKeptAmongSafeCandidates() {
		boolean[] hidden = hiddenAt(4);
		assertEquals(4, SafePath.chooseIndex(COUNT, true, hidden, true, dangerousAt(0, 1, 2)));

		// The straight-away candidate is hidden but dangerous, so the next hidden safe one wins.
		boolean[] twoHidden = new boolean[COUNT];
		twoHidden[0] = true;
		twoHidden[2] = true;
		assertEquals(2, SafePath.chooseIndex(COUNT, true, twoHidden, true, dangerousAt(0)));

		// No hidden safe candidate: the first safe candidate in order is used.
		boolean[] safeHiddenAllDangerous = hiddenAt(5);
		assertEquals(1, SafePath.chooseIndex(COUNT, true, safeHiddenAllDangerous, true, dangerousAt(0, 5)));
		assertEquals(0, SafePath.chooseIndex(COUNT, true, new boolean[COUNT], true, dangerousAt(1, 2)));
	}

	@Test
	void whenEveryCandidateIsDangerousTheStraightAwayFallbackIsUsed() {
		boolean[] allDangerous = new boolean[COUNT];
		java.util.Arrays.fill(allDangerous, true);

		assertEquals(0, SafePath.chooseIndex(COUNT, true, hiddenAt(3), true, allDangerous));
		assertEquals(0, SafePath.chooseIndex(COUNT, false, null, true, allDangerous));
	}

	@Test
	void theDropLimitBoundaryIsStrictlyMoreThanTheMaximum() {
		assertFalse(SafePath.dropTooDeep(0, 0), "ground directly below is a drop of 0");
		assertTrue(SafePath.dropTooDeep(1, 0), "any drop is too deep when the maximum is 0");
		assertFalse(SafePath.dropTooDeep(3, 3), "a drop of exactly the maximum is safe");
		assertTrue(SafePath.dropTooDeep(4, 3), "one block deeper than the maximum is dangerous");
		assertFalse(SafePath.dropTooDeep(16, 16));
		assertTrue(SafePath.dropTooDeep(17, 16));
		assertThrows(IllegalArgumentException.class, () -> SafePath.dropTooDeep(-1, 3));
		assertThrows(IllegalArgumentException.class, () -> SafePath.dropTooDeep(1, -1));
	}

	@Test
	void safePathingOffRestoresTheOldChoiceExactly() {
		boolean[] allDangerous = new boolean[COUNT];
		java.util.Arrays.fill(allDangerous, true);

		assertEquals(3, SafePath.chooseIndex(COUNT, true, hiddenAt(3), false, allDangerous),
				"with the check off the first hidden candidate is still chosen");
		assertEquals(0, SafePath.chooseIndex(COUNT, false, hiddenAt(3), false, allDangerous),
				"with hiding and the check off the straight-away candidate is chosen");
		assertEquals(0, SafePath.chooseIndex(COUNT, true, new boolean[COUNT], false, allDangerous),
				"with no hidden candidate the old fallback is straight away");
		assertTrue(SafePath.chooseIndex(COUNT, true, hiddenAt(2), false, null) == 2);
	}
}
