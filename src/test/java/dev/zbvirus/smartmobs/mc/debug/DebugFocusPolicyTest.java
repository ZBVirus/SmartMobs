package dev.zbvirus.smartmobs.mc.debug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class DebugFocusPolicyTest {
	@Test
	void normalizeEmptyAndNullToEmptySet() {
		assertTrue(DebugFocusPolicy.normalize(null).isEmpty());
		assertTrue(DebugFocusPolicy.normalize(List.of()).isEmpty());
		assertTrue(DebugFocusPolicy.normalize(Arrays.asList((UUID) null, null)).isEmpty());
	}

	@Test
	void normalizeDedupesPreservingOrder() {
		UUID a = UUID.randomUUID();
		UUID b = UUID.randomUUID();
		UUID c = UUID.randomUUID();
		Set<UUID> normalized = DebugFocusPolicy.normalize(Arrays.asList(a, b, a, c, b));
		assertEquals(List.of(a, b, c), new ArrayList<>(normalized));
		assertEquals(3, normalized.size());
	}

	@Test
	void normalizeCapsAtMaximum() {
		List<UUID> ids = new ArrayList<>();
		for (int i = 0; i < DebugFocusPolicy.MAX_FOCUSED_ENTITY_IDS + 10; i++) {
			ids.add(UUID.randomUUID());
		}
		Set<UUID> normalized = DebugFocusPolicy.normalize(ids);
		assertEquals(DebugFocusPolicy.MAX_FOCUSED_ENTITY_IDS, normalized.size());
		List<UUID> expectedPrefix = ids.subList(0, DebugFocusPolicy.MAX_FOCUSED_ENTITY_IDS);
		assertEquals(expectedPrefix, new ArrayList<>(normalized));
	}

	@Test
	void emptyOrNullFocusAllowsAllEvents() {
		UUID entity = UUID.randomUUID();
		assertTrue(DebugFocusPolicy.matches(null, entity));
		assertTrue(DebugFocusPolicy.matches(Set.of(), entity));
		assertTrue(DebugFocusPolicy.matches(Set.of(), null));
	}

	@Test
	void focusedPlayerMatchesOnlyFocusedEntity() {
		UUID focused = UUID.randomUUID();
		UUID other = UUID.randomUUID();
		Set<UUID> focus = new HashSet<>(Set.of(focused));
		assertTrue(DebugFocusPolicy.matches(focus, focused));
		assertFalse(DebugFocusPolicy.matches(focus, other));
	}

	@Test
	void focusedPlayerRejectsNullEventEntity() {
		Set<UUID> focus = Set.of(UUID.randomUUID());
		assertFalse(DebugFocusPolicy.matches(focus, null));
	}
}
