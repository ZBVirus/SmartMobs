package io.github.zbvirus.smartmobs.threat;

import io.github.zbvirus.smartmobs.flee.HidePoint;

/**
 * The pure threat-assessment rules: the opponent and own strength scores, the margin and
 * its decision boundaries, the ally rule and cap, the per-level bonus, the backoff point,
 * the start and end conditions, the cooldown and the skipped types. No Minecraft class is
 * involved; the facts are read by the server code and passed in.
 */
public final class ThreatRules {
	/** The most nearby allies that count in the monster's own strength. */
	public static final int MAX_COUNTED_ALLIES = 6;
	/** The score added to the margin from the second step of {@code threatLevels} and up. */
	public static final double LEVEL_BONUS = 0.5;
	/** Navigation speed multiplier while backing off. The speed attribute is not changed. */
	public static final double BACK_OFF_SPEED = 1.1;
	/** Weapon score for a sword or an axe. */
	public static final double MELEE_WEAPON_SCORE = 1.0;
	/** Weapon score for a bow, a crossbow or a trident. */
	public static final double RANGED_WEAPON_SCORE = 0.6;
	/** Weapon score for any other item, including an empty hand. */
	public static final double OTHER_WEAPON_SCORE = 0.2;

	private ThreatRules() {
	}

	/** A horizontal backoff point. */
	public record Destination(double x, double z) {
	}

	/** The weapon score of one of the three coarse main-hand weapon classes. */
	public static double weaponScore(ThreatWeaponKind weapon) {
		return switch (weapon) {
			case MELEE -> MELEE_WEAPON_SCORE;
			case RANGED -> RANGED_WEAPON_SCORE;
			case OTHER -> OTHER_WEAPON_SCORE;
		};
	}

	/**
	 * The opponent's strength:
	 * {@code armourPoints / 20 * threatArmourWeight + weaponScore + (1 - opponentHealthFraction) * 0.5}.
	 */
	public static double opponentStrength(double armourPoints, ThreatWeaponKind weapon, double opponentHealthFraction,
			ThreatTuning tuning) {
		return armourPoints / 20.0 * tuning.armourWeight() + weaponScore(weapon)
				+ (1.0 - opponentHealthFraction) * 0.5;
	}

	/**
	 * The monster's own strength:
	 * {@code 0.5 + min(nearbyAllies, 6) * threatAllyWeight + ownHealthFraction * 0.5}.
	 */
	public static double ownStrength(int nearbyAllies, double ownHealthFraction, ThreatTuning tuning) {
		int counted = Math.max(0, Math.min(nearbyAllies, MAX_COUNTED_ALLIES));
		return 0.5 + counted * tuning.allyWeight() + ownHealthFraction * 0.5;
	}

	/** The level bonus of a pressure level: 0.5 at the second step and above, otherwise 0. */
	public static double levelBonus(int level, ThreatTuning tuning) {
		return level >= tuning.highLevel() ? LEVEL_BONUS : 0.0;
	}

	/** The margin: {@code opponentStrength - ownStrength + levelBonus}. */
	public static double margin(double opponentStrength, double ownStrength, int level, ThreatTuning tuning) {
		return opponentStrength - ownStrength + levelBonus(level, tuning);
	}

	/**
	 * The decision for a margin: wait when it is strictly positive and at or below
	 * {@code threatBackOffMargin}, back off when it is strictly above that margin, and
	 * attack otherwise (equal strength is not a wait). Below the first active level the
	 * monster always attacks.
	 */
	public static ThreatDecision decide(double opponentStrength, double ownStrength, int level, ThreatTuning tuning) {
		if (!tuning.activeAt(level)) {
			return ThreatDecision.ATTACK;
		}
		double margin = margin(opponentStrength, ownStrength, level, tuning);
		if (margin > tuning.backOffMargin()) {
			return ThreatDecision.BACK_OFF;
		}
		if (margin > 0.0) {
			return ThreatDecision.WAIT;
		}
		return ThreatDecision.ATTACK;
	}

