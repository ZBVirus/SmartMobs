package dev.zbvirus.smartmobs.mc.debug;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Pure, Minecraft-free cooldown bookkeeping for debug output.
 *
 * <p>Cooldowns are expressed in game ticks; a cooldown of zero (or negative) allows
 * every event. State is keyed per player, and for entity messages additionally per
 * entity, so one noisy mob cannot silence another. Expired entries are pruned and both
 * maps are hard-capped so long-running sessions cannot grow them without bound.
 */
public final class DebugThrottle {
	public static final int MAX_ENTITY_ENTRIES = 4096;
	public static final int MAX_CHAT_ENTRIES = 256;

	private final Map<EntityKey, Entry> lastEntityMessage = new HashMap<>();
	private final Map<UUID, Entry> lastChat = new HashMap<>();

	public boolean allowEntityMessage(UUID playerId, UUID entityId, long gameTime, int cooldownTicks) {
		Objects.requireNonNull(playerId, "playerId");
		Objects.requireNonNull(entityId, "entityId");
		EntityKey key = new EntityKey(playerId, entityId);
		Entry last = lastEntityMessage.get(key);
		if (allows(last, gameTime, cooldownTicks)) {
			if (!lastEntityMessage.containsKey(key) && lastEntityMessage.size() >= MAX_ENTITY_ENTRIES) {
				pruneEntityMessages(gameTime);
				if (lastEntityMessage.size() >= MAX_ENTITY_ENTRIES) {
					evictOldestEntityMessage();
				}
			}
			lastEntityMessage.put(key, new Entry(gameTime, Math.max(0, cooldownTicks)));
			return true;
		}
		return false;
	}

	public boolean allowChat(UUID playerId, long gameTime, int cooldownTicks) {
		Objects.requireNonNull(playerId, "playerId");
		Entry last = lastChat.get(playerId);
		if (allows(last, gameTime, cooldownTicks)) {
			if (!lastChat.containsKey(playerId) && lastChat.size() >= MAX_CHAT_ENTRIES) {
				pruneChat(gameTime);
				if (lastChat.size() >= MAX_CHAT_ENTRIES) {
					evictOldestChat();
				}
			}
			lastChat.put(playerId, new Entry(gameTime, Math.max(0, cooldownTicks)));
			return true;
		}
		return false;
	}

	private static boolean allows(Entry last, long gameTime, int cooldownTicks) {
		if (cooldownTicks <= 0 || last == null) {
			return true;
		}
		return gameTime < last.tick() || gameTime - last.tick() >= cooldownTicks;
	}

	/** Removes expired entries for all players; returns the number of removed entries. */
	public int prune(long gameTime) {
		return pruneEntityMessages(gameTime) + pruneChat(gameTime);
	}

	private int pruneEntityMessages(long gameTime) {
		int removed = 0;
		Iterator<Map.Entry<EntityKey, Entry>> iterator = lastEntityMessage.entrySet().iterator();
		while (iterator.hasNext()) {
			if (iterator.next().getValue().expired(gameTime)) {
				iterator.remove();
				removed++;
			}
		}
		return removed;
	}

	private int pruneChat(long gameTime) {
		int removed = 0;
		Iterator<Map.Entry<UUID, Entry>> iterator = lastChat.entrySet().iterator();
		while (iterator.hasNext()) {
			if (iterator.next().getValue().expired(gameTime)) {
				iterator.remove();
				removed++;
			}
		}
		return removed;
	}

	private void evictOldestEntityMessage() {
		EntityKey oldestKey = null;
		long oldestTick = Long.MAX_VALUE;
		for (Map.Entry<EntityKey, Entry> entry : lastEntityMessage.entrySet()) {
			if (entry.getValue().tick() < oldestTick) {
				oldestTick = entry.getValue().tick();
				oldestKey = entry.getKey();
			}
		}
		if (oldestKey != null) {
			lastEntityMessage.remove(oldestKey);
		}
	}

	private void evictOldestChat() {
		UUID oldestKey = null;
		long oldestTick = Long.MAX_VALUE;
		for (Map.Entry<UUID, Entry> entry : lastChat.entrySet()) {
			if (entry.getValue().tick() < oldestTick) {
				oldestTick = entry.getValue().tick();
				oldestKey = entry.getKey();
			}
		}
		if (oldestKey != null) {
			lastChat.remove(oldestKey);
		}
	}

	public void clearPlayer(UUID playerId) {
		if (playerId == null) {
			return;
		}
		lastChat.remove(playerId);
		Iterator<Map.Entry<EntityKey, Entry>> iterator = lastEntityMessage.entrySet().iterator();
		while (iterator.hasNext()) {
			if (iterator.next().getKey().playerId().equals(playerId)) {
				iterator.remove();
			}
		}
	}

	public void clearAll() {
		lastEntityMessage.clear();
		lastChat.clear();
	}

	int entityEntryCount() {
		return lastEntityMessage.size();
	}

	int chatEntryCount() {
		return lastChat.size();
	}

	private record EntityKey(UUID playerId, UUID entityId) {
	}

	private record Entry(long tick, int cooldownTicks) {
		boolean expired(long now) {
			if (cooldownTicks <= 0 || now < tick) {
				return true;
			}
			return now - tick >= cooldownTicks;
		}
	}
}
