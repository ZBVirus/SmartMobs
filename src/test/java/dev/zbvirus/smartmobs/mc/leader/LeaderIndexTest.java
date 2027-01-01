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

	@Test
	void positionVersionTracksAddRemoveAndActualMovementOnly() {
		LeaderIndex index = new LeaderIndex();
		EntityRef a = ref(1);
		EntityRef b = ref(2);
		long p0 = index.positionVersion();
		assertTrue(index.put(a, new Vec3(0, 64, 0), 0));
		long p1 = index.positionVersion();
		assertTrue(p1 > p0);
		// Rewriting the same position does not bump positionVersion.
		assertFalse(index.put(a, new Vec3(0, 64, 0), 1));
		assertEquals(p1, index.positionVersion());
		// Movement via put/updatePosition bumps positionVersion but not structuralVersion.
		long structural = index.structuralVersion();
		assertFalse(index.put(a, new Vec3(4, 64, 0), 2));
		long p2 = index.positionVersion();
		assertTrue(p2 > p1);
		assertEquals(structural, index.structuralVersion());
		assertTrue(index.updatePosition(a, new Vec3(8, 64, 0), 3));
		assertTrue(index.positionVersion() > p2);
		assertEquals(structural, index.structuralVersion());
		// Adding/removing another leader bumps both versions.
		assertTrue(index.put(b, new Vec3(100, 64, 0), 4));
		assertTrue(index.structuralVersion() > structural);
		long p3 = index.positionVersion();
		assertTrue(index.remove(b));
		assertTrue(index.positionVersion() > p3);
	}

	@Test
	void leaderIndexIsBoundedAtLeaderCap() {
		LeaderIndex index = new LeaderIndex();
		for (int i = 0; i < LeaderIndex.MAX_LEADERS; i++) {
			assertTrue(index.put(ref(i), new Vec3(i, 64, 0), i));
		}
		assertEquals(LeaderIndex.MAX_LEADERS, index.size());
		assertFalse(index.put(ref(9999), new Vec3(0, 64, 0), 1));
		assertFalse(index.contains(ref(9999).id()));
		// Existing leaders can still be updated at cap.
		assertTrue(index.updatePosition(ref(0), new Vec3(1, 64, 0), 2));
	}
}
