package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class LeaderClusterPolicyTest {
	private static EntityRef leader(int index) {
		return new EntityRef(new UUID(0L, index), EntityKind.HOSTILE_MOB);
	}

	@Test
	void localClusterOnlyIncludesConnectedLocalLeaders() {
		EntityRef seed = leader(1);
		EntityRef near = leader(2);
		EntityRef distant = leader(3);
		Map<EntityRef, Vec3> leaders = new LinkedHashMap<>();
		leaders.put(seed, new Vec3(0, 64, 0));
		leaders.put(near, new Vec3(30, 64, 0));
		leaders.put(distant, new Vec3(500, 64, 0));
		List<EntityRef> cluster = LeaderClusterPolicy.clusterMembers(seed, leaders);
		assertEquals(List.of(seed, near), cluster);
		assertFalse(cluster.contains(distant));
	}

	@Test
	void tierRadiusExpandsOnlyForItsOwnCluster() {
		EntityRef seed = leader(1);
		EntityRef bridge = leader(2);
		EntityRef edge = leader(3);
		Map<EntityRef, Vec3> leaders = new LinkedHashMap<>();
		leaders.put(seed, new Vec3(0, 64, 0));
		leaders.put(bridge, new Vec3(20, 64, 0));
		// 35 blocks from seed: beyond tier1 32 radius, connected after tier2 40 radius.
		leaders.put(edge, new Vec3(55, 64, 0));
		List<EntityRef> cluster = LeaderClusterPolicy.clusterMembers(seed, leaders);
		// seed-bridge <= 32 gives tier 2 (radius 40); bridge-edge <= 40 links edge.
		assertTrue(cluster.contains(seed));
		assertTrue(cluster.contains(bridge));
		assertTrue(cluster.contains(edge));
		assertEquals(40.0, LeaderClusterPolicy.linkRadius(2), 0.0);
		assertEquals(56.0, LeaderClusterPolicy.linkRadius(5), 0.0);
	}

	@Test
	void missingSeedReturnsSingletonAndUnconnectedLeadersAreExcluded() {
		EntityRef seed = leader(1);
		EntityRef other = leader(2);
		Map<EntityRef, Vec3> leaders = Map.of(other, new Vec3(0, 64, 0));
		assertEquals(List.of(seed), LeaderClusterPolicy.clusterMembers(seed, leaders));

		Map<EntityRef, Vec3> far = new LinkedHashMap<>();
		far.put(seed, new Vec3(0, 64, 0));
		far.put(other, new Vec3(33, 64, 0));
		// 33 > tier1 shared radius 32, so a lone seed does not link across.
		assertEquals(List.of(seed), LeaderClusterPolicy.clusterMembers(seed, far));
	}
}
