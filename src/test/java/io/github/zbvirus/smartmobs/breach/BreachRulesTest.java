package io.github.zbvirus.smartmobs.breach;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.github.zbvirus.smartmobs.breach.BreachRules.BlockFacts;
import io.github.zbvirus.smartmobs.breach.BreachRules.OrderPhase;
import io.github.zbvirus.smartmobs.breach.BreachRules.OrderStep;
import io.github.zbvirus.smartmobs.breach.BreachRules.Point;

/**
 * The pure mobbing-breaching rules: leader requirement, group threshold, target position
 * choice, obstacle eligibility, per-level values, skipped types and the order state machine.
 * No Minecraft class is involved.
 */
class BreachRulesTest {
	private static final List<String> SKIPPED = List.of("minecraft:wither", "minecraft:warden",
			"minecraft:zombified_piglin");
	private static final BreachTuning TUNING = new BreachTuning(true, 16, 24, 3, 8, 6, 8, 3.0, 6.0, 1.1,
			List.of(2, 3), 20, 24, 8, 30, SKIPPED);
	private static final Point CURRENT = new Point(10, 1.62, 5);
	private static final Point LAST_SEEN = new Point(4.5, 1.62, 5.5);
	private static final BlockFacts PLANKS = new BlockFacts(3.0, false, false, false, false, false, false, false);

	@Test
	void aLeaderIsRequiredAndLevelOneDoesNothing() {
		assertTrue(BreachRules.canStart(TUNING, 2, "minecraft:creeper", false, true, 3, true, true, true, false, true));
		assertFalse(BreachRules.canStart(TUNING, 2, "minecraft:creeper", false, false, 3, true, true, true, false, true),
				"no breaching without a leader");
		assertFalse(BreachRules.canStart(TUNING, 1, "minecraft:creeper", false, true, 3, true, true, true, false, true),
				"level 1 does nothing");
		assertFalse(BreachRules.canStart(TUNING, 4, "minecraft:creeper", true, true, 3, true, true, true, false, true),
				"an active order is not started twice");
		assertFalse(BreachRules.canStart(TUNING, 2, "minecraft:creeper", false, true, 3, false, true, true, false, true),
				"a player target is required");
		assertFalse(BreachRules.canStart(TUNING, 2, "minecraft:creeper", false, true, 3, true, false, true, false, true),
				"a resolved target position is required");
		assertFalse(BreachRules.canStart(TUNING, 2, "minecraft:creeper", false, true, 3, true, true, false, false, true),
				"a breakable first blocking block is required");
		assertFalse(BreachRules.canStart(TUNING, 2, "minecraft:creeper", false, true, 3, true, true, true, true, true),
				"another steering behaviour owns the creeper");
		assertFalse(BreachRules.canStart(TUNING, 2, "minecraft:creeper", false, true, 3, true, true, true, false, false),
				"breaching must not start when mobGriefing is off");

		BreachTuning off = new BreachTuning(false, 16, 24, 3, 8, 6, 8, 3.0, 6.0, 1.1, List.of(2, 3), 20, 24, 8, 30,
				SKIPPED);
		assertFalse(BreachRules.canStart(off, 4, "minecraft:creeper", false, true, 3, true, true, true, false, true));
	}

	@Test
	void theGroupMustReachTheMinimumCountingTheCreeper() {
		assertFalse(BreachRules.canStart(TUNING, 2, "minecraft:creeper", false, true, 1, true, true, true, false, true));
		assertFalse(BreachRules.canStart(TUNING, 2, "minecraft:creeper", false, true, 2, true, true, true, false, true),
				"a creeper with one ally is below the default minimum group of 3");
		assertTrue(BreachRules.canStart(TUNING, 2, "minecraft:creeper", false, true, 3, true, true, true, false, true),
				"the minimum group itself passes");
		assertTrue(BreachRules.canStart(TUNING, 2, "minecraft:creeper", false, true, 4, true, true, true, false, true));

		BreachTuning pair = new BreachTuning(true, 16, 24, 2, 8, 6, 8, 3.0, 6.0, 1.1, List.of(2, 3), 20, 24, 8, 30,
				SKIPPED);
		assertTrue(BreachRules.canStart(pair, 2, "minecraft:creeper", false, true, 2, true, true, true, false, true));
		assertFalse(BreachRules.canStart(pair, 2, "minecraft:creeper", false, true, 1, true, true, true, false, true));
	}

