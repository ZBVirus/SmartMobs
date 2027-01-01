package dev.zbvirus.smartmobs.core.target;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.Difficulty;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.profile.MobProfileRegistry;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import org.junit.jupiter.api.Test;

class TargetSelectorTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final String NETHER = "minecraft:the_nether";
	private static final UUID SELF_UUID = UUID.fromString("00000000-0000-0000-0000-0000000000a0");
	private static final UUID OBS_LOW = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID OBS_HIGH = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private final MobProfileRegistry registry = MobProfileRegistry.vanillaDefaults();
	private final MobProfile playerBase = new MobProfile("minecraft:player", MobCategory.ANIMAL, Set.of(), 0.1, 20.0);
	private final ResolvedProfile player = ProtectionPolicy.wild(playerBase);

	private static EntityRef playerRef(String seed) {
		return new EntityRef(UUID.nameUUIDFromBytes(seed.getBytes()), EntityKind.PLAYER);
	}

	private static EntityRef selfRef() {
		return new EntityRef(SELF_UUID, EntityKind.HOSTILE_MOB);
	}

	private ResolvedProfile zombie() {
		return ProtectionPolicy.wild(registry.resolve("minecraft:zombie"));
	}

	private RuleSnapshot normal() {
		return new RuleSnapshot(true, true, Difficulty.NORMAL, 0);
	}

	private ThreatFact fact(EntityRef target, Vec3 pos, long tick, UUID observer, double confidence, String level) {
		return new ThreatFact(target, pos, tick, new EntityRef(observer, EntityKind.HOSTILE_MOB), level, confidence);
	}

	private SenseSnapshot senses(long now, EntityObservation current, List<EntityObservation> nearby) {
		return new SenseSnapshot(new Vec3(0, 64, 0), now, List.of(), List.of(), 1.0, false, current, nearby,
				List.of(), List.of());
	}

	private static EntityObservation observation(EntityRef ref, Vec3 pos, ResolvedProfile profile) {
		return new EntityObservation(ref, pos, profile, 1.0);
	}

	@Test
	void initialSelectionPrefersMostRecentDirectAttacker() {
		TargetSelector selector = new TargetSelector();
		EntityRef a = playerRef("a");
		EntityRef b = playerRef("b");
		MemoryView memory = new MemoryView(List.of(
				fact(a, new Vec3(20, 64, 0), 100, OBS_HIGH, 1.0, OVERWORLD),
				fact(b, new Vec3(3, 64, 0), 150, OBS_LOW, 1.0, OVERWORLD)),
				List.of(), List.of(), 160);
		Optional<TargetSelection> selection = selector.select(selfRef(), zombie(), senses(160, null, List.of()),
				memory, normal(), 160, null, 0, OVERWORLD);
		assertTrue(selection.isPresent());
		assertEquals(b, selection.get().target());
		assertEquals(150, selection.get().lastAttackedTick());
		assertTrue(selection.get().directAttacker());
		assertTrue(selection.get().recentAttacker());
		assertFalse(selection.get().switched());

		assertEquals(b, selector.recentAttacker(memory, 160).orElseThrow().target());
		assertEquals(b, selector.recentAttacker(memory, 210, 60).orElseThrow().target());
		assertEquals(b, selector.recentAttacker(memory, 161, 60).orElseThrow().target());
		assertTrue(selector.recentAttacker(memory, 161, 10).isEmpty());
		assertEquals(b, selector.mostRecentAttacker(memory).orElseThrow().target());
	}

	@Test
	void switchRequiresStaleCurrentNewerAttackerGraceAndMargin() {
		TargetSelector selector = new TargetSelector();
		EntityRef a = playerRef("current");
		EntityRef b = playerRef("newer");
		EntityObservation currentObs = observation(a, new Vec3(30, 64, 0), player);
		MemoryView memory = new MemoryView(List.of(
				fact(a, new Vec3(30, 64, 0), 0, OBS_LOW, 0.5, OVERWORLD),
				fact(b, new Vec3(2, 64, 0), 120, OBS_LOW, 1.0, OVERWORLD)),
				List.of(), List.of(), 130);
		SenseSnapshot senses = senses(130, currentObs, List.of());

		// Current target attacked long ago; newer attacker recent; grace elapsed; margin cleared.
		TargetSelection switched = selector.select(selfRef(), zombie(), senses, memory, normal(), 130, a, 100,
				OVERWORLD).orElseThrow();
		assertEquals(b, switched.target());
		assertTrue(switched.switched());

		// Grace not elapsed.
		TargetSelection graceBlocked = selector.select(selfRef(), zombie(), senses, memory, normal(), 130, a, 120,
				OVERWORLD).orElseThrow();
		assertEquals(a, graceBlocked.target());
		assertFalse(graceBlocked.switched());

		// Score margin not cleared: lower-confidence newer attacker.
		MemoryView weak = new MemoryView(List.of(
				fact(a, new Vec3(30, 64, 0), 0, OBS_LOW, 0.5, OVERWORLD),
				fact(b, new Vec3(20, 64, 0), 120, OBS_LOW, 0.5, OVERWORLD)),
				List.of(), List.of(), 130);
		TargetSelection marginBlocked = selector.select(selfRef(), zombie(), senses, weak, normal(), 130, a, 100,
				OVERWORLD).orElseThrow();
		assertEquals(a, marginBlocked.target());
		assertTrue(marginBlocked.reason().contains("margin"));

		// Current target attacked recently: keep current.
		MemoryView recentCurrent = new MemoryView(List.of(
				fact(a, new Vec3(30, 64, 0), 125, OBS_LOW, 1.0, OVERWORLD),
				fact(b, new Vec3(2, 64, 0), 129, OBS_LOW, 1.0, OVERWORLD)),
				List.of(), List.of(), 130);
		TargetSelection recentBlocked = selector.select(selfRef(), zombie(), senses, recentCurrent, normal(), 130,
				a, 50, OVERWORLD).orElseThrow();
		assertEquals(a, recentBlocked.target());
		assertTrue(recentBlocked.reason().contains("recently"));
	}

	@Test
	void deadTargetDimensionChangeAndMissingCurrentInvalidate() {
		TargetSelector selector = new TargetSelector();
		EntityRef a = playerRef("dead");
		EntityRef b = playerRef("alive");
		ResolvedProfile deadPlayer = ProtectionPolicy.resolve(playerBase, false, null, false, false, false, false,
				false);
		EntityObservation deadObs = observation(a, new Vec3(1, 64, 0), deadPlayer);
		MemoryView memory = new MemoryView(List.of(
				fact(a, new Vec3(1, 64, 0), 120, OBS_LOW, 1.0, OVERWORLD),
				fact(b, new Vec3(4, 64, 0), 100, OBS_LOW, 1.0, OVERWORLD)),
				List.of(), List.of(), 125);
		TargetSelection afterDeath = selector.select(selfRef(), zombie(), senses(125, deadObs, List.of()), memory,
				normal(), 125, a, 1, OVERWORLD).orElseThrow();
		assertEquals(b, afterDeath.target());
		assertTrue(afterDeath.switched());

		// Target with no observation and no memory is invalid.
		EntityRef ghost = playerRef("ghost");
		TargetSelection afterMissing = selector.select(selfRef(), zombie(), senses(125, null, List.of()), memory,
				normal(), 125, ghost, 1, OVERWORLD).orElseThrow();
		assertEquals(a, afterMissing.target());
		assertTrue(afterMissing.switched());

		// Different level candidates are ignored when levelKey is provided.
		MemoryView netherOnly = new MemoryView(List.of(
				fact(b, new Vec3(4, 64, 0), 120, OBS_LOW, 1.0, NETHER)), List.of(), List.of(), 125);
		assertTrue(selector.select(selfRef(), zombie(), senses(125, null, List.of()), netherOnly, normal(), 125,
				null, 0, OVERWORLD).isEmpty());
		assertTrue(selector.select(selfRef(), zombie(), senses(125, null, List.of()), netherOnly, normal(), 125,
				null, 0, NETHER).isPresent());
	}

	@Test
	void lastKnownSearchStaysBoundedBy45Seconds() {
		TargetSelector selector = new TargetSelector();
		EntityRef target = playerRef("last-known");
		MemoryView memory = new MemoryView(List.of(),
				List.of(fact(target, new Vec3(2, 64, 2), 100, OBS_LOW, 0.7, OVERWORLD)), List.of(), 1000);
		TargetSelection atEdge = selector.select(selfRef(), zombie(), senses(1000, null, List.of()), memory, normal(),
				1000, null, 0, OVERWORLD).orElseThrow();
		assertEquals(target, atEdge.target());
		assertFalse(atEdge.directAttacker());
		assertEquals(-1, atEdge.lastAttackedTick());
		assertTrue(selector.select(selfRef(), zombie(), senses(1001, null, List.of()), memory, normal(), 1001, null,
				0, OVERWORLD).isEmpty());
	}

	@Test
	void peacefulBossDeadSelfAndOwnerRulesAreRespected() {
		TargetSelector selector = new TargetSelector();
		EntityRef a = playerRef("a");
		MemoryView memory = new MemoryView(List.of(fact(a, new Vec3(1, 64, 0), 120, OBS_LOW, 1.0, OVERWORLD)),
				List.of(), List.of(), 125);
		RuleSnapshot peaceful = new RuleSnapshot(true, true, Difficulty.PEACEFUL, 0);
		assertTrue(selector.select(selfRef(), zombie(), senses(125, null, List.of()), memory, peaceful, 125, null, 0,
				OVERWORLD).isEmpty());
		ResolvedProfile boss = ProtectionPolicy.wild(registry.resolve("minecraft:wither"));
		assertTrue(selector.select(selfRef(), boss, senses(125, null, List.of()), memory, normal(), 125, null, 0,
				OVERWORLD).isEmpty());
		ResolvedProfile deadSelf = ProtectionPolicy.resolve(registry.resolve("minecraft:zombie"), false, null,
				false, false, false, false, false);
		assertTrue(selector.select(selfRef(), deadSelf, senses(125, null, List.of()), memory, normal(), 125, null, 0,
				OVERWORLD).isEmpty());

		// Tamed pet never targets its owner.
		UUID ownerId = UUID.nameUUIDFromBytes("owner".getBytes());
		EntityRef owner = new EntityRef(ownerId, EntityKind.PLAYER);
		ResolvedProfile tamedWolf = ProtectionPolicy.tame(registry.resolve("minecraft:wolf"), ownerId);
		MemoryView ownerGrudge = new MemoryView(
				List.of(fact(owner, new Vec3(1, 64, 0), 120, OBS_LOW, 1.0, OVERWORLD)), List.of(), List.of(), 125);
		assertTrue(selector.select(selfRef(), tamedWolf, senses(125, null, List.of()), ownerGrudge, normal(), 125,
				null, 0, OVERWORLD).isEmpty());
	}

	@Test
	void nearestCandidateSkipsIneligibleAndReturnsNearest() {
		TargetSelector selector = new TargetSelector();
		ResolvedProfile cow = ProtectionPolicy.wild(registry.resolve("minecraft:cow"));
		EntityRef near = playerRef("near");
		EntityRef far = playerRef("far");
		EntityRef tamedTarget = playerRef("tamed-target");
		ResolvedProfile tamedPlayer = ProtectionPolicy.tame(playerBase, UUID.randomUUID());
		List<EntityObservation> observations = List.of(
				observation(tamedTarget, new Vec3(0.5, 64, 0), tamedPlayer),
				observation(far, new Vec3(20, 64, 0), player),
				observation(near, new Vec3(4, 64, 0), player));
		Optional<EntityObservation> nearest = selector.nearestCandidate(selfRef(), cow, new Vec3(0, 64, 0),
				observations, normal());
		assertTrue(nearest.isPresent());
		assertEquals(near, nearest.get().entity());
		assertEquals(60, selector.attackRecencyTicks());
		assertEquals(20, selector.switchGraceTicks());
		assertEquals(0.20, selector.switchMargin(), 1e-9);
	}
	@Test
	void monsterNaturalTargetsAreRestrictedToVanillaValidTargets() {
		TargetSelector selector = new TargetSelector();
		ResolvedProfile cow = ProtectionPolicy.wild(registry.resolve("minecraft:cow"));
		ResolvedProfile villager = ProtectionPolicy.wild(registry.resolve("minecraft:villager"));
		ResolvedProfile golem = ProtectionPolicy.wild(registry.resolve("minecraft:iron_golem"));
		ResolvedProfile skeleton = ProtectionPolicy.wild(registry.resolve("minecraft:skeleton"));
		ResolvedProfile unknown = ProtectionPolicy.wild(registry.resolve("unknown:mob"));
		MemoryView empty = new MemoryView(List.of(), List.of(), List.of(), 160);

		// Livestock, unknown fallback, and other monster species are not natural targets.
		assertTrue(selector.select(selfRef(), zombie(), senses(160, null,
				List.of(observation(playerRef("cow"), new Vec3(2, 64, 0), cow))), empty, normal(), 160,
				null, 0, OVERWORLD).isEmpty());
		assertTrue(selector.select(selfRef(), zombie(), senses(160, null,
				List.of(observation(playerRef("unknown"), new Vec3(2, 64, 0), unknown))), empty, normal(), 160,
				null, 0, OVERWORLD).isEmpty());
		assertTrue(selector.select(selfRef(), zombie(), senses(160, null,
				List.of(observation(playerRef("skeleton"), new Vec3(2, 64, 0), skeleton))), empty, normal(), 160,
				null, 0, OVERWORLD).isEmpty());

		// Players, villagers, and iron golems remain valid natural targets.
		EntityRef naturalPlayer = playerRef("player");
		assertEquals(naturalPlayer, selector.select(selfRef(), zombie(), senses(160, null,
				List.of(observation(naturalPlayer, new Vec3(2, 64, 0), player))), empty, normal(), 160,
				null, 0, OVERWORLD).orElseThrow().target());
		EntityRef villagerRef = new EntityRef(UUID.nameUUIDFromBytes("villager".getBytes()), EntityKind.VILLAGER);
		assertEquals(villagerRef, selector.select(selfRef(), zombie(), senses(160, null,
				List.of(observation(villagerRef, new Vec3(2, 64, 0), villager))), empty, normal(), 160,
				null, 0, OVERWORLD).orElseThrow().target());
		EntityRef golemRef = new EntityRef(UUID.nameUUIDFromBytes("golem".getBytes()), EntityKind.GOLEM);
		assertEquals(golemRef, selector.select(selfRef(), zombie(), senses(160, null,
				List.of(observation(golemRef, new Vec3(2, 64, 0), golem))), empty, normal(), 160,
				null, 0, OVERWORLD).orElseThrow().target());

		// A direct attacker of any kind is valid for retaliation.
		EntityRef attackerRef = playerRef("skeleton-attacker");
		MemoryView grudge = new MemoryView(List.of(fact(attackerRef, new Vec3(3, 64, 0), 150, OBS_LOW,
				1.0, OVERWORLD)), List.of(), List.of(), 160);
		assertEquals(attackerRef, selector.select(selfRef(), zombie(), senses(160, null, List.of()), grudge,
				normal(), 160, null, 0, OVERWORLD).orElseThrow().target());

		// Unknown fallback self gets no targeting.
		ResolvedProfile unknownSelf = ProtectionPolicy.wild(registry.resolve("unknown:self"));
		assertTrue(selector.select(selfRef(), unknownSelf, senses(160, null,
				List.of(observation(naturalPlayer, new Vec3(2, 64, 0), player))), empty, normal(), 160,
				null, 0, OVERWORLD).isEmpty());

		// Neutral self does not naturally acquire targets, but may retaliate against an attacker.
		ResolvedProfile neutralZombie = ProtectionPolicy.neutral(registry.resolve("minecraft:zombie"));
		assertTrue(selector.select(selfRef(), neutralZombie, senses(160, null,
				List.of(observation(naturalPlayer, new Vec3(2, 64, 0), player))), empty, normal(), 160,
				null, 0, OVERWORLD).isEmpty());
		assertTrue(selector.select(selfRef(), neutralZombie, senses(160, null, List.of()), grudge,
				normal(), 160, null, 0, OVERWORLD).isPresent());
	}

	@Test
	void staleNonAttackerCurrentCanBeReplacedByHigherScoringTargetAfterGraceAndMargin() {
		TargetSelector selector = new TargetSelector();
		EntityRef currentRef = playerRef("stale-current");
		EntityRef otherRef = playerRef("better");
		EntityObservation currentObs = observation(currentRef, new Vec3(30, 64, 0), player);
		EntityObservation otherObs = observation(otherRef, new Vec3(2, 64, 0), player);
		MemoryView withKnownOther = new MemoryView(List.of(),
				List.of(fact(otherRef, new Vec3(2, 64, 0), 130, OBS_LOW, 1.0, OVERWORLD)), List.of(), 130);
		SenseSnapshot senses = senses(130, currentObs, List.of(otherObs));

		TargetSelection switched = selector.select(selfRef(), zombie(), senses, withKnownOther, normal(), 130,
				currentRef, 100, OVERWORLD).orElseThrow();
		assertEquals(otherRef, switched.target());
		assertTrue(switched.switched());
		assertTrue(switched.reason().contains("higher-scoring"));

		// Before the grace window elapses the current target is kept.
		TargetSelection graceBlocked = selector.select(selfRef(), zombie(), senses, withKnownOther, normal(), 130,
				currentRef, 120, OVERWORLD).orElseThrow();
		assertEquals(currentRef, graceBlocked.target());
		assertFalse(graceBlocked.switched());
	}

	@Test
	void selectionCarriesRivalAndThresholdEvidence() {
		TargetSelector selector = new TargetSelector();
		EntityRef a = playerRef("current");
		EntityRef b = playerRef("newer");
		EntityObservation currentObs = observation(a, new Vec3(30, 64, 0), player);
		MemoryView memory = new MemoryView(List.of(
				fact(a, new Vec3(30, 64, 0), 0, OBS_LOW, 0.5, OVERWORLD),
				fact(b, new Vec3(2, 64, 0), 120, OBS_LOW, 1.0, OVERWORLD)),
				List.of(), List.of(), 130);
		SenseSnapshot senses = senses(130, currentObs, List.of());

		TargetSelection switched = selector.select(selfRef(), zombie(), senses, memory, normal(), 130, a, 100,
				OVERWORLD).orElseThrow();
		assertEquals(b, switched.target());
		assertEquals(Optional.of(a), switched.rival());
		assertTrue(switched.rivalScore() > 0.0);
		assertEquals(switched.rivalScore() * (1.0 + selector.switchMargin()), switched.requiredScore(), 1e-9);
		assertEquals(TargetSource.TARGET_SELECTOR, switched.source());

		MemoryView weak = new MemoryView(List.of(
				fact(a, new Vec3(30, 64, 0), 0, OBS_LOW, 0.5, OVERWORLD),
				fact(b, new Vec3(20, 64, 0), 120, OBS_LOW, 0.5, OVERWORLD)),
				List.of(), List.of(), 130);
		TargetSelection marginBlocked = selector.select(selfRef(), zombie(), senses, weak, normal(), 130, a, 100,
				OVERWORLD).orElseThrow();
		assertEquals(a, marginBlocked.target());
		assertTrue(marginBlocked.reason().contains("margin"));
		assertEquals(Optional.of(b), marginBlocked.rival());
		assertTrue(marginBlocked.rivalScore() > 0.0);
		assertTrue(marginBlocked.requiredScore() >= marginBlocked.rivalScore());
		assertEquals(TargetSource.TARGET_SELECTOR, marginBlocked.source());
	}

	@Test
	void unloadedIncumbentIsHeldWithGraceReasonAndSource() {
		TargetSelector selector = new TargetSelector();
		EntityRef currentRef = playerRef("unloaded-current");
		EntityRef otherRef = playerRef("visible-other");
		SenseSnapshot senses = senses(200, null,
				List.of(observation(otherRef, new Vec3(2, 64, 0), player)));
		TargetIncumbent incumbent = new TargetIncumbent(currentRef, 100, new Vec3(30, 64, 0), false,
				TargetSource.BEHAVIOR_INTENT);
		DecisionContext ctx = new DecisionContext(selfRef(), zombie(), senses,
				new MemoryView(List.of(), List.of(), List.of(), 200), GroupView.ungrouped(), normal(), 200);
		TargetSelection held = selector.select(ctx, incumbent, OVERWORLD).orElseThrow();
		assertEquals(currentRef, held.target());
		assertEquals(new Vec3(30, 64, 0), held.position());
		assertFalse(held.switched());
		assertEquals("keeping current target while temporarily unloaded", held.reason());
		assertEquals(TargetSource.BEHAVIOR_INTENT, held.source());
		assertEquals(Optional.of(otherRef), held.rival());
		assertTrue(held.rivalScore() > 0.0);
	}

	@Test
	void unloadedIncumbentWithoutKnownPositionFallsBackToInvalidSelection() {
		TargetSelector selector = new TargetSelector();
		EntityRef currentRef = playerRef("unloaded-unknown");
		EntityRef otherRef = playerRef("visible-other");
		SenseSnapshot senses = senses(200, null,
				List.of(observation(otherRef, new Vec3(2, 64, 0), player)));
		TargetIncumbent incumbent = new TargetIncumbent(currentRef, 100, null, false,
				TargetSource.TARGET_SELECTOR);
		DecisionContext ctx = new DecisionContext(selfRef(), zombie(), senses,
				new MemoryView(List.of(), List.of(), List.of(), 200), GroupView.ungrouped(), normal(), 200);
		TargetSelection selection = selector.select(ctx, incumbent, OVERWORLD).orElseThrow();
		assertEquals(otherRef, selection.target());
		assertTrue(selection.switched());
		assertTrue(selection.reason().contains("invalid"));
	}

	@Test
	void unloadedOwnerAndIneligibleIncumbentsAreNotHeldInGrace() {
		TargetSelector selector = new TargetSelector();
		UUID ownerId = UUID.nameUUIDFromBytes("unloaded-owner".getBytes());
		EntityRef owner = new EntityRef(ownerId, EntityKind.PLAYER);
		ResolvedProfile tamedWolf = ProtectionPolicy.tame(registry.resolve("minecraft:wolf"), ownerId);
		TargetIncumbent ownerIncumbent = new TargetIncumbent(owner, 100, new Vec3(30, 64, 0), false,
				TargetSource.BEHAVIOR_INTENT);
		DecisionContext ownerCtx = new DecisionContext(selfRef(), tamedWolf, senses(200, null, List.of()),
				new MemoryView(List.of(), List.of(), List.of(), 200), GroupView.ungrouped(), normal(), 200);
		assertTrue(selector.select(ownerCtx, ownerIncumbent, OVERWORLD).isEmpty());

		EntityRef boss = new EntityRef(UUID.nameUUIDFromBytes("unloaded-boss".getBytes()), EntityKind.BOSS);
		EntityRef other = playerRef("visible-other-boss");
		TargetIncumbent bossIncumbent = new TargetIncumbent(boss, 100, new Vec3(30, 64, 0), false,
				TargetSource.BEHAVIOR_INTENT);
		DecisionContext bossCtx = new DecisionContext(selfRef(), zombie(),
				senses(200, null, List.of(observation(other, new Vec3(2, 64, 0), player))),
				new MemoryView(List.of(), List.of(), List.of(), 200), GroupView.ungrouped(), normal(), 200);
		TargetSelection switched = selector.select(bossCtx, bossIncumbent, OVERWORLD).orElseThrow();
		assertEquals(other, switched.target());
		assertTrue(switched.switched());
	}

	@Test
	void unloadedDeadObservedIncumbentIsNotHeldInGrace() {
		TargetSelector selector = new TargetSelector();
		EntityRef currentRef = playerRef("dead-unloaded");
		ResolvedProfile deadPlayer = ProtectionPolicy.resolve(playerBase, false, null, false, false, false,
				false, false);
		TargetIncumbent incumbent = new TargetIncumbent(currentRef, 100, new Vec3(30, 64, 0), false,
				TargetSource.BEHAVIOR_INTENT);
		DecisionContext deadCtx = new DecisionContext(selfRef(), zombie(),
				senses(200, null, List.of(observation(currentRef, new Vec3(30, 64, 0), deadPlayer))),
				new MemoryView(List.of(), List.of(), List.of(), 200), GroupView.ungrouped(), normal(), 200);
		assertTrue(selector.select(deadCtx, incumbent, OVERWORLD).isEmpty());

		EntityRef other = playerRef("visible-other-dead");
		TargetSelection switched = selector.select(selfRef(), zombie(),
				senses(200, null, List.of(observation(currentRef, new Vec3(30, 64, 0), deadPlayer),
						observation(other, new Vec3(2, 64, 0), player))),
				new MemoryView(List.of(), List.of(), List.of(), 200), normal(), 200, currentRef, 100,
				OVERWORLD).orElseThrow();
		assertEquals(other, switched.target());
		assertTrue(switched.switched());
	}

	@Test
	void contextOverloadsRejectNegativeSinceTickEvenWhenCurrentTargetIsNull() {
		TargetSelector selector = new TargetSelector();
		SenseSnapshot senses = senses(200, null, List.of());
		DecisionContext ctx = new DecisionContext(selfRef(), zombie(), senses,
				new MemoryView(List.of(), List.of(), List.of(), 200), GroupView.ungrouped(), normal(), 200);
		assertThrows(IllegalArgumentException.class, () -> selector.select(ctx, null, -1));
		assertThrows(IllegalArgumentException.class, () -> selector.select(ctx, null, -1, OVERWORLD));
	}
}

