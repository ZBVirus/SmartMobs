package io.github.zbvirus.smartmobs;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;

import net.fabricmc.api.DedicatedServerModInitializer;

/**
 * Server entrypoint. Runs once when a dedicated server starts, before any world is
 * loaded, and records that it ran so that the game tests can check it.
 *
 * <p>This class is a placeholder that exercises the build and test pipeline.
 * Real mechanics live in their own packages and are listed as additional
 * {@code server} entrypoints in {@code fabric.mod.json}.
 */
public final class Startup implements DedicatedServerModInitializer {
	/** The version string passed to {@link #start}, or empty if the hook has not run. */
	private static final AtomicReference<String> STARTED_VERSION = new AtomicReference<>("");

	@Override
	public void onInitializeServer() {
		start(SmartMobs.version(), SmartMobs.LOGGER);
	}

	/**
	 * Runs the startup hook: validates the version and logs the startup message.
	 *
	 * @param version the mod version from {@code fabric.mod.json}
	 * @param logger  the logger that receives the startup message
	 * @throws IllegalArgumentException if the version is not in {@code major.minor.patch} form
	 */
	static void start(String version, Logger logger) {
		VersionInfo versionInfo = VersionInfo.parse(version);
		logger.info(startupMessage(versionInfo));
		STARTED_VERSION.set(versionInfo.toString());
	}

	/**
	 * Builds the message logged when the server starts.
	 *
	 * @param version the parsed mod version
	 * @return the startup message
	 */
	static String startupMessage(VersionInfo version) {
		return "Smart Mobs " + version + " loaded";
	}

	/**
	 * Returns whether the startup hook has run in this JVM.
	 */
	public static boolean hasStarted() {
		return !STARTED_VERSION.get().isEmpty();
	}

	/**
	 * Returns the version the startup hook ran with, or empty if it has not run.
	 */
	public static Optional<String> startedVersion() {
		return Optional.of(STARTED_VERSION.get()).filter(version -> !version.isEmpty());
	}
}
