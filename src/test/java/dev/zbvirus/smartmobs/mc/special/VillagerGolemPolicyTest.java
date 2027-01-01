package dev.zbvirus.smartmobs.mc.special;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class VillagerGolemPolicyTest {
	private static final UUID GOLEM_A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
	private static final UUID GOLEM_B = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
	private static final UUID GOLEM_C = UUID.fromString("00000000-0000-0000-0000-0000000000a3");

	@Test
	void nearestGolemSelectsClosestValidWithinRadius() {
		Vec3 self = new Vec3(0, 64, 0);
		List<VillagerGolemPolicy.GolemCandidate> candidates = List.of(
				new VillagerGolemPolicy.GolemCandidate(new EntityRef(GOLEM_A, EntityKind.GOLEM),
						new Vec3(10, 64, 0)),
				new VillagerGolemPolicy.GolemCandidate(new EntityRef(GOLEM_B, EntityKind.GOLEM),
						new Vec3(4, 64, 0)),
				// Wrong entity kind is ignored.
				new VillagerGolemPolicy.GolemCandidate(new EntityRef(GOLEM_C, EntityKind.HOSTILE_MOB),
						new Vec3(1, 64, 0)));
		Optional<VillagerGolemPolicy.GolemCandidate> nearest = VillagerGolemPolicy.nearestGolem(self,
				candidates, 24.0);
		assertTrue(nearest.isPresent());
		assertEquals(GOLEM_B, nearest.get().ref().id());

		// Radius filters out all candidates.
		assertTrue(VillagerGolemPolicy.nearestGolem(self, candidates, 2.0).isEmpty());
	}

	@Test
	void nearestGolemTieBreaksOnEntityId() {
		Vec3 self = new Vec3(0, 64, 0);
		List<VillagerGolemPolicy.GolemCandidate> candidates = List.of(
				new VillagerGolemPolicy.GolemCandidate(new EntityRef(GOLEM_B, EntityKind.GOLEM),
						new Vec3(3, 64, 0)),
				new VillagerGolemPolicy.GolemCandidate(new EntityRef(GOLEM_A, EntityKind.GOLEM),
						new Vec3(-3, 64, 0)));
		assertEquals(GOLEM_A, VillagerGolemPolicy.nearestGolem(self, candidates, 24.0).orElseThrow().ref().id());
	}

	@Test
	void refugeGatingRequiresThreatAndUnprotectedState() {
		assertTrue(VillagerGolemPolicy.canSeekRefuge(true, false, false, false, false, false, false, false));
		assertFalse(VillagerGolemPolicy.canSeekRefuge(false, false, false, false, false, false, false, false));
		assertFalse(VillagerGolemPolicy.canSeekRefuge(true, true, false, false, false, false, false, false));
		assertFalse(VillagerGolemPolicy.canSeekRefuge(true, false, true, false, false, false, false, false));
		assertFalse(VillagerGolemPolicy.canSeekRefuge(true, false, false, true, false, false, false, false));
		assertFalse(VillagerGolemPolicy.canSeekRefuge(true, false, false, false, true, false, false, false));
		assertFalse(VillagerGolemPolicy.canSeekRefuge(true, false, false, false, false, true, false, false));
		assertFalse(VillagerGolemPolicy.canSeekRefuge(true, false, false, false, false, false, true, false));
		assertFalse(VillagerGolemPolicy.canSeekRefuge(true, false, false, false, false, false, false, true));
	}
}
