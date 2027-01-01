package dev.zbvirus.smartmobs.core.api;

/** Status of a path request. */
public enum PathStatus {
	PENDING,
	FOUND,
	PARTIAL,
	UNREACHABLE,
	CANCELLED,
	STALE
}
