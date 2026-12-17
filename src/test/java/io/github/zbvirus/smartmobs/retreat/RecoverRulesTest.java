package io.github.zbvirus.smartmobs.retreat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * The pure recovery rules of MECHANICS.md section 4.5: when a finished retreat enters
 * recovery, the health and level gates, the end conditions including a new hit, the
 * cooldown hand-off and option validation. No Minecraft class is involved.
 */
class RecoverRulesTest {
	private static final List<String> SKIPPED = List.of("minecraft:wither", "minecraft:warden");
	private static final RetreatTuning RETREAT = new RetreatTuning(true, true, 0.35, 50, 220, 140, List.of(3, 4), 14, 1.3,
			28, SKIPPED);
	private static final RecoverTuning RECOVER = new RecoverTuning(true, 0.6, 200, 16, 1.0, List.of(4));
	private static final UUID THREAT = UUID.fromString("00000000-0000-0000-0000-000000000040");

	@Test
	void recoveryStartsOnlyFromARetreatThatEndedByItsDuration() {
		assertTrue(RecoverRules.canStart(RECOVER, RETREAT, RetreatEnd.DURATION, "minecraft:zombie", 0.3, 4));
		assertFalse(RecoverRules.canStart(RECOVER, RETREAT, RetreatEnd.NONE, "minecraft:zombie", 0.3, 4));
		assertFalse(RecoverRules.canStart(RECOVER, RETREAT, RetreatEnd.OFF, "minecraft:zombie", 0.3, 4));
		assertFalse(RecoverRules.canStart(RECOVER, RETREAT, RetreatEnd.MOB_GONE, "minecraft:zombie", 0.3, 4));
		assertFalse(RecoverRules.canStart(RECOVER, RETREAT, RetreatEnd.THREAT_GONE, "minecraft:zombie", 0.3, 4));
		assertFalse(RecoverRules.canStart(RECOVER, RETREAT, RetreatEnd.TOO_FAR, "minecraft:zombie", 0.3, 4));
	}

	@Test
	void theHealthMustBeStrictlyBelowTheRecoverFraction() {
		assertTrue(RecoverRules.canStart(RECOVER, RETREAT, RetreatEnd.DURATION, "minecraft:zombie", 0.59, 4));
		assertFalse(RecoverRules.canStart(RECOVER, RETREAT, RetreatEnd.DURATION, "minecraft:zombie", 0.6, 4),
				"the health fraction must be strictly below the threshold");
		assertFalse(RecoverRules.canStart(RECOVER, RETREAT, RetreatEnd.DURATION, "minecraft:zombie", 0.61, 4));
	}

	@Test
	void recoveryRunsOnlyAtTheRecoverLevelsAndNeverBelow() {
		assertTrue(RecoverRules.canStart(RECOVER, RETREAT, RetreatEnd.DURATION, "minecraft:zombie", 0.3, 4));
		assertFalse(RecoverRules.canStart(RECOVER, RETREAT, RetreatEnd.DURATION, "minecraft:zombie", 0.3, 3),
				"level 3 does not recover with the default recoverLevels [4]");
		assertFalse(RecoverRules.canStart(RECOVER, RETREAT, RetreatEnd.DURATION, "minecraft:zombie", 0.3, 2));
		assertFalse(RecoverRules.canStart(RECOVER, RETREAT, RetreatEnd.DURATION, "minecraft:zombie", 0.3, 1));

		RecoverTuning lower = new RecoverTuning(true, 0.6, 200, 16, 1.0, List.of(3));
		assertTrue(RecoverRules.canStart(lower, RETREAT, RetreatEnd.DURATION, "minecraft:zombie", 0.3, 3));
		assertFalse(RecoverRules.canStart(lower, RETREAT, RetreatEnd.DURATION, "minecraft:zombie", 0.3, 2));
	}

	@Test
	void switchedOffOrSkippedTypesNeverRecover() {
		RecoverTuning off = new RecoverTuning(false, 0.6, 200, 16, 1.0, List.of(4));
		RetreatTuning retreatOff = new RetreatTuning(false, true, 0.35, 50, 220, 140, List.of(3, 4), 14, 1.3, 28,
				SKIPPED);

		assertFalse(RecoverRules.canStart(off, RETREAT, RetreatEnd.DURATION, "minecraft:zombie", 0.3, 4));
		assertFalse(RecoverRules.canStart(RECOVER, retreatOff, RetreatEnd.DURATION, "minecraft:zombie", 0.3, 4));
		assertFalse(RecoverRules.canStart(RECOVER, RETREAT, RetreatEnd.DURATION, "minecraft:wither", 0.3, 4));
		assertTrue(RecoverRules.canStart(RECOVER, RETREAT, RetreatEnd.DURATION, "minecraft:zombie", 0.3, 4));
	}

