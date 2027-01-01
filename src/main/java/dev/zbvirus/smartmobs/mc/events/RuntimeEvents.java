package dev.zbvirus.smartmobs.mc.events;

import java.util.concurrent.atomic.AtomicBoolean;

import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Registers all server runtime Fabric event listeners exactly once. Callbacks are
 * notification-only: they record state or mark urgency and never scan worlds or create paths.
 */
public final class RuntimeEvents {
	private static final AtomicBoolean REGISTERED = new AtomicBoolean();

	private RuntimeEvents() {
	}

	public static void register(SmartMobsRuntime runtime) {
		if (!REGISTERED.compareAndSet(false, true)) {
			return;
		}
		ServerLifecycleEvents.SERVER_STARTED.register(runtime::onServerStarted);
		ServerLifecycleEvents.SERVER_STOPPING.register(srv -> runtime.onServerStopping());
		ServerLifecycleEvents.SERVER_STOPPED.register(srv -> runtime.onServerStopped());

		ServerLevelEvents.LOAD.register((srv, level) -> runtime.onLevelLoad(level));
		ServerLevelEvents.UNLOAD.register((srv, level) -> runtime.onLevelUnload(level));

		ServerTickEvents.START_LEVEL_TICK.register(runtime::onLevelTick);
		ServerTickEvents.END_SERVER_TICK.register(runtime::onServerTick);

		ServerEntityEvents.ENTITY_LOAD.register(runtime::onEntityLoad);
		ServerEntityEvents.ENTITY_UNLOAD.register(runtime::onEntityUnload);

		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, amount, taken, blocked) ->
				runtime.onAfterDamage(entity, source));
		ServerLivingEntityEvents.AFTER_DEATH.register(runtime::onAfterDeath);

		ServerPlayConnectionEvents.JOIN.register((handler, sender, srv) -> {
			ServerPlayer player = handler.player;
			if (player != null) {
				runtime.onPlayerJoin(player);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, srv) -> {
			ServerPlayer player = handler.player;
			if (player != null) {
				runtime.onPlayerDisconnect(player);
			}
		});
	}
}
