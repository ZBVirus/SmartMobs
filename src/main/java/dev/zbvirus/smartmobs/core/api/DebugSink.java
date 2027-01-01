package dev.zbvirus.smartmobs.core.api;

/** Sink for optional debug output. */
public interface DebugSink {
	boolean isEnabled();

	void emit(DebugEvent event);
}
