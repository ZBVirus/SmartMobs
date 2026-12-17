package io.github.zbvirus.smartmobs.dodge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The pure dodging rules: level gate and per-level values, roll outcome and cooldown, side
 * choice and unsafe fallback, end conditions and option validation. No Minecraft class is
 * involved.
 */
class DodgeRulesTest {
	private static final DodgeTuning TUNING = new DodgeTuning(true, 0.35, 0.5, 3, 4, 2.5, 1.3, 5, 40,
			List.of(2, 3), 5, 16, 32, 8, List.of("minecraft:wither", "minecraft:warden"));
	private static final String ZOMBIE = "minecraft:zombie";

	@Test
	void levelOneNeverDodgesAndTheSecondStepUsesTheHighValues() {
		assertFalse(DodgeRules.canAttempt(TUNING, 1, ZOMBIE, 0, 0, false, false, false, false, false, false, false,
				false, false, false), "level 1 never dodges");
		assertTrue(DodgeRules.canAttempt(TUNING, 2, ZOMBIE, 0, 0, false, false, false, false, false, false, false,
				false, false, false));
		assertTrue(DodgeRules.canAttempt(TUNING, 3, ZOMBIE, 0, 0, false, false, false, false, false, false, false,
				false, false, false));
		assertEquals(0.35, TUNING.chanceFor(2));
		assertEquals(0.5, TUNING.chanceFor(3));
		assertEquals(0.5, TUNING.chanceFor(4));
		assertEquals(3, TUNING.radiusFor(2));
		assertEquals(4, TUNING.radiusFor(3));

		DodgeTuning lowered = new DodgeTuning(true, 0.35, 0.5, 3, 4, 2.5, 1.3, 5, 40, List.of(1, 3), 5, 16, 32, 8,
				List.of());
		assertFalse(DodgeRules.canAttempt(lowered, 1, ZOMBIE, 0, 0, false, false, false, false, false, false, false,
				false, false, false), "level 1 stays off even when the configured base step is lowered");

		DodgeTuning custom = new DodgeTuning(true, 0.35, 0.5, 3, 4, 2.5, 1.3, 5, 40, List.of(2, 4), 5, 16, 32, 8,
				List.of());
		assertEquals(0.35, custom.chanceFor(3), "level 3 is below the second step of [2, 4]");
		assertEquals(3, custom.radiusFor(3));
		assertEquals(0.5, custom.chanceFor(4));
		assertEquals(4, custom.radiusFor(4));

		DodgeTuning off = new DodgeTuning(false, 0.35, 0.5, 3, 4, 2.5, 1.3, 5, 40, List.of(2, 3), 5, 16, 32, 8,
				List.of());
		assertFalse(DodgeRules.canAttempt(off, 4, ZOMBIE, 0, 0, false, false, false, false, false, false, false, false,
				false, false));
		assertFalse(DodgeRules.canAttempt(TUNING, 2, "minecraft:wither", 0, 0, false, false, false, false, false, false,
				false, false, false, false), "skipped types never dodge");
	}

	@Test
	void theRollSucceedsStrictlyBelowTheChanceAndCertainOrNeverAtTheEnds() {
		assertTrue(DodgeRules.rollSucceeds(0.34, 0.35));
		assertFalse(DodgeRules.rollSucceeds(0.35, 0.35));
		assertFalse(DodgeRules.rollSucceeds(0.5, 0.35));
		assertTrue(DodgeRules.rollSucceeds(0.0, 0.35));
		assertFalse(DodgeRules.rollSucceeds(0.0, 0.0));
		assertTrue(DodgeRules.rollSucceeds(0.999, 1.0));
		assertTrue(DodgeRules.rollSucceeds(1.0, 1.0));
		assertThrows(IllegalArgumentException.class, () -> DodgeRules.rollSucceeds(1.1, 0.5));
		assertThrows(IllegalArgumentException.class, () -> DodgeRules.rollSucceeds(-0.1, 0.5));
		assertThrows(IllegalArgumentException.class, () -> DodgeRules.rollSucceeds(0.5, 1.1));
	}

