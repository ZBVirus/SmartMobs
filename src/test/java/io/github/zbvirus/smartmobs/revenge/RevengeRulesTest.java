package io.github.zbvirus.smartmobs.revenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.github.zbvirus.smartmobs.memory.MobMemory;

/**
 * The pure revenge rules, with line of sight, target validity and distance fed as facts.
 */
class RevengeRulesTest {
	private static final RevengeTuning TUNING = new RevengeTuning(true, 45, 32, 90, 48, 180, 64, 0, List.of(2, 3),
			List.of("minecraft:wither", "minecraft:warden"));
	private static final RevengeTuning DISABLED = new RevengeTuning(false, 45, 32, 90, 48, 180, 64, 0, List.of(2, 3),
			List.of("minecraft:wither", "minecraft:warden"));
	private static final UUID FIRST = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID SECOND = UUID.fromString("00000000-0000-0000-0000-000000000002");

	@Test
	void aHitAtLevelTwoOrHigherStartsAGrudgeAndLevelOneDoesNot() {
		assertEquals(0, RevengeRules.grudgeLevelForHit(1, "minecraft:zombie", TUNING), "level 1 re-targets nothing");
		assertEquals(2, RevengeRules.grudgeLevelForHit(2, "minecraft:zombie", TUNING));
		assertEquals(3, RevengeRules.grudgeLevelForHit(3, "minecraft:zombie", TUNING));
		assertEquals(4, RevengeRules.grudgeLevelForHit(4, "minecraft:zombie", TUNING));
	}

	@Test
	void theLevelsFollowTheConfiguredSteps() {
		RevengeTuning later = new RevengeTuning(true, 45, 32, 90, 48, 180, 64, 0, List.of(3, 4),
				List.of("minecraft:wither", "minecraft:warden"));

		assertEquals(0, RevengeRules.grudgeLevelForHit(2, "minecraft:zombie", later));
		assertEquals(3, RevengeRules.grudgeLevelForHit(3, "minecraft:zombie", later));
		assertEquals(4, RevengeRules.grudgeLevelForHit(4, "minecraft:zombie", later));
		assertEquals(900, later.memoryTicksFor(3));
		assertEquals(32, later.radiusFor(3));
		assertEquals(1800, later.memoryTicksFor(4));
		assertEquals(48, later.radiusFor(4));
	}

	@Test
	void levelTwoUsesTheBaseValuesAndLevelThreeAndAboveTheHighValues() {
		assertEquals(900, TUNING.memoryTicksFor(2), "45 seconds at level 2");
		assertEquals(32, TUNING.radiusFor(2));
		assertEquals(1800, TUNING.memoryTicksFor(3), "90 seconds at level 3");
		assertEquals(48, TUNING.radiusFor(3));
		assertEquals(1800, TUNING.memoryTicksFor(4));
		assertEquals(48, TUNING.radiusFor(4));
	}

	@Test
	void aHitSetsTheTargetAtOnceOnlyWhenEveryConditionHolds() {
		assertTrue(RevengeRules.targetsOnHit(2, false, true, true, TUNING), "no target, valid and visible");

		assertFalse(RevengeRules.targetsOnHit(2, true, true, true, TUNING), "a mob with a target is not re-targeted");
		assertFalse(RevengeRules.targetsOnHit(2, false, false, true, TUNING), "an invalid attacker is not targeted");
		assertFalse(RevengeRules.targetsOnHit(2, false, true, false, TUNING), "an unseen attacker is not targeted");
		assertFalse(RevengeRules.targetsOnHit(0, false, true, true, TUNING), "no grudge at level 1");
		assertFalse(RevengeRules.targetsOnHit(1, false, true, true, TUNING), "no grudge below the first level");
		assertFalse(RevengeRules.targetsOnHit(2, false, true, true, DISABLED), "the mechanic is off");
	}

