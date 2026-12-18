package io.github.zbvirus.smartmobs.memory;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;

/**
 * The memory records of one server, looked up by the mob's UUID and created the first time
 * a mechanic asks for a mob.
 *
 * <p>The store does not leak. A record is removed when its entity leaves its level, unloaded
 * or removed, through the entity unload event. Every record is dropped when the server stops,
 * and a store is never used for a second server: the game tests start several servers in one
 * process, so the store of the running server is bound to that server object and replaced
 * when another server asks.
 *
 * <p>Cost: one map lookup per access and one map removal per entity that leaves a level.
 * The store never scans entities.
 *
 * <p>The map itself needs no Minecraft class, so the unit tests cover it without a server.
 */
public final class MemoryStore {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();

	/** The store of the server that asked last. Only the server thread touches it. */
	static final ServerBinding BINDING = new ServerBinding();

	private final Map<UUID, MobMemory> records = new HashMap<>();
	private final Map<UUID, IndexedLastSeen> lastSeenByTarget = new HashMap<>();

	/** The most recent last-seen position stored for a target, with the game time it was seen. */
	public record LastSeen(BlockPos position, long time) {
		public LastSeen {
			Objects.requireNonNull(position, "position");
			if (time < 0) {
				throw new IllegalArgumentException("The game time must not be negative: " + time);
			}
		}
	}

	private record IndexedLastSeen(UUID mob, BlockPos position, long time) {
	}

	/**
	 * Registers the entity unload and server stop hooks. Called once per server start from
	 * the server entrypoint; the hooks themselves are registered only once per process.
	 */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerEntityEvents.ENTITY_UNLOAD.register(
					(entity, level) -> of(level.getServer()).remove(entity.getUUID()));
			ServerLifecycleEvents.SERVER_STOPPED.register(server -> BINDING.drop(server));
		}
	}

	/**
	 * The records of the server.
	 *
	 * @throws NullPointerException if the server is null
	 */
	public static MemoryStore of(MinecraftServer server) {
		return BINDING.store(Objects.requireNonNull(server, "server"));
	}

	/**
	 * The memory record of a mob, created on the first call for that mob.
	 *
	 * @throws NullPointerException     if the mob is null
	 * @throws IllegalStateException if the mob is not on a server level
	 */
	public static MobMemory memory(LivingEntity mob) {
		Objects.requireNonNull(mob, "mob");
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			throw new IllegalStateException("A mob needs a server level to have a memory record");
		}

		return of(server).getOrCreate(mob.getUUID());
	}

	/** The record of the mob, or null if the mob has none. */
	public MobMemory get(UUID mob) {
		return records.get(mob);
	}

	/** The record of the mob, created on the first call for it. */
	public MobMemory getOrCreate(UUID mob) {
		return records.computeIfAbsent(mob, id -> new MobMemory(id, new LastSeenSink()));
	}

	/**
	 * The most recent last-seen position stored in any record for the target, or null if no
	 * record has seen it. Cheap: one map lookup by the target's UUID.
	 */
	public LastSeen lastSeen(UUID target) {
		IndexedLastSeen seen = lastSeenByTarget.get(target);
		return seen == null ? null : new LastSeen(seen.position(), seen.time());
	}

	/**
	 * Removes the record of the mob.
	 *
	 * @return whether there was a record to remove
	 */
	public boolean remove(UUID mob) {
		MobMemory record = records.remove(mob);
		if (record == null) {
			return false;
		}
		UUID target = record.lastSeenTarget();
		record.forgetLastSeen();
		if (target != null && !lastSeenByTarget.containsKey(target)) {
			reindexLastSeen(target);
		}
		return true;
	}

	/** Finds the newest remaining last-seen entry for the target after its indexed record was removed. */
	private void reindexLastSeen(UUID target) {
		IndexedLastSeen newest = null;
		for (Map.Entry<UUID, MobMemory> entry : records.entrySet()) {
			MobMemory memory = entry.getValue();
			if (!target.equals(memory.lastSeenTarget())) {
				continue;
			}
			long time = memory.lastSeenTime();
			if (newest == null || time > newest.time()) {
				newest = new IndexedLastSeen(entry.getKey(), memory.storedLastSeenPosition(), time);
			}
		}
		if (newest == null) {
			lastSeenByTarget.remove(target);
		} else {
			lastSeenByTarget.put(target, newest);
		}
	}

	/** Removes every record. */
	public void clear() {
		records.clear();
		lastSeenByTarget.clear();
	}

	/** How many records the store holds. */
	public int size() {
		return records.size();
	}

	/** Keeps the per-target newest last-seen index up to date as the records change. */
	private final class LastSeenSink implements MobMemory.LastSeenSink {
		@Override
		public void lastSeenRemembered(UUID mob, UUID target, BlockPos position, long now) {
			IndexedLastSeen existing = lastSeenByTarget.get(target);
			if (existing == null || now >= existing.time()) {
				lastSeenByTarget.put(target, new IndexedLastSeen(mob, position, now));
			}
		}

		@Override
		public void lastSeenForgotten(UUID mob, UUID target, long time) {
			IndexedLastSeen existing = lastSeenByTarget.get(target);
			if (existing != null && existing.mob().equals(mob) && existing.time() == time) {
				lastSeenByTarget.remove(target);
			}
		}
	}

	/**
	 * Holds the store of one server at a time. The server is compared by identity, and the
	 * class does not name the Minecraft type so that its rule is tested without a server.
	 */
	static final class ServerBinding {
		private Object server;
		private MemoryStore store = new MemoryStore();

		/** The store of the server: a new, empty one for a server that is not the current one. */
		MemoryStore store(Object server) {
			if (server != this.server) {
				this.server = server;
				this.store = new MemoryStore();
			}

			return this.store;
		}

		/** Drops the store of the server when the server is the current one. */
		void drop(Object server) {
			if (server == this.server) {
				this.server = null;
				this.store = new MemoryStore();
			}
		}
	}
}