	@Test
	void theCooldownBlocksUntilItsEndAndRestartsFromTheDodgeStart() {
		assertTrue(DodgeRules.onCooldown(100, 140));
		assertFalse(DodgeRules.onCooldown(140, 140));
		assertFalse(DodgeRules.onCooldown(141, 140));
		assertEquals(140, DodgeRules.cooldownAfter(TUNING, 100));
		DodgeTuning noCooldown = new DodgeTuning(true, 0.35, 0.5, 3, 4, 2.5, 1.3, 5, 0, List.of(2, 3), 5, 16, 32, 8,
				List.of());
		assertEquals(100, DodgeRules.cooldownAfter(noCooldown, 100));
		assertTrue(DodgeRules.canAttempt(TUNING, 2, ZOMBIE, 100, 140, false, false, false, false, false, false, false,
				false, false, false) == false, "on cooldown");
		assertTrue(DodgeRules.canAttempt(TUNING, 2, ZOMBIE, 140, 140, false, false, false, false, false, false, false,
				false, false, false), "cooldown ended at its time");
	}

	@Test
	void otherBehavioursAndBusyVanillaGoalsBlockTheAttempt() {
		assertFalse(DodgeRules.canAttempt(TUNING, 2, ZOMBIE, 0, 0, true, false, false, false, false, false, false, false,
				false, false), "retreating");
		assertFalse(DodgeRules.canAttempt(TUNING, 2, ZOMBIE, 0, 0, false, true, false, false, false, false, false, false,
				false, false), "recovering");
		assertFalse(DodgeRules.canAttempt(TUNING, 2, ZOMBIE, 0, 0, false, false, true, false, false, false, false, false,
				false, false), "searching");
		assertFalse(DodgeRules.canAttempt(TUNING, 2, ZOMBIE, 0, 0, false, false, false, true, false, false, false, false,
				false, false), "patrolling");
		assertFalse(DodgeRules.canAttempt(TUNING, 2, ZOMBIE, 0, 0, false, false, false, false, true, false, false, false,
				false, false), "backing off");
		assertFalse(DodgeRules.canAttempt(TUNING, 2, ZOMBIE, 0, 0, false, false, false, false, false, true, false, false,
				false, false), "hesitating");
		assertFalse(DodgeRules.canAttempt(TUNING, 2, ZOMBIE, 0, 0, false, false, false, false, false, false, true, false,
				false, false), "kiting");
		assertFalse(DodgeRules.canAttempt(TUNING, 2, ZOMBIE, 0, 0, false, false, false, false, false, false, false, true,
				false, false), "sheltering from the sun");
		assertFalse(DodgeRules.canAttempt(TUNING, 2, ZOMBIE, 0, 0, false, false, false, false, false, false, false, false,
				true, false), "giving-up cooldown");
		assertFalse(DodgeRules.canAttempt(TUNING, 2, ZOMBIE, 0, 0, false, false, false, false, false, false, false, false,
				false, true), "vanilla attack or panic goal busy");
	}

