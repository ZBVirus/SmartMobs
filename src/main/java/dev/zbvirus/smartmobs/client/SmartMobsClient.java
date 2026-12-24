package dev.zbvirus.smartmobs.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

/**
 * Client entrypoint for the optional config screen and its keybinding.
 *
 * <p>S7/ModMenu can also call {@link #createConfigScreen(Screen)} directly without
 * relying on the keybinding.
 */
public final class SmartMobsClient implements ClientModInitializer {
	public static final String KEY_CATEGORY_NAMESPACE = "smartmobs";
	public static final String KEY_CATEGORY_PATH = "main";
	public static final String OPEN_CONFIG_TRANSLATION_KEY = "key.smartmobs.open_config";

	private static KeyMapping openConfigKey;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(
				Identifier.fromNamespaceAndPath(KEY_CATEGORY_NAMESPACE, KEY_CATEGORY_PATH));
		openConfigKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				OPEN_CONFIG_TRANSLATION_KEY,
				InputConstants.Type.KEYBOARD,
				InputConstants.KEY_O,
				category));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (openConfigKey != null && openConfigKey.consumeClick()) {
				openConfigScreen(client);
			}
		});
	}

	/** Factory for S7/ModMenu integration. */
	public static Screen createConfigScreen(Screen parent) {
		return SmartMobsConfigScreen.create(parent);
	}

	public static void openConfigScreen(Minecraft client) {
		client.setScreenAndShow(createConfigScreen(client.gui.screen()));
	}
}
