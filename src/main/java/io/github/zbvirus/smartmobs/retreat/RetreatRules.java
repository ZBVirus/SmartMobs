package io.github.zbvirus.smartmobs.retreat;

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
	 * The escape point on the ray from the threat through the monster: {@code distance}
	 * blocks from the threat when the monster is closer than that, otherwise one block
	 * further from the threat than the monster is now. When the monster and the threat share
	 * a horizontal position the direction falls back to +X.
	 */
	public static Destination destination(double mobX, double mobZ, double threatX, double threatZ, double distance) {
		double dx = mobX - threatX;
		double dz = mobZ - threatZ;
		double length = Math.sqrt(dx * dx + dz * dz);
		if (length < 1.0e-6) {
			dx = 1.0;
			dz = 0.0;
			length = 1.0;
		}

		double unitX = dx / length;
		double unitZ = dz / length;
		if (length >= distance) {
			return new Destination(mobX + unitX, mobZ + unitZ);
		}

		return new Destination(threatX + unitX * distance, threatZ + unitZ * distance);
	}

	/**
	 * Whether an active retreat ends now: the mechanic is off, the duration has run out, the
	 * monster or the threat is gone, or the threat is farther than the give-up distance.
	 */
	public static boolean ends(RetreatTuning tuning, long endTime, long now, boolean mobAlive, boolean threatAlive,
			double threatDistance) {
		if (!tuning.enabled() || !mobAlive || !threatAlive) {
			return true;
		}
		if (now >= endTime) {
			return true;
		}
		return threatDistance > tuning.giveUpDistance();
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
