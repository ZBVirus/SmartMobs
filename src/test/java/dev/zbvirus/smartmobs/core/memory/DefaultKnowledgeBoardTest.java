package dev.zbvirus.smartmobs.core.memory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.DeathSiteMemory;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;
import org.junit.jupiter.api.Test;

class DefaultKnowledgeBoardTest {
	private static final UUID LOW = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID HIGH = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private static final String OVERWORLD = "minecraft:overworld";
	private static final String NETHER = "minecraft:the_nether";

	private static EntityRef target(String seed) {
		return new EntityRef(UUID.nameUUIDFromBytes(seed.getBytes()), EntityKind.PLAYER);
	}

	private static ThreatFact threat(EntityRef target, UUID observer, long tick, Vec3 pos, String level) {
		return new ThreatFact(target, pos, tick, new EntityRef(observer, EntityKind.HOSTILE_MOB), level, 0.8);
	}

	@Test
	void threatPrecedenceTieBreakTtlAndDuplicates() {
		DefaultKnowledgeBoard board = new DefaultKnowledgeBoard(SmartMobsConfig.defaults());
		EntityRef target = target("player");
		ThreatFact older = threat(target, LOW, 100, new Vec3(1, 64, 1), OVERWORLD);
		ThreatFact newer = threat(target, HIGH, 120, new Vec3(4, 64, 4), OVERWORLD);
		board.recordThreat(newer);
		board.recordThreat(older);
		board.recordThreat(newer);
		assertEquals(newer, board.threatFor(target, OVERWORLD, 200, 100).orElseThrow());

		ThreatFact tieLow = threat(target, LOW, 120, new Vec3(7, 64, 7), OVERWORLD);
		board.recordThreat(tieLow);
		assertEquals(tieLow, board.threatFor(target, OVERWORLD, 200, 100).orElseThrow());

		// At exactly TTL it is still valid; one tick later it is stale.
		assertTrue(board.threatFor(target, OVERWORLD, 220, 100).isPresent());
		assertTrue(board.threatFor(target, OVERWORLD, 221, 100).isEmpty());
	}

	@Test
	void threatsAreSeparatedByLevelAndCleanedByClearLevel() {
		DefaultKnowledgeBoard board = new DefaultKnowledgeBoard(SmartMobsConfig.defaults());
		EntityRef target = target("same-target");
		ThreatFact overworld = threat(target, LOW, 100, new Vec3(0, 64, 0), OVERWORLD);
		ThreatFact nether = threat(target, LOW, 90, new Vec3(100, 64, 100), NETHER);
		board.recordThreat(overworld);
		board.recordThreat(nether);

		assertEquals(overworld, board.threatFor(target, OVERWORLD, 150, 100).orElseThrow());
		assertEquals(nether, board.threatFor(target, NETHER, 150, 100).orElseThrow());
		assertEquals(1, board.threatsInRadius(new Vec3(0, 64, 0), OVERWORLD, 8, 150, 100).size());
		assertEquals(0, board.threatsInRadius(new Vec3(0, 64, 0), NETHER, 8, 150, 100).size());
		assertEquals(1, board.threatsInRadius(new Vec3(100, 64, 100), NETHER, 8, 150, 100).size());

		assertTrue(board.removeThreat(target, NETHER));
		assertTrue(board.threatFor(target, NETHER, 150, 100).isEmpty());
		assertTrue(board.threatFor(target, OVERWORLD, 150, 100).isPresent());

		board.recordThreat(nether);
		board.recordDeath(new Vec3(0, 64, 0), OVERWORLD, 100);
		board.recordDeath(new Vec3(0, 64, 0), NETHER, 100);
		board.clearLevel(OVERWORLD);
		assertTrue(board.threatFor(target, OVERWORLD, 150, 100).isEmpty());
		assertTrue(board.threatFor(target, NETHER, 150, 100).isPresent());
		assertEquals(0, board.rawDeathCount(OVERWORLD));
		assertEquals(0, board.deathSiteCount(OVERWORLD));
		assertEquals(1, board.rawDeathCount(NETHER));
	}

