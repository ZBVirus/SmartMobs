package io.github.zbvirus.smartmobs.memory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * The store's records and its rule of one store per server. The map is tested directly and
 * the per-server rule through {@link MemoryStore.ServerBinding}, which takes the server as
 * an opaque object; the game tests cover the entity unload event on a running server.
 */
class MemoryStoreTest {
	private static final UUID MOB = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID OTHER_MOB = UUID.fromString("00000000-0000-0000-0000-000000000002");

	@Test
	void aLookupCreatesARecordOnce() {
		MemoryStore store = new MemoryStore();
		assertNull(store.get(MOB), "there is no record before the first lookup");

		MobMemory first = store.getOrCreate(MOB);
		MobMemory second = store.getOrCreate(MOB);

		assertSame(first, second);
		assertSame(first, store.get(MOB));
		assertEquals(1, store.size());
	}

	@Test
	void eachMobHasItsOwnRecord() {
		MemoryStore store = new MemoryStore();

		MobMemory mine = store.getOrCreate(MOB);
		MobMemory theirs = store.getOrCreate(OTHER_MOB);

		assertNotSame(mine, theirs);
		assertEquals(2, store.size());
	}

	@Test
	void repeatedLookupsDoNotGrowTheStore() {
		MemoryStore store = new MemoryStore();

		for (int i = 0; i < 1000; i++) {
			store.getOrCreate(MOB);
		}

		assertEquals(1, store.size());
	}

	@Test
	void whatIsWrittenToARecordIsReadFromTheNextLookup() {
		MemoryStore store = new MemoryStore();
		store.getOrCreate(MOB).setGrudgeLevel(3);
		store.getOrCreate(MOB).setGrudgeAgeStep(7);

		assertTrue(store.getOrCreate(MOB).grudgeLevel() == 3);
		assertTrue(store.getOrCreate(MOB).grudgeAgeStep() == 7);
	}

	@Test
	void removalByEntityLeaveDropsTheRecordAndTheNextLookupCreatesANewOne() {
		MemoryStore store = new MemoryStore();
		MobMemory before = store.getOrCreate(MOB);

		assertTrue(store.remove(MOB), "the record existed");
		assertNull(store.get(MOB));
		assertEquals(0, store.size());
		assertFalse(store.remove(MOB), "there is nothing left to remove");

		assertNotSame(before, store.getOrCreate(MOB), "a record that left the level is not reused");
	}

	@Test
	void clearingDropsEveryRecord() {
		MemoryStore store = new MemoryStore();
		store.getOrCreate(MOB);
		store.getOrCreate(OTHER_MOB);

		store.clear();

		assertEquals(0, store.size());
		assertNull(store.get(MOB));
		assertNull(store.get(OTHER_MOB));
	}

	@Test
	void aNewStoreIsEmpty() {
		assertEquals(0, new MemoryStore().size());
	}

	@Test
	void theStoreIsBoundToOneServer() {
		MemoryStore.ServerBinding binding = new MemoryStore.ServerBinding();
		Object firstServer = new Object();

		MemoryStore first = binding.store(firstServer);
		first.getOrCreate(MOB);
		assertSame(first, binding.store(firstServer), "the same server keeps its records");
		assertEquals(1, first.size());
	}

	@Test
	void anotherServerGetsAFreshStore() {
		MemoryStore.ServerBinding binding = new MemoryStore.ServerBinding();
		Object firstServer = new Object();
		Object secondServer = new Object();
		binding.store(firstServer).getOrCreate(MOB);

		MemoryStore second = binding.store(secondServer);

		assertNotSame(binding.store(firstServer), second);
		assertEquals(0, second.size(), "nothing is carried over to the next server");
	}

	@Test
	void theServerStopDropsEveryRecord() {
		MemoryStore.ServerBinding binding = new MemoryStore.ServerBinding();
		Object server = new Object();
		binding.store(server).getOrCreate(MOB);

		binding.drop(server);

		assertEquals(0, binding.store(server).size(), "the store of a stopped server is empty");
	}

	@Test
	void droppingAnotherServerLeavesTheCurrentStoreAlone() {
		MemoryStore.ServerBinding binding = new MemoryStore.ServerBinding();
		Object server = new Object();
		MemoryStore store = binding.store(server);
		store.getOrCreate(MOB);

		binding.drop(new Object());

		assertSame(store, binding.store(server));
		assertEquals(1, store.size());
	}
}
