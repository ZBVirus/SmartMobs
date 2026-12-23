package dev.zbvirus.smartmobs;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SmartMobs implements ModInitializer {
	public static final String MOD_ID = "smartmobs";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		LOGGER.info("Smart Mobs loaded");
	}
}
