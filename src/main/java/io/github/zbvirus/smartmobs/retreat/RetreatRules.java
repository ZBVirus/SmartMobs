package io.github.zbvirus.smartmobs.retreat;

import io.github.zbvirus.smartmobs.flee.HidePoint;

/**
 * The pure retreat rules: when a retreat may start, where the monster runs to, when the
 * retreat ends and how long the cooldown is. No Minecraft class is involved.
 */
public final class RetreatRules {
	private RetreatRules() {
	}

	/**
	 * Whether a monster that was just hurt starts a retreat. It must have a living attacker,
	 * not be a skipped type, be strictly below the health fraction, be at the base pressure
	 * level or higher, and its cooldown must have passed.
	 */
	public static boolean canStart(RetreatTuning tuning, boolean alreadyRetreating, boolean livingAttacker,
			String entityTypeId, double healthFraction, int level, long now, long nextRetreatStart) {
		if (!tuning.enabled() || alreadyRetreating || !livingAttacker || tuning.isSkipped(entityTypeId)) {
			return false;
		}
		if (healthFraction >= tuning.healthFraction()) {
			return false;
		}
		if (level < tuning.baseLevel()) {
			return false;
		}
		return now >= nextRetreatStart;
	}

	/** A horizontal escape point. */
	public record Destination(double x, double z) {
	}

	/**
	 * The straight-away escape point on the ray from the threat through the monster:
	 * {@code distance} blocks from the threat when the monster is closer than that,
	 * otherwise one block further from the threat than the monster is now. When the monster
	 * and the threat share a horizontal position the direction falls back to +X.
	 */
	public static Destination destination(double mobX, double mobZ, double threatX, double threatZ, double distance) {
		return destination(mobX, mobZ, threatX, threatZ, distance, false, null);
	}

	/**
	 * The escape point chosen from the seven candidates around the threat. With
	 * {@code tryToHide} off, or when none is hidden, this is the straight-away point.
	 */
	public static Destination destination(double mobX, double mobZ, double threatX, double threatZ, double distance,
			boolean tryToHide, boolean[] hidden) {
		return destination(mobX, mobZ, threatX, threatZ, distance, tryToHide, hidden, false, null);
	}

	/**
	 * The escape point chosen from the seven candidates around the threat, skipping
	 * dangerous destinations when {@code safePathing} is on.
	 */
	public static Destination destination(double mobX, double mobZ, double threatX, double threatZ, double distance,
			boolean tryToHide, boolean[] hidden, boolean safePathing, boolean[] dangerous) {
		HidePoint.Point point = HidePoint.choose(mobX, mobZ, threatX, threatZ, distance, tryToHide, hidden, safePathing,
				dangerous);
		return new Destination(point.x(), point.z());
	}

	/**
	 * Whether an active retreat ends now: the mechanic is off, the duration has run out, the
	 * monster or the threat is gone, or the threat is farther than the give-up distance.
	 */
	public static boolean ends(RetreatTuning tuning, long endTime, long now, boolean mobAlive, boolean threatAlive,
			double threatDistance) {
		return endReason(tuning, endTime, now, mobAlive, threatAlive, threatDistance) != RetreatEnd.NONE;
	}

	/**
	 * Why an active retreat ends now. The duration is reported only when the threat is still
	 * alive, in range and the mechanic is on, so a recovery that builds on a finished retreat
	 * never starts when the retreat ended for another reason.
	 */
	public static RetreatEnd endReason(RetreatTuning tuning, long endTime, long now, boolean mobAlive,
			boolean threatAlive, double threatDistance) {
		if (!tuning.enabled()) {
			return RetreatEnd.OFF;
		}
		if (!mobAlive) {
			return RetreatEnd.MOB_GONE;
		}
		if (!threatAlive) {
			return RetreatEnd.THREAT_GONE;
		}
		if (threatDistance > tuning.giveUpDistance()) {
			return RetreatEnd.TOO_FAR;
		}
		if (now >= endTime) {
			return RetreatEnd.DURATION;
		}
		return RetreatEnd.NONE;
	}

	/** The cooldown after a retreat at a pressure level, in ticks. */
	public static int cooldownTicks(int level, RetreatTuning tuning) {
		return level >= tuning.highLevel() ? tuning.cooldownTicksHigh() : tuning.cooldownTicks();
	}

	/**
	 * The earliest game time at which the monster may retreat again after {@code state}
	 * ends. The cooldown follows the level the retreat started with, not the mob's current
	 * level.
	 */
	public static long nextRetreatStart(RetreatState state, long now, RetreatTuning tuning) {
		return now + cooldownTicks(state.level(), tuning);
	}
}
