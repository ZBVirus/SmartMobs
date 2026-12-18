package io.github.zbvirus.smartmobs.memory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import net.minecraft.core.BlockPos;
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
	void theMostRecentLastSeenPositionIsKeptPerTarget() {
		MemoryStore store = new MemoryStore();
		UUID target = UUID.fromString("00000000-0000-0000-0000-000000000010");
		UUID otherTarget = UUID.fromString("00000000-0000-0000-0000-000000000011");
		BlockPos older = new BlockPos(1, 2, 3);
		BlockPos newer = new BlockPos(4, 5, 6);
		BlockPos other = new BlockPos(7, 8, 9);
		store.getOrCreate(MOB).rememberLastSeen(older, target, 100);
		store.getOrCreate(OTHER_MOB).rememberLastSeen(newer, target, 200);
		store.getOrCreate(MOB).rememberLastSeen(other, otherTarget, 300);

		assertEquals(new MemoryStore.LastSeen(newer, 200), store.lastSeen(target));
		assertEquals(new MemoryStore.LastSeen(other, 300), store.lastSeen(otherTarget));
		assertNull(store.lastSeen(OTHER_MOB));

		store.getOrCreate(OTHER_MOB).forgetLastSeen();
		assertNull(store.lastSeen(target), "forgetting the record that set the newest entry clears it");
		assertEquals(new MemoryStore.LastSeen(other, 300), store.lastSeen(otherTarget));
	}

	@Test
	void removingARecordRemovesItsLastSeenEntry() {
		MemoryStore store = new MemoryStore();
		UUID target = UUID.fromString("00000000-0000-0000-0000-000000000010");
		BlockPos position = new BlockPos(1, 2, 3);
		store.getOrCreate(MOB).rememberLastSeen(position, target, 100);

		store.remove(MOB);

		assertNull(store.lastSeen(target));
	}

	@Test
	void removingTheNewestRecordFallsBackToTheNewestRemainingLastSeenEntry() {
		MemoryStore store = new MemoryStore();
		UUID target = UUID.fromString("00000000-0000-0000-0000-000000000010");
		BlockPos older = new BlockPos(1, 2, 3);
		BlockPos newest = new BlockPos(4, 5, 6);
		store.getOrCreate(MOB).rememberLastSeen(newest, target, 100);
		store.getOrCreate(OTHER_MOB).rememberLastSeen(older, target, 90);

		assertEquals(new MemoryStore.LastSeen(newest, 100), store.lastSeen(target));
		assertTrue(store.remove(MOB), "the newest record existed");

		assertEquals(new MemoryStore.LastSeen(older, 90), store.lastSeen(target),
				"the remaining live record still holds an older valid last-seen entry");

		assertTrue(store.remove(OTHER_MOB));
		assertNull(store.lastSeen(target), "removing the last record clears the target index");
	}

	@Test
	void replacingTheLastSeenTargetReplacesTheTargetIndex() {
		MemoryStore store = new MemoryStore();
		UUID target = UUID.fromString("00000000-0000-0000-0000-000000000010");
		UUID otherTarget = UUID.fromString("00000000-0000-0000-0000-000000000011");
		store.getOrCreate(MOB).rememberLastSeen(new BlockPos(1, 2, 3), target, 100);
		store.getOrCreate(MOB).rememberLastSeen(new BlockPos(4, 5, 6), otherTarget, 200);

		assertNull(store.lastSeen(target));
		assertEquals(new MemoryStore.LastSeen(new BlockPos(4, 5, 6), 200), store.lastSeen(otherTarget));
	}

	@Test
	void clearingDropsTheLastSeenIndexToo() {
		MemoryStore store = new MemoryStore();
		UUID target = UUID.fromString("00000000-0000-0000-0000-000000000010");
		store.getOrCreate(MOB).rememberLastSeen(new BlockPos(1, 2, 3), target, 100);

		store.clear();

		assertNull(store.lastSeen(target));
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
