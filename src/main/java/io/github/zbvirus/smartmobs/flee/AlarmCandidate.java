package io.github.zbvirus.smartmobs.flee;

import java.util.Objects;
import java.util.UUID;

/**
 * One animal near a fleeing animal, with every fact the pure herd alarm rules need.
 *
 * @param id            the animal's UUID
 * @param sameType      whether it is the same entity type as the fleeing animal
 * @param distanceSq    squared distance from the fleeing animal
 * @param alreadyFleeing whether it is already fleeing
 * @param skipped       whether flee skips it (leashed, riding or ridden, in love)
 * @param vanillaEscape whether a vanilla panic or avoid goal is running
 * @param nextAlarmTime the earliest game time at which it may be alarmed again
 */
public record AlarmCandidate(UUID id, boolean sameType, double distanceSq, boolean alreadyFleeing, boolean skipped,
		boolean vanillaEscape, long nextAlarmTime) {
	public AlarmCandidate {
		Objects.requireNonNull(id, "id");
	}
}
