package io.github.zbvirus.smartmobs.reinforcements;

import java.util.UUID;

/**
 * One mob that could count as the leader of a group, with the facts the pure rules need.
 *
 * @param id         the mob's UUID
 * @param sameType   whether it is the same entity type as the mob that was hit
 * @param leader     whether it is a leader
 * @param alive      whether it is alive and still in the world
 * @param distanceSq the squared distance from the mob that was hit
 */
public record LeaderCandidate(UUID id, boolean sameType, boolean leader, boolean alive, double distanceSq) {
}
