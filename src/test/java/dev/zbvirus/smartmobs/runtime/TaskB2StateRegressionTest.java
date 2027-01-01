package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import org.junit.jupiter.api.Test;

class TaskB2StateRegressionTest {
	private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-000000000501");
	private static final UUID TARGET_ID = UUID.fromString("00000000-0000-0000-0000-000000000502");
	private static final EntityRef SELF = new EntityRef(SELF_ID, EntityKind.HOSTILE_MOB);

	private MobBrain brain() {
		ResolvedProfile profile = ProtectionPolicy.wild(
				MobProfileRegistry.vanillaDefaults().resolve("minecraft:skeleton"));
		return new MobBrain(SELF_ID, SELF, profile);
	}

	@Test
	void rangedReleaseDwellLivesInBrainAndClearsOnLifecycle() {
		MobBrain brain = brain();
		assertEquals(RangedStandoffPolicyNoTick(), brain.rangedReleaseDwellStartTick());
		assertEquals(100L, brain.updateRangedReleaseDwell(true, 100L));
		brain.setRangedReleaseDwellTargetId(TARGET_ID);
		assertEquals(100L, brain.updateRangedReleaseDwell(true, 129L));
		assertEquals(TARGET_ID, brain.rangedReleaseDwellTargetId());
		// A false tick resets the dwell and requires a new start.
		assertEquals(RangedStandoffPolicyNoTick(), brain.updateRangedReleaseDwell(false, 130L));
		assertEquals(131L, brain.updateRangedReleaseDwell(true, 131L));
		// Lifecycle reset clears dwell state and target identity.
		brain.resetAuthorityState();
		assertEquals(RangedStandoffPolicyNoTick(), brain.rangedReleaseDwellStartTick());
		assertNull(brain.rangedReleaseDwellTargetId());
	}

	@Test
	void obstacleLostTimestampDedupeClearsOnLockAndLifecycle() {
		MobBrain brain = brain();
		assertTrue(brain.markDemolitionObstacleLost(100L));
		assertFalse(brain.markDemolitionObstacleLost(100L));
		assertTrue(brain.markDemolitionObstacleLost(101L));
		brain.clearDemolitionObstacleLost();
		assertTrue(brain.markDemolitionObstacleLost(101L));
		// Lifecycle reset clears transient demolition/ranged state.
		brain.setDemolitionPriming(true);
		brain.resetAuthorityState();
		assertFalse(brain.isDemolitionPriming());
		assertTrue(brain.markDemolitionObstacleLost(200L));
	}

	@Test
	void obstacleLostCauseIsDistinctGatedOnLockAndDedupedPerTick() {
		MobBrain brain = brain();
		// Initial find-empty / lock failure with no prior lock must not emit obstacle-lost.
		CreeperDemolitionDriver.logObstacleLost(brain, 100L, "obstacle no longer found");
		assertTrue(brain.changeLog().snapshot().stream()
				.noneMatch(change -> change.cause() == ChangeCause.CREEPER_OBSTACLE_LOST));

		Vec3 obstacle = new Vec3(10.5, 64.5, 0.5);
		brain.setDemolitionObstacle(obstacle);
		CreeperDemolitionDriver.logObstacleLost(brain, 110L, "obstacle re-ray validation failed");
		assertEquals(ChangeDomain.CREEPER, brain.changeLog().latest().orElseThrow().domain());
		assertEquals(ChangeCause.CREEPER_OBSTACLE_LOST, brain.changeLog().latest().orElseThrow().cause());
		int afterFirst = brain.changeLog().size();

		// Guard and goal losing the obstacle in the same tick emit only one loss cause.
		CreeperDemolitionDriver.logObstacleLost(brain, 110L, "duplicate same-tick loss");
		assertEquals(afterFirst, brain.changeLog().size());

		// Defusing after the loss logs the distinct defused cause only when priming was cancelled.
		brain.setDemolitionObstacle(obstacle);
		brain.setDemolitionPriming(true);
		CreeperDemolitionDriver.defusePriming(null, brain, 111L, false, "obstacle lost");
		assertEquals(ChangeCause.CREEPER_DEFUSED, brain.changeLog().latest().orElseThrow().cause());
		int afterDefuse = brain.changeLog().size();
		CreeperDemolitionDriver.defusePriming(null, brain, 112L, false, "obstacle lost");
		assertEquals(afterDefuse, brain.changeLog().size());
	}

	private static long RangedStandoffPolicyNoTick() {
		return dev.zbvirus.smartmobs.mc.combat.RangedStandoffPolicy.NO_TICK;
	}
}
