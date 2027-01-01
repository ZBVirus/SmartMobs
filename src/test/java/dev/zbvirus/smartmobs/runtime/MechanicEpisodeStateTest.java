package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.mc.special.CreeperDemolitionDriver;
import dev.zbvirus.smartmobs.mc.special.CreeperDemolitionState;
import org.junit.jupiter.api.Test;

class MechanicEpisodeStateTest {
	private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-0000000001a0");
	private static final EntityRef SELF = new EntityRef(SELF_ID, EntityKind.HOSTILE_MOB);
	private static final EntityRef OWNER = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-0000000001a1"), EntityKind.PLAYER);
	private static final EntityRef OTHER_OWNER = new EntityRef(
			UUID.fromString("00000000-0000-0000-0000-0000000001a2"), EntityKind.PLAYER);

	private MobBrain brain() {
		ResolvedProfile profile = ProtectionPolicy.wild(
				MobProfileRegistry.vanillaDefaults().resolve("minecraft:creeper"));
		return new MobBrain(SELF_ID, SELF, profile);
	}

	@Test
	void dodgeEpisodeTracksSideOwnerStartAndLastThreatWithoutClearingSideOnEnd() {
		MobBrain brain = brain();
		brain.beginDodgeEpisode(1, OWNER, 100L);
		assertTrue(brain.hasDodgeEpisode());
		assertEquals(1, brain.dodgeSide());
		assertEquals(OWNER, brain.dodgeOwner());
		assertEquals(100L, brain.dodgeStartTick());
		assertEquals(100L, brain.dodgeLastThreatTick());

		Vec3 pos = new Vec3(3, 64, 0);
		Vec3 vel = new Vec3(-1, 0, 0);
		brain.recordDodgeThreat(OWNER, pos, vel, 108L);
		assertEquals(108L, brain.dodgeLastThreatTick());
		assertEquals(OWNER, brain.dodgeThreatOwner());
		assertEquals(pos, brain.dodgeThreatPosition());
		assertEquals(vel, brain.dodgeThreatVelocity());

		brain.updateDodgeSide(-1, OTHER_OWNER);
		assertEquals(-1, brain.dodgeSide());
		assertEquals(OTHER_OWNER, brain.dodgeOwner());

		brain.endDodgeEpisode();
		assertFalse(brain.hasDodgeEpisode());
		assertNull(brain.dodgeOwner());
		assertEquals(CreeperDemolitionState.NO_TICK, brain.dodgeStartTick());
		// Side intentionally persists across goal stop/end.
		assertEquals(-1, brain.dodgeSide());

		brain.clearMechanicEpisodeState();
		assertEquals(0, brain.dodgeSide());
		assertNull(brain.dodgeThreatOwner());
	}

	@Test
	void creeperDwellAndEpisodeStateAreTimestampedAndClearable() {
		MobBrain brain = brain();
		brain.setDemolitionObstacle(new Vec3(1, 64, 0));
		brain.setDemolitionApproach(new Vec3(0, 64, 0));
		brain.setDemolitionIntentTarget(OWNER);
		brain.setDemolitionDirectiveDestination(new Vec3(2, 64, 2));
		brain.setDemolitionPriming(true);
		brain.setDemolitionSafe(true);

		long primeStart = brain.updateDemolitionPrimeDwell(true, 100L);
		assertEquals(100L, primeStart);
		assertEquals(100L, brain.updateDemolitionPrimeDwell(true, 100L));
		assertEquals(100L, brain.updateDemolitionPrimeDwell(true, 109L));
		assertEquals(CreeperDemolitionState.NO_TICK, brain.updateDemolitionPrimeDwell(false, 110L));

		long releaseStart = brain.updateDemolitionReleaseDwell(true, 120L);
		assertEquals(120L, releaseStart);
		assertEquals(120L, brain.updateDemolitionReleaseDwell(true, 120L));
		assertEquals(CreeperDemolitionState.NO_TICK, brain.updateDemolitionReleaseDwell(false, 121L));

		brain.markDemolitionVerified(130L);
		assertEquals(130L, brain.demolitionLastVerifyTick());

		brain.clearDemolitionEpisode(true);
		assertFalse(brain.isDemolitionPriming());
		assertFalse(brain.isDemolitionSafe());
		assertEquals(130L, brain.demolitionLastVerifyTick());
		// keepObstacle preserves obstacle/approach, verify cadence, and target/directive anchor.
		assertNotNull(brain.demolitionObstacle());
		assertNotNull(brain.demolitionApproach());
		assertEquals(OWNER, brain.demolitionIntentTarget());
		assertEquals(new Vec3(2, 64, 2), brain.demolitionDirectiveDestination());
		assertEquals(CreeperDemolitionState.NO_TICK, brain.demolitionPrimeDwellStartTick());
		assertEquals(CreeperDemolitionState.NO_TICK, brain.demolitionReleaseDwellStartTick());

		brain.clearDemolitionEpisode(false);
		assertNull(brain.demolitionObstacle());
		assertNull(brain.demolitionApproach());
		assertNull(brain.demolitionIntentTarget());
		assertNull(brain.demolitionDirectiveDestination());
	}

	@Test
	void creeperExplanationsRecordOnlyTransitionsAndDefuseLogsOnce() {
		MobBrain brain = brain();
		CreeperDemolitionDriver.logObstacleLocked(brain, 100L, new Vec3(1, 64, 1), "obstacle locked");
		CreeperDemolitionDriver.logPrimeDwell(brain, 101L, "prime dwell started");
		CreeperDemolitionDriver.logPrimingStarted(brain, 111L, "swell started");
		assertEquals(ChangeDomain.CREEPER, brain.changeLog().latest().orElseThrow().domain());
		assertEquals(ChangeCause.CREEPER_PRIMING, brain.changeLog().latest().orElseThrow().cause());
		assertTrue(brain.changeLog().snapshot().stream()
				.anyMatch(change -> change.cause() == ChangeCause.CREEPER_OBSTACLE_LOCKED));

		// With no prior obstacle lock, obstacle loss is not recorded; defuse is recorded once
		// and a second defuse call is a no-op.
		CreeperDemolitionDriver.logObstacleLost(brain, 120L, "obstacle re-ray validation failed");
		brain.setDemolitionPriming(true);
		CreeperDemolitionDriver.defusePriming(null, brain, 121L, false, "obstacle lost");
		int sizeAfterDefuse = brain.changeLog().size();
		assertFalse(brain.isDemolitionPriming());
		assertEquals(ChangeCause.CREEPER_DEFUSED, brain.changeLog().latest().orElseThrow().cause());
		CreeperDemolitionDriver.defusePriming(null, brain, 122L, false, "obstacle lost");
		assertEquals(sizeAfterDefuse, brain.changeLog().size());
	}

	@Test
	void clearingAuthorityStateClearsMechanicEpisodes() {
		MobBrain brain = brain();
		brain.beginDodgeEpisode(1, OWNER, 10L);
		brain.setDemolitionPriming(true);
		brain.setDemolitionObstacle(new Vec3(1, 64, 1));
		brain.setDemolitionApproach(new Vec3(0, 64, 0));
		brain.resetAuthorityState();
		assertFalse(brain.hasDodgeEpisode());
		assertEquals(0, brain.dodgeSide());
		assertFalse(brain.isDemolitionPriming());
		assertNull(brain.demolitionObstacle());
		assertNull(brain.demolitionApproach());
		assertTrue(brain.changeLog().isEmpty());
	}
}