	@Test
	void reacquireNeedsAnActiveGrudgeNoTargetAValidVisibleAttackerAndRange() {
		long hitTime = 100;

		assertTrue(RevengeRules.canReacquire(2, hitTime, 150, false, true, true, 32 * 32, TUNING),
				"exactly at the radius");
		assertFalse(RevengeRules.canReacquire(2, hitTime, 150, false, true, true, 32 * 32 + 0.01, TUNING),
				"just beyond the radius");
		assertFalse(RevengeRules.canReacquire(2, hitTime, 150, false, true, false, 4, TUNING),
				"line of sight is required");
		assertFalse(RevengeRules.canReacquire(2, hitTime, 150, true, true, true, 4, TUNING),
				"a mob with a target is not re-targeted");
		assertFalse(RevengeRules.canReacquire(2, hitTime, 150, false, false, true, 4, TUNING),
				"the attacker must be valid");
		assertFalse(RevengeRules.canReacquire(0, hitTime, 150, false, true, true, 4, TUNING),
				"nothing at level 1");
		assertTrue(RevengeRules.canReacquire(3, hitTime, 150, false, true, true, 40 * 40, TUNING),
				"the high radius applies at level 3");
		assertFalse(RevengeRules.canReacquire(3, hitTime, 150, false, true, true, 48 * 48 + 0.01, TUNING));
	}

	@Test
	void theGrudgeExpiresAtExactlyItsMemoryTime() {
		assertFalse(RevengeRules.grudgeExpired(1000, 1899, 2, TUNING), "one tick before the end");
		assertTrue(RevengeRules.grudgeExpired(1000, 1900, 2, TUNING), "the tick it reaches 45 seconds");
		assertFalse(RevengeRules.grudgeExpired(1000, 2799, 3, TUNING), "one tick before the high memory ends");
		assertTrue(RevengeRules.grudgeExpired(1000, 2800, 3, TUNING), "the tick it reaches 90 seconds");
		assertTrue(RevengeRules.grudgeExpired(1000, 5000, 0, TUNING), "no grudge is already expired");
		assertTrue(RevengeRules.grudgeExpired(1000, 5000, 2, DISABLED), "a disabled mechanic has no live grudge");
	}

	@Test
	void reacquireStopsAtTheMemoryTime() {
		long hitTime = 1000;
		assertTrue(RevengeRules.canReacquire(2, hitTime, hitTime + 899, false, true, true, 0, TUNING));
		assertFalse(RevengeRules.canReacquire(2, hitTime, hitTime + 900, false, true, true, 0, TUNING));
		assertTrue(RevengeRules.canReacquire(3, hitTime, hitTime + 1799, false, true, true, 0, TUNING));
		assertFalse(RevengeRules.canReacquire(3, hitTime, hitTime + 1800, false, true, true, 0, TUNING));
	}

	@Test
	void creativeAndSpectatorAttackersAreNotValid() {
		assertTrue(RevengeRules.attackerValid(true, false, true, false, true));
		assertFalse(RevengeRules.attackerValid(true, false, true, true, true), "creative or spectator");
		assertFalse(RevengeRules.attackerValid(false, false, true, false, true), "dead");
		assertFalse(RevengeRules.attackerValid(true, true, true, false, true), "removed");
		assertFalse(RevengeRules.attackerValid(true, false, false, false, true), "another level");
		assertFalse(RevengeRules.attackerValid(true, false, true, false, false), "vanilla can-attack says no");
		assertFalse(RevengeRules.attackerValid(true, false, true, false, true, false), "the mob itself");
	}

	@Test
	void skippedTypesNeverTakeAGrudge() {
		assertEquals(0, RevengeRules.grudgeLevelForHit(3, "minecraft:wither", TUNING));
		assertEquals(0, RevengeRules.grudgeLevelForHit(3, "minecraft:warden", TUNING));
		assertEquals(3, RevengeRules.grudgeLevelForHit(3, "minecraft:zombie", TUNING));

		RevengeTuning custom = new RevengeTuning(true, 45, 32, 90, 48, 180, 64, 0, List.of(2, 3), List.of("minecraft:zombie"));
		assertEquals(0, RevengeRules.grudgeLevelForHit(3, "minecraft:zombie", custom));
		assertEquals(3, RevengeRules.grudgeLevelForHit(3, "minecraft:skeleton", custom));
	}

