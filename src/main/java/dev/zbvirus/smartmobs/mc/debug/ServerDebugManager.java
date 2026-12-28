package dev.zbvirus.smartmobs.mc.debug;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

import dev.zbvirus.smartmobs.config.SmartMobsConfigManager;
import dev.zbvirus.smartmobs.core.api.DebugEvent;
import dev.zbvirus.smartmobs.core.api.DebugSink;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Server-side debug manager and {@link DebugSink}.
 *
 * <p>Debug output is strictly per-player opt-in. {@code debugDefault} applies to players
 * on join and toggling it in config applies live to all online players (enabling or
 * disabling their debug state and clearing their throttle entries). Action-bar messages
 * are throttled per player and entity by {@code debugMobStateCooldownTicks}; chat
 * messages are throttled per player by {@code debugChatCooldownTicks}. Leader markers
 * are subtle particles sent only to debug-enabled players; the entity itself is never
 * renamed, glowing, or tagged.
 */
public final class ServerDebugManager implements DebugSink {
	private static final ServerDebugManager INSTANCE = new ServerDebugManager();
	private static final UUID NON_ENTITY_KEY = new UUID(0L, 0L);

	private final Set<UUID> debugEnabled = ConcurrentHashMap.newKeySet();
	private final Map<UUID, Set<UUID>> debugFocus = new ConcurrentHashMap<>();
	private final DebugThrottle throttle = new DebugThrottle();
	private final Map<UUID, LeaderMarker> leaders = new ConcurrentHashMap<>();
	private final AtomicBoolean initialized = new AtomicBoolean();

	private volatile SmartMobsConfig config = SmartMobsConfig.defaults();
	private volatile boolean lastDebugDefault;
	private volatile MinecraftServer server;

	private ServerDebugManager() {
	}

	public static ServerDebugManager get() {
		return INSTANCE;
	}

	/** Registers lifecycle, connection, and tick listeners once. */
	public static ServerDebugManager initialize() {
		ServerDebugManager manager = INSTANCE;
		if (manager.initialized.compareAndSet(false, true)) {
			manager.registerEvents();
		}
		return manager;
	}

