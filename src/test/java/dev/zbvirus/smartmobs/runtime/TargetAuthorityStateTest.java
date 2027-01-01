package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DecisionState;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.core.target.TargetSelection;
import dev.zbvirus.smartmobs.core.target.TargetSource;
import org.junit.jupiter.api.Test;

class TargetAuthorityStateTest {
	private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
	private static final UUID TARGET_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");

	private static MobBrain brain() {
		ResolvedProfile profile = ProtectionPolicy.wild(
				MobProfileRegistry.vanillaDefaults().resolve("minecraft:zombie"));
		EntityRef self = new EntityRef(SELF_ID, EntityKind.HOSTILE_MOB);
		return new MobBrain(SELF_ID, self, profile);
	}

	@Test
	void storesTargetSelectionSourceAndTenureBounded() {
		MobBrain brain = brain();
		EntityRef target = new EntityRef(TARGET_ID, EntityKind.PLAYER);
		TargetSelection selection = new TargetSelection(target, new Vec3(3, 64, 4), 28.0, -1L, false,
				false, false, "initial target selection", Optional.of(target), 25.0, 30.0,
				TargetSource.TARGET_SELECTOR);
		brain.targetRef = target;
		brain.targetSinceTick = 50L;
		brain.lastTargetPos = selection.position();
		brain.targetSelection = selection;
		brain.targetSource = selection.source();

		assertEquals(target, brain.targetRef());
		assertEquals(50L, brain.targetSinceTick);
		assertEquals(selection, brain.targetSelection());
		assertEquals(TargetSource.TARGET_SELECTOR, brain.targetSource());
		assertEquals(MobBrain.TARGET_UNLOADED_GRACE_TICKS, 40);
		assertEquals(MobBrain.DESTINATION_VALIDATION_INTERVAL_TICKS, 20);
	}

	@Test
	void clearAndResetAuthorityStateDropSelectionAndChanges() {
		MobBrain brain = brain();
		EntityRef target = new EntityRef(TARGET_ID, EntityKind.PLAYER);
		TargetSelection selection = new TargetSelection(target, new Vec3(3, 64, 4), 28.0, -1L, false,
				false, false, "initial target selection");
		brain.targetRef = target;
		brain.targetSinceTick = 50L;
		brain.lastTargetPos = selection.position();
		brain.targetSelection = selection;
		brain.targetSource = TargetSource.PACK;
		brain.recordChange(new ChangeExplanation(50, ChangeDomain.TARGET, ChangeCause.TARGET_ACQUIRED,
				TriggerSource.TARGET_SELECTOR, "", "PLAYER", "acquired", Optional.empty()));
		brain.recordChange(new ChangeExplanation(51, ChangeDomain.TARGET, ChangeCause.TARGET_SWITCHED,
				TriggerSource.TARGET_SELECTOR, "A", "B", "switched", Optional.empty()));

		brain.clearTargetAuthority(60L);
		assertNull(brain.targetRef());
		assertNull(brain.lastTargetPos());
		assertNull(brain.targetSelection());
		assertEquals(TargetSource.TARGET_SELECTOR, brain.targetSource());
		assertEquals(60L, brain.targetSinceTick);
		assertEquals(2, brain.changeLog().size());

		brain.targetRef = target;
		brain.targetSelection = selection;
		brain.commitDestination(new Vec3(1, 64, 1), dev.zbvirus.smartmobs.core.api.IntentKind.FLEE, target,
				null, false, new Vec3(0, 0, 0), 70L);
		int beforeReset = brain.destinationRevision();
		brain.resetAuthorityState();
		assertNull(brain.targetRef());
		assertNull(brain.targetSelection());
		assertNull(brain.destinationCommitment());
		assertTrue(brain.destinationRevision() > beforeReset);
		assertTrue(brain.changeLog().isEmpty());
		assertFalse(brain.isTargetUnloadedGraceActive());
	}

	@Test
	void evictionOnlyClearsMatchingTargetState() {
		MobBrain brain = brain();
		EntityRef target = new EntityRef(TARGET_ID, EntityKind.PLAYER);
		EntityRef other = new EntityRef(UUID.fromString("00000000-0000-0000-0000-0000000000c2"),
				EntityKind.PLAYER);
		TargetSelection selection = new TargetSelection(other, new Vec3(2, 64, 2), 20.0, -1L, false,
				false, false, "keeping current target");
		brain.targetRef = target;
		brain.targetSelection = selection;
		brain.targetSinceTick = 10L;
		brain.commitDestination(new Vec3(5, 64, 5), dev.zbvirus.smartmobs.core.api.IntentKind.SEEK_COVER,
				other, null, true, new Vec3(1, 0, 1), 20L);

		brain.onTargetEvicted(TARGET_ID, 30L);
		assertNull(brain.targetRef());
		// Destination anchored to a different target stays untouched.
		assertTrue(brain.destinationCommitment() != null);

		brain.targetSelection = selection;
		brain.onTargetEvicted(other.id(), 31L);
		assertNull(brain.targetSelection);
		assertNull(brain.destinationCommitment());
	}

	@Test
	void decisionStateHelperPreservesTransitionTick() {
		DecisionState state = DecisionState.initial();
		assertEquals(0, state.lastTransitionTick());
	}
}
