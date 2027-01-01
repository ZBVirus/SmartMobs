package dev.zbvirus.smartmobs.mc.debug;

/**
 * Pure policy helpers for applying live {@code debugDefault} config changes to online
 * players without depending on a Minecraft runtime.
 */
public final class DebugDefaultPolicy {
	private DebugDefaultPolicy() {
	}

	/** Returns true when the config's {@code debugDefault} value actually changed. */
	public static boolean isChange(boolean previousDefault, boolean newDefault) {
		return previousDefault != newDefault;
	}

	/**
	 * Returns true when a player's current debug state differs from the new default and
	 * therefore needs updating and feedback.
	 */
	public static boolean affectsPlayer(boolean playerEnabled, boolean newDefault) {
		return playerEnabled != newDefault;
	}

	/** Concise chat confirmation sent to online players affected by the config toggle. */
	public static String confirmationMessage(boolean enabled) {
		return "[SmartMobs] Debug " + (enabled ? "enabled" : "disabled") + " by config (debugDefault)";
	}
}
