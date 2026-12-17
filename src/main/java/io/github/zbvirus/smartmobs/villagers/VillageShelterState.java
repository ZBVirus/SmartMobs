package io.github.zbvirus.smartmobs.villagers;

/**
 * One villager's active shelter run: the pressure level taken when it started, the game
 * time it started at and the game time at which its duration runs out. The level stays
 * with the run until it ends.
 */
public record VillageShelterState(int level, long startTime, long endTime) {
}
