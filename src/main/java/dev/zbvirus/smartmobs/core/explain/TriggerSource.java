package dev.zbvirus.smartmobs.core.explain;

/** Source of the event that triggered a change decision. */
public enum TriggerSource {
	DECISION_ENGINE,
	TARGET_SELECTOR,
	BEHAVIOR,
	SENSOR,
	PROJECTILE_SENSOR,
	RUNTIME,
	GROUP_DIRECTIVE,
	MECHANIC
}
