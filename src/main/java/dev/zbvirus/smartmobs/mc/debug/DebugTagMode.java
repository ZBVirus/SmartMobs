package dev.zbvirus.smartmobs.mc.debug;

import java.util.Locale;
import java.util.Optional;

/**
 * Per-player debug tag mode. Names mode is the default and shows a stable,
 * human-readable generated name; UUID mode uses the canonical short {@code #tag}.
 */
public enum DebugTagMode {
	NAMES("names"),
	UUID("uuid");

	/** Default mode for new sessions and players without an explicit choice. */
	public static final DebugTagMode DEFAULT = NAMES;

	private final String commandName;

	DebugTagMode(String commandName) {
		this.commandName = commandName;
	}

	/** Lowercase command/status name, for example {@code names} or {@code uuid}. */
	public String commandName() {
		return commandName;
	}

	/** Returns the opposite mode. */
	public DebugTagMode toggled() {
		return this == NAMES ? UUID : NAMES;
	}

	/** Parses a case-insensitive command name; empty for unknown values. */
	public static Optional<DebugTagMode> parse(String value) {
		if (value == null) {
			return Optional.empty();
		}
		String normalized = value.trim().toLowerCase(Locale.ROOT);
		for (DebugTagMode mode : values()) {
			if (mode.commandName.equals(normalized)) {
				return Optional.of(mode);
			}
		}
		return Optional.empty();
	}
}
