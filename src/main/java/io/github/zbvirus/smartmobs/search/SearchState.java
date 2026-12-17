package io.github.zbvirus.smartmobs.search;

import java.util.Objects;
import java.util.UUID;

/**
 * One monster's active search. The pressure level is taken when the search starts and kept
 * until it ends; the start and end times come from the same level.
 *
 * @param startTime     the game time the search started
 * @param endTime       the game time at which the search ends
 * @param level         the pressure level taken when the search started
 * @param lastSeen      the last position at which the target was seen
 * @param moveTarget    the position the mob walks to: a preferred attack position or the last-seen position
 * @param lostTargetId  the UUID of the target that was lost, or null if unknown
 */
public record SearchState(long startTime, long endTime, int level, SearchPoint lastSeen, SearchPoint moveTarget,
		UUID lostTargetId) {
	public SearchState {
		if (startTime < 0) {
			throw new IllegalArgumentException("The search start time must not be negative: " + startTime);
		}
		if (endTime < startTime) {
			throw new IllegalArgumentException("The search cannot end before it starts: " + endTime + " < " + startTime);
		}
		if (level < 1 || level > 4) {
			throw new IllegalArgumentException("A search level is from 1 to 4, not " + level);
		}
		Objects.requireNonNull(lastSeen, "lastSeen");
		Objects.requireNonNull(moveTarget, "moveTarget");
	}
}
