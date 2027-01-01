package dev.zbvirus.smartmobs.core.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.KnowledgeBoard;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class PackPoliciesTest {
	private static final UUID U1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID U2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private static final UUID U3 = UUID.fromString("00000000-0000-0000-0000-000000000003");
	private static final UUID U4 = UUID.fromString("00000000-0000-0000-0000-000000000004");
	private static final UUID U9 = UUID.fromString("00000000-0000-0000-0000-000000000009");
	private static final String OVERWORLD = "minecraft:overworld";
	private static final Vec3 ORIGIN = new Vec3(0, 64, 0);

	private static EntityRef ref(UUID id, EntityKind kind) {
		return new EntityRef(id, kind);
	}

	private static EntityRef wolfRef(UUID id) {
		return ref(id, EntityKind.PASSIVE_MOB);
	}

	private static MobProfile wolfBase() {
		return new MobProfile("minecraft:wolf", MobCategory.ANIMAL,
				Set.of(MobCapability.PACK_HUNTER, MobCapability.TAMEABLE), 0.3, 8.0);
	}

	private static ResolvedProfile wolf() {
		return new ResolvedProfile(wolfBase(), false, null, false, false, false, false, true);
	}

	private static ResolvedProfile tamedWolf() {
		return new ResolvedProfile(wolfBase(), true, U9, false, false, false, false, true);
	}

	private static ResolvedProfile babyWolf() {
		return new ResolvedProfile(wolfBase(), false, null, true, false, false, false, true);
	}

	private static ResolvedProfile cow() {
		MobProfile base = new MobProfile("minecraft:cow", MobCategory.ANIMAL,
				Set.of(MobCapability.SMALL_PREY), 0.2, 10.0);
		return new ResolvedProfile(base, false, null, false, false, false, false, true);
	}

	private static ResolvedProfile babyCow() {
		return new ResolvedProfile(cow().base(), false, null, true, false, false, false, true);
	}

	private static PackCandidate candidate(UUID id, ResolvedProfile profile, Vec3 pos, double health,
			String level) {
		return new PackCandidate(wolfRef(id), profile, pos, health, level);
	}

	@Test
	void alphaSelectionUsesHighestHealthAdultWildSameSpeciesLocalAndUuidTie() {
		PackCandidate anchor = candidate(U1, wolf(), ORIGIN, 0.5, OVERWORLD);
		List<PackCandidate> candidates = List.of(
				anchor,
				candidate(U2, wolf(), new Vec3(2, 64, 0), 0.9, OVERWORLD),
				candidate(U3, wolf(), new Vec3(3, 64, 0), 0.9, OVERWORLD),
				candidate(U4, tamedWolf(), new Vec3(1, 64, 0), 1.0, OVERWORLD),
				candidate(UUID.fromString("00000000-0000-0000-0000-000000000005"), babyWolf(),
						new Vec3(1, 64, 0), 1.0, OVERWORLD),
				candidate(UUID.fromString("00000000-0000-0000-0000-000000000006"), wolf(),
						new Vec3(17, 64, 0), 1.0, OVERWORLD),
				candidate(UUID.fromString("00000000-0000-0000-0000-000000000007"), wolf(),
						new Vec3(1, 64, 0), 1.0, "minecraft:the_nether"),
				candidate(UUID.fromString("00000000-0000-0000-0000-000000000008"), cow(),
						new Vec3(1, 64, 0), 1.0, OVERWORLD));

		assertEquals(Optional.of(wolfRef(U2)), PackAlphaPolicy.selectAlpha(anchor, candidates,
				PackAlphaPolicy.PACK_RADIUS));
		assertEquals(List.of(wolfRef(U1), wolfRef(U3)), PackAlphaPolicy.selectFollowers(anchor, candidates,
				PackAlphaPolicy.PACK_RADIUS));
		assertTrue(PackAlphaPolicy.isWildPackHunter(wolf()));
		assertFalse(PackAlphaPolicy.isWildPackHunter(tamedWolf()));
		assertFalse(PackAlphaPolicy.isWildPackHunter(cow()));
		assertTrue(PackAlphaPolicy.shouldRecompute(PackRefreshTrigger.DAMAGE));
		assertTrue(PackAlphaPolicy.shouldRecompute(PackRefreshTrigger.HEALTH_CHANGED));
		assertTrue(PackAlphaPolicy.shouldRecompute(PackRefreshTrigger.PASS));
		assertThrows(IllegalArgumentException.class,
				() -> PackAlphaPolicy.selectAlpha(anchor, candidates, -1.0));
	}

	@Test
	void packTargetPolicyOnlyPreyOrDirectAttackerNeverProactivePlayersAndExcludesTamed() {
		EntityRef cowRef = ref(U4, EntityKind.PASSIVE_MOB);
		EntityRef playerRef = ref(U9, EntityKind.PLAYER);
		EntityRef tamedRef = ref(U2, EntityKind.TAMED_PET);
		EntityRef bossRef = ref(U3, EntityKind.BOSS);
		ResolvedProfile playerProfile = new ResolvedProfile(
				new MobProfile("minecraft:player", MobCategory.MONSTER, Set.of(), 0.1, 20.0),
				false, null, false, false, false, false, true);
		ResolvedProfile bossProfile = new ResolvedProfile(
				new MobProfile("minecraft:wither", MobCategory.MONSTER, Set.of(MobCapability.BOSS), 0.2, 300.0),
				false, null, false, false, false, false, true);
		ResolvedProfile neutralPrey = new ResolvedProfile(cow().base(), false, null, false, true, false, false,
				true);
		ResolvedProfile deadPrey = new ResolvedProfile(cow().base(), false, null, false, false, false, false,
				false);

		assertTrue(PackTargetPolicy.isVanillaPrey(cow()));
		assertTrue(PackTargetPolicy.canTarget(cowRef, cow(), false));
		assertFalse(PackTargetPolicy.canTarget(playerRef, playerProfile, false));
		assertTrue(PackTargetPolicy.canTarget(playerRef, playerProfile, true));
		assertFalse(PackTargetPolicy.canTarget(tamedRef, wolf(), false));
		assertFalse(PackTargetPolicy.canTarget(tamedRef, wolf(), true));
		assertFalse(PackTargetPolicy.canTarget(cowRef, tamedWolf(), false));
		assertFalse(PackTargetPolicy.canTarget(bossRef, bossProfile, true));
		assertFalse(PackTargetPolicy.canTarget(cowRef, neutralPrey, false));
		assertFalse(PackTargetPolicy.canTarget(cowRef, deadPrey, false));

		EntityRef babyRef = ref(UUID.fromString("00000000-0000-0000-0000-000000000005"),
				EntityKind.PASSIVE_MOB);
		assertFalse(PackTargetPolicy.isVanillaPrey(babyCow()));
		assertFalse(PackTargetPolicy.canTarget(babyRef, babyCow(), false));
		assertFalse(PackTargetPolicy.canTarget(babyRef, babyCow(), true));

		// Prey selection skips a closer baby and prefers the adult; babies alone yield no target.
		EntityObservation adultCowObs = new EntityObservation(cowRef, new Vec3(2, 64, 0), cow(), 1.0);
		EntityObservation babyCowObs = new EntityObservation(babyRef, new Vec3(1, 64, 0), babyCow(), 1.0);
		SenseSnapshot withBabyAndAdult = new SenseSnapshot(ORIGIN, 150, List.of(), List.of(), 1.0, false,
				null, List.of(babyCowObs, adultCowObs), List.of(), List.of());
		assertEquals(Optional.of(adultCowObs),
				PackTargetPolicy.selectPreyObservation(ORIGIN, withBabyAndAdult));
		SenseSnapshot onlyBaby = new SenseSnapshot(ORIGIN, 150, List.of(), List.of(), 1.0, false,
				null, List.of(babyCowObs), List.of(), List.of());
		assertEquals(Optional.empty(), PackTargetPolicy.selectPreyObservation(ORIGIN, onlyBaby));

		// Retaliation wins over nearby prey.
		ThreatFact grudge = new ThreatFact(playerRef, new Vec3(4, 64, 0), 100,
				wolfRef(U2), OVERWORLD, 0.9);
		MemoryView memory = new MemoryView(List.of(grudge), List.of(), List.of(), 150);
		EntityObservation cowObs = new EntityObservation(cowRef, new Vec3(2, 64, 0), cow(), 1.0);
		EntityObservation playerObs = new EntityObservation(playerRef, new Vec3(4, 64, 0), playerProfile, 1.0);
		SenseSnapshot senses = new SenseSnapshot(ORIGIN, 150, List.of(), List.of(), 1.0, false,
				null, List.of(cowObs, playerObs), List.of(), List.of());
		assertTrue(PackTargetPolicy.isDirectAttacker(playerRef, memory, OVERWORLD, 150, 900));
		assertEquals(Optional.of(playerRef), PackTargetPolicy.selectTarget(ORIGIN, senses, memory, OVERWORLD,
				150, 900));
		assertEquals(Optional.of(new Vec3(4, 64, 0)),
				PackTargetPolicy.attackerLastKnownPosition(memory, playerRef, OVERWORLD, 150, 900));

		// Without a grudge, a nearby player is never proactively targeted; prey is chosen instead.
		MemoryView noGrudge = new MemoryView(List.of(), List.of(), List.of(), 150);
		assertEquals(Optional.of(cowRef), PackTargetPolicy.selectTarget(ORIGIN, senses, noGrudge, OVERWORLD,
				150, 900));

		// Tamed attacker grudges and stale grudges are ignored.
		ThreatFact tamedGrudge = new ThreatFact(tamedRef, new Vec3(3, 64, 0), 140,
				wolfRef(U2), OVERWORLD, 0.9);
		MemoryView tamedMemory = new MemoryView(List.of(tamedGrudge), List.of(), List.of(), 150);
		assertEquals(Optional.of(cowRef), PackTargetPolicy.selectTarget(ORIGIN, senses, tamedMemory,
				OVERWORLD, 150, 900));
		assertEquals(Optional.empty(), PackTargetPolicy.selectTarget(ORIGIN,
				new SenseSnapshot(ORIGIN, 150, List.of(), List.of(), 1.0, false, null,
						List.of(playerObs), List.of(), List.of()),
				tamedMemory, OVERWORLD, 150, 900));
		MemoryView staleMemory = new MemoryView(List.of(grudge), List.of(), List.of(), 1200);
		assertEquals(Optional.of(cowRef), PackTargetPolicy.selectTarget(ORIGIN, senses, staleMemory,
				OVERWORLD, 1200, 900));
	}

	@Test
	void packCoordinatorFormsRefreshesAndReusesLeaderRulesWithoutDemolition() {
		PackCandidate anchor = candidate(U1, wolf(), ORIGIN, 0.5, OVERWORLD);
		List<PackCandidate> initial = List.of(
				anchor,
				candidate(U2, wolf(), new Vec3(2, 64, 0), 0.9, OVERWORLD),
				candidate(U3, wolf(), new Vec3(3, 64, 0), 0.4, OVERWORLD));
		Optional<PackGroup> formed = PackCoordinator.formPack(anchor, initial, PackAlphaPolicy.PACK_RADIUS);
		assertTrue(formed.isPresent());
		assertEquals(wolfRef(U2), formed.get().alpha());
		assertEquals(List.of(wolfRef(U1), wolfRef(U3)), formed.get().followers());
		assertEquals(3, formed.get().size());
		assertFalse(formed.get().allowsDemolition());
		assertFalse(PackCoordinator.allowsDemolition(formed.get()));

		GroupView view = PackCoordinator.toGroupView(formed.get());
		assertTrue(view.leader().isEmpty());
		assertEquals(formed.get().allMembers(), view.members());
		assertEquals(formed.get().allMembers(), view.sameTypeAllies());
		assertEquals(1, view.organizationTier());
		assertTrue(view.directive().isEmpty());
		assertEquals(0, view.lastDirectiveTick());

		PackCoordinator coordinator = new PackCoordinator();
		assertTrue(coordinator.refresh(anchor, initial, PackAlphaPolicy.PACK_RADIUS).isPresent());
		assertEquals(wolfRef(U2), coordinator.packOf(wolfRef(U1)).orElseThrow().alpha());
		assertEquals(3, coordinator.trackedMembers());

		List<PackCandidate> damaged = List.of(
				candidate(U1, wolf(), ORIGIN, 1.0, OVERWORLD),
				candidate(U2, wolf(), new Vec3(2, 64, 0), 0.1, OVERWORLD),
				candidate(U3, wolf(), new Vec3(3, 64, 0), 0.4, OVERWORLD));
		Optional<PackGroup> refreshed = coordinator.refresh(anchor, damaged, PackAlphaPolicy.PACK_RADIUS);
		assertTrue(refreshed.isPresent());
		assertEquals(wolfRef(U1), refreshed.get().alpha());
		assertEquals(wolfRef(U1), coordinator.packOf(wolfRef(U2)).orElseThrow().alpha());
		coordinator.remove(wolfRef(U2));
		assertTrue(coordinator.packOf(wolfRef(U1)).isEmpty());
		coordinator.clear();
		assertEquals(0, coordinator.trackedMembers());
	}

	@Test
	void followerSightingIsSharedWithAlphaWithoutLineOfSight() {
		FakeKnowledgeBoard board = new FakeKnowledgeBoard();
		EntityRef target = ref(U9, EntityKind.PLAYER);
		assertTrue(PackCoordinator.reportFollowerSighting(board, wolfRef(U1), target, new Vec3(7, 64, 7),
				100, OVERWORLD, 0.8, 100, SmartMobsConfig.defaults()));
		Optional<ThreatFact> known = PackCoordinator.alphaKnownTarget(board, target, 500, 900);
		assertTrue(known.isPresent());
		assertEquals(target, known.get().target());
		assertEquals(new Vec3(7, 64, 7), known.get().lastKnownPosition());
		assertFalse(board.threatFor(target, 1101, 900).isPresent());
	}

	private static final class FakeKnowledgeBoard implements KnowledgeBoard {
		private final Map<EntityRef, ThreatFact> facts = new LinkedHashMap<>();

		@Override
		public void recordThreat(ThreatFact fact) {
			ThreatFact existing = facts.get(fact.target());
			if (existing == null || ThreatFact.PRECEDENCE.compare(fact, existing) < 0) {
				facts.put(fact.target(), fact);
			}
		}

		@Override
		public Optional<ThreatFact> threatFor(EntityRef target, long now, int staleAfterTicks) {
			ThreatFact fact = facts.get(target);
			if (fact == null) {
				return Optional.empty();
			}
			long age = now - fact.observedAtTick();
			if (age < 0 || age > staleAfterTicks) {
				return Optional.empty();
			}
			return Optional.of(fact);
		}

		@Override
		public List<ThreatFact> threatsInRadius(Vec3 center, double radius, long now, int staleAfterTicks) {
			return List.of();
		}

		@Override
		public void recordDeath(Vec3 position, String levelKey, long gameTime) {
		}

		@Override
		public void clearLevel(String levelKey) {
			facts.entrySet().removeIf(entry -> levelKey.equals(entry.getValue().levelKey()));
		}
	}
}
