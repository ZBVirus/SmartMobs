package io.github.zbvirus.smartmobs.config;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

import io.github.zbvirus.smartmobs.config.ConfigLoader.LoadResult;
import io.github.zbvirus.smartmobs.config.ConfigLoader.Outcome;

/**
 * The {@code smartmobs reload} command of the server console. It reads the config file
 * again while the server runs.
 *
 * <p>The command is registered for the console only. A player does not see it in the
 * command list and cannot run it, so it needs no permission level. A command block or
 * RCON, which have no player behind them, can run it like any console command.
 */
public final class ReloadCommand {
	private ReloadCommand() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(LiteralArgumentBuilder.<CommandSourceStack>literal("smartmobs")
				.requires(source -> !source.isPlayer())
				.then(LiteralArgumentBuilder.<CommandSourceStack>literal("reload")
						.executes(context -> reload(context.getSource()))));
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
