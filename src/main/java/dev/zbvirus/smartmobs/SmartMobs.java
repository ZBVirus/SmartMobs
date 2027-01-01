package dev.zbvirus.smartmobs;

import dev.zbvirus.smartmobs.config.SmartMobsConfigManager;
import dev.zbvirus.smartmobs.mc.command.SmartMobsCommands;
import dev.zbvirus.smartmobs.mc.debug.ServerDebugManager;
import dev.zbvirus.smartmobs.mc.special.S6Features;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SmartMobs implements ModInitializer {
	public static final String MOD_ID = "smartmobs";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		SmartMobsConfigManager.initialize();
		ServerDebugManager.initialize();
		SmartMobsCommands.register();
		SmartMobsRuntime.initialize();
		S6Features.initialize();
		LOGGER.info("Smart Mobs loaded");
	}
}
