package dev.zbvirus.smartmobs.core.explain;

/** Why a pack's shared target was acquired, retained, changed, or lost. */
public enum PackTargetReason {
	DIRECT_ATTACKER,
	NEWER_ATTACKER,
	PREY_NEAREST,
	INCUMBENT_RETAINED,
	RETAINED_MARGIN,
	RETAINED_GRACE,
	LOST,
	NONE
}