	private void registerEvents() {
		SmartMobsConfigManager configManager = SmartMobsConfigManager.getInstance();
		this.config = configManager.get();
		this.lastDebugDefault = this.config.debugDefault();
		configManager.addListener(this::onConfigChanged);

		ServerLifecycleEvents.SERVER_STARTED.register(this::onServerStarted);
		ServerLifecycleEvents.SERVER_STOPPING.register(srv -> clearAllState());
		ServerLifecycleEvents.SERVER_STOPPED.register(srv -> {
			clearAllState();
			this.server = null;
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, srv) -> {
			if (handler.player != null) {
				onPlayerJoin(handler.player);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, srv) -> {
			if (handler.player != null) {
				clearPlayer(handler.player.getUUID());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(this::onServerTick);
	}

	private synchronized void onConfigChanged(SmartMobsConfig snapshot) {
		this.config = snapshot;
		boolean newDefault = snapshot.debugDefault();
		boolean changed = DebugDefaultPolicy.isChange(this.lastDebugDefault, newDefault);
		this.lastDebugDefault = newDefault;
		if (!changed) {
			return;
		}
		MinecraftServer srv = this.server;
		if (srv == null) {
			// No world yet: keep the new default for future joins.
			return;
		}
		try {
			srv.executeIfPossible(() -> {
				if (this.server != srv || this.config.debugDefault() != newDefault) {
					return;
				}
				applyDebugDefaultToOnlinePlayers(srv, newDefault);
			});
		} catch (RejectedExecutionException e) {
			// Server is shutting down; no live players remain to update.
		}
	}

	private void applyDebugDefaultToOnlinePlayers(MinecraftServer srv, boolean enabled) {
		Component confirmation = Component.literal(DebugDefaultPolicy.confirmationMessage(enabled));
		for (ServerPlayer player : srv.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			boolean wasEnabled = debugEnabled.contains(id);
			throttle.clearPlayer(id);
			if (enabled) {
				debugEnabled.add(id);
			} else {
				debugEnabled.remove(id);
				debugFocus.remove(id);
			}
			if (DebugDefaultPolicy.affectsPlayer(wasEnabled, enabled)) {
				player.sendSystemMessage(confirmation);
			}
		}
	}

	private void onServerStarted(MinecraftServer srv) {
		clearAllState();
		this.server = srv;
	}

	private void onPlayerJoin(ServerPlayer player) {
		throttle.clearPlayer(player.getUUID());
		debugFocus.remove(player.getUUID());
		if (config.debugDefault()) {
			debugEnabled.add(player.getUUID());
		} else {
			debugEnabled.remove(player.getUUID());
		}
	}

	public boolean isDebugEnabled(UUID playerId) {
		return playerId != null && debugEnabled.contains(playerId);
	}

	public boolean isDebugEnabled(ServerPlayer player) {
		return player != null && isDebugEnabled(player.getUUID());
	}

	public boolean setDebugEnabled(ServerPlayer player, boolean enabled) {
		Objects.requireNonNull(player, "player");
		UUID id = player.getUUID();
		throttle.clearPlayer(id);
		if (enabled) {
			debugEnabled.add(id);
			return true;
		}
		debugEnabled.remove(id);
		debugFocus.remove(id);
		return false;
	}

	public boolean toggle(ServerPlayer player) {
		return setDebugEnabled(player, !isDebugEnabled(player));
	}

	/**
	 * Sets a player's focused mob ids. Normalizes (dedupes, bounds) the selection,
	 * clears the player's throttle, and enables debug for the player so targeting
	 * works in one step. An empty selection clears focus (shows all mobs). Returns
	 * the applied immutable focus set.
	 */
	public Set<UUID> setDebugFocus(ServerPlayer player, Collection<UUID> mobIds) {
		Objects.requireNonNull(player, "player");
		UUID playerId = player.getUUID();
		Set<UUID> normalized = DebugFocusPolicy.normalize(mobIds);
		throttle.clearPlayer(playerId);
		debugEnabled.add(playerId);
		if (normalized.isEmpty()) {
			debugFocus.remove(playerId);
		} else {
			debugFocus.put(playerId, normalized);
		}
		return normalized;
	}

	/** Clears focus while leaving debug enabled, returning to all nearby mobs. */
	public void clearDebugFocus(UUID playerId) {
		if (playerId == null) {
			return;
		}
		debugFocus.remove(playerId);
		throttle.clearPlayer(playerId);
	}

	/** Returns the player's immutable focus set; empty means show all nearby mobs. */
	public Set<UUID> focusedMobs(UUID playerId) {
		if (playerId == null) {
			return Set.of();
		}
		Set<UUID> focus = debugFocus.get(playerId);
		return focus == null ? Set.of() : focus;
	}

	public void clearPlayer(UUID playerId) {
		if (playerId == null) {
			return;
		}
		debugEnabled.remove(playerId);
		debugFocus.remove(playerId);
		throttle.clearPlayer(playerId);
	}

	public void clearAllState() {
		debugEnabled.clear();
		debugFocus.clear();
		throttle.clearAll();
		leaders.clear();
	}

	/** Returns a {@link DebugSink} scoped to one player for runtime callers. */
	public DebugSink sinkFor(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		return new PlayerDebugSink(this, player.getUUID());
	}

	@Override
	public boolean isEnabled() {
		MinecraftServer srv = this.server;
		if (srv == null || debugEnabled.isEmpty()) {
			return false;
		}
		for (ServerPlayer player : srv.getPlayerList().getPlayers()) {
			if (debugEnabled.contains(player.getUUID())) {
				return true;
			}
		}
		return false;
	}

	/** Broadcasts a debug event to every online, debug-enabled player. */
	@Override
	public void emit(DebugEvent event) {
		if (event == null) {
			return;
		}
		MinecraftServer srv = this.server;
		if (srv == null || debugEnabled.isEmpty()) {
			return;
		}
		List<ServerPlayer> viewers = new ArrayList<>();
		for (ServerPlayer player : srv.getPlayerList().getPlayers()) {
			if (debugEnabled.contains(player.getUUID())) {
				viewers.add(player);
			}
		}
		if (viewers.isEmpty()) {
			return;
		}
		for (ServerPlayer viewer : viewers) {
			emitToPlayer(viewer, event);
		}
	}

	public void emitToPlayer(UUID playerId, DebugEvent event) {
		if (playerId == null || event == null) {
			return;
		}
		MinecraftServer srv = this.server;
		if (srv == null || !debugEnabled.contains(playerId)) {
			return;
		}
		ServerPlayer player = srv.getPlayerList().getPlayer(playerId);
		if (player != null) {
			emitToPlayer(player, event);
		}
	}

	private void emitToPlayer(ServerPlayer player, DebugEvent event) {
		UUID playerId = player.getUUID();
		UUID eventEntityId = event.entity() == null ? null : event.entity().id();
		if (!DebugFocusPolicy.matches(focusedMobs(playerId), eventEntityId)) {
			return;
		}
		SmartMobsConfig cfg = this.config;
		long gameTime = event.gameTime();
		boolean actionBarAllowed;
		if (event.entity() != null) {
			actionBarAllowed = throttle.allowEntityMessage(playerId, event.entity().id(), gameTime,
					cfg.debugMobStateCooldownTicks());
		} else {
			actionBarAllowed = throttle.allowEntityMessage(playerId, NON_ENTITY_KEY, gameTime,
					cfg.debugChatCooldownTicks());
		}
		boolean chatAllowed = throttle.allowChat(playerId, gameTime, cfg.debugChatCooldownTicks());
		if (!actionBarAllowed && !chatAllowed) {
			return;
		}
		Component message = format(event);
		if (actionBarAllowed) {
			player.sendOverlayMessage(message);
		}
		if (chatAllowed) {
			player.sendSystemMessage(message);
		}
	}

	private static Component format(DebugEvent event) {
		return Component.literal("[SmartMobs] " + event.category() + ": " + event.message());
	}

	/**
	 * Reports a leader for debug-only marking. Calling this repeatedly is cheap and
	 * idempotent; markers disappear when the entity is removed or the server stops.
	 */
	public void reportLeader(Entity leader) {
		if (leader == null || leader.isRemoved() || !(leader.level() instanceof ServerLevel)) {
			return;
		}
		leaders.computeIfAbsent(leader.getUUID(), id -> new LeaderMarker(leader));
	}

	private void onServerTick(MinecraftServer srv) {
		this.server = srv;
		if ((srv.getTickCount() & 63L) == 0L) {
			throttle.prune(srv.getTickCount());
		}
		if (leaders.isEmpty()) {
			return;
		}
		leaders.values().removeIf(marker -> marker.entity.isRemoved() || !marker.entity.isAlive());
		if (debugEnabled.isEmpty() || leaders.isEmpty()) {
			return;
		}
		SmartMobsConfig cfg = this.config;
		long now = srv.getTickCount();
		long interval = Math.max(40L, (long) cfg.debugMobStateCooldownTicks() * 2L);
		for (LeaderMarker marker : leaders.values()) {
			if (marker.lastMarkerTick != Long.MIN_VALUE && now - marker.lastMarkerTick < interval) {
				continue;
			}
			Entity entity = marker.entity;
			if (!(entity.level() instanceof ServerLevel level)) {
				continue;
			}
			boolean sent = false;
			for (ServerPlayer player : level.players()) {
				UUID playerId = player.getUUID();
				if (!debugEnabled.contains(playerId)) {
					continue;
				}
				if (!DebugFocusPolicy.matches(focusedMobs(playerId), entity.getUUID())) {
					continue;
				}
				level.sendParticles(player, ParticleTypes.ENCHANT, true, false,
						entity.getX(), entity.getY() + entity.getBbHeight() + 0.35, entity.getZ(),
						2, 0.12, 0.12, 0.12, 0.0);
				sent = true;
			}
			if (sent) {
				marker.lastMarkerTick = now;
			}
		}
	}

	private static final class LeaderMarker {
		private final Entity entity;
		private long lastMarkerTick = Long.MIN_VALUE;

		private LeaderMarker(Entity entity) {
			this.entity = entity;
		}
	}

	private static final class PlayerDebugSink implements DebugSink {
		private final ServerDebugManager manager;
		private final UUID playerId;

		private PlayerDebugSink(ServerDebugManager manager, UUID playerId) {
			this.manager = manager;
			this.playerId = playerId;
		}

		@Override
		public boolean isEnabled() {
			return manager.isDebugEnabled(playerId);
		}

		@Override
		public void emit(DebugEvent event) {
			manager.emitToPlayer(playerId, event);
		}
	}
}
