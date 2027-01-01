package dev.zbvirus.smartmobs.mc.debug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class DebugSelectionPolicyTest {
	private static final UUID A = UUID.fromString("a1b2c3d4-0000-0000-0000-000000000001");
	private static final UUID B = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
	private static final UUID C = UUID.fromString("cccccccc-0000-0000-0000-000000000003");

	@Test
	void toggleAddsMobToEmptyFocus() {
		DebugSelectionPolicy.ToggleResult result = DebugSelectionPolicy.toggle(Set.of(), A, 32);
		assertTrue(result.added());
		assertFalse(result.removed());
		assertFalse(result.capped());
		assertEquals(Set.of(A), result.focus());
	}

	@Test
	void toggleAddsMultipleMobsPreservingOrder() {
		DebugSelectionPolicy.ToggleResult first = DebugSelectionPolicy.toggle(null, A, 32);
		DebugSelectionPolicy.ToggleResult second = DebugSelectionPolicy.toggle(first.focus(), B, 32);
		assertEquals(List.of(A, B), new ArrayList<>(second.focus()));
		assertTrue(second.added());
	}

	@Test
	void toggleRemovesFocusedMobAndCanBecomeEmpty() {
		DebugSelectionPolicy.ToggleResult removed = DebugSelectionPolicy.toggle(Set.of(A, B), A, 32);
		assertTrue(removed.removed());
		assertFalse(removed.added());
		assertEquals(Set.of(B), removed.focus());

		DebugSelectionPolicy.ToggleResult empty = DebugSelectionPolicy.toggle(Set.of(A), A, 32);
		assertTrue(empty.removed());
		assertTrue(empty.focus().isEmpty());
	}

	@Test
	void toggleDedupesExistingFocus() {
		DebugSelectionPolicy.ToggleResult result = DebugSelectionPolicy.toggle(
				Arrays.asList(A, A, B, null, B), C, 32);
		assertTrue(result.added());
		assertEquals(List.of(A, B, C), new ArrayList<>(result.focus()));
	}

	@Test
	void toggleRemovesWhenDuplicatesWerePresent() {
		DebugSelectionPolicy.ToggleResult result = DebugSelectionPolicy.toggle(
				Arrays.asList(A, A, B), A, 32);
		assertTrue(result.removed());
		assertEquals(Set.of(B), result.focus());
	}

	@Test
	void toggleCapsNewAddsAtMaximumButStillAllowsRemoval() {
		DebugSelectionPolicy.ToggleResult first = DebugSelectionPolicy.toggle(Set.of(), A, 2);
		DebugSelectionPolicy.ToggleResult second = DebugSelectionPolicy.toggle(first.focus(), B, 2);
		DebugSelectionPolicy.ToggleResult capped = DebugSelectionPolicy.toggle(second.focus(), C, 2);
		assertTrue(capped.capped());
		assertFalse(capped.added());
		assertEquals(List.of(A, B), new ArrayList<>(capped.focus()));

		DebugSelectionPolicy.ToggleResult removed = DebugSelectionPolicy.toggle(capped.focus(), A, 2);
		assertTrue(removed.removed());
		assertEquals(Set.of(B), removed.focus());
	}

	@Test
	void toggleUsesStandardThirtyTwoCapByDefault() {
		List<UUID> focus = new ArrayList<>();
		for (int i = 0; i < DebugFocusPolicy.MAX_FOCUSED_ENTITY_IDS; i++) {
			DebugSelectionPolicy.ToggleResult result = DebugSelectionPolicy.toggle(focus, UUID.randomUUID());
			assertTrue(result.added());
			focus = new ArrayList<>(result.focus());
		}
		assertEquals(DebugFocusPolicy.MAX_FOCUSED_ENTITY_IDS, focus.size());
		DebugSelectionPolicy.ToggleResult overflow = DebugSelectionPolicy.toggle(focus, UUID.randomUUID());
		assertTrue(overflow.capped());
		assertEquals(DebugFocusPolicy.MAX_FOCUSED_ENTITY_IDS, overflow.focus().size());
	}

	@Test
	void toggleNullIdAndZeroCapAreNoOps() {
		DebugSelectionPolicy.ToggleResult nullId = DebugSelectionPolicy.toggle(Set.of(A), null, 32);
		assertFalse(nullId.added());
		assertFalse(nullId.removed());
		assertEquals(Set.of(A), nullId.focus());

		DebugSelectionPolicy.ToggleResult zeroCap = DebugSelectionPolicy.toggle(Set.of(A), B, 0);
		assertFalse(zeroCap.added());
		assertFalse(zeroCap.removed());
		assertEquals(Set.of(A), zeroCap.focus());
	}

	@Test
	void feedbackUsesCanonicalTagAndFocusState() {
		assertEquals("[SmartMobs] Enable debug first with /smartmobs debug on",
				DebugSelectionPolicy.disabledStickHint());

		DebugSelectionPolicy.ToggleResult added = new DebugSelectionPolicy.ToggleResult(
				Set.of(A, B), DebugSelectionPolicy.Outcome.ADDED);
		assertEquals("[SmartMobs] Debug focus added #a1b2c3d4 Zombie (2 focused)",
				DebugSelectionPolicy.toggleFeedback(A, "Zombie", added));

		DebugSelectionPolicy.ToggleResult removedLast = new DebugSelectionPolicy.ToggleResult(
				Set.of(), DebugSelectionPolicy.Outcome.REMOVED);
		assertEquals("[SmartMobs] Debug focus removed #a1b2c3d4 Zombie; showing all nearby mobs",
				DebugSelectionPolicy.toggleFeedback(A, "Zombie", removedLast));

		DebugSelectionPolicy.ToggleResult removedSome = new DebugSelectionPolicy.ToggleResult(
				Set.of(B), DebugSelectionPolicy.Outcome.REMOVED);
		assertEquals("[SmartMobs] Debug focus removed #a1b2c3d4 Zombie (1 focused)",
				DebugSelectionPolicy.toggleFeedback(A, "Zombie", removedSome));

		DebugSelectionPolicy.ToggleResult capped = new DebugSelectionPolicy.ToggleResult(
				Set.of(A, B), DebugSelectionPolicy.Outcome.CAPPED);
		assertEquals("[SmartMobs] Debug focus full (2); cannot add #cccccccc Creeper",
				DebugSelectionPolicy.toggleFeedback(C, "Creeper", capped));
	}

	@Test
	void toggleFeedbackUsesNameProviderWhenSupplied() {
		DebugSelectionPolicy.ToggleResult added = new DebugSelectionPolicy.ToggleResult(
				Set.of(A, B), DebugSelectionPolicy.Outcome.ADDED);
		DebugTagProvider names = DebugTagProvider.names(new DebugNameAssigner(List.of("Mira Hollow")));
		assertEquals("[SmartMobs] Debug focus added Mira Hollow — Zombie (2 focused)",
				DebugSelectionPolicy.toggleFeedback(A, "Zombie", added, names));
		assertEquals("[SmartMobs] Debug focus added #a1b2c3d4 Zombie (2 focused)",
				DebugSelectionPolicy.toggleFeedback(A, "Zombie", added, DebugTagProvider.uuid()));
	}
}
