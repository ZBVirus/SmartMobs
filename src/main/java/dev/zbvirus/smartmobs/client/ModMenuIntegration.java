package dev.zbvirus.smartmobs.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Optional Mod Menu entrypoint. Only loaded by Mod Menu when it is installed; delegates
 * directly to the same config screen factory used by the client keybinding.
 */
public final class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return parent -> SmartMobsClient.createConfigScreen(parent);
	}
}
