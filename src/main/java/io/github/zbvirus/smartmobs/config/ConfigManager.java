package io.github.zbvirus.smartmobs.config;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;

import io.github.zbvirus.smartmobs.SmartMobs;
import io.github.zbvirus.smartmobs.config.ConfigLoader.LoadResult;
import io.github.zbvirus.smartmobs.config.ConfigLoader.Outcome;

/**
 * Loads the config when the server has started and holds the values that are in use.
 *
 * <p>Nothing is kept from one server to the next. The file is read again on every
 * {@code SERVER_STARTED}, which also covers the game tests that start several servers in
 * one process, and the values are dropped on {@code SERVER_STOPPED}.
 */
public final class ConfigManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final AtomicReference<SmartMobsConfig> CURRENT = new AtomicReference<>();

	private ConfigManager() {
	}

	/**
	 * Registers the server lifecycle hooks and the command. Called once per server start
	 * from the server entrypoint; the hooks themselves are registered only once per process.
	 */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerLifecycleEvents.SERVER_STARTED.register(server -> load(SmartMobs.LOGGER));
			ServerLifecycleEvents.SERVER_STOPPED.register(server -> CURRENT.set(null));
			CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
					ReloadCommand.register(dispatcher));
		}
	}

	/**
	 * The config that is in use.
	 *
	 * @throws IllegalStateException if no server is running, or the server has not finished starting
	 */
	public static SmartMobsConfig config() {
		SmartMobsConfig config = CURRENT.get();
		if (config == null) {
			throw new IllegalStateException("The Smart Mobs config is not loaded: no server is running");
		}

		return config;
	}

	/** Reads the file again and makes the result the config in use. Called on the server thread. */
	static LoadResult reload() {
		return load(SmartMobs.LOGGER);
	}

	private static synchronized LoadResult load(Logger logger) {
		LoadResult result = ConfigLoader.load(ConfigLoader.configPath(FabricLoader.getInstance().getConfigDir()),
				ConfigOptions.SCHEMA);
		CURRENT.set(result.config());
		log(result, logger);
		return result;
	}

	private static void log(LoadResult result, Logger logger) {
		result.errors().forEach(logger::error);

		if (result.outcome() == Outcome.REPLACED && result.backup() != null) {
			logger.warn("The config file could not be used and was moved to {}. A new file with the defaults was written.",
					result.backup().getFileName());
		}

		for (Correction correction : result.config().corrections()) {
			logger.warn(correction.message());
		}

		logger.info("Smart Mobs config {}: {} correction(s)", switch (result.outcome()) {
			case CREATED -> "created with the defaults";
			case LOADED -> "loaded";
			case REPLACED -> "replaced with the defaults";
		}, result.config().correctionCount());
	}
}
