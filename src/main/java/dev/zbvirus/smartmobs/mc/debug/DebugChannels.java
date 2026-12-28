package dev.zbvirus.smartmobs.mc.debug;

/**
 * Immutable per-player debug output channel selection.
 *
 * <p>All channels default to on. Channel choices are session-only settings stored per
 * player UUID by {@link ServerDebugManager} and preserved across plain debug on/off
 * toggles within the same session.
 */
public record DebugChannels(boolean chat, boolean bar, boolean particles, boolean labels) {
	public static final DebugChannels DEFAULT = new DebugChannels(true, true, true, true);

	public DebugChannels withChat(boolean enabled) {
		return new DebugChannels(enabled, bar, particles, labels);
	}

	public DebugChannels withBar(boolean enabled) {
		return new DebugChannels(chat, enabled, particles, labels);
	}

	public DebugChannels withParticles(boolean enabled) {
		return new DebugChannels(chat, bar, enabled, labels);
	}

	public DebugChannels withLabels(boolean enabled) {
		return new DebugChannels(chat, bar, particles, enabled);
	}

	public DebugChannels toggleChat() {
		return withChat(!chat);
	}

	public DebugChannels toggleBar() {
		return withBar(!bar);
	}

	public DebugChannels toggleParticles() {
		return withParticles(!particles);
	}

	public DebugChannels toggleLabels() {
		return withLabels(!labels);
	}

	/** True when at least one message channel (chat or action bar) is enabled. */
	public boolean anyMessageChannel() {
		return chat || bar;
	}

	/**
	 * Pure message filter combining focus match and message-channel enablement. Returns
	 * false when the event does not match the player's focus or when both chat and
	 * action bar are disabled, so callers can skip throttling and sending entirely.
	 */
	public boolean shouldSendMessage(boolean focusMatches) {
		return focusMatches && anyMessageChannel();
	}

	/** Concise human-readable state, for example {@code chat=on, bar=off, particles=on, labels=on}. */
	public String summary() {
		return "chat=" + (chat ? "on" : "off")
				+ ", bar=" + (bar ? "on" : "off")
				+ ", particles=" + (particles ? "on" : "off")
				+ ", labels=" + (labels ? "on" : "off");
	}
}