	@Test
	void invalidateTargetRemovesAllLevels() {
		DefaultKnowledgeBoard board = new DefaultKnowledgeBoard(SmartMobsConfig.defaults());
		EntityRef target = target("victim");
		board.recordThreat(threat(target, LOW, 100, new Vec3(0, 64, 0), OVERWORLD));
		board.recordThreat(threat(target, LOW, 100, new Vec3(0, 64, 0), NETHER));
		assertTrue(board.invalidateTarget(target));
		assertTrue(board.threatFor(target, OVERWORLD, 150, 100).isEmpty());
		assertTrue(board.threatFor(target, NETHER, 150, 100).isEmpty());
		assertFalse(board.invalidateTarget(target));
	}

	@Test
	void deathSiteTriggersAtThreeDeathsWithinRadiusAndWindow() {
		DefaultKnowledgeBoard board = new DefaultKnowledgeBoard(SmartMobsConfig.defaults());
		board.recordDeath(new Vec3(0, 64, 0), OVERWORLD, 100);
		board.recordDeath(new Vec3(5, 64, 0), OVERWORLD, 110);
		assertEquals(0, board.deathSiteCount(OVERWORLD));
		board.recordDeath(new Vec3(10, 64, 0), OVERWORLD, 120);

		List<DeathSiteMemory> sites = board.deathSitesInRadius(new Vec3(5, 64, 0), OVERWORLD, 20, 130);
		assertEquals(1, sites.size());
		DeathSiteMemory site = sites.get(0);
		assertEquals(3, site.deathCount());
		assertEquals(100, site.firstObservedTick());
		assertEquals(120, site.lastObservedTick());
		assertEquals(OVERWORLD, site.levelKey());

		// Fourth death updates the existing site.
		board.recordDeath(new Vec3(12, 64, 0), OVERWORLD, 140);
		List<DeathSiteMemory> updated = board.deathSitesForLevel(OVERWORLD, 150);
		assertEquals(1, updated.size());
		assertEquals(4, updated.get(0).deathCount());
		assertEquals(100, updated.get(0).firstObservedTick());
		assertEquals(140, updated.get(0).lastObservedTick());

		// Radius separation: deaths 40 blocks apart do not form one site.
		DefaultKnowledgeBoard separated = new DefaultKnowledgeBoard(SmartMobsConfig.defaults());
		separated.recordDeath(new Vec3(0, 64, 0), OVERWORLD, 100);
		separated.recordDeath(new Vec3(40, 64, 0), OVERWORLD, 110);
		separated.recordDeath(new Vec3(80, 64, 0), OVERWORLD, 120);
		assertEquals(0, separated.deathSiteCount(OVERWORLD));

		// Window separation: the first death falls outside 6000 ticks.
		DefaultKnowledgeBoard windowed = new DefaultKnowledgeBoard(SmartMobsConfig.defaults());
		windowed.recordDeath(new Vec3(0, 64, 0), OVERWORLD, 0);
		windowed.recordDeath(new Vec3(1, 64, 0), OVERWORLD, 3000);
		windowed.recordDeath(new Vec3(2, 64, 0), OVERWORLD, 6001);
		assertEquals(0, windowed.deathSiteCount(OVERWORLD));
	}

	@Test
	void deathSitesExpireLazilyAndRespectLevels() {
		DefaultKnowledgeBoard board = new DefaultKnowledgeBoard(SmartMobsConfig.defaults());
		board.recordDeath(new Vec3(0, 64, 0), OVERWORLD, 100);
		board.recordDeath(new Vec3(1, 64, 0), OVERWORLD, 101);
		board.recordDeath(new Vec3(2, 64, 0), OVERWORLD, 102);
		board.recordDeath(new Vec3(0, 64, 0), NETHER, 100);
		board.recordDeath(new Vec3(1, 64, 0), NETHER, 101);
		board.recordDeath(new Vec3(2, 64, 0), NETHER, 102);
		assertEquals(1, board.deathSiteCount(OVERWORLD));
		assertEquals(1, board.deathSiteCount(NETHER));
		assertEquals(1, board.deathSitesInRadius(new Vec3(0, 64, 0), NETHER, 8, 103).size());
		assertEquals(1, board.deathSitesInRadius(new Vec3(0, 64, 0), OVERWORLD, 8, 103).size());

		SmartMobsConfig config = SmartMobsConfig.defaults();
		long expireAt = 102 + config.memoryDeathSiteMemoryTicks() + 1;
		assertTrue(board.deathSitesForLevel(OVERWORLD, expireAt).isEmpty());
		assertEquals(0, board.deathSiteCount(OVERWORLD));
	}

