package dev.zbvirus.smartmobs.mc.leader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class LeaderIndexTest {
	private static EntityRef ref(int i) {
		return new EntityRef(new UUID(0L, i), EntityKind.HOSTILE_MOB);
	}

	@Test
	void nearQueryIsLocalAndUpdatesOnPositionChange() {
		LeaderIndex index = new LeaderIndex();
		EntityRef a = ref(1);
		EntityRef b = ref(2);
		assertTrue(index.put(a, new Vec3(0, 64, 0), 0));
		assertTrue(index.put(b, new Vec3(200, 64, 0), 0));
		assertEquals(1, index.near(new Vec3(0, 64, 0), 56).size());

		// Moving a leader updates its spatial bucket.
		index.updatePosition(a, new Vec3(100, 64, 0), 10);
		List<LeaderIndex.Entry> near = index.near(new Vec3(100, 64, 0), 10);
		assertEquals(1, near.size());
		assertEquals(a, near.get(0).leader());
		assertTrue(index.near(new Vec3(0, 64, 0), 10).isEmpty());
	}

	@Test
	void structuralVersionChangesOnlyOnAddOrRemove() {
		LeaderIndex index = new LeaderIndex();
		EntityRef a = ref(1);
		long v0 = index.structuralVersion();
		assertTrue(index.put(a, new Vec3(0, 64, 0), 0));
		long v1 = index.structuralVersion();
		assertTrue(v1 > v0);
		assertFalse(index.put(a, new Vec3(1, 64, 0), 1));
		assertEquals(v1, index.structuralVersion());
		index.updatePosition(a, new Vec3(2, 64, 0), 2);
		assertEquals(v1, index.structuralVersion());
		assertTrue(index.remove(a));
		assertFalse(index.remove(a));
		assertTrue(index.structuralVersion() > v1);
	}
}
