package dev.zbvirus.smartmobs.mc.pathing;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.PathPriority;
import dev.zbvirus.smartmobs.core.api.PathStatus;
import dev.zbvirus.smartmobs.core.api.PathingService;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.runtime.PathCachePolicy;
import dev.zbvirus.smartmobs.runtime.SchedulerPolicy;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;

/**
 * Cached vanilla-navigation pathing with a global per-tick path budget, per-mob cooldown,
 * and exponential failure backoff. No path is created except through this service.
 */
public final class McPathingService implements PathingService {
	private static final double DEFAULT_PATH_SPEED = 1.0;

	private final Function<UUID, Entity> entityResolver;
	private final Supplier<SmartMobsConfig> configSupplier;
	private final Map<UUID, PathEntry> entries = new HashMap<>();

	private long budgetTick = Long.MIN_VALUE;
	private int budgetUsed;

	public McPathingService(Function<UUID, Entity> entityResolver, Supplier<SmartMobsConfig> configSupplier) {
		this.entityResolver = Objects.requireNonNull(entityResolver, "entityResolver");
		this.configSupplier = Objects.requireNonNull(configSupplier, "configSupplier");
	}

	/** Resets the per-tick path budget once per level tick. */
	public void beginTick(long gameTime) {
		if (budgetTick != gameTime) {
			budgetTick = gameTime;
			budgetUsed = 0;
		}
	}

	@Override
	public PathStatus requestPath(EntityRef entity, Vec3 destination, PathPriority priority, long gameTime) {
		if (entity == null || destination == null) {
			return PathStatus.CANCELLED;
		}
		PathEntry entry = entries.get(entity.id());
		Mob mob = resolveMob(entity.id());

		if (entry != null && !entry.invalidated
				&& (entry.status == PathStatus.FOUND || entry.status == PathStatus.PARTIAL)
				&& PathCachePolicy.isReusableDestination(entry.destination, destination)) {
			PathNavigation nav = mob == null ? null : mob.getNavigation();
			if (nav != null && nav.getPath() != null && !nav.isDone()) {
				entry.lastUsedTick = gameTime;
				entry.priority = priority == null ? entry.priority : priority;
				return entry.status;
			}
			entry.invalidated = true;
			entry.status = PathStatus.STALE;
		}

		if (entry != null && !PathCachePolicy.canPlan(gameTime, entry.lastPlanTick, entry.failureCount)) {
			return PathStatus.PENDING;
		}
		if (!consumeBudget(gameTime)) {
			return PathStatus.PENDING;
		}

		if (entry == null) {
			entry = new PathEntry();
			entries.put(entity.id(), entry);
		}
		entry.lastPlanTick = gameTime;
		entry.destination = destination;
		entry.priority = priority == null ? PathPriority.NORMAL : priority;
		entry.invalidated = false;
		entry.lastUsedTick = gameTime;

		if (mob == null || !mob.isAlive() || mob.isRemoved()) {
			entry.status = PathStatus.CANCELLED;
			entry.hasActivePath = false;
			return PathStatus.CANCELLED;
		}
		PathNavigation nav = mob.getNavigation();
		if (nav == null) {
			return recordFailure(entry);
		}
		boolean moved = nav.moveTo(destination.x(), destination.y(), destination.z(), DEFAULT_PATH_SPEED);
		Path path = nav.getPath();
		if (!moved || path == null || path.isDone()) {
			return recordFailure(entry);
		}
		entry.failureCount = 0;
		entry.hasActivePath = true;
		if (!path.canReach()) {
			entry.status = PathStatus.PARTIAL;
			return PathStatus.PARTIAL;
		}
		entry.status = PathStatus.FOUND;
		return PathStatus.FOUND;
	}

	private PathStatus recordFailure(PathEntry entry) {
		entry.failureCount = Math.min(entry.failureCount + 1, 16);
		entry.status = PathStatus.UNREACHABLE;
		entry.hasActivePath = false;
		return PathStatus.UNREACHABLE;
	}

