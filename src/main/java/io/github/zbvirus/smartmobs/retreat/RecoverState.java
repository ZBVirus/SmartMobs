package io.github.zbvirus.smartmobs.retreat;

import java.util.Objects;
import java.util.UUID;

/**
 * One monster's active recovery. The pressure level is the one the retreat started with and
 * is kept until the recovery ends, so the cooldown hand-off uses the same level.
 *
 * @param threatId the UUID of the threat the monster is hiding from
 * @param level    the pressure level when the retreat started
 * @param endTime  the game time at which the recovery ends
 */
public record RecoverState(UUID threatId, int level, long endTime) {
	public RecoverState {
		Objects.requireNonNull(threatId, "threatId");
	}
}
