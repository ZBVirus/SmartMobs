package dev.zbvirus.smartmobs.mc.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.zbvirus.smartmobs.runtime.LevelRuntime;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;

/**
 * Ensures every ticking server projectile is registered with the bounded per-level tracker,
 * even if entity-load events were missed. Server-side only; no behavior changes.
 */
@Mixin(Projectile.class)
public abstract class ProjectileMixin {
	@Inject(method = "tick()V", at = @At("HEAD"))
	private void smartmobs$trackProjectile(CallbackInfo ci) {
		Projectile self = (Projectile) (Object) this;
		if (!(self.level() instanceof ServerLevel level)) {
			return;
		}
		SmartMobsRuntime runtime = SmartMobsRuntime.getInstanceIfInitialized();
		if (runtime == null || !runtime.isActive()) {
			return;
		}
		LevelRuntime levelRuntime = runtime.levelRuntimeIfPresent(level);
		if (levelRuntime != null) {
			levelRuntime.projectileSensing().onProjectileLoad(self);
		}
	}
}
