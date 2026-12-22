package io.github.zbvirus.smartmobs.debug;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import io.github.zbvirus.smartmobs.SmartMobs;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * Optional, off-by-default debug output for notable decisions. When
 * {@code debug.enabled} is false every call returns after one boolean check. When it is
 * on, one short line per decision is written to the mod logger and, subject to the shared
 * per-server chat cooldown and the chat radius, sent to nearby players.
 *
 * <p>The helper has no startup hook: it is called from the existing managers and from
 * {@code DecisionRolls}. Its per-server cooldown state resets itself when the server
 * changes, so nothing survives a server restart.
 */
public final class ModDebug {
	private static final Binding BINDING = new Binding();

	private ModDebug() {
	}

	/** Emits one non-roll decision line. */
	public static void decision(LivingEntity mob, String mechanic, String detail, long now) {
		SmartMobsConfig config = ConfigManager.config();
		if (!config.get(ConfigOptions.DEBUG_ENABLED)) {
			return;
		}
		emit(mob, mechanic, detail, now, config);
	}

	/** Emits one decision-roll line for an actual roll (never for a retry-window return). */
	public static void roll(LivingEntity mob, String mechanic, double rolled, double chance, boolean passed,
			boolean retrySet, int retryTicks, long now) {
		SmartMobsConfig config = ConfigManager.config();
		if (!config.get(ConfigOptions.DEBUG_ENABLED)) {
			return;
		}
		String detail = DebugRules.rollDetail(mechanic, rolled, chance, passed, retrySet, retryTicks);
		emit(mob, mechanic, detail, now, config);
	}

	private static void emit(LivingEntity mob, String mechanic, String detail, long now, SmartMobsConfig config) {
		if (mob == null || !DebugRules.mechanicAllowed(config.get(ConfigOptions.DEBUG_MECHANICS), mechanic)) {
			return;
		}
		BlockPos pos = mob.blockPosition();
		String name = mob.getDisplayName().getString();
		String line = DebugRules.line(name, pos.getX(), pos.getY(), pos.getZ(), detail);

		if (config.get(ConfigOptions.DEBUG_TO_SERVER_LOG)) {
			SmartMobs.LOGGER.info(line);
		}
		if (!config.get(ConfigOptions.DEBUG_TO_CHAT)) {
			return;
		}
		if (mob.level() == null || mob.level().getServer() == null) {
			return;
		}
		MinecraftServer server = mob.level().getServer();
		ServerState state = BINDING.state(server);
		if (!DebugRules.chatCooldownReady(now, state.nextChatAllowedTime)) {
			return;
		}
		int radius = config.get(ConfigOptions.DEBUG_CHAT_RADIUS);
		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		boolean sent = false;
		for (ServerPlayer player : players) {
			if (player.isRemoved() || !player.isAlive() || player.level() != mob.level()) {
				continue;
			}
			if (!DebugRules.withinChatRadius(player.distanceToSqr(mob), radius)) {
				continue;
			}
			player.sendSystemMessage(Component.literal("[Smart Mobs] " + line));
			sent = true;
		}
		if (sent) {
			state.nextChatAllowedTime = DebugRules.nextChatAllowed(now,
					config.get(ConfigOptions.DEBUG_CHAT_COOLDOWN_TICKS));
		}
	}

	private static final class ServerState {
		private long nextChatAllowedTime;
	}

	private static final class Binding {
		private MinecraftServer server;
		private ServerState state = new ServerState();

		ServerState state(MinecraftServer server) {
			if (server != this.server) {
				this.server = server;
				this.state = new ServerState();
			}
			return state;
		}
	}
}
