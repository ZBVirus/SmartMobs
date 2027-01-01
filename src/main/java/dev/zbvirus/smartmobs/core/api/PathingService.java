package dev.zbvirus.smartmobs.core.api;

/**
 * Path request boundary. Implementations cache paths and replan only on explicit triggers.
 */
public interface PathingService {
	/** Requests or reuses a cached path and returns its current status. */
	PathStatus requestPath(EntityRef entity, Vec3 destination, PathPriority priority, long gameTime);

	void cancelPath(EntityRef entity);

	/** Marks a cached path stale after a trigger such as target movement or block change. */
	void invalidatePath(EntityRef entity);

	boolean hasPath(EntityRef entity);
}
