package io.github.zbvirus.smartmobs.search;

/**
 * Why a search ended. {@link #FINISHED_NOT_FOUND} is the clean end state of a search that
 * ran its full duration without seeing the target again, which a later patrol feature can
 * use as its starting point.
 */
public enum SearchEnd {
	/** The search ran its full duration without seeing the target again. */
	FINISHED_NOT_FOUND,
	/** The mob saw the target it had lost again before the duration ran out. */
	FOUND_TARGET,
	/** The mob was given a target again by some other means. */
	NEW_TARGET,
	/** The mob started a retreat, so the search was abandoned. */
	RETREATED,
	/** The mob died or was removed. */
	DIED,
	/** The mob left its level or the server. */
	LEFT_LEVEL,
	/** The mechanic was switched off or the mob became a skipped type. */
	DISABLED
}
