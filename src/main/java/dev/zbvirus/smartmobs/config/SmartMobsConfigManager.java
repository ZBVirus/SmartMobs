package dev.zbvirus.smartmobs.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Owns the server's immutable {@link SmartMobsConfig} snapshot and its per-instance
 * {@code config/smartmobs.json} persistence.
 *
 * <p>All disk access happens only on load/reload/save. The manager accepts an explicit
 * config file path so persistence can be tested without a Minecraft runtime.
 */
public final class SmartMobsConfigManager {
	public static final String DEFAULT_FILE_NAME = "smartmobs.json";

	private static final Logger LOGGER = LoggerFactory.getLogger(SmartMobsConfigManager.class);
	private static final AtomicInteger BACKUP_COUNTER = new AtomicInteger();

	private static volatile SmartMobsConfigManager instance;

	private final Path configFile;
	private final List<Consumer<SmartMobsConfig>> listeners = new CopyOnWriteArrayList<>();
	private volatile SmartMobsConfig config = SmartMobsConfig.defaults();

	public SmartMobsConfigManager(Path configFile) {
		this.configFile = Objects.requireNonNull(configFile, "configFile").toAbsolutePath();
	}

	/** Creates a manager backed by {@code <configDir>/smartmobs.json}. */
	public static SmartMobsConfigManager forConfigDir(Path configDir) {
		return new SmartMobsConfigManager(Objects.requireNonNull(configDir, "configDir")
				.resolve(DEFAULT_FILE_NAME));
	}

	/** Initializes the shared manager using Fabric's per-instance config directory. */
	public static SmartMobsConfigManager initialize() {
		SmartMobsConfigManager current = instance;
		if (current != null) {
			return current;
		}
		synchronized (SmartMobsConfigManager.class) {
			if (instance == null) {
				SmartMobsConfigManager manager = forConfigDir(FabricLoader.getInstance().getConfigDir());
				try {
					manager.reload();
				} catch (IOException e) {
					LOGGER.warn("Failed to read SmartMobs config {}; using defaults", manager.configFile, e);
				}
				instance = manager;
			}
			return instance;
		}
	}

	public static SmartMobsConfigManager getInstance() {
		SmartMobsConfigManager current = instance;
		return current != null ? current : initialize();
	}

	/** Returns the current immutable snapshot without touching disk. */
	public SmartMobsConfig get() {
		return config;
	}

	public Path configFile() {
		return configFile;
	}

	public void addListener(Consumer<SmartMobsConfig> listener) {
		listeners.add(Objects.requireNonNull(listener, "listener"));
	}

	public void removeListener(Consumer<SmartMobsConfig> listener) {
		listeners.remove(listener);
	}

	/**
	 * Loads the config file. Malformed or invalid JSON is backed up to a clearly named
	 * {@code .broken-*.bak} file and defaults are loaded (and rewritten).
	 */
	public synchronized SmartMobsConfig reload() throws IOException {
		SmartMobsConfig loaded;
		if (!Files.exists(configFile)) {
			loaded = SmartMobsConfig.defaults();
		} else {
			String text = Files.readString(configFile, StandardCharsets.UTF_8);
			try {
				loaded = ConfigCodec.fromJson(text);
			} catch (ConfigCodec.ParseException e) {
				Path backup = backupMalformedFile(e);
				LOGGER.warn("SmartMobs config {} was invalid ({}); backed up to {} and reset to defaults",
						configFile, e.getMessage(), backup);
				loaded = SmartMobsConfig.defaults();
				try {
					saveToDisk(loaded);
				} catch (IOException saveError) {
					LOGGER.warn("Failed to rewrite default SmartMobs config {}", configFile, saveError);
				}
			}
		}
		swapAndNotify(loaded);
		return loaded;
	}

	/**
	 * Sanitizes, atomically saves, and publishes a new snapshot, then notifies listeners.
	 */
	public synchronized SmartMobsConfig replace(SmartMobsConfig newConfig) throws IOException {
		Objects.requireNonNull(newConfig, "newConfig");
		SmartMobsConfig sanitized = newConfig.clamped();
		saveToDisk(sanitized);
		swapAndNotify(sanitized);
		return sanitized;
	}

	private void swapAndNotify(SmartMobsConfig snapshot) {
		this.config = snapshot;
		for (Consumer<SmartMobsConfig> listener : listeners) {
			try {
				listener.accept(snapshot);
			} catch (RuntimeException e) {
				LOGGER.warn("SmartMobs config listener failed", e);
			}
		}
	}

	private Path backupMalformedFile(ConfigCodec.ParseException cause) {
		Path directory = configFile.getParent();
		String baseName = configFile.getFileName().toString();
		Path backup = null;
		for (int attempt = 0; attempt < 100; attempt++) {
			String suffix = Long.toString(System.currentTimeMillis()) + "-"
					+ BACKUP_COUNTER.incrementAndGet();
			Path candidate = directory.resolve(baseName + ".broken-" + suffix + ".bak");
			if (!Files.exists(candidate)) {
				backup = candidate;
				break;
			}
		}
		if (backup == null) {
			backup = directory.resolve(baseName + ".broken.bak");
		}
		try {
			Files.move(configFile, backup);
		} catch (IOException e) {
			LOGGER.warn("Failed to back up invalid SmartMobs config {} to {}", configFile, backup, e);
		}
		return backup;
	}

	private void saveToDisk(SmartMobsConfig snapshot) throws IOException {
		Path directory = configFile.getParent();
		if (directory != null) {
			Files.createDirectories(directory);
		}
		String json = ConfigCodec.toJson(snapshot);
		Path temp = Files.createTempFile(directory, configFile.getFileName().toString(), ".tmp");
		try {
			Files.writeString(temp, json, StandardCharsets.UTF_8);
			try {
				Files.move(temp, configFile, StandardCopyOption.ATOMIC_MOVE,
						StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temp, configFile, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temp);
		}
	}
}
