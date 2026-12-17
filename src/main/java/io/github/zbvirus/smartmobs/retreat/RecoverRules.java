package io.github.zbvirus.smartmobs.retreat;

/**
 * The pure recovery rules: when a finished retreat enters recovery, when a recovery ends,
 * what a new hit does and how the retreat cooldown is handed off. No Minecraft class is
 * involved. The hiding point reuse is {@link RetreatRules#destination} over the shared
 * hiding and danger-aware helpers.
 */
public final class RecoverRules {
	private RecoverRules() {
	}

	/**
	 * Whether a retreat that ended now starts a recovery. It must be a retreat that ended by
	 * its duration (not because the mechanic was off, the mob or threat was gone, or the
	 * threat got too far), the type must not be skipped by the retreat rule, the monster must
	 * still be strictly below {@code recoverHealthFraction}, and the pressure level kept
	 * from the retreat start must be at the base recover level or higher.
	 */
	public static boolean canStart(RecoverTuning recover, RetreatTuning retreat, RetreatEnd retreatEnd,
			String entityTypeId, double healthFraction, int level) {
		if (!recover.enabled() || !retreat.enabled()) {
			return false;
		}
		if (retreatEnd != RetreatEnd.DURATION) {
			return false;
		}
		if (retreat.isSkipped(entityTypeId)) {
			return false;
		}
		if (healthFraction >= recover.healthFraction()) {
			return false;
		}
		return level >= recover.baseLevel();
	}

	/**
	 * Why an active recovery ends now: the mechanic is off, the monster or threat is gone,
	 * the threat is farther than {@code recoverSafeDistance}, or the recovery duration ran
	 * out. A new hit is handled separately by {@link #hitEnd}.
	 */
	public static RecoverEnd endReason(RecoverTuning recover, RetreatTuning retreat, long endTime, long now,
			boolean mobAlive, boolean threatAlive, double threatDistance) {
		if (!recover.enabled() || !retreat.enabled()) {
			return RecoverEnd.OFF;
		}
		if (!mobAlive) {
			return RecoverEnd.MOB_GONE;
		}
		if (!threatAlive) {
			return RecoverEnd.THREAT_GONE;
		}
		if (threatDistance > recover.safeDistance()) {
			return RecoverEnd.SAFE_DISTANCE;
		}
		if (now >= endTime) {
			return RecoverEnd.DURATION;
		}
		return RecoverEnd.NONE;
	}

	/**
	 * What a damage event does to an active recovery: a hit from a living attacker ends it,
	 * while environmental damage does not. A switched-off recovery also ends.
	 */
	public static RecoverEnd hitEnd(RecoverTuning recover, boolean livingAttacker) {
		if (!recover.enabled()) {
			return RecoverEnd.OFF;
		}
		return livingAttacker ? RecoverEnd.HIT : RecoverEnd.NONE;
	}

	/**
	 * The earliest game time at which the monster may retreat again after its recovery
	 * ends: the retreat cooldown starts when the recovery ends and uses the level kept from
	 * the retreat start.
	 */
	public static long nextRetreatStart(RecoverState state, long now, RetreatTuning retreat) {
		return RetreatRules.nextRetreatStart(new RetreatState(state.threatId(), state.level(), state.endTime()), now,
				retreat);
	}
}
