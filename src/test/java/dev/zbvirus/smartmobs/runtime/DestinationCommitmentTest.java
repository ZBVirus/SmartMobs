package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DestinationCommitment;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import org.junit.jupiter.api.Test;

class DestinationCommitmentTest {
	private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-0000000000d0");
	private static final EntityRef TARGET = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-0000000000d1"), EntityKind.PLAYER);

	private static MobBrain brain() {
		ResolvedProfile profile = ProtectionPolicy.wild(
				MobProfileRegistry.vanillaDefaults().resolve("minecraft:zombie"));
		EntityRef self = new EntityRef(SELF_ID, EntityKind.HOSTILE_MOB);
		return new MobBrain(SELF_ID, self, profile);
	}

	@Test
	void optimisticPolicyCoversIndividualDestinationIntentsButNotGroupIntents() {
		for (IntentKind kind : new IntentKind[] {
				IntentKind.FLEE, IntentKind.HIDE, IntentKind.RETREAT, IntentKind.SEEK_SHADE,
				IntentKind.SEEK_GOLEM, IntentKind.PROTECT_YOUNG, IntentKind.KITE,
				IntentKind.SEEK_COVER, IntentKind.INVESTIGATE, IntentKind.DODGE }) {
			assertTrue(MobBrain.usesDestinationCommitment(kind), kind.name());
		}
		for (IntentKind kind : new IntentKind[] {
				IntentKind.WAIT_FOR_BACKUP, IntentKind.PACK_HUNT, IntentKind.FLANK,
				IntentKind.DEMOLISH, IntentKind.IDLE, IntentKind.ENGAGE }) {
			assertFalse(MobBrain.usesDestinationCommitment(kind), kind.name());
		}
	}

	@Test
	void staticCommitmentRetainsPointAndRevisionAcrossTargetMotionAndValidation() {
		MobBrain brain = brain();
		Vec3 point = new Vec3(10, 64, 5);
		DestinationCommitment committed = brain.commitDestination(point, IntentKind.FLEE, TARGET,
				DestinationKind.ESCAPE, false, new Vec3(0, 0, 0), 100L);
		assertEquals(1, committed.revision());
		assertEquals(1, brain.destinationRevision());
		assertEquals(point, MobBrain.resolveCommittedPoint(committed, new Vec3(99, 64, 99)));
		assertEquals(100L, brain.destinationValidatedTick());

		// Validation due only on the bounded 20-tick cadence.
		assertFalse(brain.isDestinationValidationDue(119L));
		assertTrue(brain.isDestinationValidationDue(120L));
		brain.markDestinationValidated(120L);
		assertEquals(1, brain.destinationRevision());
		assertEquals(point, brain.destinationCommitment().point());
	}

	@Test
	void targetRelativeCommitmentUsesAnchorOffsetAndNeverRecentersOnMob() {
		MobBrain brain = brain();
		Vec3 anchor = new Vec3(5, 64, 0);
		Vec3 proposed = new Vec3(10, 64, 0);
		Vec3 offset = proposed.subtract(anchor);
		DestinationCommitment committed = brain.commitDestination(proposed, IntentKind.KITE, TARGET,
				DestinationKind.KITE, true, offset, 100L);
		assertTrue(committed.targetRelative());
		assertEquals(new Vec3(5, 0, 0), committed.targetOffset());
		// Anchor moved: desired point follows target + stored offset, revision unchanged.
		assertEquals(new Vec3(12, 64, 0),
				MobBrain.resolveCommittedPoint(committed, new Vec3(7, 64, 0)));
		assertEquals(1, brain.destinationRevision());
	}

	@Test
	void reachSatisfiesButRetainsAndClearIncrementsRevisionOnlyWhenPresent() {
		MobBrain brain = brain();
		brain.commitDestination(new Vec3(2, 64, 2), IntentKind.HIDE, TARGET, DestinationKind.HIDE,
				false, new Vec3(0, 0, 0), 50L);
		assertTrue(brain.markDestinationReached());
		assertFalse(brain.markDestinationReached());
		assertTrue(brain.isDestinationSatisfied());
		assertTrue(brain.destinationCommitment() != null);
		assertEquals(1, brain.destinationRevision());

		DestinationCommitment replacement = brain.commitDestination(new Vec3(3, 64, 3),
				IntentKind.HIDE, TARGET, DestinationKind.HIDE, false, new Vec3(0, 0, 0), 60L);
		assertEquals(2, replacement.revision());
		assertEquals(2, brain.destinationRevision());
		assertFalse(brain.isDestinationSatisfied());
		assertEquals(60L, brain.destinationValidatedTick());

		brain.clearDestination();
		assertNull(brain.destinationCommitment());
		assertEquals(3, brain.destinationRevision());
		brain.clearDestination();
		assertEquals(3, brain.destinationRevision());
	}
}
