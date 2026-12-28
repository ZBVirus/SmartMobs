package dev.zbvirus.smartmobs.mc.debug;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/**
 * Registers the debug selection stick callback: right-clicking a mob while holding a
 * vanilla stick toggles that mob in or out of the player's debug focus.
 */
public final class DebugStickSelection {
	private DebugStickSelection() {
	}

	public static void register(ServerDebugManager manager) {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
				handle(manager, player, level, hand, entity));
	}

	private static InteractionResult handle(ServerDebugManager manager, Player player, Level level,
			InteractionHand hand, Entity entity) {
		if (!(level instanceof ServerLevel)) {
			return InteractionResult.PASS;
		}
		if (!(player instanceof ServerPlayer serverPlayer)) {
			return InteractionResult.PASS;
		}
		if (serverPlayer.getItemInHand(hand).getItem() != Items.STICK) {
			return InteractionResult.PASS;
		}
		if (!(entity instanceof Mob mob)) {
			return InteractionResult.PASS;
		}
		if (mob.level() != level || mob.isRemoved() || !mob.isAlive()) {
			return InteractionResult.PASS;
		}
		if (!manager.isDebugEnabled(serverPlayer)) {
			manager.sendDebugDisabledStickHint(serverPlayer);
			return InteractionResult.CONSUME;
		}
		DebugSelectionPolicy.ToggleResult result = manager.toggleFocusedMob(serverPlayer, mob);
		String feedback = DebugSelectionPolicy.toggleFeedback(
				mob.getUUID(), mob.getName().getString(), result,
				manager.tagProviderFor(serverPlayer.getUUID()));
		serverPlayer.sendSystemMessage(Component.literal(feedback));
		return InteractionResult.CONSUME;
	}
}