	/**
	 * Whether another monster counts as an ally for a monster of {@code mobTypeId}: a skipped
	 * type never counts, a monster of the same entity type always counts, and at the second
	 * {@code threatLevels} entry and up any monster counts.
	 */
	public static boolean countsAsAlly(String mobTypeId, String candidateTypeId, int level, ThreatTuning tuning) {
		if (tuning.isSkipped(mobTypeId) || tuning.isSkipped(candidateTypeId)) {
			return false;
		}
		if (candidateTypeId.equals(mobTypeId)) {
			return true;
		}
		return level >= tuning.highLevel();
	}

	/**
	 * Whether a monster may be assessed and start a hesitation or backoff now: the mechanic
	 * is on at its level, the type is not skipped, it is not already active or blocked by
	 * another behaviour, it has a living target it can see within the assessment radius and
	 * its cooldown has passed.
	 */
	public static boolean canStart(ThreatTuning tuning, int level, String entityTypeId, boolean alreadyActive,
			boolean retreating, boolean searching, boolean patrolling, boolean numbersBackingOff,
			boolean givingUpCooldown, boolean vanillaEscape, boolean hasTarget, boolean visible,
			double targetDistance, long now, long nextAllowed) {
		if (!tuning.activeAt(level) || alreadyActive || tuning.isSkipped(entityTypeId)) {
			return false;
		}
		if (retreating || searching || patrolling || numbersBackingOff || givingUpCooldown || vanillaEscape) {
			return false;
		}
		if (!hasTarget || !visible || targetDistance > tuning.assessRadius()) {
			return false;
		}
		return now >= nextAllowed;
	}

	/**
	 * The backoff point on the ray away from the opponent: {@code distance} blocks from the
	 * opponent when the monster is closer than that, otherwise one block further from the
	 * opponent than the monster is now. When the monster and the opponent share a horizontal
	 * position the direction falls back to +X.
	 */
	public static Destination destination(double mobX, double mobZ, double opponentX, double opponentZ,
			double distance) {
		return destination(mobX, mobZ, opponentX, opponentZ, distance, false, null);
	}

	/**
	 * The backoff point chosen from the seven candidate points around the opponent, skipping
	 * dangerous destinations when {@code safePathing} is on. With safe pathing off this is
	 * exactly the straight-away point.
	 */
	public static Destination destination(double mobX, double mobZ, double opponentX, double opponentZ, double distance,
			boolean safePathing, boolean[] dangerous) {
		if (distance <= 0.0) {
			throw new IllegalArgumentException("The backoff distance must be positive: " + distance);
		}
		HidePoint.Point point = HidePoint.choose(mobX, mobZ, opponentX, opponentZ, distance, false, null, safePathing,
				dangerous);
		return new Destination(point.x(), point.z());
	}

	/** The game time at which the cooldown of a backoff that timed out ends. */
	public static long cooldownEnd(long now, ThreatTuning tuning) {
		return now + tuning.cooldownTicks();
	}

