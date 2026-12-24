package dev.zbvirus.smartmobs.mc.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.world.entity.Mob;

/**
 * Exposes {@code Mob#isSunBurnTick}, which is private in 26.3, so runtime sensors match the
 * exact vanilla sun-burn predicate instead of approximating it.
 */
@Mixin(Mob.class)
public interface MobAccessor {
	@Invoker("isSunBurnTick")
	boolean smartmobs$isSunBurnTick();
}
