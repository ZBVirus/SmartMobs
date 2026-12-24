package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.UUID;

import dev.zbvirus.smartmobs.core.alert.Alert;
import dev.zbvirus.smartmobs.core.alert.AlertKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import org.junit.jupiter.api.Test;

class MobBrainTest {
	private static EntityRef ref(String seed, EntityKind kind) {
		return new EntityRef(UUID.nameUUIDFromBytes(seed.getBytes()), kind);
	}

	@Test
	void queuedRelayRetainsIncomingAlertAndQueueIsBounded() {
		ResolvedProfile profile = ProtectionPolicy.wild(
				MobProfileRegistry.vanillaDefaults().resolve("minecraft:zombie"));
		EntityRef self = ref("self", EntityKind.HOSTILE_MOB);
		MobBrain brain = new MobBrain(self.id(), self, profile);

		EntityRef target = ref("player", EntityKind.PLAYER);
		Alert incoming = new Alert(AlertKind.ATTACKED, ref("origin", EntityKind.HOSTILE_MOB), self, target,
				new Vec3(1, 64, 1), "minecraft:overworld", 100, 1);
		brain.enqueueRelay(incoming);

		MobBrain.PendingAlert pending = brain.pendingAlerts().peekFirst();
		assertSame(incoming, pending.incoming());
		assertEquals(AlertKind.ATTACKED, pending.kind());
		assertEquals(target, pending.target());
		assertEquals(new Vec3(1, 64, 1), pending.position());
		assertEquals(100, pending.createdAtTick());

		brain.enqueueAlert(AlertKind.SIGHTING, target, new Vec3(0, 64, 0), 110);
		MobBrain.PendingAlert local = brain.pendingAlerts().peekLast();
		assertNull(local.incoming());
		assertEquals(AlertKind.SIGHTING, local.kind());

		for (int i = 0; i < MobBrain.MAX_PENDING_ALERTS + 3; i++) {
			brain.enqueueRelay(incoming);
		}
		assertEquals(MobBrain.MAX_PENDING_ALERTS, brain.pendingAlerts().size());
	}
}
