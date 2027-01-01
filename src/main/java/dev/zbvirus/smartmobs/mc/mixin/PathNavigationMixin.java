package dev.zbvirus.smartmobs.mc.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.zbvirus.smartmobs.mc.combat.RangedPositionDriver;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;

/**
 * Suppresses vanilla entity-chase navigation for smart ranged monsters during standoff
 * release dwell so {@code RangedBowAttackGoal} cannot pull the shooter back inside the release
 * band. Only the {@code moveTo(Entity, double)} overload used by vanilla ranged goals is
 * gated; the coordinate/path overloads used by smart positioning remain untouched.
 */
@Mixin(PathNavigation.class)
public abstract class PathNavigationMixin {
	@Shadow
	@Final
	protected Mob mob;

	@Inject(method = "moveTo(Lnet/minecraft/world/entity/Entity;D)Z", at = @At("HEAD"),
			cancellable = true)
	private void smartmobs$suppressSmartRangedChase(Entity target, double speed,
			CallbackInfoReturnable<Boolean> cir) {
		if (RangedPositionDriver.shouldSuppressVanillaChase(this.mob, target)) {
			((PathNavigation) (Object) this).stop();
			cir.setReturnValue(false);
		}
	}
}
