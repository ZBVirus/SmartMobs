package dev.zbvirus.smartmobs.mc.debug;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.mc.mixin.EntityDebugAccessor;
import dev.zbvirus.smartmobs.runtime.LevelRuntime;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;

/**
 * Sends per-player, client-only custom-name metadata packets so focused mobs display a
 * label ({@code Mira Hollow — Name} in names mode, {@code #tag Name} in UUID mode)
 * only for the debug player who selected them.
 *
 * <p>The server entity's custom name, visibility, glow, and persistence are never
 * changed. Each refresh overrides only the receiving client's synced custom-name values
 * for that entity id; clearing focus, disabling the labels channel/debug, disconnecting,
 * or stopping resets that client to the entity's real server custom-name values.
 */
final class DebugLabelManager {
	private final Map<UUID, Map<UUID, Integer>> applied = new HashMap<>();
	private final Map<UUID, Long> lastRefreshTick = new HashMap<>();

	/** Synchronizes labels for one online player immediately (also resets stale labels). */
	void syncPlayer(ServerDebugManager manager, ServerPlayer player) {
		if (player == null) {
			return;
		}
		UUID playerId = player.getUUID();
		Map<UUID, Integer> previous = applied.getOrDefault(playerId, Map.of());
		Map<UUID, Integer> desired = new LinkedHashMap<>();

		boolean show = manager.isDebugEnabled(playerId) && manager.channelsFor(playerId).labels();
		if (show && player.level() instanceof ServerLevel level) {
			DebugTagProvider provider = manager.tagProviderFor(playerId);
			Set<UUID> focus = manager.focusedMobs(playerId);
			int checked = 0;
			for (UUID mobId : focus) {
				if (checked >= DebugFocusPolicy.MAX_FOCUSED_ENTITY_IDS) {
					break;
				}
				checked++;
				Entity entity = resolveTarget(level, mobId);
				if (!isShowable(player, level, entity)) {
					continue;
				}
				desired.put(mobId, entity.getId());
				sendLabel(player, entity, mobId, provider);
			}
		}

		for (Map.Entry<UUID, Integer> entry : previous.entrySet()) {
			UUID mobId = entry.getKey();
			if (desired.containsKey(mobId) && desired.get(mobId).equals(entry.getValue())) {
				continue;
			}
			resetEntry(player, mobId, entry.getValue());
		}

		if (desired.isEmpty()) {
			applied.remove(playerId);
		} else {
			applied.put(playerId, desired);
		}
	}

	/** Periodic bounded refresh for the labels channel, called on the marker interval. */
	void tick(ServerDebugManager manager, MinecraftServer srv, long now, long interval) {
		for (ServerPlayer player : srv.getPlayerList().getPlayers()) {
			UUID playerId = player.getUUID();
			boolean show = manager.isDebugEnabled(playerId)
					&& manager.channelsFor(playerId).labels()
					&& !manager.focusedMobs(playerId).isEmpty();
			if (!show) {
				if (applied.containsKey(playerId)) {
					syncPlayer(manager, player);
				}
				lastRefreshTick.remove(playerId);
				continue;
			}
			Long last = lastRefreshTick.get(playerId);
			if (last != null && now - last < interval) {
				continue;
			}
			syncPlayer(manager, player);
			lastRefreshTick.put(playerId, now);
		}
		// Drop refresh timestamps for players no longer online.
		lastRefreshTick.keySet().removeIf(id -> srv.getPlayerList().getPlayer(id) == null);
	}

	/** Resets all labels for a player and forgets its tracking state (disconnect/join). */
	void clearPlayer(UUID playerId) {
		if (playerId == null) {
			return;
		}
		applied.remove(playerId);
		lastRefreshTick.remove(playerId);
	}

	/**
	 * Best-effort reset of every applied per-player label to actual server values, used
	 * before server stopping clears manager state.
	 */
	void resetAll(MinecraftServer srv, ServerDebugManager manager) {
		if (srv != null) {
			for (UUID playerId : new ArrayList<>(applied.keySet())) {
				ServerPlayer player = srv.getPlayerList().getPlayer(playerId);
				if (player == null) {
					continue;
				}
				Map<UUID, Integer> entries = applied.remove(playerId);
				if (entries != null) {
					for (Map.Entry<UUID, Integer> entry : entries.entrySet()) {
						resetEntry(player, entry.getKey(), entry.getValue());
					}
				}
			}
		}
		applied.clear();
		lastRefreshTick.clear();
	}

	void clearAll() {
		applied.clear();
		lastRefreshTick.clear();
	}

	private static Entity resolveTarget(ServerLevel level, UUID mobId) {
		LevelRuntime runtime = SmartMobsRuntime.get().levelRuntimeIfPresent(level);
		Entity entity = runtime == null ? null : runtime.findEntity(mobId);
		if (entity != null && entity.level() == level && entity.getUUID().equals(mobId)) {
			return entity;
		}
		return null;
	}

	private static Entity resolveApplied(ServerLevel level, UUID mobId, int entityId) {
		Entity entity = resolveTarget(level, mobId);
		if (entity != null) {
			return entity;
		}
		Entity byId = level.getEntity(entityId);
		if (byId != null && byId.level() == level && byId.getUUID().equals(mobId)) {
			return byId;
		}
		return null;
	}

	private static boolean isShowable(ServerPlayer player, ServerLevel level, Entity entity) {
		if (entity == null || entity.level() != level || entity.isRemoved() || !entity.isAlive()) {
			return false;
		}
		ChunkPos pos = entity.chunkPosition();
		return level.getChunkSource().chunkMap.isChunkTracked(player, pos.x(), pos.z());
	}

	private static void sendLabel(ServerPlayer player, Entity entity, UUID mobId,
			DebugTagProvider provider) {
		String text = DebugFormat.labelText(mobId, entity.getName().getString(), provider);
		sendData(player, entity.getId(), Optional.of(Component.literal(text)), true);
	}

	private static void resetEntry(ServerPlayer player, UUID mobId, int entityId) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		Entity entity = resolveApplied(level, mobId, entityId);
		if (entity == null) {
			// Entity is unloaded/removed or in another level; the client no longer has it.
			return;
		}
		Optional<Component> actualName = entity.getEntityData()
				.get(EntityDebugAccessor.smartmobs$customNameData());
		Boolean actualVisible = entity.getEntityData()
				.get(EntityDebugAccessor.smartmobs$customNameVisibleData());
		sendData(player, entity.getId(), actualName, Boolean.TRUE.equals(actualVisible));
	}

	private static void sendData(ServerPlayer player, int entityId, Optional<Component> name,
			boolean visible) {
		List<SynchedEntityData.DataValue<?>> values = new ArrayList<>(2);
		values.add(SynchedEntityData.DataValue.create(
				EntityDebugAccessor.smartmobs$customNameData(), name));
		values.add(SynchedEntityData.DataValue.create(
				EntityDebugAccessor.smartmobs$customNameVisibleData(), visible));
		player.connection.send(new ClientboundSetEntityDataPacket(entityId, values));
	}
}
