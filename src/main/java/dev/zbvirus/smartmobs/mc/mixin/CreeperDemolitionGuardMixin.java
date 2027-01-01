package dev.zbvirus.smartmobs.mc.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.zbvirus.smartmobs.mc.special.CreeperDemolitionDriver;
import net.minecraft.world.entity.monster.Creeper;

/**
 * Defuses an invalid smart-demolition creeper swell via swell direction before vanilla's
 * explosion check runs. It never cancels vanilla {@code explodeCreeper()}.
 */
@Mixin(Creeper.class)
public abstract class CreeperDemolitionGuardMixin {
	@Inject(method = "tick()V", at = @At("HEAD"))
	private void smartmobs$defuseInvalidDemolition(CallbackInfo ci) {
		Creeper self = (Creeper) (Object) this;
		CreeperDemolitionDriver.defuseIfInvalid(self);
	}
}