	@Test
	void recoveryEndsByDurationSafeDistanceThreatGoneOrSwitchedOff() {
		long end = 400;
		assertEquals(RecoverEnd.NONE,
				RecoverRules.endReason(RECOVER, RETREAT, end, 399, true, true, 16));
		assertEquals(RecoverEnd.DURATION,
				RecoverRules.endReason(RECOVER, RETREAT, end, 400, true, true, 5), "at the end time");
		assertEquals(RecoverEnd.SAFE_DISTANCE,
				RecoverRules.endReason(RECOVER, RETREAT, end, 100, true, true, 16.1), "farther than safe distance");
		assertEquals(RecoverEnd.NONE,
				RecoverRules.endReason(RECOVER, RETREAT, end, 100, true, true, 16), "at the safe distance");
		assertEquals(RecoverEnd.THREAT_GONE,
				RecoverRules.endReason(RECOVER, RETREAT, end, 100, true, false, 5));
		assertEquals(RecoverEnd.MOB_GONE,
				RecoverRules.endReason(RECOVER, RETREAT, end, 100, false, true, 5));

		RecoverTuning off = new RecoverTuning(false, 0.6, 200, 16, 1.0, List.of(4));
		RetreatTuning retreatOff = new RetreatTuning(false, true, 0.35, 50, 220, 140, List.of(3, 4), 14, 1.3, 28,
				SKIPPED);
		assertEquals(RecoverEnd.OFF, RecoverRules.endReason(off, RETREAT, end, 100, true, true, 5));
		assertEquals(RecoverEnd.OFF, RecoverRules.endReason(RECOVER, retreatOff, end, 100, true, true, 5));
	}

	@Test
	void aNewHitFromALivingAttackerEndsRecoveryAndEnvironmentalDamageDoesNot() {
		assertEquals(RecoverEnd.HIT, RecoverRules.hitEnd(RECOVER, true));
		assertEquals(RecoverEnd.NONE, RecoverRules.hitEnd(RECOVER, false));

		RecoverTuning off = new RecoverTuning(false, 0.6, 200, 16, 1.0, List.of(4));
		assertEquals(RecoverEnd.OFF, RecoverRules.hitEnd(off, true));
	}

	@Test
	void theRetreatCooldownIsHandedOffWhenRecoveryEndsAtTheKeptLevel() {
		RecoverState state = new RecoverState(THREAT, 4, 350);
		assertEquals(400 + 140, RecoverRules.nextRetreatStart(state, 400, RETREAT),
				"level 4 uses the shorter retreat cooldown");
		assertEquals(400 + 220, RecoverRules.nextRetreatStart(new RecoverState(THREAT, 3, 350), 400, RETREAT),
				"the level kept from the retreat start decides the cooldown");

		RetreatTuning moved = new RetreatTuning(true, true, 0.35, 50, 300, 100, List.of(2, 4), 14, 1.3, 28, SKIPPED);
		assertEquals(250 + 300, RecoverRules.nextRetreatStart(new RecoverState(THREAT, 3, 200), 250, moved));
	}

	@Test
	void theRetreatEndReasonSeparatesDurationFromTheOtherEnds() {
		assertEquals(RetreatEnd.NONE, RetreatRules.endReason(RETREAT, 150, 149, true, true, 5));
		assertEquals(RetreatEnd.DURATION, RetreatRules.endReason(RETREAT, 150, 150, true, true, 5));
		assertEquals(RetreatEnd.TOO_FAR, RetreatRules.endReason(RETREAT, 150, 100, true, true, 28.1));
		assertEquals(RetreatEnd.TOO_FAR, RetreatRules.endReason(RETREAT, 150, 150, true, true, 28.1),
				"a threat already too far reports TOO_FAR, not DURATION, so no recovery starts");
		assertEquals(RetreatEnd.THREAT_GONE, RetreatRules.endReason(RETREAT, 150, 150, true, false, 5));
		assertEquals(RetreatEnd.MOB_GONE, RetreatRules.endReason(RETREAT, 150, 150, false, true, 5));
		assertEquals(RetreatEnd.OFF, RetreatRules.endReason(
				new RetreatTuning(false, true, 0.35, 50, 220, 140, List.of(3, 4), 14, 1.3, 28, SKIPPED), 150, 100,
				true, true, 5));
		assertTrue(RetreatRules.ends(RETREAT, 150, 150, true, true, 5));
	}

	@Test
	void recoverOptionsAreValidated() {
		assertThrows(IllegalArgumentException.class, () -> new RecoverTuning(true, 0.6, 200, 16, 1.0, List.of()));
		assertThrows(IllegalArgumentException.class, () -> new RecoverTuning(true, 0.6, 200, 16, 1.0, List.of(0)));
		assertThrows(IllegalArgumentException.class, () -> new RecoverTuning(true, 0.6, 200, 16, 1.0, List.of(5)));
		assertThrows(IllegalArgumentException.class,
				() -> new RecoverTuning(true, 0.6, 200, 16, 1.0, List.of(4, 4)));
		assertThrows(IllegalArgumentException.class,
				() -> new RecoverTuning(true, 0.6, 200, 16, 1.0, List.of(4, 3)));
		assertThrows(IllegalArgumentException.class, () -> new RecoverTuning(true, 0.0, 200, 16, 1.0, List.of(4)));
		assertThrows(IllegalArgumentException.class, () -> new RecoverTuning(true, 1.1, 200, 16, 1.0, List.of(4)));
		assertThrows(IllegalArgumentException.class, () -> new RecoverTuning(true, 0.6, 0, 16, 1.0, List.of(4)));
		assertThrows(IllegalArgumentException.class, () -> new RecoverTuning(true, 0.6, 200, 0, 1.0, List.of(4)));
		assertThrows(IllegalArgumentException.class, () -> new RecoverTuning(true, 0.6, 200, 16, 0.0, List.of(4)));

		RecoverTuning valid = new RecoverTuning(true, 1.0, 1, 1, 0.5, List.of(1, 4));
		assertEquals(1, valid.baseLevel());
	}
}