	@Test
	void theSideIsPerpendicularToTheHorizontalDirectionAndDangerousSidesAreSkipped() {
		DodgeRules.Destination left = DodgeRules.sideDestination(0, 0, 1, 0, 2.5, true, false, false);
		assertEquals(0.0, left.x(), 1.0e-9);
		assertEquals(2.5, left.z(), 1.0e-9);
		assertEquals(1, left.side());

		DodgeRules.Destination right = DodgeRules.sideDestination(0, 0, 1, 0, 2.5, true, true, false);
		assertEquals(0.0, right.x(), 1.0e-9);
		assertEquals(-2.5, right.z(), 1.0e-9);
		assertEquals(-1, right.side());

		DodgeRules.Destination otherLeft = DodgeRules.sideDestination(0, 0, 0, 1, 2.5, true, false, false);
		assertEquals(-2.5, otherLeft.x(), 1.0e-9);
		assertEquals(0.0, otherLeft.z(), 1.0e-9);

		assertNull(DodgeRules.sideDestination(0, 0, 1, 0, 2.5, true, true, true),
				"when both sides are unsafe the monster does not dodge");
		DodgeRules.Destination off = DodgeRules.sideDestination(0, 0, 1, 0, 2.5, false, true, true);
		assertEquals(1, off.side(), "with safe pathing off no side is treated as unsafe");

		DodgeRules.Destination vertical = DodgeRules.sideDestination(0, 0, 0, 0, 2.5, true, false, false);
		assertEquals(2.5, vertical.z(), 1.0e-9, "a vertical shot falls back to +X forward");
	}

	@Test
	void theSidePointGeometryMatchesTheSideDestination() {
		DodgeRules.Point left = DodgeRules.sidePoint(1, 2, 3, 4, 2.5, 1);
		DodgeRules.Destination destination = DodgeRules.sideDestination(1, 2, 3, 4, 2.5, true, false, false);
		assertEquals(destination.x(), left.x(), 1.0e-9);
		assertEquals(destination.z(), left.z(), 1.0e-9);
		assertThrows(IllegalArgumentException.class, () -> DodgeRules.sidePoint(0, 0, 1, 0, 2.5, 0));
		assertThrows(IllegalArgumentException.class, () -> DodgeRules.sidePoint(0, 0, 1, 0, 0.0, 1));
	}

	@Test
	void theEndReasonsFollowThePriorityOrderAndOnlyOwnedEndsStopNavigation() {
		assertEquals(DodgeEnd.DISABLED, end(false, true, true, false, false, false, false, false, false, false, false,
				false, false, false));
		assertEquals(DodgeEnd.LEFT_LEVEL, end(true, true, false, false, false, false, false, false, false, false, false,
				false, false, false));
		assertEquals(DodgeEnd.DIED, end(true, false, true, false, false, false, false, false, false, false, false, false,
				false, false));
		assertEquals(DodgeEnd.RETREATING, end(true, true, true, true, false, false, false, false, false, false, false,
				false, false, false));
		assertEquals(DodgeEnd.RECOVERING, end(true, true, true, false, true, false, false, false, false, false, false,
				false, false, false));
		assertEquals(DodgeEnd.SEARCHING, end(true, true, true, false, false, true, false, false, false, false, false,
				false, false, false));
		assertEquals(DodgeEnd.PATROLLING, end(true, true, true, false, false, false, true, false, false, false, false,
				false, false, false));
		assertEquals(DodgeEnd.BACKING_OFF, end(true, true, true, false, false, false, false, true, false, false, false,
				false, false, false));
		assertEquals(DodgeEnd.HESITATING, end(true, true, true, false, false, false, false, false, true, false, false,
				false, false, false));
		assertEquals(DodgeEnd.KITING, end(true, true, true, false, false, false, false, false, false, true, false, false,
				false, false));
		assertEquals(DodgeEnd.SHELTERING, end(true, true, true, false, false, false, false, false, false, false, true,
				false, false, false));
		assertEquals(DodgeEnd.GIVING_UP, end(true, true, true, false, false, false, false, false, false, false, false,
				true, false, false));
		assertEquals(DodgeEnd.VANILLA_BUSY, end(true, true, true, false, false, false, false, false, false, false, false,
				false, true, false));
		assertEquals(DodgeEnd.REACHED, end(true, true, true, false, false, false, false, false, false, false, false, false,
				false, true));
		assertNull(end(true, true, true, false, false, false, false, false, false, false, false, false, false, false));

		assertTrue(DodgeRules.stopsNavigation(DodgeEnd.DISABLED));
		assertTrue(DodgeRules.stopsNavigation(DodgeEnd.REACHED));
		for (DodgeEnd end : List.of(DodgeEnd.LEFT_LEVEL, DodgeEnd.DIED, DodgeEnd.RETREATING, DodgeEnd.RECOVERING,
				DodgeEnd.SEARCHING, DodgeEnd.PATROLLING, DodgeEnd.BACKING_OFF, DodgeEnd.HESITATING, DodgeEnd.KITING,
				DodgeEnd.SHELTERING, DodgeEnd.GIVING_UP, DodgeEnd.VANILLA_BUSY)) {
			assertFalse(DodgeRules.stopsNavigation(end), end + " belongs to another behaviour or an unloaded mob");
		}
	}

