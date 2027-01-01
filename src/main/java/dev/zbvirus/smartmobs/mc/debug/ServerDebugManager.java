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
import java.util.function.UnaryOperator;

import dev.zbvirus.smartmobs.config.SmartMobsConfigManager;
import dev.zbvirus.smartmobs.core.api.DebugEvent;
import dev.zbvirus.smartmobs.core.api.DebugSink;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.runtime.LevelRuntime;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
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
	private final Map<UUID, DebugChannels> debugChannels = new ConcurrentHashMap<>();
	private final Map<UUID, DebugTagMode> debugTagModes = new ConcurrentHashMap<>();
	private final Map<UUID, Long> lastFocusMarkerTick = new ConcurrentHashMap<>();
	private final Map<UUID, Long> whyLastQueryTick = new ConcurrentHashMap<>();
	private final DebugThrottle throttle = new DebugThrottle();
	private final Map<UUID, LeaderMarker> leaders = new ConcurrentHashMap<>();
	private final DebugLabelManager labels = new DebugLabelManager();
	private final AtomicBoolean initialized = new AtomicBoolean();

	private volatile SmartMobsConfig config = SmartMobsConfig.defaults();
	private volatile boolean lastDebugDefault;
	private volatile MinecraftServer server;
	private volatile DebugNameAssigner nameAssigner = createNameAssigner();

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
		ServerLifecycleEvents.SERVER_STOPPING.register(srv -> {
			labels.resetAll(srv, this);
			clearAllState();
		});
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
		DebugStickSelection.register(this);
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
			labels.syncPlayer(this, player);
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
		UUID playerId = player.getUUID();
		throttle.clearPlayer(playerId);
		whyLastQueryTick.remove(playerId);
		debugFocus.remove(playerId);
		debugChannels.remove(playerId);
		debugTagModes.remove(playerId);
		lastFocusMarkerTick.remove(playerId);
		labels.clearPlayer(playerId);
		if (config.debugDefault()) {
			debugEnabled.add(player.getUUID());
		} else {
			debugEnabled.remove(player.getUUID());
		}
	}

	/**
	 * Reserves a player's {@code /smartmobs why} query slot when the cooldown has elapsed.
	 * Returns false while throttled without queuing or broadcasting anything.
	 */
	public boolean tryWhyQuery(UUID playerId, long now, int cooldownTicks) {
		if (playerId == null || cooldownTicks <= 0) {
			return true;
		}
		Long last = whyLastQueryTick.get(playerId);
		if (last != null && now >= last && now - last < cooldownTicks) {
			return false;
		}
		whyLastQueryTick.put(playerId, now);
		return true;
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
		labels.syncPlayer(this, player);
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
		labels.syncPlayer(this, player);
		return normalized;
	}

	/** Clears focus while leaving debug enabled, returning to all nearby mobs. */
	public void clearDebugFocus(UUID playerId) {
		if (playerId == null) {
			return;
		}
		debugFocus.remove(playerId);
		throttle.clearPlayer(playerId);
		ServerPlayer player = resolveOnlinePlayer(playerId);
		if (player != null) {
			labels.syncPlayer(this, player);
		} else {
			labels.clearPlayer(playerId);
		}
	}

	/** Toggles a mob in/out of the player's debug focus and refreshes their labels. */
	public DebugSelectionPolicy.ToggleResult toggleFocusedMob(ServerPlayer player, Entity mob) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(mob, "mob");
		DebugSelectionPolicy.ToggleResult result = DebugSelectionPolicy.toggle(
				focusedMobs(player.getUUID()), mob.getUUID(), DebugFocusPolicy.MAX_FOCUSED_ENTITY_IDS);
		if (result.added() || result.removed()) {
			setDebugFocus(player, result.focus());
		}
		return result;
	}

	/** Sends a throttled hint when the stick is used while debug is disabled. */
	public void sendDebugDisabledStickHint(ServerPlayer player) {
		if (player == null) {
			return;
		}
		long now = player.level().getGameTime();
		int cooldown = Math.max(40, config.debugChatCooldownTicks());
		if (throttle.allowChat(player.getUUID(), now, cooldown)) {
			player.sendSystemMessage(Component.literal(DebugSelectionPolicy.disabledStickHint()));
		}
	}

	private ServerPlayer resolveOnlinePlayer(UUID playerId) {
		MinecraftServer srv = this.server;
		if (srv == null) {
			return null;
		}
		return srv.getPlayerList().getPlayer(playerId);
	}

	/** Returns the player's immutable focus set; empty means show all nearby mobs. */
	public Set<UUID> focusedMobs(UUID playerId) {
		if (playerId == null) {
			return Set.of();
		}
		Set<UUID> focus = debugFocus.get(playerId);
		return focus == null ? Set.of() : focus;
	}

	/** Returns the player's debug channels, defaulting to all-on when unset. */
	public DebugChannels channelsFor(UUID playerId) {
		if (playerId == null) {
			return DebugChannels.DEFAULT;
		}
		return debugChannels.getOrDefault(playerId, DebugChannels.DEFAULT);
	}

	public DebugChannels channelsFor(ServerPlayer player) {
		return player == null ? DebugChannels.DEFAULT : channelsFor(player.getUUID());
	}

	/** Returns the player's debug tag mode, defaulting to names. */
	public DebugTagMode tagModeFor(UUID playerId) {
		if (playerId == null) {
			return DebugTagMode.DEFAULT;
		}
		return debugTagModes.getOrDefault(playerId, DebugTagMode.DEFAULT);
	}

	/** Sets the player's tag mode, refreshes labels immediately, and returns the applied mode. */
	public DebugTagMode setTagMode(ServerPlayer player, DebugTagMode mode) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(mode, "mode");
		debugTagModes.put(player.getUUID(), mode);
		labels.syncPlayer(this, player);
		return mode;
	}

	/** Toggles the player's tag mode between names and UUID tags. */
	public DebugTagMode toggleTagMode(ServerPlayer player) {
		Objects.requireNonNull(player, "player");
		DebugTagMode next = tagModeFor(player.getUUID()).toggled();
		return setTagMode(player, next);
	}

	/** Returns the tag provider used for this player's labels and debug feedback. */
	public DebugTagProvider tagProviderFor(UUID playerId) {
		if (tagModeFor(playerId) == DebugTagMode.UUID) {
			return UUID_TAG_PROVIDER;
		}
		return DebugTagProvider.names(nameAssigner);
	}

	public DebugTagProvider tagProviderFor(ServerPlayer player) {
		return tagProviderFor(player == null ? null : player.getUUID());
	}

	/** Returns the shared bounded name assigner (session-only). */
	public DebugNameAssigner nameAssigner() {
		return nameAssigner;
	}

	private static final DebugTagProvider UUID_TAG_PROVIDER = DebugTagProvider.uuid();

	private static DebugNameAssigner createNameAssigner() {
		return new DebugNameAssigner(DebugNameCatalog.names(),
				Math.min(DebugNameAssigner.DEFAULT_MAX_ASSIGNMENTS, DebugNameCatalog.size()));
	}

	/** Applies an update to a player's session debug channels and returns the new value. */
	public DebugChannels updateChannels(ServerPlayer player, UnaryOperator<DebugChannels> update) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(update, "update");
		UUID playerId = player.getUUID();
		DebugChannels next = update.apply(channelsFor(playerId));
		if (next == null || DebugChannels.DEFAULT.equals(next)) {
			debugChannels.remove(playerId);
		} else {
			debugChannels.put(playerId, next);
		}
		DebugChannels applied = next == null ? DebugChannels.DEFAULT : next;
		labels.syncPlayer(this, player);
		return applied;
	}

	public void clearPlayer(UUID playerId) {
		if (playerId == null) {
			return;
		}
		whyLastQueryTick.remove(playerId);
		debugEnabled.remove(playerId);
		debugFocus.remove(playerId);
		debugChannels.remove(playerId);
		debugTagModes.remove(playerId);
		lastFocusMarkerTick.remove(playerId);
		labels.clearPlayer(playerId);
		throttle.clearPlayer(playerId);
	}

	public void clearAllState() {
		debugEnabled.clear();
		debugFocus.clear();
		debugChannels.clear();
		debugTagModes.clear();
		lastFocusMarkerTick.clear();
		whyLastQueryTick.clear();
		throttle.clearAll();
		leaders.clear();
		labels.clearAll();
		nameAssigner = createNameAssigner();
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
		boolean focusMatches = DebugFocusPolicy.matches(focusedMobs(playerId), eventEntityId);
		DebugChannels channels = channelsFor(playerId);
		if (!channels.shouldSendMessage(focusMatches)) {
			return;
		}
		SmartMobsConfig cfg = this.config;
		long gameTime = event.gameTime();
		boolean actionBarAllowed = false;
		if (channels.bar()) {
			if (event.entity() != null) {
				actionBarAllowed = throttle.allowEntityMessage(playerId, event.entity().id(), gameTime,
						cfg.debugMobStateCooldownTicks());
			} else {
				actionBarAllowed = throttle.allowEntityMessage(playerId, NON_ENTITY_KEY, gameTime,
						cfg.debugChatCooldownTicks());
			}
		}
		boolean chatAllowed = false;
		if (channels.chat()) {
			chatAllowed = throttle.allowChat(playerId, gameTime, cfg.debugChatCooldownTicks());
		}
		if (!actionBarAllowed && !chatAllowed) {
			return;
		}
		Component message = Component.literal(DebugFormat.event(event, tagProviderFor(playerId)));
		if (actionBarAllowed) {
			player.sendOverlayMessage(message);
		}
		if (chatAllowed) {
			player.sendSystemMessage(message);
		}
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
		if (!leaders.isEmpty()) {
			leaders.values().removeIf(marker -> marker.entity.isRemoved() || !marker.entity.isAlive());
		}
		SmartMobsConfig cfg = this.config;
		long now = srv.getTickCount();
		long interval = Math.max(40L, (long) cfg.debugMobStateCooldownTicks() * 2L);
		labels.tick(this, srv, now, interval);
		if (debugEnabled.isEmpty()) {
			return;
		}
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
				if (!debugEnabled.contains(playerId) || !channelsFor(playerId).particles()) {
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
		sendFocusMarkers(srv, now, interval);
	}

	private void sendFocusMarkers(MinecraftServer srv, long now, long interval) {
		for (ServerPlayer player : srv.getPlayerList().getPlayers()) {
			UUID playerId = player.getUUID();
			if (!debugEnabled.contains(playerId) || !channelsFor(playerId).particles()) {
				continue;
			}
			Set<UUID> focus = focusedMobs(playerId);
			if (focus.isEmpty()) {
				continue;
			}
			Long last = lastFocusMarkerTick.get(playerId);
			if (last != null && now - last < interval) {
				continue;
			}
			if (!(player.level() instanceof ServerLevel level)) {
				continue;
			}
			LevelRuntime levelRuntime = SmartMobsRuntime.get().levelRuntimeIfPresent(level);
			if (levelRuntime == null) {
				continue;
			}
			int sentTargets = 0;
			for (UUID mobId : focus) {
				if (sentTargets >= DebugFocusPolicy.MAX_FOCUSED_ENTITY_IDS) {
					break;
				}
				if (leaders.containsKey(mobId)) {
					// Leaders already have their own marker; avoid double particles.
					continue;
				}
				Entity target = levelRuntime.findEntity(mobId);
				if (target == null || target.level() != level || target.isRemoved() || !target.isAlive()) {
					continue;
				}
				level.sendParticles(player, ParticleTypes.END_ROD, true, false,
						target.getX(), target.getY() + target.getBbHeight() + 0.45, target.getZ(),
						1, 0.05, 0.05, 0.05, 0.0);
				sentTargets++;
			}
			lastFocusMarkerTick.put(playerId, now);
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