	@Test
	void aDisabledMechanicNeverStartsAGrudgeOrTargets() {
		assertEquals(0, RevengeRules.grudgeLevelForHit(3, "minecraft:zombie", DISABLED));
		assertFalse(RevengeRules.targetsOnHit(3, false, true, true, DISABLED));
		assertFalse(RevengeRules.canReacquire(3, 100, 150, false, true, true, 0, DISABLED));
	}

	@Test
	void aSecondAttackerReplacesTheFirstGrudgeAndRestartsItsMemory() {
		MobMemory memory = new MobMemory();
		memory.rememberAttacker(FIRST, 100);
		memory.setGrudgeLevel(RevengeRules.grudgeLevelForHit(2, "minecraft:zombie", TUNING));
		assertEquals(FIRST, memory.attacker(100, 900));
		assertEquals(2, memory.grudgeLevel());

		memory.rememberAttacker(SECOND, 400);
		memory.setGrudgeLevel(RevengeRules.grudgeLevelForHit(3, "minecraft:zombie", TUNING));

		assertEquals(SECOND, memory.attacker(400, TUNING.memoryTicksFor(3)), "the second attacker replaced the first");
		assertEquals(SECOND, memory.attacker(2199, TUNING.memoryTicksFor(3)), "the second grudge still lives at 1799 ticks");
		assertNull(memory.attacker(2200, TUNING.memoryTicksFor(3)), "the second grudge ends at its own memory time");
		assertEquals(3, memory.grudgeLevel());
		assertEquals(400, memory.attackerTime());
	}

	@Test
	void aLaterHitAtLevelOneClearsTheEarlierGrudge() {
		MobMemory memory = new MobMemory();
		memory.rememberAttacker(FIRST, 100);
		memory.setGrudgeLevel(RevengeRules.grudgeLevelForHit(2, "minecraft:zombie", TUNING));
		memory.rememberAttacker(SECOND, 200);
		memory.setGrudgeLevel(RevengeRules.grudgeLevelForHit(1, "minecraft:zombie", TUNING));

		assertEquals(0, memory.grudgeLevel());
		assertEquals(SECOND, memory.attacker(200, 900), "the attacker is still remembered for flee");
		assertFalse(RevengeRules.targetsOnHit(memory.grudgeLevel(), false, true, true, TUNING));
	}

	@Test
	void theHighValuesScaleWithTheAgeStepUpToTheirMaximum() {
		RevengeTuning at3 = new RevengeTuning(true, 45, 32, 90, 48, 180, 64, 3, List.of(2, 3), List.of());
		RevengeTuning at7 = new RevengeTuning(true, 45, 32, 90, 48, 180, 64, 7, List.of(2, 3), List.of());
		RevengeTuning at11 = new RevengeTuning(true, 45, 32, 90, 48, 180, 64, 11, List.of(2, 3), List.of());
		RevengeTuning at20 = new RevengeTuning(true, 45, 32, 90, 48, 180, 64, 20, List.of(2, 3), List.of());

		assertEquals(90 * 20L, at3.memoryTicksFor(3), "nothing has grown at age step 3");
		assertEquals(48, at3.radiusFor(3));
		assertEquals(135 * 20L, at7.memoryTicksFor(3), "halfway at age step 7");
		assertEquals(56, at7.radiusFor(3));
		assertEquals(180 * 20L, at11.memoryTicksFor(3), "the maximum at age step 11");
		assertEquals(64, at11.radiusFor(3));
		assertEquals(180 * 20L, at20.memoryTicksFor(3), "the maximum holds beyond age step 11");
		assertEquals(64, at20.radiusFor(3));
		assertEquals(45 * 20L, at11.memoryTicksFor(2), "the base step does not grow");
		assertEquals(32, at11.radiusFor(2));
	}
}
