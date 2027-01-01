package dev.zbvirus.smartmobs.mc.special;

import dev.zbvirus.smartmobs.mc.projectile.ProjectileSensingProvider;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;

/**
 * Public S6 initialization hook: registers the projectile threat provider into the S5
 * runtime. Ranged friendly-fire gating, ranged positioning, cover, demolition, and golem
 * refuge are wired through S6 mixins/goals and the S5 goal/sensor hooks.
 */
public final class S6Features {
	private S6Features() {
	}

	public static void initialize() {
		SmartMobsRuntime.get().setProjectileThreatProvider(ProjectileSensingProvider.INSTANCE);
	}
}