	private static DodgeEnd end(boolean enabled, boolean alive, boolean inLevel, boolean retreating, boolean recovering,
			boolean searching, boolean patrolling, boolean backingOff, boolean hesitating, boolean kiting,
			boolean sheltering, boolean givingUp, boolean vanillaBusy, boolean reached) {
		DodgeTuning tuning = enabled ? TUNING : new DodgeTuning(false, 0.35, 0.5, 3, 4, 2.5, 1.3, 5, 40, List.of(2, 3),
				5, 16, 32, 8, List.of("minecraft:wither", "minecraft:warden"));
		return DodgeRules.endReason(tuning, alive, inLevel, retreating, recovering, searching, patrolling, backingOff,
				hesitating, kiting, sheltering, givingUp, vanillaBusy, reached);
	}

	@Test
	void theTuningValidatesItsOptions() {
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeTuning(true, 0.35, 0.5, 3, 4, 2.5, 1.3, 5, 40, List.of(3, 2), 5, 16, 32, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeTuning(true, 0.35, 0.5, 3, 4, 2.5, 1.3, 5, 40, List.of(2), 5, 16, 32, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeTuning(true, 0.35, 0.5, 3, 4, 2.5, 1.3, 5, 40, List.of(0, 3), 5, 16, 32, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeTuning(true, -0.1, 0.5, 3, 4, 2.5, 1.3, 5, 40, List.of(2, 3), 5, 16, 32, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeTuning(true, 0.35, 1.1, 3, 4, 2.5, 1.3, 5, 40, List.of(2, 3), 5, 16, 32, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeTuning(true, 0.35, 0.5, 0, 4, 2.5, 1.3, 5, 40, List.of(2, 3), 5, 16, 32, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeTuning(true, 0.35, 0.5, 3, 4, 0.5 - 0.1, 1.3, 5, 40, List.of(2, 3), 5, 16, 32, 8,
						List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeTuning(true, 0.35, 0.5, 3, 4, 2.5, 0.4, 5, 40, List.of(2, 3), 5, 16, 32, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeTuning(true, 0.35, 0.5, 3, 4, 2.5, 1.3, 0, 40, List.of(2, 3), 5, 16, 32, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeTuning(true, 0.35, 0.5, 3, 4, 2.5, 1.3, 5, -1, List.of(2, 3), 5, 16, 32, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeTuning(true, 0.35, 0.5, 3, 4, 2.5, 1.3, 5, 40, List.of(2, 3), 0, 16, 32, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeTuning(true, 0.35, 0.5, 3, 4, 2.5, 1.3, 5, 40, List.of(2, 3), 21, 16, 32, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeTuning(true, 0.35, 0.5, 3, 4, 2.5, 1.3, 5, 40, List.of(2, 3), 5, 0, 32, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeTuning(true, 0.35, 0.5, 3, 4, 2.5, 1.3, 5, 40, List.of(2, 3), 5, 16, 0, 8, List.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new DodgeTuning(true, 0.35, 0.5, 3, 4, 2.5, 1.3, 5, 40, List.of(2, 3), 5, 16, 32, 0, List.of()));
	}
}
