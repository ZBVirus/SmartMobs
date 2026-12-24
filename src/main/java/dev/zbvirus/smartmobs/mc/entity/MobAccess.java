package dev.zbvirus.smartmobs.mc.entity;

import dev.zbvirus.smartmobs.mc.mixin.MobAccessor;
import net.minecraft.world.entity.Mob;

/** Safe access wrapper for mixin-backed Mob internals. */
public final class MobAccess {
	private MobAccess() {
	}

	public static boolean isSunBurnTick(Mob mob) {
		if (mob == null) {
			return false;
		}
		return ((MobAccessor) mob).smartmobs$isSunBurnTick();
	}
}
