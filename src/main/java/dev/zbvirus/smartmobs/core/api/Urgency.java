package dev.zbvirus.smartmobs.core.api;

/** Urgency level of an intent; higher urgency bypasses hysteresis and cooldown. */
public enum Urgency {
	EMERGENCY,
	SURVIVAL,
	TACTICAL,
	IDLE
}
