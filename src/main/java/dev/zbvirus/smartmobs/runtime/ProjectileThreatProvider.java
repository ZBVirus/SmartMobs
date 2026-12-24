package dev.zbvirus.smartmobs.runtime;

import java.util.List;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.ProjectileThreat;
import dev.zbvirus.smartmobs.core.api.Vec3;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;

/**
 * Extension hook for incoming projectile sensing (implemented in S6).
 *
 * <p>The default provider returns no threats. Runtime sensors invoke the provider at most once
 * per budgeted decision, never per tick or inside damage callbacks.
 */
@FunctionalInterface
public interface ProjectileThreatProvider {
	ProjectileThreatProvider NONE = (mob, level, self, selfPosition, gameTime) -> List.of();

	List<ProjectileThreat> projectilesFor(Mob mob, ServerLevel level, EntityRef self, Vec3 selfPosition,
			long gameTime);
}