	@Test
	void theTargetPositionUsesTheCurrentPositionWhenSeenAndTheLastKnownPositionOtherwise() {
		assertEquals(CURRENT, BreachRules.chooseTarget(true, CURRENT, true, LAST_SEEN, 100, 120, 30).orElseThrow(),
				"a seen player is at the current position even when an older last-seen position exists");
		assertEquals(LAST_SEEN, BreachRules.chooseTarget(false, CURRENT, true, LAST_SEEN, 100, 120, 30).orElseThrow(),
				"an unseen player is at the fresh last-seen position");
		assertEquals(LAST_SEEN, BreachRules.chooseTarget(false, CURRENT, true, LAST_SEEN, 100, 699, 30).orElseThrow(),
				"29.95 seconds old is still fresh");
		assertTrue(BreachRules.chooseTarget(false, CURRENT, true, LAST_SEEN, 100, 700, 30).isEmpty(),
				"30 seconds old is no longer fresh");
		assertTrue(BreachRules.chooseTarget(false, CURRENT, false, null, 0, 120, 30).isEmpty(),
				"no breaching without a fresh last known position");
		assertTrue(BreachRules.chooseTarget(false, CURRENT, true, LAST_SEEN, 100, 5000, 30).isEmpty(),
				"an expired last-seen position is not used");
		assertEquals(CURRENT, BreachRules.chooseTarget(true, CURRENT, false, null, 0, 5000, 30).orElseThrow(),
				"seeing the player needs no last-seen memory");
	}

	@Test
	void theFirstBlockMustBeBreakableAtTheLevelLimitAndNotExcluded() {
		assertTrue(BreachRules.blockBreakable(TUNING, 2, PLANKS), "planks at 3.0 are at the base limit");
		assertTrue(BreachRules.blockBreakable(TUNING, 3, new BlockFacts(6.0, false, false, false, false, false, false,
				false)), "stone at 6.0 is at the high limit");
		assertFalse(BreachRules.blockBreakable(TUNING, 2, new BlockFacts(6.0, false, false, false, false, false, false,
				false)), "stone is above the base limit");
		assertFalse(BreachRules.blockBreakable(TUNING, 3, new BlockFacts(6.1, false, false, false, false, false, false,
				false)), "above the high limit does nothing");
		assertFalse(BreachRules.blockBreakable(TUNING, 3, new BlockFacts(1200.0, false, false, false, false, false, false,
				false)), "obsidian is too strong");

		assertFalse(BreachRules.blockBreakable(TUNING, 2, new BlockFacts(0.0, true, false, false, false, false, false,
				false)), "air");
		assertFalse(BreachRules.blockBreakable(TUNING, 2, new BlockFacts(100.0, false, true, false, false, false, false,
				false)), "liquid");
		assertFalse(BreachRules.blockBreakable(TUNING, 2, new BlockFacts(0.0, false, false, true, false, false, false,
				false)), "bedrock");
		assertFalse(BreachRules.blockBreakable(TUNING, 2, new BlockFacts(0.0, false, false, false, true, false, false,
				false)), "barrier");
		assertFalse(BreachRules.blockBreakable(TUNING, 2, new BlockFacts(2.5, false, false, false, false, true, false,
				false)), "block entity");
		assertFalse(BreachRules.blockBreakable(TUNING, 2, new BlockFacts(2.5, false, false, false, false, false, true,
				false)), "the block the creeper is standing in");
		assertFalse(BreachRules.blockBreakable(TUNING, 2, new BlockFacts(2.5, false, false, false, false, false, false,
				true)), "the block directly under the target");
	}

