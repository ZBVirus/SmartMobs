package io.github.zbvirus.smartmobs;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;

import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.api.ModInitializer;

import io.github.zbvirus.smartmobs.alarm.AlarmSounds;
import io.github.zbvirus.smartmobs.ambush.AmbushManager;
import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.cover.CoverManager;
import io.github.zbvirus.smartmobs.dodge.DodgeManager;
import io.github.zbvirus.smartmobs.flank.FlankManager;
import io.github.zbvirus.smartmobs.flee.FleeManager;
import io.github.zbvirus.smartmobs.formation.BattleLinesManager;
import io.github.zbvirus.smartmobs.kiting.KitingManager;
import io.github.zbvirus.smartmobs.leader.LeaderCommandManager;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;
import io.github.zbvirus.smartmobs.pack.PackHuntManager;
import io.github.zbvirus.smartmobs.patrol.PatrolManager;
import io.github.zbvirus.smartmobs.place.PlaceMemoryManager;
import io.github.zbvirus.smartmobs.reinforcements.LeaderManager;
import io.github.zbvirus.smartmobs.reinforcements.ReinforcementsManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.revenge.RevengeManager;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.state.DecisionRolls;
import io.github.zbvirus.smartmobs.sun.SunShelterManager;
import io.github.zbvirus.smartmobs.threat.ThreatManager;
import io.github.zbvirus.smartmobs.villagers.VillageShelterManager;

/**
 * Entrypoint. Runs once per JVM in both the client (for single-player's integrated
 * server and LAN worlds) and on a dedicated server, before any world is loaded. It logs
 * the version and registers the parts of the mod that hook into the server's life: the
 * config in {@code config} and the per-mob memory in {@code memory}. Every manager only
 * registers Fabric API server event callbacks, so nothing server-only is loaded until a
 * server event fires.
 */
public final class Startup implements ModInitializer, DedicatedServerModInitializer {
	/** The version string passed to {@link #start}, or empty if the hook has not run. */
	private static final AtomicReference<String> STARTED_VERSION = new AtomicReference<>("");
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();

	@Override
	public void onInitialize() {
		if (!INITIALISED.compareAndSet(false, true)) {
			return;
		}

		start(SmartMobs.version(), SmartMobs.LOGGER);
		ConfigManager.init();
		DecisionRolls.init();
		MemoryStore.init();
		ChaseManager.init();
		AlarmSounds.init();
		RevengeManager.init();
		ReinforcementsManager.init();
		ThreatManager.init();
		LeaderManager.init();
		FleeManager.init();
		RetreatManager.init();
		SearchManager.init();
		PatrolManager.init();
		NumbersManager.init();
		VillageShelterManager.init();
		KitingManager.init();
		DodgeManager.init();
		CoverManager.init();
		BattleLinesManager.init();
		FlankManager.init();
		PackHuntManager.init();
		SunShelterManager.init();
		PlaceMemoryManager.init();
		AmbushManager.init();
		BreachManager.init();
		LeaderCommandManager.init();
	}

	@Override
	public void onInitializeServer() {
		onInitialize();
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
