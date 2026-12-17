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
 */
public record FleeState(int level, long startedAt, long minEndTime, double targetX, double targetZ) {
}
