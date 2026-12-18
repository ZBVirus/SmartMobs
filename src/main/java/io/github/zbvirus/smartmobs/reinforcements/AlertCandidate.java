package io.github.zbvirus.smartmobs.reinforcements;

import java.util.UUID;

/**
 * One mob that could be alerted by a hit, with the facts the pure rules need.
 *
 * @param id         the mob's UUID
 * @param sameType   whether it is the same entity type as the mob that was hit
 * @param skipped    whether its type is listed in {@code revenge.skippedTypes}
 * @param distanceSq the squared distance from the mob that was hit
 * @param monster    whether the mob is a monster; a monster alert only alerts monsters
 */
public record AlertCandidate(UUID id, boolean sameType, boolean skipped, double distanceSq, boolean monster) {
}
