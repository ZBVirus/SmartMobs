package dev.zbvirus.smartmobs.core.explain;

/** Why a roster member holds or does not hold a flank slot. */
public enum FlankReason {
	ASSIGNED,
	RETAINED,
	RELEASED_ROSTER,
	RELEASED_CAP,
	CAP_FULL,
	NOT_ELIGIBLE
}
