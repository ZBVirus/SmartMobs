package dev.zbvirus.smartmobs.core.explain;

/** Player-readable reason a group directive was issued, retained, changed, or cleared. */
public enum DirectiveRationale {
	LOW_HEALTH,
	COVER,
	TARGET,
	RETAINED_HEALTH_DWELL,
	RETAINED_COVER_DWELL,
	DESTINATION_HELD,
	DESTINATION_UNSAFE,
	NO_DESTINATION,
	TARGET_LOST,
	NO_FOLLOWERS,
	LEASE_EXPIRED,
	LEADER_INELIGIBLE,
	LEFT_ROSTER,
	LEADER_CHANGED
}
