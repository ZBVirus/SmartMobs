package dev.zbvirus.smartmobs.core.explain;

/** Why an entity was assigned to, retained with, or separated from a structural leader. */
public enum LeaderAssignmentReason {
	SELF,
	INITIAL,
	RETAINED,
	SWITCHED,
	OUT_OF_RANGE_GRACE,
	UNLOADED_GRACE,
	LOST,
	NONE
}
