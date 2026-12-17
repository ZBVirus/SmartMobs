package io.github.zbvirus.smartmobs.reinforcements;

import java.util.UUID;

/**
 * One mob that could be alerted by a hit, with the facts the pure rules need.
 *
 * @param id         the mob's UUID
 * @param sameType   whether it is the same entity type as the mob that was hit
 * @param distanceSq the squared distance from the mob that was hit
 */
public record AlertCandidate(UUID id, boolean sameType, double distanceSq) {
}
