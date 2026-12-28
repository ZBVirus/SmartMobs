package dev.zbvirus.smartmobs.mc.command;

import java.io.IOException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import dev.zbvirus.smartmobs.config.ConfigKeys;
import dev.zbvirus.smartmobs.config.SmartMobsConfigManager;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.mc.debug.DebugFocusPolicy;
import dev.zbvirus.smartmobs.mc.debug.ServerDebugManager;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/**
 * Registers the server-side {@code /smartmobs} command tree via Fabric's
 * {@link CommandRegistrationCallback}.
 */
public final class SmartMobsCommands {
	private static final AtomicBoolean REGISTERED = new AtomicBoolean();

	private SmartMobsCommands() {
	}

	/**
	 * Registers the command callback. Safe to call more than once.
	 *
	 * <p>Also ensures the shared config manager and server debug manager are initialized,
	 * so wiring this method in the main entrypoint is sufficient for command functionality.
	 */
	public static void register() {
		SmartMobsConfigManager.initialize();
		ServerDebugManager.initialize();
		if (!REGISTERED.compareAndSet(false, true)) {
			return;
		}
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				registerCommands(dispatcher));
	}

	private static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
		LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("smartmobs");
		root.then(Commands.literal("debug")
				.requires(SmartMobsCommands::hasDebugPermission)
				.executes(context -> setDebug(context, null))
				.then(Commands.literal("on")
						.executes(context -> setDebug(context, Boolean.TRUE)))
				.then(Commands.literal("off")
						.executes(context -> setDebug(context, Boolean.FALSE)))
				.then(Commands.literal("target")
						.executes(SmartMobsCommands::debugTargetUsage)
						.then(Commands.literal("clear")
								.executes(SmartMobsCommands::debugTargetClear))
						.then(Commands.argument("targets", EntityArgument.entities())
								.executes(SmartMobsCommands::debugTargetSet)))
				.then(Commands.literal("all")
						.executes(SmartMobsCommands::debugTargetClear)));


		root.then(Commands.literal("config")
				.requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
				.then(Commands.literal("get")
						.executes(SmartMobsCommands::configGetAll)
						.then(Commands.argument("key", StringArgumentType.word())
								.executes(SmartMobsCommands::configGetKey)))
				.then(Commands.literal("set")
						.then(Commands.argument("key", StringArgumentType.word())
								.then(Commands.argument("value", StringArgumentType.greedyString())
										.executes(SmartMobsCommands::configSet))))
				.then(Commands.literal("reload")
						.executes(SmartMobsCommands::configReload)));

		dispatcher.register(root);
	}

	private static boolean hasDebugPermission(CommandSourceStack source) {
		int level = SmartMobsConfigManager.getInstance().get().debugPermissionLevel();
		if (level <= SmartMobsConfig.MIN_DEBUG_PERMISSION_LEVEL) {
			return true;
		}
		Permission permission = switch (Math.min(level, SmartMobsConfig.MAX_DEBUG_PERMISSION_LEVEL)) {
			case 1 -> Permissions.COMMANDS_MODERATOR;
			case 2 -> Permissions.COMMANDS_GAMEMASTER;
			case 3 -> Permissions.COMMANDS_ADMIN;
			default -> Permissions.COMMANDS_OWNER;
		};
		return source.permissions().hasPermission(permission);
	}

	private static int setDebug(CommandContext<CommandSourceStack> context, Boolean forced) {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(Component.literal("Only a player can toggle personal debug."));
			return 0;
		}
		ServerDebugManager debug = ServerDebugManager.get();
		boolean enabled = forced != null
				? debug.setDebugEnabled(player, forced)
				: debug.toggle(player);
		source.sendSuccess(() -> Component.literal("SmartMobs debug " + (enabled ? "enabled" : "disabled")
				+ " for " + player.getName().getString()), false);
		return 1;
	}

	private static int debugTargetUsage(CommandContext<CommandSourceStack> context) {
		context.getSource().sendSuccess(() -> Component.literal(
				"Usage: /smartmobs debug target <selector> (e.g. @e[type=zombie,limit=1,sort=nearest]) "
						+ "or /smartmobs debug target clear"),
				false);
		return 0;
	}

	private static int debugTargetSet(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(Component.literal("Only a player can target debug mobs."));
			return 0;
		}
		Collection<? extends Entity> selected = EntityArgument.getEntities(context, "targets");
		Map<UUID, String> names = new LinkedHashMap<>();
		boolean capped = false;
		for (Entity entity : selected) {
			if (!(entity instanceof Mob mob)) {
				continue;
			}
			UUID mobId = mob.getUUID();
			if (names.containsKey(mobId)) {
				continue;
			}
			if (names.size() >= DebugFocusPolicy.MAX_FOCUSED_ENTITY_IDS) {
				capped = true;
				continue;
			}
			names.put(mobId, mob.getName().getString());
		}
		if (names.isEmpty()) {
			source.sendFailure(Component.literal(
					"No matching mobs found for that selector. Debug targeting only applies to mobs; "
							+ "try @e[type=zombie,limit=1,sort=nearest]."));
			return 0;
		}
		Set<UUID> applied = ServerDebugManager.get().setDebugFocus(player, names.keySet());
		int count = applied.size();
		StringBuilder firstNames = new StringBuilder();
		int shown = 0;
		for (Map.Entry<UUID, String> entry : names.entrySet()) {
			if (!applied.contains(entry.getKey())) {
				continue;
			}
			if (shown == 2) {
				firstNames.append(", ...");
				break;
			}
			if (shown > 0) {
				firstNames.append(", ");
			}
			firstNames.append(entry.getValue());
			shown++;
		}
		String suffix = capped ? " (capped at " + DebugFocusPolicy.MAX_FOCUSED_ENTITY_IDS + ")" : "";
		String feedback = "SmartMobs debug focused on " + count + " mob(s): " + firstNames + suffix;
		source.sendSuccess(() -> Component.literal(feedback), false);
		return count;
	}

	private static int debugTargetClear(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(Component.literal("Only a player can clear personal debug targets."));
			return 0;
		}
		ServerDebugManager.get().clearDebugFocus(player.getUUID());
		source.sendSuccess(() -> Component.literal(
				"SmartMobs debug target cleared; showing all nearby mobs."), false);
		return 1;
	}

	private static int configGetAll(CommandContext<CommandSourceStack> context) {
		SmartMobsConfig config = SmartMobsConfigManager.getInstance().get();
		StringBuilder message = new StringBuilder("SmartMobs config:");
		for (String key : ConfigKeys.supportedKeys()) {
			message.append('\n').append(key).append('=').append(ConfigKeys.getValue(config, key));
		}
		context.getSource().sendSuccess(() -> Component.literal(message.toString()), false);
		return 1;
	}

	private static int configGetKey(CommandContext<CommandSourceStack> context) {
		String key = StringArgumentType.getString(context, "key");
		if (!ConfigKeys.isSupported(key)) {
			context.getSource().sendFailure(Component.literal("Unknown config key '" + key
					+ "'. Supported keys: " + String.join(", ", ConfigKeys.supportedKeys())));
			return 0;
		}
		SmartMobsConfig config = SmartMobsConfigManager.getInstance().get();
		String value = ConfigKeys.getValue(config, key);
		context.getSource().sendSuccess(() -> Component.literal(key + " = " + value), false);
		return 1;
	}

	private static int configSet(CommandContext<CommandSourceStack> context) {
		String key = StringArgumentType.getString(context, "key");
		String value = StringArgumentType.getString(context, "value").trim();
		SmartMobsConfigManager manager = SmartMobsConfigManager.getInstance();
		SmartMobsConfig saved;
		try {
			SmartMobsConfig updated = ConfigKeys.withValue(manager.get(), key, value);
			saved = manager.replace(updated);
		} catch (IllegalArgumentException e) {
			context.getSource().sendFailure(Component.literal(e.getMessage()));
			return 0;
		} catch (IOException e) {
			context.getSource().sendFailure(Component.literal("Failed to save config: " + e.getMessage()));
			return 0;
		}
		String savedValue = ConfigKeys.getValue(saved, key);
		context.getSource().sendSuccess(() -> Component.literal("Set " + key + " = " + savedValue), false);
		return 1;
	}

	private static int configReload(CommandContext<CommandSourceStack> context) {
		try {
			SmartMobsConfigManager.getInstance().reload();
		} catch (IOException e) {
			context.getSource().sendFailure(Component.literal("Failed to reload config: " + e.getMessage()));
			return 0;
		}
		context.getSource().sendSuccess(() -> Component.literal("SmartMobs config reloaded."), false);
		return 1;
	}
}
