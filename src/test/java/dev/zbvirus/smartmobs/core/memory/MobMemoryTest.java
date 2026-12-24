package dev.zbvirus.smartmobs.core.memory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DeathSiteMemory;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class MobMemoryTest {
	private static final UUID LOW = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID HIGH = UUID.fromString("00000000-0000-0000-0000-000000000002");

	private static EntityRef ref(String seed) {
		return new EntityRef(UUID.nameUUIDFromBytes(seed.getBytes()), EntityKind.PLAYER);
	}

	private static ThreatFact fact(EntityRef target, EntityRef observer, long tick, Vec3 pos) {
		return new ThreatFact(target, pos, tick, observer, "minecraft:overworld", 0.8);
	}

	@Test
	void grudgesAndLastKnownExpireLazily() {
		SmartMobsConfig config = SmartMobsConfig.defaults();
		MobMemory memory = new MobMemory();
		EntityRef target = ref("attacker");
		EntityRef observer = ref("observer");
		memory.recordAttacker(fact(target, observer, 100, new Vec3(1, 64, 1)));
		memory.recordLastKnown(fact(target, observer, 100, new Vec3(2, 64, 2)));

		MemoryView fresh = memory.view(100, config);
		assertEquals(1, fresh.attackerGrudges().size());
		assertEquals(1, fresh.lastKnownPositions().size());
		assertTrue(memory.attackerOf(target, 100, config).isPresent());
		assertTrue(memory.lastKnownOf(target, 100, config).isPresent());

		MemoryView grudgeEdge = memory.view(2500, config);
		assertEquals(1, grudgeEdge.attackerGrudges().size());
		assertTrue(grudgeEdge.lastKnownPositions().isEmpty());

		MemoryView expired = memory.view(2501, config);
		assertTrue(expired.attackerGrudges().isEmpty());
		assertTrue(memory.latestAttacker(2501, config).isEmpty());
		assertTrue(memory.attackerOf(target, 2501, config).isEmpty());
		assertEquals(0, memory.attackerCount());
		assertEquals(0, memory.lastKnownCount());
	}

	@Test
	void recordUsesPrecedenceAndIgnoresOlderFacts() {
		SmartMobsConfig config = SmartMobsConfig.defaults();
		MobMemory memory = new MobMemory();
		EntityRef target = ref("target");
		ThreatFact newer = fact(target, new EntityRef(HIGH, EntityKind.PLAYER), 200, new Vec3(10, 0, 0));
		ThreatFact older = fact(target, new EntityRef(LOW, EntityKind.PLAYER), 100, new Vec3(0, 0, 0));
		ThreatFact tieLow = fact(target, new EntityRef(LOW, EntityKind.PLAYER), 200, new Vec3(5, 0, 0));
		ThreatFact tieHigh = fact(target, new EntityRef(HIGH, EntityKind.PLAYER), 200, new Vec3(6, 0, 0));

		memory.recordAttacker(older);
		memory.recordAttacker(newer);
		memory.recordAttacker(older);
		assertEquals(200, memory.attackerOf(target, 200, config).orElseThrow().observedAtTick());
		assertEquals(newer, memory.attackerOf(target, 200, config).orElseThrow());

		MobMemory ties = new MobMemory();
		ties.recordAttacker(tieHigh);
		ties.recordAttacker(tieLow);
		assertEquals(new Vec3(5, 0, 0), ties.attackerOf(target, 200, config).orElseThrow().lastKnownPosition());
	}

	@Test
	void memoryIsBoundedForGrudgesLastKnownAndDeathSites() {
		SmartMobsConfig config = SmartMobsConfig.defaults();
		MobMemory memory = new MobMemory(2, 2);
		for (int i = 0; i < 10; i++) {
			EntityRef target = ref("t" + i);
			EntityRef observer = ref("o" + i);
			memory.recordAttacker(fact(target, observer, 100 + i, new Vec3(i, 0, 0)));
			memory.recordLastKnown(fact(target, observer, 100 + i, new Vec3(i, 0, 0)));
			memory.recordDeathSite(new DeathSiteMemory(new Vec3(i, 0, 0), "minecraft:overworld", 100 + i, 100 + i, 1));
		}
		assertTrue(memory.attackerCount() <= 2);
		assertTrue(memory.lastKnownCount() <= 2);
		assertTrue(memory.deathSiteCount() <= 2);
		MemoryView view = memory.view(200, config);
		assertTrue(view.attackerGrudges().size() <= 2);
		assertTrue(view.deathSites().size() <= 2);
	}

	@Test
	void viewFiltersDeathSitesAndPruneClearsEverything() {
		SmartMobsConfig config = SmartMobsConfig.defaults();
		MobMemory memory = new MobMemory();
		EntityRef target = ref("target");
		memory.recordAttacker(fact(target, ref("obs"), 100, new Vec3(0, 0, 0)));
		memory.recordDeathSite(new DeathSiteMemory(new Vec3(1, 64, 1), "minecraft:overworld", 100, 100, 3));
		DeathSiteMemory external = new DeathSiteMemory(new Vec3(2, 64, 2), "minecraft:overworld", 100, 100, 2);
		MemoryView view = memory.view(200, config, java.util.List.of(external));
		assertEquals(2, view.deathSites().size());
		assertEquals(1, view.attackerGrudges().size());
		assertFalse(view.attackerGrudges().isEmpty());
		// External death site TTL is also applied.
		assertTrue(memory.view(100 + config.memoryDeathSiteMemoryTicks() + 1, config,
				java.util.List.of(external)).deathSites().isEmpty());
		memory.prune(3000, config);
		assertEquals(0, memory.attackerCount());
		memory.clear();
		assertEquals(0, memory.deathSiteCount());
	}

	@Test
	void removeTargetPurgesGrudgeAndLastKnownFactsOnly() {
		SmartMobsConfig config = SmartMobsConfig.defaults();
		MobMemory memory = new MobMemory();
		EntityRef target = ref("evicted");
		EntityRef other = ref("other");
		memory.recordAttacker(fact(target, ref("obs"), 100, new Vec3(0, 0, 0)));
		memory.recordLastKnown(fact(target, ref("obs"), 100, new Vec3(1, 0, 0)));
		memory.recordAttacker(fact(other, ref("obs"), 100, new Vec3(2, 0, 0)));
		memory.recordLastKnown(fact(other, ref("obs"), 100, new Vec3(3, 0, 0)));

		assertTrue(memory.removeTarget(target.id()));
		assertFalse(memory.removeTarget(target.id()));
		assertFalse(memory.attackerOf(target, 100, config).isPresent());
		assertFalse(memory.lastKnownOf(target, 100, config).isPresent());
		assertTrue(memory.attackerOf(other, 100, config).isPresent());
		assertTrue(memory.lastKnownOf(other, 100, config).isPresent());
		assertFalse(memory.removeTarget(null));
	}
}