	@Test
	void boardEnforcesConfiguredBoundsAndCustomSettings() {
		MemorySettings settings = new MemorySettings(2400, 900, 500, 2, 100, 8.0);
		DefaultKnowledgeBoard board = new DefaultKnowledgeBoard(settings, 2, 2, 2);
		EntityRef target = target("t");
		for (int i = 0; i < 5; i++) {
			board.recordThreat(threat(target, LOW, 100 + i, new Vec3(i, 64, 0), OVERWORLD));
			EntityRef other = target("other" + i);
			board.recordThreat(threat(other, LOW, 100 + i, new Vec3(i, 64, 0), OVERWORLD));
		}
		assertTrue(board.threatCount(OVERWORLD) <= 2);

		board.recordDeath(new Vec3(0, 64, 0), OVERWORLD, 100);
		board.recordDeath(new Vec3(2, 64, 0), OVERWORLD, 110);
		board.recordDeath(new Vec3(4, 64, 0), OVERWORLD, 120);
		board.recordDeath(new Vec3(6, 64, 0), OVERWORLD, 130);
		assertTrue(board.rawDeathCount(OVERWORLD) <= 2);
		assertEquals(1, board.deathSiteCount(OVERWORLD));
		DeathSiteMemory site = board.deathSitesForLevel(OVERWORLD, 140).get(0);
		assertTrue(site.deathCount() >= 2);

		// Settings update is observed by subsequent triggers/queries.
		SmartMobsConfig updated = SmartMobsConfig.sanitized(1, true, true, true, true, false,
				dev.zbvirus.smartmobs.core.api.PerformanceProfile.BALANCED, 0.25, 4, 24.0,
				2400, 900, 100, 3, 100, 8.0, 2, 20, 40);
		board.setConfig(updated);
		assertEquals(100, board.settings().deathSiteMemoryTicks());
	}
	@Test
	void unlevelledQueriesAreScopedToSingleOrActiveLevel() {
		DefaultKnowledgeBoard board = new DefaultKnowledgeBoard(SmartMobsConfig.defaults());
		EntityRef target = target("isolated");
		ThreatFact overworld = threat(target, LOW, 100, new Vec3(0, 64, 0), OVERWORLD);
		ThreatFact nether = threat(target, LOW, 100, new Vec3(0, 64, 0), NETHER);

		// Single level: unlevelled queries naturally resolve to that level.
		board.recordThreat(overworld);
		assertEquals(overworld, board.threatFor(target, 150, 100).orElseThrow());
		assertEquals(1, board.threatsInRadius(new Vec3(0, 64, 0), 8, 150, 100).size());

		// Multiple levels with no active level must not merge or leak across dimensions.
		board.recordThreat(nether);
		assertTrue(board.threatFor(target, 150, 100).isEmpty());
		assertTrue(board.threatsInRadius(new Vec3(0, 64, 0), 8, 150, 100).isEmpty());

		// Explicit active level isolates reads and invalidateTarget.
		board.setActiveLevel(OVERWORLD);
		assertEquals(overworld, board.threatFor(target, 150, 100).orElseThrow());
		assertEquals(1, board.threatsInRadius(new Vec3(0, 64, 0), 8, 150, 100).size());
		assertTrue(board.invalidateTarget(target));
		assertTrue(board.threatFor(target, OVERWORLD, 150, 100).isEmpty());
		assertTrue(board.threatFor(target, NETHER, 150, 100).isPresent());

		board.setActiveLevel(NETHER);
		assertEquals(nether, board.threatFor(target, 150, 100).orElseThrow());
		assertTrue(board.invalidateTarget(target, NETHER));
		assertTrue(board.threatFor(target, NETHER, 150, 100).isEmpty());
	}
}

