package io.github.zbvirus.smartmobs.sun;

/**
 * One undead mob's active shelter run: the pressure level taken when it started, the point
 * it is moving to and the game time it started at. The level stays with the run until it
 * ends.
 */
public record SunShelterState(int level, SunShelterRules.Point target, long startTime) {
}
