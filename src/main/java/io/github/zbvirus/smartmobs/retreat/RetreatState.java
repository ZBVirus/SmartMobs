package io.github.zbvirus.smartmobs.retreat;

import java.util.Objects;
import java.util.UUID;

/**
 * One monster's active retreat. The pressure level is the one it had when the retreat started
 * and is kept until the retreat ends.
 *
 * @param threatId the UUID of the threat the monster is retreating from
 * @param level    the pressure level when the retreat started
 * @param endTime  the game time at which the retreat ends
 */
public record RetreatState(UUID threatId, int level, long endTime) {
	public RetreatState {
		Objects.requireNonNull(threatId, "threatId");
	}
}
