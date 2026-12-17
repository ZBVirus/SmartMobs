package io.github.zbvirus.smartmobs.flee;

/**
 * An animal's active flee. The level is the pressure level the animal had when the flee
 * started and is kept until the flee ends.
 *
 * @param level      the pressure level when the flee started
 * @param startedAt  the game time the flee started
 * @param minEndTime the game time the minimum flee time ends
 * @param targetX    the x coordinate of the escape point
 * @param targetZ    the z coordinate of the escape point
 * @param alarmed    whether the flee started because a herd-mate alarmed the animal
 */
public record FleeState(int level, long startedAt, long minEndTime, double targetX, double targetZ, boolean alarmed) {
	/** A flee that started from a threat the animal found itself. */
	public FleeState(int level, long startedAt, long minEndTime, double targetX, double targetZ) {
		this(level, startedAt, minEndTime, targetX, targetZ, false);
	}
}