	private boolean consumeBudget(long gameTime) {
		if (budgetTick != gameTime) {
			budgetTick = gameTime;
			budgetUsed = 0;
		}
		int capacity = SchedulerPolicy.pathBudget(configSupplier.get().performanceProfile());
		if (budgetUsed >= capacity) {
			return false;
		}
		budgetUsed++;
		return true;
	}

	@Override
	public void cancelPath(EntityRef entity) {
		if (entity == null) {
			return;
		}
		PathEntry entry = entries.get(entity.id());
		if (entry == null) {
			return;
		}
		entry.invalidated = true;
		entry.status = PathStatus.CANCELLED;
		if (entry.hasActivePath) {
			Mob mob = resolveMob(entity.id());
			PathNavigation nav = mob == null ? null : mob.getNavigation();
			if (nav != null) {
				nav.stop();
			}
			entry.hasActivePath = false;
		}
	}

	@Override
	public void invalidatePath(EntityRef entity) {
		if (entity == null) {
			return;
		}
		PathEntry entry = entries.get(entity.id());
		if (entry == null) {
			return;
		}
		entry.invalidated = true;
		entry.status = PathStatus.STALE;
	}

	@Override
	public boolean hasPath(EntityRef entity) {
		if (entity == null) {
			return false;
		}
		PathEntry entry = entries.get(entity.id());
		return entry != null && !entry.invalidated && entry.hasActivePath
				&& (entry.status == PathStatus.FOUND || entry.status == PathStatus.PARTIAL);
	}

	/** Whether the cached path destination differs from the requested destination. */
	public boolean isDestinationDifferent(EntityRef entity, Vec3 destination) {
		if (entity == null || destination == null) {
			return true;
		}
		PathEntry entry = entries.get(entity.id());
		return entry == null || PathCachePolicy.destinationChanged(entry.destination, destination);
	}

	/** Whether the mob's path cooldown/backoff allows a new plan attempt now. */
	public boolean canPlan(EntityRef entity, long gameTime) {
		if (entity == null) {
			return false;
		}
		PathEntry entry = entries.get(entity.id());
		return entry == null || PathCachePolicy.canPlan(gameTime, entry.lastPlanTick, entry.failureCount);
	}

	public PathStatus status(EntityRef entity) {
		if (entity == null) {
			return PathStatus.CANCELLED;
		}
		PathEntry entry = entries.get(entity.id());
		if (entry == null) {
			return PathStatus.CANCELLED;
		}
		return entry.invalidated ? PathStatus.STALE : entry.status;
	}

	/** Removes all state and stops any active smart path (unload/death/server stop). */
	public void forget(EntityRef entity) {
		if (entity == null) {
			return;
		}
		PathEntry entry = entries.remove(entity.id());
		if (entry != null && entry.hasActivePath) {
			Mob mob = resolveMob(entity.id());
			PathNavigation nav = mob == null ? null : mob.getNavigation();
			if (nav != null) {
				nav.stop();
			}
		}
	}

	public int cachedPaths() {
		int count = 0;
		for (PathEntry entry : entries.values()) {
			if (!entry.invalidated && entry.hasActivePath
					&& (entry.status == PathStatus.FOUND || entry.status == PathStatus.PARTIAL)) {
				count++;
			}
		}
		return count;
	}

	public void clear() {
		entries.clear();
		budgetTick = Long.MIN_VALUE;
		budgetUsed = 0;
	}

	private Mob resolveMob(UUID id) {
		Entity entity = entityResolver.apply(id);
		return entity instanceof Mob mob ? mob : null;
	}

	private static final class PathEntry {
		private Vec3 destination;
		private PathStatus status = PathStatus.CANCELLED;
		private PathPriority priority = PathPriority.NORMAL;
		private boolean invalidated;
		private boolean hasActivePath;
		private long lastPlanTick = -1L;
		private long lastUsedTick;
		private int failureCount;
	}
}
