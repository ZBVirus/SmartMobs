package dev.zbvirus.smartmobs.mc.projectile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.ProjectileThreat;
import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class ProjectileThreatGeometryTest {
	private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a0");
	private static final UUID OWNER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
	private static final UUID OTHER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c0");

	private static EntityRef ref(UUID id, EntityKind kind) {
		return new EntityRef(id, kind);
	}

	@Test
	void headOnIntersectionComputesImpactAndTicks() {
		Optional<ProjectileThreatGeometry.Impact> impact = ProjectileThreatGeometry.intersect(
				new Vec3(0, 0, 0), new Vec3(1, 0, 0), new Vec3(10, 0, 0), 1.0, 40);
		assertTrue(impact.isPresent());
		assertEquals(9, impact.get().ticksToImpact());
		assertEquals(9.0, impact.get().point().x(), 1.0e-9);
	}

	@Test
	void obliquePathStillIntersectsWithinRadius() {
		Optional<ProjectileThreatGeometry.Impact> impact = ProjectileThreatGeometry.intersect(
				new Vec3(0, 0, 0), new Vec3(1, 0.5, 0), new Vec3(10, 5, 0), 1.5, 40);
		assertTrue(impact.isPresent());
		assertTrue(impact.get().point().distance(new Vec3(10, 5, 0)) <= 1.5 + 1.0e-6);
		assertTrue(impact.get().ticksToImpact() >= 0);
	}

	@Test
	void behindParallelStationaryAndFarProjectilesAreIgnored() {
		// Moving away / behind the target.
		assertFalse(ProjectileThreatGeometry.intersect(new Vec3(0, 0, 0), new Vec3(-1, 0, 0),
				new Vec3(10, 0, 0), 1.0, 40).isPresent());
		// Parallel offset trajectory.
		assertFalse(ProjectileThreatGeometry.intersect(new Vec3(0, 0, 0), new Vec3(1, 0, 0),
				new Vec3(5, 5, 0), 1.0, 40).isPresent());
		// Stationary projectile.
		assertFalse(ProjectileThreatGeometry.intersect(new Vec3(0, 0, 0), new Vec3(0, 0, 0),
				new Vec3(0, 0, 0), 1.0, 40).isPresent());
		// Impact beyond tick horizon.
		assertFalse(ProjectileThreatGeometry.intersect(new Vec3(0, 0, 0), new Vec3(1, 0, 0),
				new Vec3(50, 0, 0), 1.0, 40).isPresent());
	}

	@Test
	void intersectsWithinMatchesIntersectPresence() {
		assertTrue(ProjectileThreatGeometry.intersectsWithin(new Vec3(0, 0, 0), new Vec3(1, 0, 0),
				new Vec3(10, 0, 0), 1.0, 40));
		assertFalse(ProjectileThreatGeometry.intersectsWithin(new Vec3(0, 0, 0), new Vec3(1, 0, 0),
				new Vec3(10, 0, 0), 1.0, 5));
		assertFalse(ProjectileThreatGeometry.intersectsWithin(new Vec3(0, 0, 0), new Vec3(-1, 0, 0),
				new Vec3(10, 10, 0), 1.0, 40));
	}

	@Test
	void startingInsideSphereReturnsZeroTicks() {
		Optional<ProjectileThreatGeometry.Impact> impact = ProjectileThreatGeometry.intersect(
				new Vec3(0, 0, 0), new Vec3(1, 0, 0), new Vec3(0.2, 0, 0), 1.0, 40);
		assertTrue(impact.isPresent());
		assertEquals(0, impact.get().ticksToImpact());
		assertEquals(0.0, impact.get().point().x(), 1.0e-9);
	}

	@Test
	void selectThreatsFiltersOwnersSelfAndNonIntersectingAndCaps() {
		EntityRef ownerRef = ref(OWNER_ID, EntityKind.PLAYER);
		EntityRef otherRef = ref(OTHER_ID, EntityKind.PLAYER);
		UUID projectileA = UUID.fromString("00000000-0000-0000-0000-000000000010");
		UUID projectileB = UUID.fromString("00000000-0000-0000-0000-000000000011");
		UUID projectileC = UUID.fromString("00000000-0000-0000-0000-000000000012");
		UUID projectileD = UUID.fromString("00000000-0000-0000-0000-000000000013");
		List<ProjectileThreatGeometry.Candidate> candidates = List.of(
				new ProjectileThreatGeometry.Candidate(projectileA, ref(projectileA, EntityKind.PROJECTILE),
						OWNER_ID, ownerRef, new Vec3(0, 0, 0), new Vec3(1, 0, 0)),
				// Own projectile: excluded even if owner matches self.
				new ProjectileThreatGeometry.Candidate(projectileB, ref(projectileB, EntityKind.PROJECTILE),
						SELF_ID, ref(SELF_ID, EntityKind.HOSTILE_MOB), new Vec3(0, 0, 0), new Vec3(1, 0, 0)),
				// Non-target owner: excluded.
				new ProjectileThreatGeometry.Candidate(projectileC, ref(projectileC, EntityKind.PROJECTILE),
						OTHER_ID, otherRef, new Vec3(0, 0, 0), new Vec3(1, 0, 0)),
				// Allowed owner but moving away: geometry excludes.
				new ProjectileThreatGeometry.Candidate(projectileD, ref(projectileD, EntityKind.PROJECTILE),
						OWNER_ID, ownerRef, new Vec3(20, 0, 0), new Vec3(1, 0, 0)));

		List<ProjectileThreat> threats = ProjectileThreatGeometry.selectThreats(candidates, SELF_ID,
				Set.of(SELF_ID, OWNER_ID), new Vec3(10, 0, 0), 1.0, 40, 16);
		assertEquals(1, threats.size());
		assertEquals(projectileA, threats.get(0).projectile().id());
		assertEquals(OWNER_ID, threats.get(0).owner().id());

		// Bounded cap + soonest-first ordering.
		List<ProjectileThreatGeometry.Candidate> many = List.of(
				new ProjectileThreatGeometry.Candidate(projectileB, ref(projectileB, EntityKind.PROJECTILE),
						OWNER_ID, ownerRef, new Vec3(0, 0, 0), new Vec3(1, 0, 0)),
				new ProjectileThreatGeometry.Candidate(projectileA, ref(projectileA, EntityKind.PROJECTILE),
						OWNER_ID, ownerRef, new Vec3(5, 0, 0), new Vec3(1, 0, 0)));
		List<ProjectileThreat> bounded = ProjectileThreatGeometry.selectThreats(many, SELF_ID,
				Set.of(OWNER_ID), new Vec3(10, 0, 0), 1.0, 40, 1);
		assertEquals(1, bounded.size());
		assertEquals(projectileA, bounded.get(0).projectile().id());
		assertEquals(4, bounded.get(0).ticksToImpact());
	}
}
