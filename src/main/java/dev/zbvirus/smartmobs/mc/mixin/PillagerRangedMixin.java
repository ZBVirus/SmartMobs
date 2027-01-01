package dev.zbvirus.smartmobs.mc.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.zbvirus.smartmobs.mc.combat.RangedCombatSafety;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.illager.Pillager;

/** Gates pillager crossbow shots when a non-target living entity is in the shot line. */
@Mixin(Pillager.class)
public abstract class PillagerRangedMixin {
	@Inject(method = "performRangedAttack(Lnet/minecraft/world/entity/LivingEntity;F)V", at = @At("HEAD"),
			cancellable = true)
	private void smartmobs$friendlyFireGate(LivingEntity target, float distanceFactor, CallbackInfo ci) {
		Pillager self = (Pillager) (Object) this;
		if (RangedCombatSafety.shouldCancelRangedAttack((Mob) self, target)) {
			ci.cancel();
		}
	}
}
