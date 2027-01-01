package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.mc.goals.SmartMobGoal;
import org.junit.jupiter.api.Test;

class FinalReviewRuntimeDefectRegressionTest {
	private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-000000000b00");
	private static final EntityRef SELF = new EntityRef(SELF_ID, EntityKind.HOSTILE_MOB);
	private static final EntityRef TARGET = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-000000000b01"), EntityKind.PLAYER);

	private MobBrain brain() {
		ResolvedProfile profile = ProtectionPolicy.wild(
				MobProfileRegistry.vanillaDefaults().resolve("minecraft:zombie"));
		return new MobBrain(SELF_ID, SELF, profile);
	}

	@Test
	void packHuntDestinationGateRejectsAbsentDeadSpectatorAndCrossLevelTargets() {
		assertTrue(SmartMobGoal.isPackHuntTargetDestinationValid(true, true, true));
		// Unloaded/absent target, dead/spectator target, or different level all invalidate a
		// cached or computed PACK_HUNT destination regardless of intent.destination.
		assertFalse(SmartMobGoal.isPackHuntTargetDestinationValid(false, false, false));
		assertFalse(SmartMobGoal.isPackHuntTargetDestinationValid(false, true, true));
		assertFalse(SmartMobGoal.isPackHuntTargetDestinationValid(true, false, true));
		assertFalse(SmartMobGoal.isPackHuntTargetDestinationValid(true, true, false));
	}

	@Test
	void heldGracePackHuntSurvivesFinalValidityRejection() {
		MobBrain brain = brain();
		brain.targetRef = TARGET;
		brain.targetSinceTick = 50L;
		brain.targetUnloadedSinceTick = 100L;
		brain.lastTargetPos = new Vec3(4, 64, 0);
		brain.commitDestination(new Vec3(6, 64, 0), IntentKind.PACK_HUNT, TARGET,
				DestinationKind.FLANK, true, new Vec3(2, 0, 0), 100L);

		// The special PACK_HUNT validity gate skips held-grace targets so reconciliation can
		// return HELD instead of rejecting with TARGET_LOST.
		assertTrue(LevelRuntime.isHeldUnloadedGraceTarget(brain, TARGET));
		assertFalse(LevelRuntime.shouldRejectPackHuntFinalTarget(brain, TARGET, false));
		assertEquals(LevelRuntime.FinalIntentTargetResult.HELD,
				LevelRuntime.handleUnloadedFinalIntentTarget(brain, TARGET, 110L));
		assertSame(TARGET, brain.targetRef());
		assertTrue(brain.isTargetUnloadedGraceActive());
		assertNotNull(brain.destinationCommitment());
		assertFalse(LevelRuntime.shouldReleaseDestinationOnIntentExit(brain,
				new Intent(IntentKind.PACK_HUNT, Urgency.TACTICAL, TARGET, null, null, 1.0,
						"wild-pack-hunt"),
				IntentKind.PACK_HUNT));

		// Valid loaded pack targets still pass; non-held invalid targets are still rejected.
		assertFalse(LevelRuntime.shouldRejectPackHuntFinalTarget(brain, TARGET, true));
		MobBrain nonHeld = brain();
		nonHeld.targetRef = TARGET;
		nonHeld.clearTargetUnloadedGrace();
		assertTrue(LevelRuntime.shouldRejectPackHuntFinalTarget(nonHeld, TARGET, false));
		assertEquals(LevelRuntime.FinalIntentTargetResult.REJECTED,
				LevelRuntime.handleUnloadedFinalIntentTarget(nonHeld, TARGET, 110L));
		assertNull(nonHeld.targetRef());
	}
}
