package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.mc.combat.RangedCombatSafety;
import dev.zbvirus.smartmobs.mc.combat.RangedPositionGoal;
import org.junit.jupiter.api.Test;

class FinalCorrectionMechanicRegressionTest {
	private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-0000000008a0");
	private static final EntityRef SELF = new EntityRef(SELF_ID, EntityKind.HOSTILE_MOB);

	private MobBrain brain() {
		ResolvedProfile profile = ProtectionPolicy.wild(
				MobProfileRegistry.vanillaDefaults().resolve("minecraft:skeleton"));
		return new MobBrain(SELF_ID, SELF, profile);
	}

	@Test
	void sharedLiveTargetPredicateRejectsSpectatorsAndDeadOrRemovedEntities() {
		assertTrue(RangedCombatSafety.isLiveTargetEntity(true, false, false));
		assertFalse(RangedCombatSafety.isLiveTargetEntity(false, false, false));
		assertFalse(RangedCombatSafety.isLiveTargetEntity(true, true, false));
		assertFalse(RangedCombatSafety.isLiveTargetEntity(true, false, true));
	}

	@Test
	void rangedAbortEndEventIsRecordedExactlyOnce() {
		MobBrain brain = brain();
		boolean active = RangedPositionGoal.recordReleaseEndOnce(brain, 100L, true, "target lost");
		assertFalse(active);
		assertEquals(1, brain.changeLog().snapshot().stream().count());
		assertEquals(ChangeDomain.RANGED, brain.changeLog().latest().orElseThrow().domain());
		assertEquals(ChangeCause.RANGED_REPOSITION_RELEASED,
				brain.changeLog().latest().orElseThrow().cause());

		// A duplicate release for an already-ended episode is ignored.
		boolean after = RangedPositionGoal.recordReleaseEndOnce(brain, 101L, active, "duplicate");
		assertFalse(after);
		assertEquals(1, brain.changeLog().snapshot().stream()
				.filter(change -> change.domain() == ChangeDomain.RANGED)
				.count());
	}
}
