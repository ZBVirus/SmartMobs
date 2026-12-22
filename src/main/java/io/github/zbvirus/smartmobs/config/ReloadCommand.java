package io.github.zbvirus.smartmobs.config;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.server.permissions.Permissions;

import io.github.zbvirus.smartmobs.config.ConfigLoader.LoadResult;
import io.github.zbvirus.smartmobs.config.ConfigLoader.Outcome;

/**
 * The {@code smartmobs reload} command. It reads the config file again while the server
 * runs.
 *
 * <p>The command is available to the dedicated server console (and command blocks and
 * RCON), to players with permission level 2 or higher (operators, or a single-player
 * world with cheats enabled), and to the host of a single-player world even without
 * cheats. An ordinary player on a multiplayer server does not see it in the command list
 * and cannot run it.
 */
public final class ReloadCommand {
	private ReloadCommand() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(LiteralArgumentBuilder.<CommandSourceStack>literal("smartmobs")
				.requires(source -> mayRun(source.isPlayer(),
						source.getServer() != null && source.getServer().isSingleplayer(),
						source.permissions()))
				.then(LiteralArgumentBuilder.<CommandSourceStack>literal("reload")
						.executes(context -> reload(context.getSource()))));
	}

	/**
	 * Whether a command source may see and run the reload command: everything that is not
	 * a player (console, command blocks, RCON), any player in a single-player world, and a
	 * player with permission level 2 (gamemaster) or higher.
	 */
	static boolean mayRun(boolean isPlayer, boolean singleplayer, PermissionSet permissions) {
		return !isPlayer || singleplayer || permissions.hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	private static int reload(CommandSourceStack source) {
		LoadResult result = ConfigManager.reload();
		int corrections = result.config().correctionCount();
		StringBuilder message = new StringBuilder("Smart Mobs config reloaded: ")
				.append(corrections).append(corrections == 1 ? " correction" : " corrections");

		if (result.outcome() == Outcome.REPLACED) {
			message.append(". The file could not be used and was replaced with the defaults");
		} else if (result.outcome() == Outcome.CREATED) {
			message.append(". The file was missing and was created with the defaults");
		}

		source.sendSuccess(() -> Component.literal(message.toString()), false);
		return corrections == 0 && result.errors().isEmpty() ? 1 : 0;
	}
}
