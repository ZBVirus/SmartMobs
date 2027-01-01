package dev.zbvirus.smartmobs.mc.mixin;

import java.util.Optional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;

/**
 * Exposes vanilla custom-name synced-data accessors so per-player debug labels can send
 * a client-only custom name/visibility override without touching the server entity.
 */
@Mixin(Entity.class)
public interface EntityDebugAccessor {
	@Accessor("DATA_CUSTOM_NAME")
	static EntityDataAccessor<Optional<Component>> smartmobs$customNameData() {
		throw new AssertionError();
	}

	@Accessor("DATA_CUSTOM_NAME_VISIBLE")
	static EntityDataAccessor<Boolean> smartmobs$customNameVisibleData() {
		throw new AssertionError();
	}
}
