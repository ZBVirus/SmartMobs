package dev.zbvirus.smartmobs.mc.debug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class DebugNameAssignerTest {
	private static final UUID A = UUID.fromString("a1b2c3d4-0000-0000-0000-000000000001");
	private static final UUID B = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
	private static final UUID C = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
	private static final UUID D = UUID.fromString("dddddddd-0000-0000-0000-000000000004");

	@Test
	void sameUuidGetsStableNameAcrossCalls() {
		DebugNameAssigner assigner = new DebugNameAssigner(List.of("Mira Hollow", "Rowan Ashford"));
		String first = assigner.tagFor(A);
		assertEquals(first, assigner.tagFor(A));
		assertEquals(first, assigner.tagFor(A));
		assertEquals(1, assigner.assignedCount());
	}

	@Test
	void producesUniqueNamesUntilListExhausted() {
		DebugNameAssigner assigner = new DebugNameAssigner(List.of("Alpha", "Bravo", "Charlie"));
		String a = assigner.tagFor(A);
		String b = assigner.tagFor(B);
		String c = assigner.tagFor(C);
		assertEquals(Set.of("Alpha", "Bravo", "Charlie"), new HashSet<>(List.of(a, b, c)));
		assertEquals(3, assigner.assignedCount());
		assertEquals(DebugFormat.entityTag(D), assigner.tagFor(D));
	}

	@Test
	void collisionProbingAssignsNextFreeName() {
		java.util.List<String> names = java.util.List.of("Alpha", "Bravo", "Charlie");
		UUID first = UUID.fromString("00000000-0000-0000-0000-000000000000");
		UUID second = null;
		int start = DebugNameAssigner.initialIndex(first, names.size());
		for (long i = 1; i < 10_000 && second == null; i++) {
			UUID candidate = new UUID(i, i * 31L + 7L);
			if (DebugNameAssigner.initialIndex(candidate, names.size()) == start) {
				second = candidate;
			}
		}
		assertTrue(second != null, "expected a colliding UUID");
		assertEquals(start, DebugNameAssigner.initialIndex(second, names.size()));
		DebugNameAssigner assigner = new DebugNameAssigner(names);
		String one = assigner.tagFor(first);
		String two = assigner.tagFor(second);
		assertNotEquals(one, two);
		assertTrue(names.contains(one));
		assertTrue(names.contains(two));
	}

	@Test
	void assignmentCapFallsBackToUuidTag() {
		DebugNameAssigner assigner = new DebugNameAssigner(
				List.of("Alpha", "Bravo", "Charlie", "Delta"), 2);
		String a = assigner.tagFor(A);
		String b = assigner.tagFor(B);
		String c = assigner.tagFor(C);
		assertTrue(a.equals("Alpha") || a.equals("Bravo") || a.equals("Charlie") || a.equals("Delta"));
		assertNotEquals(a, b);
		assertEquals(DebugFormat.entityTag(C), c);
		assertEquals(c, assigner.tagFor(C));
		assertEquals(2, assigner.maxAssignments());
		assertEquals(2, assigner.assignedCount());
	}

	@Test
	void clearResetsAssignmentsDeterministically() {
		DebugNameAssigner assigner = new DebugNameAssigner(List.of("Alpha", "Bravo"));
		String before = assigner.tagFor(A);
		assertEquals(1, assigner.assignedCount());
		assigner.clear();
		assertEquals(0, assigner.assignedCount());
		assertEquals(before, assigner.tagFor(A));
	}

	@Test
	void nullEmptyAndZeroCapAreHandled() {
		assertEquals("unknown", new DebugNameAssigner(List.of("Alpha")).tagFor(null));
		assertEquals("unknown", new DebugNameAssigner(List.of()).tagFor(null));
		DebugNameAssigner empty = new DebugNameAssigner(List.of());
		assertEquals(DebugFormat.entityTag(A), empty.tagFor(A));
		assertEquals(0, empty.maxAssignments());

		DebugNameAssigner zeroCap = new DebugNameAssigner(List.of("Alpha", "Bravo"), 0);
		assertEquals(DebugFormat.entityTag(A), zeroCap.tagFor(A));
		assertEquals(0, zeroCap.assignedCount());
	}
}
