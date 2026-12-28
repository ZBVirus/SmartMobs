package dev.zbvirus.smartmobs.mc.debug;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Loads the generated human-readable debug name list from
 * {@code /smartmobs/debug_names.txt}. Missing or unreadable resources fall back
 * to an empty list instead of failing server startup; callers then fall back to
 * UUID tags.
 */
public final class DebugNameCatalog {
	public static final String RESOURCE_PATH = "/smartmobs/debug_names.txt";
	private static final List<String> DEFAULT_NAMES = loadFrom(DebugNameCatalog.class.getClassLoader());

	private DebugNameCatalog() {
	}

	/** Returns the cached default catalog (unmodifiable, possibly empty). */
	public static List<String> names() {
		return DEFAULT_NAMES;
	}

	public static int size() {
		return DEFAULT_NAMES.size();
	}

	/** Loads the catalog from the classloader that loaded this class. */
	public static List<String> load() {
		return loadFrom(DebugNameCatalog.class.getClassLoader());
	}

	/** Loads the catalog from a specific classloader, trimming and deduping lines. */
	public static List<String> loadFrom(ClassLoader classLoader) {
		if (classLoader == null) {
			return List.of();
		}
		InputStream stream = classLoader.getResourceAsStream(RESOURCE_PATH.substring(1));
		if (stream == null) {
			warn("missing " + RESOURCE_PATH + "; debug name mode will fall back to UUID tags");
			return List.of();
		}
		try (BufferedReader reader = new BufferedReader(
				new InputStreamReader(stream, StandardCharsets.UTF_8))) {
			Set<String> names = new LinkedHashSet<>();
			String line;
			while ((line = reader.readLine()) != null) {
				String trimmed = line.trim();
				if (!trimmed.isEmpty()) {
					names.add(trimmed);
				}
			}
			if (names.isEmpty()) {
				warn("empty " + RESOURCE_PATH + "; debug name mode will fall back to UUID tags");
				return List.of();
			}
			return Collections.unmodifiableList(new ArrayList<>(names));
		} catch (IOException e) {
			warn("failed to read " + RESOURCE_PATH + ": " + e.getMessage());
			return List.of();
		}
	}

	private static void warn(String message) {
		System.err.println("[SmartMobs] Debug names catalog: " + message);
	}
}