	@Test
	void thePerLevelValuesFollowTheTwoStepsAndSkippedTypesNeverBreach() {
		assertEquals(16, TUNING.leaderRadiusFor(2));
		assertEquals(24, TUNING.leaderRadiusFor(3));
		assertEquals(24, TUNING.leaderRadiusFor(4));
		assertEquals(6, TUNING.radiusFor(2));
		assertEquals(8, TUNING.radiusFor(3));
		assertEquals(3.0, TUNING.maxBlastResistanceFor(2));
		assertEquals(6.0, TUNING.maxBlastResistanceFor(3));
		assertFalse(TUNING.activeAt(1));
		assertTrue(TUNING.activeAt(2));
		assertTrue(TUNING.activeAt(4));
		assertEquals(600L, TUNING.lastSeenTicks());

		assertFalse(BreachRules.canStart(TUNING, 4, "minecraft:wither", false, true, 3, true, true, true, false, true));
		assertFalse(BreachRules.canStart(TUNING, 4, "minecraft:warden", false, true, 3, true, true, true, false, true));
		assertFalse(BreachRules.canStart(TUNING, 4, "minecraft:zombified_piglin", false, true, 3, true, true, true, false, true));
		assertTrue(BreachRules.canStart(TUNING, 4, "minecraft:creeper", false, true, 3, true, true, true, false, true));
	}

	@Test
	void theOrderApproachesIgnitesAtTheFuseAndStopsWhenConditionsEndBeforeIt() {
		assertEquals(OrderStep.APPROACH, BreachRules.nextStep(OrderPhase.APPROACH, true, true, true, true, true, true, 2.5));
		assertEquals(OrderStep.IGNITE, BreachRules.nextStep(OrderPhase.APPROACH, true, true, true, true, true, true, 2.0));
		assertEquals(OrderStep.IGNITE, BreachRules.nextStep(OrderPhase.APPROACH, true, true, true, true, true, true, 0.5));
		assertEquals(OrderStep.STOP,
				BreachRules.nextStep(OrderPhase.APPROACH, true, true, true, true, false, true, 1.0),
				"the leader, target, group or another condition failing stops the approach");
		assertEquals(OrderStep.STOP,
				BreachRules.nextStep(OrderPhase.APPROACH, true, true, true, true, true, false, 1.0),
				"the obstacle no longer breakable stops the approach");
		assertEquals(OrderStep.STOP,
				BreachRules.nextStep(OrderPhase.APPROACH, true, true, true, false, true, true, 1.0),
				"switching mobGriefing off stops the approach before the fuse");
		assertEquals(OrderStep.STOP,
				BreachRules.nextStep(OrderPhase.APPROACH, false, true, true, true, true, true, 1.0),
				"switching off stops steering");
		assertEquals(OrderStep.STOP, BreachRules.nextStep(OrderPhase.APPROACH, true, false, true, true, true, true, 1.0));
		assertEquals(OrderStep.STOP, BreachRules.nextStep(OrderPhase.APPROACH, true, true, false, true, true, true, 1.0));

		assertEquals(OrderStep.WAIT_FUSE, BreachRules.nextStep(OrderPhase.FUSE, true, true, true, true, false, false, 9.0),
				"once the fuse started changing conditions never stop it");
		assertEquals(OrderStep.WAIT_FUSE, BreachRules.nextStep(OrderPhase.FUSE, true, true, true, true, true, true, 1.0));
		assertEquals(OrderStep.STOP, BreachRules.nextStep(OrderPhase.FUSE, false, true, true, true, true, true, 1.0));
		assertEquals(OrderStep.STOP, BreachRules.nextStep(OrderPhase.FUSE, true, false, true, true, true, true, 1.0));
		assertEquals(OrderStep.STOP, BreachRules.nextStep(OrderPhase.FUSE, true, true, false, true, true, true, 1.0));
	}

	@Test
	void invalidTuningValuesAreRejected() {
		assertThrows(IllegalArgumentException.class,
				() -> new BreachTuning(true, 16, 24, 13, 8, 6, 8, 3.0, 6.0, 1.1, List.of(2, 3), 20, 24, 8, 30,
						SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BreachTuning(true, 16, 24, 3, 8, 6, 8, 3.0, 6.0, 1.1, List.of(3, 2), 20, 24, 8, 30,
						SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BreachTuning(true, 16, 24, 3, 8, 6, 8, 3.0, 6.0, 1.1, List.of(2, 3), 1, 24, 8, 30,
						SKIPPED));
		assertThrows(IllegalArgumentException.class,
				() -> new BreachTuning(true, 16, 24, 3, 8, 6, 8, 3.0, 6.0, 1.1, List.of(2, 3), 20, 24, 8, 0,
						SKIPPED));
	}
}
