package io.github.zbvirus.smartmobs.gametest;

import java.util.UUID;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;

import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.memory.MobMemory;

/**
 * The memory store on a real server: the entity unload event of Fabric removes the record
 * of an entity that leaves its level, and a mob is always given the same record. The tests
 * of one batch run at the same time and share the store, so they only check their own mob's
 * record; how many records the store holds is covered by the unit tests.
 */
public class MemoryGameTest extends IsolatedGameTest {
	private static final String MEMORY_UNLOAD = "smartmobs-gametest:memory_unload";
	private static final String MEMORY_LOOKUP = "smartmobs-gametest:memory_lookup";
	private static final String MEMORY_LAST_SEEN = "smartmobs-gametest:memory_last_seen";
	@GameTest(environment = MEMORY_UNLOAD, maxTicks = 1800)
	public void recordIsRemovedWhenTheEntityLeavesTheLevel(GameTestHelper context) {
		MemoryStore store = MemoryStore.of(context.getLevel().getServer());
		Mob mob = context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(2, 0, 2));
		MobMemory memory = MemoryStore.memory(mob);

		context.assertTrue(store.get(mob.getUUID()) == memory, "The record of the mob is the one the store holds");

		context.discard(mob);

		// The unload reaches the store when the level processes the removal, in this tick or the next.
		GameTestWait.waitFor(context, "the record of the removed entity to be dropped",
				() -> store.get(mob.getUUID()) == null, 200, context::succeed);
	}

	@GameTest(environment = MEMORY_LOOKUP, maxTicks = 1800)
	public void repeatedLookupsDoNotGrowTheStore(GameTestHelper context) {
		MemoryStore store = MemoryStore.of(context.getLevel().getServer());
		Mob mob = context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(2, 0, 2));
		MobMemory first = MemoryStore.memory(mob);

		for (int i = 0; i < 100; i++) {
			context.assertTrue(MemoryStore.memory(mob) == first, "Every lookup returns the same record");
		}

		context.assertTrue(store.get(mob.getUUID()) == first, "One hundred lookups of one mob leave one record in the store");
		context.assertTrue(MemoryStore.of(context.getLevel().getServer()) == store, "The server has one store");
		context.succeed();
	}

	@GameTest(environment = MEMORY_LAST_SEEN, maxTicks = 1800)
	public void lastSeenSurvivesRemovalOfTheNewestRecord(GameTestHelper context) {
		MemoryStore store = MemoryStore.of(context.getLevel().getServer());
		Mob newest = context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(2, 0, 2));
		Mob older = context.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(4, 0, 2));
		UUID target = UUID.randomUUID();
		BlockPos olderPos = new BlockPos(1, 2, 3);
		BlockPos newestPos = new BlockPos(4, 5, 6);
		long now = context.getLevel().getServer().overworld().getGameTime();
		store.getOrCreate(newest.getUUID()).rememberLastSeen(newestPos, target, now + 10);
		store.getOrCreate(older.getUUID()).rememberLastSeen(olderPos, target, now);
		context.assertTrue(new MemoryStore.LastSeen(newestPos, now + 10).equals(store.lastSeen(target)),
				"The newest record should be indexed first");

		context.discard(newest);

		GameTestWait.waitFor(context, "the newest record to be removed",
				() -> store.get(newest.getUUID()) == null, 200, () -> {
					context.assertTrue(new MemoryStore.LastSeen(olderPos, now).equals(store.lastSeen(target)),
							"The older live record should keep the target index when the newest record is removed");
					context.assertTrue(store.lastSeen(target) != null,
							"The last-seen position of the older record must survive");
					context.succeed();
				});
	}
}
