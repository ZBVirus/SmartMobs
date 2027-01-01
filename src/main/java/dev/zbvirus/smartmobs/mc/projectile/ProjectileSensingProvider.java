package dev.zbvirus.smartmobs.mc.projectile;

import java.util.List;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.ProjectileThreat;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.runtime.LevelRuntime;
import dev.zbvirus.smartmobs.runtime.ProjectileThreatProvider;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;

/**
 * Runtime projectile threat provider backed by each level's bounded tracker. Invoked by
 * S5 SenseBuilder at most once per budgeted decision.
 */
public final class ProjectileSensingProvider implements ProjectileThreatProvider {
	public static final ProjectileSensingProvider INSTANCE = new ProjectileSensingProvider();

	private ProjectileSensingProvider() {
	}

	@Override
	public List<ProjectileThreat> projectilesFor(Mob mob, ServerLevel level, EntityRef self, Vec3 selfPosition,
			long gameTime) {
		if (mob == null || level == null || self == null || selfPosition == null) {
			return List.of();
		}
		SmartMobsRuntime runtime = SmartMobsRuntime.getInstanceIfInitialized();
		if (runtime == null || !runtime.isActive()) {
			return List.of();
		}
		LevelRuntime levelRuntime = runtime.levelRuntimeIfPresent(level);
		if (levelRuntime == null) {
			return List.of();
		}
		try {
			return levelRuntime.projectileSensing().threatsFor(mob, self, selfPosition, gameTime);
		} catch (RuntimeException ignored) {
			return List.of();
		}
	}
}
