package dev.zbvirus.smartmobs.runtime;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import dev.zbvirus.smartmobs.config.SmartMobsConfigManager;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupWhy;
import dev.zbvirus.smartmobs.core.api.InspectionApi;
import dev.zbvirus.smartmobs.core.api.MobInspection;
import dev.zbvirus.smartmobs.core.api.MobWhy;
import dev.zbvirus.smartmobs.core.api.RuntimeExtension;
import dev.zbvirus.smartmobs.core.api.RuntimeStats;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.mc.events.RuntimeEvents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.Level;

/**
 * Server-side runtime singleton and inspection boundary.
 *
 * <p>Holds per-level runtimes only while the server/level is live; every map is cleared on
 * level unload and server stop, so no static state retains worlds, levels, or entities.
 */
public final class SmartMobsRuntime implements InspectionApi {
	private static volatile SmartMobsRuntime instance;

	private final Map<ResourceKey<Level>, LevelRuntime> levelRuntimes = new ConcurrentHashMap<>();
	private final List<RuntimeExtension> extensions = new CopyOnWriteArrayList<>();

	private volatile SmartMobsConfig config = SmartMobsConfig.defaults();
	private volatile ProjectileThreatProvider projectileThreatProvider = ProjectileThreatProvider.NONE;
	private volatile MinecraftServer server;
	private volatile boolean active;
	private volatile long uptimeTicks;

	private SmartMobsRuntime() {
	}

	public static SmartMobsRuntime initialize() {
		SmartMobsRuntime current = instance;
		if (current != null) {
			return current;
		}
		synchronized (SmartMobsRuntime.class) {
			if (instance == null) {
				SmartMobsRuntime runtime = new SmartMobsRuntime();
				SmartMobsConfigManager manager = SmartMobsConfigManager.initialize();
				runtime.config = manager.get();
				manager.addListener(runtime::onConfigChanged);
				RuntimeEvents.register(runtime);
				instance = runtime;
			}
			return instance;
		}
	}

	public static SmartMobsRuntime get() {
		SmartMobsRuntime current = instance;
		return current != null ? current : initialize();
	}

	public static SmartMobsRuntime getInstanceIfInitialized() {
		return instance;
	}

	public SmartMobsConfig config() {
		return config;
	}

	private void onConfigChanged(SmartMobsConfig snapshot) {
		this.config = snapshot;
	}

	public boolean isActive() {
		return active && server != null;
	}

	public ProjectileThreatProvider projectileThreatProvider() {
		return projectileThreatProvider;
	}

	/** Hook for S6 projectile sensing; the default provider returns no threats. */
	public void setProjectileThreatProvider(ProjectileThreatProvider provider) {
		this.projectileThreatProvider = provider == null ? ProjectileThreatProvider.NONE : provider;
	}

	public List<RuntimeExtension> extensions() {
		return List.copyOf(extensions);
	}

	public void registerExtension(RuntimeExtension extension) {
		Objects.requireNonNull(extension, "extension");
		if (extension.id() == null || extension.id().isBlank()) {
			throw new IllegalArgumentException("extension id must not be blank");
		}
		for (RuntimeExtension existing : extensions) {
			if (existing.id().equals(extension.id())) {
				return;
			}
		}
		extensions.add(extension);
		for (LevelRuntime levelRuntime : levelRuntimes.values()) {
			levelRuntime.onExtensionRegistered(extension);
		}
	}

	public LevelRuntime levelRuntimeIfPresent(ServerLevel level) {
		return level == null ? null : levelRuntimes.get(level.dimension());
	}

	public LevelRuntime levelRuntime(ServerLevel level) {
		Objects.requireNonNull(level, "level");
		return levelRuntimes.computeIfAbsent(level.dimension(), key -> new LevelRuntime(level, this));
	}

	public int levelRuntimeCount() {
		return levelRuntimes.size();
	}

	public void onServerStarted(MinecraftServer srv) {
		this.server = srv;
		clearAllRuntimes();
		this.uptimeTicks = 0;
		this.config = SmartMobsConfigManager.getInstance().get();
		this.active = true;
		for (ServerLevel level : srv.getAllLevels()) {
			LevelRuntime runtime = levelRuntimes.computeIfAbsent(level.dimension(),
					key -> new LevelRuntime(level, this));
			for (Entity entity : level.getAllEntities()) {
				runtime.onEntityLoad(entity, level);
			}
		}
	}

	public void onServerStopping() {
		active = false;
		clearAllRuntimes();
	}

	public void onServerStopped() {
		active = false;
		clearAllRuntimes();
		server = null;
		uptimeTicks = 0;
	}

	public void onServerTick(MinecraftServer srv) {
		if (active) {
			this.server = srv;
			uptimeTicks++;
		}
	}

