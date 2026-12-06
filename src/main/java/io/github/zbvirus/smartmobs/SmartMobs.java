package io.github.zbvirus.smartmobs;

import java.util.NoSuchElementException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Constants and small helpers shared by every mechanic in the mod.
 */
public final class SmartMobs {
	public static final String MOD_ID = "smartmobs";
	public static final Logger LOGGER = LoggerFactory.getLogger("Smart Mobs");

	private SmartMobs() {
	}

	/**
	 * Returns the mod version declared in {@code fabric.mod.json}.
	 *
	 * @throws NoSuchElementException if the loader has no mod container for {@code smartmobs}
	 */
	public static String version() {
		return FabricLoader.getInstance().getModContainer(MOD_ID)
				.orElseThrow(() -> new NoSuchElementException("Mod '" + MOD_ID + "' is not loaded"))
				.getMetadata().getVersion().getFriendlyString();
	}
}