	/**
	 * Why an active hesitation ends now, or null if it continues. A hesitation also ends
	 * when another behaviour takes over its movement, when the opponent gets farther than
	 * the assessment radius, when re-assessing no longer gives {@link ThreatDecision#WAIT},
	 * and finally when its duration runs out.
	 *
	 * @return the end reason, or null when the hesitation continues
	 */
	public static ThreatEnd hesitationEndReason(ThreatTuning tuning, long endTime, long now, boolean mobAlive,
			boolean inLevel, boolean skipped, boolean opponentAlive, boolean hasTarget, double opponentDistance,
			ThreatDecision redecision, boolean retreating, boolean searching, boolean patrolling,
			boolean numbersBackingOff, boolean givingUpCooldown, boolean vanillaEscape) {
		ThreatEnd takeover = takeoverEnd(tuning, inLevel, mobAlive, skipped, retreating, searching, patrolling,
				numbersBackingOff, givingUpCooldown, vanillaEscape);
		if (takeover != null) {
			return takeover;
		}
		if (!opponentAlive) {
			return ThreatEnd.OPPONENT_GONE;
		}
		if (hasTarget) {
			return ThreatEnd.ATTACKING;
		}
		if (opponentDistance > tuning.assessRadius()) {
			return ThreatEnd.OUT_OF_RANGE;
		}
		if (redecision != ThreatDecision.WAIT) {
			return ThreatEnd.NO_LONGER_WAIT;
		}
		if (now >= endTime) {
			return ThreatEnd.TIMED_OUT;
		}
		return null;
	}

	/**
	 * Why an active backoff ends now, or null if it continues. The order gives priority to
	 * the mechanic being off, the monster leaving or dying, another behaviour taking over,
	 * the opponent being gone or the monster getting a target, and finally the duration
	 * running out.
	 */
	public static ThreatEnd backoffEndReason(ThreatTuning tuning, long endTime, long now, boolean mobAlive,
			boolean inLevel, boolean skipped, boolean opponentAlive, boolean hasTarget, boolean retreating,
			boolean searching, boolean patrolling, boolean numbersBackingOff, boolean givingUpCooldown,
			boolean vanillaEscape) {
		ThreatEnd takeover = takeoverEnd(tuning, inLevel, mobAlive, skipped, retreating, searching, patrolling,
				numbersBackingOff, givingUpCooldown, vanillaEscape);
		if (takeover != null) {
			return takeover;
		}
		if (!opponentAlive) {
			return ThreatEnd.OPPONENT_GONE;
		}
		if (hasTarget) {
			return ThreatEnd.ATTACKING;
		}
		if (now >= endTime) {
			return ThreatEnd.TIMED_OUT;
		}
		return null;
	}

	private static ThreatEnd takeoverEnd(ThreatTuning tuning, boolean inLevel, boolean mobAlive, boolean skipped,
			boolean retreating, boolean searching, boolean patrolling, boolean numbersBackingOff,
			boolean givingUpCooldown, boolean vanillaEscape) {
		if (!tuning.enabled()) {
			return ThreatEnd.DISABLED;
		}
		if (!inLevel) {
			return ThreatEnd.LEFT_LEVEL;
		}
		if (!mobAlive) {
			return ThreatEnd.DIED;
		}
		if (skipped) {
			return ThreatEnd.SKIPPED;
		}
		if (retreating) {
			return ThreatEnd.RETREATING;
		}
		if (searching) {
			return ThreatEnd.SEARCHING;
		}
		if (patrolling) {
			return ThreatEnd.PATROLLING;
		}
		if (numbersBackingOff) {
			return ThreatEnd.NUMBERS_BACKOFF;
		}
		if (givingUpCooldown) {
			return ThreatEnd.GIVING_UP;
		}
		if (vanillaEscape) {
			return ThreatEnd.VANILLA_ESCAPE;
		}
		return null;
	}

	/** Whether ending for this reason starts the cooldown before another hesitation or backoff. */
	public static boolean startsCooldown(ThreatMode mode, ThreatEnd end) {
		return mode == ThreatMode.BACK_OFF && end == ThreatEnd.TIMED_OUT;
	}

	/** Whether ending for this reason must stop the monster's navigation. */
	public static boolean stopsNavigation(ThreatEnd end) {
		return end == ThreatEnd.DISABLED || end == ThreatEnd.SKIPPED || end == ThreatEnd.OPPONENT_GONE
				|| end == ThreatEnd.ATTACKING || end == ThreatEnd.OUT_OF_RANGE || end == ThreatEnd.NO_LONGER_WAIT
				|| end == ThreatEnd.TIMED_OUT;
	}
}