	private void clearAllRuntimes() {
		for (LevelRuntime runtime : levelRuntimes.values()) {
			runtime.clear();
		}
		levelRuntimes.clear();
	}

	public void onLevelLoad(ServerLevel level) {
		if (active && level != null) {
			levelRuntime(level);
		}
	}

	public void onLevelUnload(ServerLevel level) {
		if (level == null) {
			return;
		}
		LevelRuntime runtime = levelRuntimes.remove(level.dimension());
		if (runtime != null) {
			runtime.clear();
		}
	}

	public void onLevelTick(ServerLevel level) {
		if (!active || level == null) {
			return;
		}
		LevelRuntime runtime = levelRuntimes.get(level.dimension());
		if (runtime != null) {
			runtime.onLevelTick();
		}
	}

	public void onEntityLoad(Entity entity, ServerLevel level) {
		if (!active || entity == null || level == null) {
			return;
		}
		LevelRuntime runtime = levelRuntime(level);
		runtime.onEntityLoad(entity, level);
	}

	public void onEntityUnload(Entity entity, ServerLevel level) {
		if (entity == null || level == null) {
			return;
		}
		LevelRuntime runtime = levelRuntimes.get(level.dimension());
		if (runtime != null) {
			runtime.onEntityUnload(entity, level);
		}
	}

	public void onAfterDamage(LivingEntity entity, DamageSource source) {
		if (!active || entity == null || !(entity.level() instanceof ServerLevel level)) {
			return;
		}
		LevelRuntime runtime = levelRuntimes.get(level.dimension());
		if (runtime != null) {
			runtime.onAfterDamage(entity, source);
		}
	}

	public void onAfterDeath(LivingEntity entity, DamageSource source) {
		if (!active || entity == null || !(entity.level() instanceof ServerLevel level)) {
			return;
		}
		LevelRuntime runtime = levelRuntimes.get(level.dimension());
		if (runtime != null) {
			runtime.onAfterDeath(entity, source);
		}
	}

	public void onPlayerJoin(ServerPlayer player) {
		if (!active || player == null || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		levelRuntime(level).onEntityLoad(player, level);
	}

	public void onPlayerDisconnect(ServerPlayer player) {
		if (player == null || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		LevelRuntime runtime = levelRuntimes.get(level.dimension());
		if (runtime != null) {
			runtime.onEntityUnload(player, level);
		}
	}

	public void onLeaderSpawned(ServerLevel level, Zombie zombie) {
		if (!active || level == null || zombie == null) {
			return;
		}
		LevelRuntime runtime = levelRuntimes.get(level.dimension());
		if (runtime != null) {
			runtime.onLeaderSpawned(zombie);
		}
	}

	/** Marks a tracked mob urgent for the next capped emergency lane (hook for S6/S7). */
	public void markUrgent(Entity entity) {
		if (entity == null || !(entity.level() instanceof ServerLevel level)) {
			return;
		}
		LevelRuntime runtime = levelRuntimes.get(level.dimension());
		if (runtime != null) {
			runtime.markEntityUrgent(entity);
		}
	}

	public InspectionApi inspection() {
		return this;
	}

	@Override
	public Optional<MobInspection> inspect(EntityRef entity) {
		if (entity == null) {
			return Optional.empty();
		}
		for (LevelRuntime runtime : levelRuntimes.values()) {
			Optional<MobInspection> result = runtime.inspect(entity);
			if (result.isPresent()) {
				return result;
			}
		}
		return Optional.empty();
	}

	@Override
	public Optional<MobWhy> explain(EntityRef entity) {
		if (entity == null) {
			return Optional.empty();
		}
		for (LevelRuntime runtime : levelRuntimes.values()) {
			Optional<MobWhy> result = runtime.explain(entity);
			if (result.isPresent()) {
				return result;
			}
		}
		return Optional.empty();
	}

	@Override
	public Optional<GroupWhy> explainGroup(EntityRef entity) {
		if (entity == null) {
			return Optional.empty();
		}
		for (LevelRuntime runtime : levelRuntimes.values()) {
			Optional<GroupWhy> result = runtime.explainGroup(entity);
			if (result.isPresent()) {
				return result;
			}
		}
		return Optional.empty();
	}

	@Override
	public RuntimeStats stats() {
		int tracked = 0;
		int pending = 0;
		int paths = 0;
		for (LevelRuntime runtime : levelRuntimes.values()) {
			tracked += runtime.trackedEntities();
			pending += runtime.pendingCount();
			paths += runtime.cachedPaths();
		}
		return new RuntimeStats(Math.max(0L, uptimeTicks), Math.max(0, tracked), Math.max(0, pending),
				Math.max(0, paths), Math.max(0, extensions.size()));
	}
}
