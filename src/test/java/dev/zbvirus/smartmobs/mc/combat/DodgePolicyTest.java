package dev.zbvirus.smartmobs.mc.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class DodgePolicyTest {
	private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000123");

	@Test
	void sideChoiceIsDeterministicFromVelocityAndRelativeGeometry() {
		Vec3 self = new Vec3(0, 64, 5);
		Vec3 threat = new Vec3(0, 64, 0);
		Vec3 velocityRight = new Vec3(1, 0, 0);
		Vec3 velocityLeft = new Vec3(-1, 0, 0);
		int right = DodgePolicy.chooseSide(self, threat, velocityRight, ID);
		int left = DodgePolicy.chooseSide(self, threat, velocityLeft, ID);
		assertEquals(right, DodgePolicy.chooseSide(self, threat, velocityRight, ID));
		assertTrue(right == 1 || right == -1);
		assertEquals(-right, left);

		// Degenerate geometry falls back deterministically to the UUID hash.
		int fallbackA = DodgePolicy.chooseSide(self, threat, new Vec3(0, 0, 0), ID);
		int fallbackB = DodgePolicy.chooseSide(self, threat, new Vec3(0, 0, 0), ID);
		assertEquals(fallbackA, fallbackB);
		assertTrue(fallbackA == 1 || fallbackA == -1);
	}

	@Test
	void releaseGraceExpiresAtTenTicks() {
		long lastThreat = 100L;
		assertTrue(DodgePolicy.threatActive(lastThreat, 100L, 10));
		assertTrue(DodgePolicy.threatActive(lastThreat, 109L, 10));
		assertFalse(DodgePolicy.threatActive(lastThreat, 110L, 10));
		assertFalse(DodgePolicy.releaseExpired(lastThreat, 109L, 10));
		assertTrue(DodgePolicy.releaseExpired(lastThreat, 110L, 10));
		assertTrue(DodgePolicy.releaseExpired(DodgePolicy.NO_TICK, 110L, 10));
	}

	@Test
	void sidePointIsPerpendicularAndUsabilityUsesSafePredicate() {
		Vec3 self = new Vec3(0, 64, 0);
		Vec3 threat = new Vec3(0, 64, 10);
		Vec3 leftSide = DodgePolicy.sidePoint(self, threat, 1, 1.5);
		Vec3 rightSide = DodgePolicy.sidePoint(self, threat, -1, 1.5);
		assertEquals(-1.5, leftSide.x(), 1e-9);
		assertEquals(0.0, leftSide.z(), 1e-9);
		assertEquals(1.5, rightSide.x(), 1e-9);
		assertTrue(DodgePolicy.isSideUsable(self, threat, 1, 1.5, p -> p.x() < 0.0));
		assertFalse(DodgePolicy.isSideUsable(self, threat, 1, 1.5, p -> p.x() > 0.0));
	}
}
