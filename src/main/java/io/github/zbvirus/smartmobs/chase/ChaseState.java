package io.github.zbvirus.smartmobs.chase;

import java.util.Objects;
import java.util.UUID;

/**
 * One monster's chase tracker state. While the chase is active {@code targetId} is the
 * target's UUID and {@code giveUpUntil} is 0; after giving up {@code targetId} is null and
 * {@code giveUpUntil} holds the end of the revenge cooldown. The level is taken when the
 * chase starts and kept in the state until the chase ends.
 *
 * @param startTime   the game time the chase started
 * @param startX      the mob's x position when the chase started
 * @param startY      the mob's y position when the chase started
 * @param startZ      the mob's z position when the chase started
 * @param targetId    the current target's UUID, or null after giving up
 * @param level       the pressure level taken when the chase started
 * @param giveUpUntil the time at which the revenge cooldown ends, or 0
 */
public record ChaseState(long startTime, double startX, double startY, double startZ, UUID targetId, int level,
		long giveUpUntil) {
	public ChaseState {
		if (startTime < 0) {
			throw new IllegalArgumentException("The chase start time must not be negative: " + startTime);
		}
		if (level < 1 || level > 4) {
			throw new IllegalArgumentException("A chase level is from 1 to 4, not " + level);
		}
		if (giveUpUntil < 0) {
			throw new IllegalArgumentException("The cooldown end must not be negative: " + giveUpUntil);
		}
	}

	/** Whether the chase is active, rather than a record kept only for its cooldown. */
	public boolean active() {
		return targetId != null;
	}

	/** The same chase with the target cleared and the cooldown end set. */
	public ChaseState givenUp(long until) {
		return new ChaseState(startTime, startX, startY, startZ, null, level, until);
	}

	/** The same chase with a new cooldown end, keeping everything else. */
	public ChaseState withGiveUpUntil(long until) {
		return new ChaseState(startTime, startX, startY, startZ, targetId, level, until);
	}

	/** Whether the chase is for the given target. */
	public boolean targets(UUID id) {
		return targetId != null && targetId.equals(Objects.requireNonNull(id, "id"));
	}
}
