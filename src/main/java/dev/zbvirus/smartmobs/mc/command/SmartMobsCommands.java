package dev.zbvirus.smartmobs.mc.command;

import java.io.IOException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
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
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupWhy;
import dev.zbvirus.smartmobs.core.api.MobInspection;
import dev.zbvirus.smartmobs.core.api.MobWhy;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.mc.debug.DebugChannels;
import dev.zbvirus.smartmobs.mc.debug.DebugFocusPolicy;
import dev.zbvirus.smartmobs.mc.debug.DebugFormat;
import dev.zbvirus.smartmobs.mc.debug.DebugNameCatalog;
import dev.zbvirus.smartmobs.mc.debug.DebugTagMode;
import dev.zbvirus.smartmobs.mc.debug.DebugTagProvider;
import dev.zbvirus.smartmobs.mc.debug.ServerDebugManager;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.runtime.LevelRuntime;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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
				.then(Commands.literal("chat")
						.executes(context -> debugChannel(context, DebugChannel.CHAT, null))
						.then(Commands.literal("on")
								.executes(context -> debugChannel(context, DebugChannel.CHAT, Boolean.TRUE)))
						.then(Commands.literal("off")
								.executes(context -> debugChannel(context, DebugChannel.CHAT, Boolean.FALSE))))
				.then(Commands.literal("bar")
						.executes(context -> debugChannel(context, DebugChannel.BAR, null))
						.then(Commands.literal("on")
								.executes(context -> debugChannel(context, DebugChannel.BAR, Boolean.TRUE)))
						.then(Commands.literal("off")
								.executes(context -> debugChannel(context, DebugChannel.BAR, Boolean.FALSE))))
				.then(Commands.literal("particles")
						.executes(context -> debugChannel(context, DebugChannel.PARTICLES, null))
						.then(Commands.literal("on")
								.executes(context -> debugChannel(context, DebugChannel.PARTICLES, Boolean.TRUE)))
						.then(Commands.literal("off")
								.executes(context -> debugChannel(context, DebugChannel.PARTICLES, Boolean.FALSE))))
				.then(Commands.literal("labels")
						.executes(context -> debugChannel(context, DebugChannel.LABELS, null))
						.then(Commands.literal("on")
								.executes(context -> debugChannel(context, DebugChannel.LABELS, Boolean.TRUE)))
						.then(Commands.literal("off")
								.executes(context -> debugChannel(context, DebugChannel.LABELS, Boolean.FALSE))))
				.then(Commands.literal("tags")
						.executes(context -> debugTags(context, null))
						.then(Commands.literal("names")
								.executes(context -> debugTags(context, DebugTagMode.NAMES)))
						.then(Commands.literal("uuid")
								.executes(context -> debugTags(context, DebugTagMode.UUID))))
				.then(Commands.literal("status")
						.executes(SmartMobsCommands::debugStatus))
				.then(Commands.literal("help")
						.executes(SmartMobsCommands::debugHelp))
				.then(Commands.literal("inspect")
						.executes(context -> debugInspect(context, null))
						.then(Commands.argument("target", EntityArgument.entity())
								.executes(context -> debugInspect(context,
										EntityArgument.getEntity(context, "target")))))
				.then(Commands.literal("target")
						.executes(SmartMobsCommands::debugTargetUsage)
						.then(Commands.literal("clear")
								.executes(SmartMobsCommands::debugTargetClear))
						.then(Commands.argument("targets", EntityArgument.entities())
								.executes(SmartMobsCommands::debugTargetSet)))
				.then(Commands.literal("all")
						.executes(SmartMobsCommands::debugTargetClear)));


		root.then(Commands.literal("why")
				.executes(context -> whyCommand(context, null))
				.then(Commands.argument("target", EntityArgument.entity())
						.executes(context -> whyCommand(context,
								EntityArgument.getEntity(context, "target")))));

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

	private enum DebugChannel {
		CHAT("chat"),
		BAR("action bar"),
		PARTICLES("particles"),
		LABELS("labels");

		private final String label;

		DebugChannel(String label) {
			this.label = label;
		}
	}

	private static int debugChannel(CommandContext<CommandSourceStack> context, DebugChannel channel,
			Boolean forced) {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(Component.literal("Only a player can change personal debug channels."));
			return 0;
		}
		ServerDebugManager debug = ServerDebugManager.get();
		DebugChannels updated = debug.updateChannels(player, current -> switch (channel) {
			case CHAT -> forced == null ? current.toggleChat() : current.withChat(forced);
			case BAR -> forced == null ? current.toggleBar() : current.withBar(forced);
			case PARTICLES -> forced == null ? current.toggleParticles() : current.withParticles(forced);
			case LABELS -> forced == null ? current.toggleLabels() : current.withLabels(forced);
		});
		boolean state = switch (channel) {
			case CHAT -> updated.chat();
			case BAR -> updated.bar();
			case PARTICLES -> updated.particles();
			case LABELS -> updated.labels();
		};
		String feedback = "SmartMobs debug " + channel.label + " " + (state ? "enabled" : "disabled");
		source.sendSuccess(() -> Component.literal(feedback), false);
		return 1;
	}

	private static int debugTags(CommandContext<CommandSourceStack> context, DebugTagMode forced) {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(Component.literal("Only a player can change personal debug tag mode."));
			return 0;
		}
		ServerDebugManager debug = ServerDebugManager.get();
		DebugTagMode mode = forced != null ? debug.setTagMode(player, forced) : debug.toggleTagMode(player);
		String example = mode == DebugTagMode.NAMES
				? exampleName()
				: DebugFormat.entityTag(player.getUUID());
		String feedback = "SmartMobs debug tag mode: " + mode.commandName() + " (e.g. " + example + ")";
		source.sendSuccess(() -> Component.literal(feedback), false);
		return 1;
	}

	private static String exampleName() {
		return DebugNameCatalog.names().stream()
				.findFirst()
				.orElse("Mira Hollow");
	}

	private static int debugStatus(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(Component.literal("Only a player can view personal debug status."));
			return 0;
		}
		ServerDebugManager debug = ServerDebugManager.get();
		SmartMobsConfig cfg = SmartMobsConfigManager.getInstance().get();
		boolean enabled = debug.isDebugEnabled(player);
		Set<UUID> focus = debug.focusedMobs(player.getUUID());
		DebugTagProvider provider = debug.tagProviderFor(player.getUUID());
		String focusText = focus.isEmpty() ? "all nearby mobs" : focus.size() + " focused mob(s)";
		StringBuilder status = new StringBuilder("SmartMobs debug status:")
				.append("\nEnabled: ").append(enabled ? "yes" : "no")
				.append("\nFocus: ").append(focusText);
		if (!focus.isEmpty()) {
			int shown = 0;
			for (UUID mobId : focus) {
				if (shown >= DebugFocusPolicy.MAX_FOCUSED_ENTITY_IDS) {
					break;
				}
				Entity entity = resolveFocusedEntity(player, mobId);
				status.append("\n  ");
				if (entity != null) {
					status.append(DebugFormat.targetEntry(mobId, entity.getName().getString(),
							entity.getX(), entity.getY(), entity.getZ(), provider));
				} else {
					status.append(DebugFormat.tag(mobId, provider)).append(" (not loaded)");
				}
				shown++;
			}
		}
		status.append("\nChannels: ").append(debug.channelsFor(player).summary())
				.append("\nTags: ").append(debug.tagModeFor(player.getUUID()).commandName())
				.append("\nCooldowns: mobState=").append(cfg.debugMobStateCooldownTicks())
				.append("t, chat=").append(cfg.debugChatCooldownTicks()).append('t')
				.append("\nPermission level: ").append(cfg.debugPermissionLevel());
		String statusMessage = status.toString();
		source.sendSuccess(() -> Component.literal(statusMessage), false);
		return 1;
	}

	private static int debugHelp(CommandContext<CommandSourceStack> context) {
		String help = "SmartMobs debug commands:"
				+ "\n/smartmobs debug [on|off] - toggle or set personal debug"
				+ "\n/smartmobs debug chat|bar|particles|labels [on|off] - set output channels (per-player, default all on)"
				+ "\n/smartmobs debug tags [names|uuid] - toggle or set debug tag mode (default names)"
				+ "\n[s] Right-click a mob with a vanilla stick (debug on) to toggle it in/out of focus"
				+ "\n/smartmobs debug target <selector> | clear | all - focus on specific mobs"
				+ "\n/smartmobs debug inspect [target] - inspect a mob's current decision"
				+ "\n/smartmobs debug status - show debug state, focus, and channels"
				+ "\n/smartmobs debug help - show this help";
		context.getSource().sendSuccess(() -> Component.literal(help), false);
		return 1;
	}

	private static int debugInspect(CommandContext<CommandSourceStack> context, Entity target) {
		CommandSourceStack source = context.getSource();
		if (target != null) {
			if (!(target instanceof Mob mob)) {
				source.sendFailure(Component.literal("Debug inspect only supports mobs; "
						+ target.getName().getString() + " is not a mob."));
				return 0;
			}
			return inspectMob(source, mob, context);
		}
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(Component.literal(
					"Only a player can inspect without a target. Use /smartmobs debug inspect <target>."));
			return 0;
		}
		Set<UUID> focus = ServerDebugManager.get().focusedMobs(player.getUUID());
		if (focus.size() > 1) {
			source.sendFailure(Component.literal("Multiple mobs are focused; specify a target: "
					+ "/smartmobs debug inspect <target>"));
			return 0;
		}
		if (focus.size() == 1) {
			Mob focused = resolveFocusedMob(player, focus.iterator().next());
			if (focused == null) {
				source.sendFailure(Component.literal(
						"Focused mob is no longer present in this dimension."));
				return 0;
			}
			return inspectMob(source, focused, context);
		}
		Mob nearest = nearestMob(player, 16.0);
		if (nearest == null) {
			source.sendFailure(Component.literal(
					"No mobs within 16 blocks to inspect. Use /smartmobs debug inspect <target>."));
			return 0;
		}
		return inspectMob(source, nearest, context);
	}

	private static Entity resolveFocusedEntity(ServerPlayer player, UUID mobId) {
		if (!(player.level() instanceof ServerLevel level)) {
			return null;
		}
		LevelRuntime runtime = SmartMobsRuntime.get().levelRuntimeIfPresent(level);
		if (runtime == null) {
			return null;
		}
		Entity entity = runtime.findEntity(mobId);
		if (entity != null && entity.level() == level && !entity.isRemoved() && entity.isAlive()) {
			return entity;
		}
		return null;
	}

	private static Mob resolveFocusedMob(ServerPlayer player, UUID mobId) {
		Entity entity = resolveFocusedEntity(player, mobId);
		return entity instanceof Mob mob ? mob : null;
	}

	private static Mob nearestMob(ServerPlayer player, double radius) {
		if (!(player.level() instanceof ServerLevel level)) {
			return null;
		}
		double maxSq = radius * radius;
		Mob nearest = null;
		double best = Double.MAX_VALUE;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(radius),
				candidate -> candidate.isAlive() && !candidate.isRemoved())) {
			double distance = player.distanceToSqr(mob);
			if (distance <= maxSq && distance < best) {
				best = distance;
				nearest = mob;
			}
		}
		return nearest;
	}

	private static int inspectMob(CommandSourceStack source, Mob mob, CommandContext<CommandSourceStack> context) {
		EntityRef ref = EntityAdapter.refOf(mob);
		Optional<MobInspection> inspection = SmartMobsRuntime.get().inspect(ref);
		if (inspection.isEmpty()) {
			String message = DebugFormat.noInspection(mob.getName().getString());
			source.sendSuccess(() -> Component.literal(message), false);
			return 0;
		}
		long currentTick = context.getSource().getLevel().getGameTime();
		ServerPlayer viewer = source.getPlayer();
		DebugTagProvider provider = viewer == null
				? null
				: ServerDebugManager.get().tagProviderFor(viewer.getUUID());
		Optional<MobWhy> why = SmartMobsRuntime.get().explain(ref);
		Optional<GroupWhy> groupWhy = SmartMobsRuntime.get().explainGroup(ref);
		String message = (why.isPresent() || groupWhy.isPresent())
				? DebugFormat.inspection(mob.getName().getString(), inspection.get(), currentTick,
						provider, why.orElse(null), groupWhy.orElse(null))
				: DebugFormat.inspection(mob.getName().getString(), inspection.get(),
						currentTick, provider);
		source.sendSuccess(() -> Component.literal(message), false);
		return 1;
	}

	private static int whyCommand(CommandContext<CommandSourceStack> context, Entity target) {
		CommandSourceStack source = context.getSource();
		ServerLevel level = source.getLevel();
		ServerPlayer player = source.getPlayer();
		long now = level.getGameTime();
		if (player != null && !ServerDebugManager.get().tryWhyQuery(player.getUUID(), now,
				WhyPolicy.WHY_THROTTLE_TICKS)) {
			source.sendSuccess(() -> Component.literal(WhyPolicy.THROTTLE_MESSAGE), false);
			return 0;
		}
		LevelRuntime runtime = SmartMobsRuntime.get().levelRuntimeIfPresent(level);
		Mob mob = resolveWhyTarget(source, target, player, level, runtime);
		if (mob == null) {
			return 0;
		}
		EntityRef ref = EntityAdapter.refOf(mob);
		Optional<MobWhy> why = SmartMobsRuntime.get().explain(ref);
		if (why.isEmpty()) {
			source.sendFailure(Component.literal("No smart behavior data is available for "
					+ mob.getName().getString() + "."));
			return 0;
		}
		Optional<GroupWhy> groupWhy = SmartMobsRuntime.get().explainGroup(ref);
		WhyPolicy.TargetNameResolver resolver = refTarget -> {
			if (refTarget == null || runtime == null) {
				return null;
			}
			Entity entity = runtime.findEntity(refTarget.id());
			if (entity == null || entity.level() != level || entity.isRemoved()) {
				return null;
			}
			return entity.getName().getString();
		};
		String message = WhyPolicy.formatWhy(mob.getName().getString(), why.get(),
				groupWhy.orElse(null), resolver);
		source.sendSuccess(() -> Component.literal(message), false);
		return 1;
	}

	private static Mob resolveWhyTarget(CommandSourceStack source, Entity target, ServerPlayer player,
			ServerLevel level, LevelRuntime runtime) {
		if (runtime == null) {
			source.sendFailure(Component.literal("No SmartMobs runtime is active in this dimension."));
			return null;
		}
		if (target != null) {
			if (!(target instanceof Mob mob)) {
				source.sendFailure(Component.literal("/smartmobs why only supports mobs; "
						+ target.getName().getString() + " is not a mob."));
				return null;
			}
			if (target.level() != level || target.isRemoved() || !target.isAlive()) {
				source.sendFailure(Component.literal("That mob is not alive in this dimension."));
				return null;
			}
			if (runtime.brain(mob.getUUID()) == null) {
				source.sendFailure(Component.literal("That mob is not tracked by SmartMobs."));
				return null;
			}
			if (player != null && !WhyPolicy.withinRange(player.distanceToSqr(target))) {
				source.sendFailure(Component.literal("That mob is more than "
						+ (int) WhyPolicy.WHY_RANGE_BLOCKS + " blocks away."));
				return null;
			}
			return mob;
		}
		if (player == null) {
			source.sendFailure(Component.literal(
					"Specify a target from the console: /smartmobs why <target>"));
			return null;
		}
		Mob nearest = nearestTrackedMob(player, level, runtime, WhyPolicy.WHY_RANGE_BLOCKS);
		if (nearest == null) {
			source.sendFailure(Component.literal("No tracked smart mobs within "
					+ (int) WhyPolicy.WHY_RANGE_BLOCKS + " blocks."));
			return null;
		}
		return nearest;
	}

	private static Mob nearestTrackedMob(ServerPlayer player, ServerLevel level, LevelRuntime runtime,
			double radius) {
		double maxSq = radius * radius;
		Mob nearest = null;
		double best = Double.MAX_VALUE;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(radius),
				candidate -> candidate.isAlive() && !candidate.isRemoved()
						&& candidate.level() == level && runtime.brain(candidate.getUUID()) != null)) {
			double distance = player.distanceToSqr(mob);
			if (distance <= maxSq && distance < best) {
				best = distance;
				nearest = mob;
			}
		}
		return nearest;
	}

	private static int debugTargetUsage(CommandContext<CommandSourceStack> context) {
		context.getSource().sendSuccess(() -> Component.literal(
				"Usage: /smartmobs debug target <selector> (e.g. @e[type=zombie,limit=1,sort=nearest]) "
						+ "or /smartmobs debug target clear; see /smartmobs debug help"),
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
		DebugTagProvider provider = ServerDebugManager.get().tagProviderFor(player.getUUID());
		Map<UUID, String> entries = new LinkedHashMap<>();
		boolean capped = false;
		for (Entity entity : selected) {
			if (!(entity instanceof Mob mob)) {
				continue;
			}
			UUID mobId = mob.getUUID();
			if (entries.containsKey(mobId)) {
				continue;
			}
			if (entries.size() >= DebugFocusPolicy.MAX_FOCUSED_ENTITY_IDS) {
				capped = true;
				continue;
			}
			entries.put(mobId, DebugFormat.targetEntry(mobId, mob.getName().getString(),
					mob.getX(), mob.getY(), mob.getZ(), provider));
		}
		if (entries.isEmpty()) {
			source.sendFailure(Component.literal(
					"No matching mobs found for that selector. Debug targeting only applies to mobs; "
							+ "try @e[type=zombie,limit=1,sort=nearest]."));
			return 0;
		}
		Set<UUID> applied = ServerDebugManager.get().setDebugFocus(player, entries.keySet());
		int count = applied.size();
		StringBuilder feedback = new StringBuilder("SmartMobs debug focused on ")
				.append(count).append(" mob(s):");
		for (Map.Entry<UUID, String> entry : entries.entrySet()) {
			if (!applied.contains(entry.getKey())) {
				continue;
			}
			feedback.append('\n').append(entry.getValue());
		}
		if (capped) {
			feedback.append("\n(capped at ").append(DebugFocusPolicy.MAX_FOCUSED_ENTITY_IDS)
					.append(')');
		}
		String message = feedback.toString();
		source.sendSuccess(() -> Component.literal(message), false);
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
