package io.github.zbvirus.smartmobs.revenge;

/**
 * The pure revenge rules: whether a hit starts a grudge and sets the target at once, which
 * memory time and radius apply at a pressure level, whether a grudge has expired, and
 * whether a mob with no target re-acquires its attacker. No Minecraft class is involved;
 * line of sight, target validity and distance are fed as facts.
 */
public final class RevengeRules {
	private RevengeRules() {
	}

	/**
	 * The pressure level a hit gives the mob as its grudge level, or 0 if the hit starts no
	 * grudge: the mechanic is off, the mob type is skipped, or the mob is below the first
	 * level. A monster below the first level takes no grudge. The level of the hit is kept
	 * until the grudge ends.
	 */
	public static int grudgeLevelForHit(int mobLevel, String entityTypeId, RevengeTuning tuning) {
		if (!tuning.enabled() || tuning.isSkipped(entityTypeId) || mobLevel < tuning.baseLevel()) {
			return 0;
		}

		return mobLevel;
	}

	/**
	 * Whether the mob can be attacked by that attacker: it is alive and present in the same
	 * level, it is not the mob itself, the vanilla check allows the attack, and it is not a
	 * creative or spectator player.
	 *
	 * @param alive          whether the attacker is alive
	 * @param removed        whether the attacker has been removed
	 * @param sameLevel      whether the attacker is in the mob's level
	 * @param creativeOrSpectator whether the attacker is a creative or spectator player
	 * @param canAttack      the vanilla check of whether the mob can attack the attacker
	 * @param different      whether the attacker is a different entity from the mob
	 */
	public static boolean attackerValid(boolean alive, boolean removed, boolean sameLevel, boolean creativeOrSpectator,
			boolean canAttack, boolean different) {
		return alive && !removed && sameLevel && !creativeOrSpectator && canAttack && different;
	}

	/**
	 * {@link #attackerValid} for the common case of an attacker that is not the mob itself.
	 */
	public static boolean attackerValid(boolean alive, boolean removed, boolean sameLevel, boolean creativeOrSpectator,
			boolean canAttack) {
		return attackerValid(alive, removed, sameLevel, creativeOrSpectator, canAttack, true);
	}

	/**
	 * Whether the hit sets the attacker as the target at once: the hit starts a grudge, the
	 * mob has no target, the attacker is a valid target and the mob can see it. A mob that
	 * already has a target is not re-targeted.
	 */
	public static boolean targetsOnHit(int grudgeLevel, boolean hasTarget, boolean attackerValid, boolean visible,
			RevengeTuning tuning) {
		return tuning.enabled() && grudgeLevel >= tuning.baseLevel() && !hasTarget && attackerValid && visible;
	}

	/**
	 * Whether the grudge has expired at {@code now}. It lives from the hit for the memory time
	 * of the grudge's level and expires the moment it reaches that age. A grudge level below
	 * the first active level, or a mechanic that is off, counts as expired.
	 */
	public static boolean grudgeExpired(long hitTime, long now, int grudgeLevel, RevengeTuning tuning) {
		if (!tuning.enabled() || grudgeLevel < tuning.baseLevel()) {
			return true;
		}

		return now >= hitTime && now - hitTime >= tuning.memoryTicksFor(grudgeLevel);
	}

	/**
	 * Whether a mob with a grudge re-acquires its attacker now: the grudge is still alive,
	 * the mob has no target, the attacker is a valid target and visible, and it is within
	 * the radius of the grudge's level.
	 *
	 * @param distanceSquared the squared distance from the mob to the attacker
	 */
	public static boolean canReacquire(int grudgeLevel, long hitTime, long now, boolean hasTarget, boolean attackerValid,
			boolean visible, double distanceSquared, RevengeTuning tuning) {
		if (hasTarget || !attackerValid || !visible) {
			return false;
		}

		if (grudgeExpired(hitTime, now, grudgeLevel, tuning)) {
			return false;
		}

		double radius = tuning.radiusFor(grudgeLevel);
		return distanceSquared <= radius * radius;
	}
}
