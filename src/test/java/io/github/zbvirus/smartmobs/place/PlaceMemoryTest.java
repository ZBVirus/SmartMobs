package io.github.zbvirus.smartmobs.place;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.github.zbvirus.smartmobs.place.PlaceMemory.Spot;

/**
 * The pure place memory store: forming a spot at the threshold, same-type-only counting,
 * decay by time, newest death extension, oldest-first eviction, session reset and point and
 * segment lookups. No Minecraft class is involved.
 */
class PlaceMemoryTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final String NETHER = "minecraft:the_nether";
	private static final String ZOMBIE = "minecraft:zombie";
	private static final String SKELETON = "minecraft:skeleton";
	private static final List<String> SKIPPED = List.of("minecraft:wither", "minecraft:warden",
			"minecraft:zombified_piglin");

	private static PlaceMemoryTuning tuning(int radius, int radiusHigh, int decaySeconds, int decaySecondsHigh,
			int threshold, int maxSpots) {
		return new PlaceMemoryTuning(true, radius, radiusHigh, decaySeconds, decaySecondsHigh, threshold, 20, 16, 1.0,
				100, List.of(2, 4), maxSpots, 16, SKIPPED);
	}

	private static PlaceMemoryTuning defaults() {
		return tuning(8, 12, 300, 600, 3, 256);
	}

	@Test
	void aSpotFormsAtTheThresholdAndNotBelowIt() {
		PlaceMemory memory = new PlaceMemory();
		PlaceMemoryTuning tuning = defaults();

		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 0, 2, tuning);
		memory.recordDeath(OVERWORLD, ZOMBIE, 1, 0, 0, 10, 2, tuning);
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 0, 0, 10, 8).isEmpty(),
				"two deaths must not form a spot at threshold 3");
		assertEquals(0, memory.activeSpotCount(10));

		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 2, 20, 2, tuning);
		assertEquals(1, memory.activeSpotCount(20));
		Spot spot = memory.activeSpotNear(OVERWORLD, ZOMBIE, 0, 0, 20, 8).orElseThrow();
		assertTrue(spot.active());
		assertEquals(3, spot.deaths());
		assertEquals(ZOMBIE, spot.typeId());
		assertEquals(OVERWORLD, spot.dimension());
		assertEquals(8.0, spot.radius(), 1.0e-9);
		assertEquals(6000L, spot.decayTicks());
	}

	@Test
	void onlyTheSameTypeAndDimensionCountTogether() {
		PlaceMemory memory = new PlaceMemory();
		PlaceMemoryTuning tuning = defaults();

		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 0, 2, tuning);
		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 1, 10, 2, tuning);
		memory.recordDeath(OVERWORLD, SKELETON, 0, 0, 0, 20, 2, tuning);
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 0, 0, 20, 8).isEmpty());
		assertTrue(memory.activeSpotNear(OVERWORLD, SKELETON, 0, 0, 20, 8).isEmpty());

		memory.recordDeath(OVERWORLD, SKELETON, 0, 0, 2, 30, 2, tuning);
		memory.recordDeath(OVERWORLD, SKELETON, 0, 0, 3, 40, 2, tuning);
		assertTrue(memory.activeSpotNear(OVERWORLD, SKELETON, 0, 0, 40, 8).isPresent());
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 0, 0, 40, 8).isEmpty(),
				"the two zombies are still below the threshold");

		PlaceMemory otherDimension = new PlaceMemory();
		otherDimension.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 0, 2, tuning);
		otherDimension.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 10, 2, tuning);
		otherDimension.recordDeath(NETHER, ZOMBIE, 0, 0, 0, 20, 2, tuning);
		assertEquals(0, otherDimension.activeSpotCount(20), "deaths in different dimensions must not combine");
	}

	@Test
	void aDeathOutsideTheRadiusStartsAnotherPendingSpot() {
		PlaceMemory memory = new PlaceMemory();
		PlaceMemoryTuning tuning = tuning(8, 12, 300, 600, 2, 256);

		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 0, 2, tuning);
		memory.recordDeath(OVERWORLD, ZOMBIE, 8.1, 0, 0, 10, 2, tuning);
		assertEquals(0, memory.activeSpotCount(10), "a death more than the radius away is another neighbourhood");
		assertEquals(2, memory.size());

		memory.recordDeath(OVERWORLD, ZOMBIE, 8.0, 0, 0, 20, 2, tuning);
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 8.0, 0, 20, 8).isPresent(),
				"a death exactly at the radius of the earlier spot joins it");
	}

	@Test
	void aSpotExpiresWhenItsNewestDeathDecaysAndANewDeathExtendsIt() {
		PlaceMemory memory = new PlaceMemory();
		PlaceMemoryTuning tuning = tuning(8, 12, 1, 1, 3, 256);

		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 0, 2, tuning);
		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 5, 2, tuning);
		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 10, 2, tuning);
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 0, 0, 29, 8).isPresent(),
				"the spot is still active one tick before its newest death decays");
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 0, 0, 30, 8).isEmpty(),
				"a spot expires exactly when its newest death reaches the decay time");

		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 20, 2, tuning);
		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 25, 2, tuning);
		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 29, 2, tuning);
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 0, 0, 48, 8).isPresent());
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 0, 0, 49, 8).isEmpty());
	}

	@Test
	void oldDeathsDoNotCountTowardTheThresholdOnceDecayed() {
		PlaceMemory memory = new PlaceMemory();
		PlaceMemoryTuning tuning = tuning(8, 12, 1, 1, 3, 256);

		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 0, 2, tuning);
		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 5, 2, tuning);
		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 20, 2, tuning);
		assertEquals(0, memory.activeSpotCount(20),
				"the deaths at 0 and 5 decayed before the third death, so there is no spot yet");
		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 21, 2, tuning);
		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 22, 2, tuning);
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 0, 0, 22, 8).isPresent());
	}

	@Test
	void theOldestSpotIsEvictedAtTheCap() {
		PlaceMemory memory = new PlaceMemory();
		PlaceMemoryTuning tuning = tuning(8, 12, 300, 600, 1, 2);

		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 100, 2, tuning);
		memory.recordDeath(OVERWORLD, ZOMBIE, 100, 0, 0, 200, 2, tuning);
		assertEquals(2, memory.size());
		memory.recordDeath(OVERWORLD, ZOMBIE, 200, 0, 0, 300, 2, tuning);

		assertEquals(2, memory.size());
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 0, 0, 300, 8).isEmpty(),
				"the oldest spot was evicted at the cap");
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 100, 0, 300, 8).isPresent());
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 200, 0, 300, 8).isPresent());
	}

	@Test
	void clearingTheMemoryDropsEverySpot() {
		PlaceMemory memory = new PlaceMemory();
		PlaceMemoryTuning tuning = defaults();

		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 0, 2, tuning);
		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 1, 2, tuning);
		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 2, 2, tuning);
		assertEquals(1, memory.activeSpotCount(2));

		memory.clear();
		assertEquals(0, memory.size());
		assertEquals(0, memory.activeSpotCount(2));
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 0, 0, 2, 8).isEmpty());

		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 3, 2, tuning);
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 0, 0, 3, 8).isEmpty(),
				"nothing survived the session reset");
	}

	@Test
	void aPointMustBeCloserThanTheRadiusToCountAsInsideTheSpot() {
		PlaceMemory memory = new PlaceMemory();
		PlaceMemoryTuning tuning = tuning(8, 12, 300, 600, 1, 256);
		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 0, 2, tuning);

		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 7.9, 0, 10, 8).isPresent());
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 8.0, 0, 10, 8).isEmpty(),
				"a candidate exactly at the radius is not closer than the radius");
		assertTrue(memory.activeSpotNear(OVERWORLD, ZOMBIE, 6.0, 6.0, 10, 8).isEmpty());
		assertEquals(List.of(ZOMBIE), List.copyOf(memory.activeTypesNear(OVERWORLD, 0, 0, 10, 8)));
		assertTrue(memory.activeTypesNear(OVERWORLD, 100, 100, 10, 8).isEmpty());
	}

	@Test
	void anActiveSpotOnTheLineSegmentIsFoundAndOneBesideItIsNot() {
		PlaceMemory memory = new PlaceMemory();
		PlaceMemoryTuning tuning = tuning(2, 2, 300, 600, 1, 256);
		memory.recordDeath(OVERWORLD, ZOMBIE, 5, 0, 0, 0, 2, tuning);
		memory.recordDeath(OVERWORLD, ZOMBIE, 5, 0, 10, 1, 2, tuning);

		Spot onLine = memory.activeSpotOnSegment(OVERWORLD, ZOMBIE, 0, 0, 10, 0, 2, 2).orElseThrow();
		assertEquals(0.0, onLine.z(), 1.0e-9);
		assertTrue(memory.activeSpotOnSegment(OVERWORLD, ZOMBIE, 0, 5, 10, 5, 2, 2).isEmpty());
		assertTrue(memory.activeSpotOnSegment(OVERWORLD, SKELETON, 0, 0, 10, 0, 2, 2).isEmpty());
		assertTrue(memory.activeSpotOnSegment(OVERWORLD, ZOMBIE, 0, 3, 10, 3, 2, 2).isEmpty(),
				"a line 3 blocks away misses a radius 2 spot");
		assertTrue(memory.activeSpotOnSegment(OVERWORLD, ZOMBIE, 0, 1.9, 10, 1.9, 2, 2).isPresent());
	}

	@Test
	void lookingUpAByIdSpotStopsAfterEvictionOrDecay() {
		PlaceMemory memory = new PlaceMemory();
		PlaceMemoryTuning tuning = tuning(8, 12, 300, 600, 1, 2);
		memory.recordDeath(OVERWORLD, ZOMBIE, 0, 0, 0, 0, 2, tuning);
		Spot first = memory.activeSpotNear(OVERWORLD, ZOMBIE, 0, 0, 0, 8).orElseThrow();
		memory.recordDeath(OVERWORLD, ZOMBIE, 100, 0, 0, 10, 2, tuning);
		memory.recordDeath(OVERWORLD, ZOMBIE, 200, 0, 0, 20, 2, tuning);

		assertTrue(memory.activeSpot(first.id(), 25).isEmpty(), "the oldest spot was evicted");
		Spot latest = memory.activeSpotNear(OVERWORLD, ZOMBIE, 200, 0, 20, 8).orElseThrow();
		assertTrue(memory.activeSpot(latest.id(), 25).isPresent());
		assertFalse(memory.activeSpot(latest.id(), 20 + 6000).isPresent(), "the spot decayed");
	}
}
