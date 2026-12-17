package io.github.zbvirus.smartmobs.numbers;

import io.github.zbvirus.smartmobs.flee.HidePoint;

/**
 * The pure "strength in numbers" rules: who is outnumbered given the two counts, the ally
 * rule at each pressure level, the backoff destination, the start and end conditions, the
 * cooldown and the skipped types. No Minecraft class is involved; line of sight and the
 * other facts are passed in by the server code.
 */
public final class NumbersRules {
	/** The pressure level from which a monster of another type counts as an ally. */
	public static final int ANY_TYPE_ALLY_LEVEL = 4;

	private NumbersRules() {
	}

	/** A horizontal backoff point. */
	public record Destination(double x, double z) {
	}

	/**
	 * Whether the monster is outnumbered: strictly more visible players than visible allies
	 * plus the advantage at its pressure level. Equal is not outnumbered.
	 */
	public static boolean isOutnumbered(int visiblePlayers, int visibleAllies, int level, NumbersTuning tuning) {
		return visiblePlayers > visibleAllies + tuning.advantageFor(level);
	}

	/**
	 * Whether another monster counts as an ally for a monster of {@code mobTypeId}: a skipped
	 * type never counts; a monster of the same entity type always counts; at pressure level 4
	 * and up any monster counts.
	 */
	public static boolean countsAsAlly(String mobTypeId, String candidateTypeId, int level, NumbersTuning tuning) {
		if (tuning.isSkipped(mobTypeId) || tuning.isSkipped(candidateTypeId)) {
			return false;
		}
		if (candidateTypeId.equals(mobTypeId)) {
			return true;
		}
		return level >= ANY_TYPE_ALLY_LEVEL;
	}

	/**
	 * Whether a monster may start a backoff now: the mechanic is on, the type is not skipped,
	 * the monster is not already backing off, retreating, searching, in a giving-up cooldown
	 * or moved by a vanilla escape goal, the level is at the first step or higher, the
	 * cooldown has passed and the counts say it is outnumbered.
	 */
	public static boolean canStart(NumbersTuning tuning, int level, String entityTypeId, boolean alreadyBackingOff,
			boolean retreating, boolean searching, boolean givingUpCooldown, boolean vanillaEscape, long now,
			long nextBackoffAllowed, int visiblePlayers, int visibleAllies) {
		if (!tuning.enabled() || alreadyBackingOff || tuning.isSkipped(entityTypeId)) {
			return false;
		}
		if (retreating || searching || givingUpCooldown || vanillaEscape) {
			return false;
		}
		if (level < tuning.baseLevel()) {
			return false;
		}
		if (now < nextBackoffAllowed) {
			return false;
		}
		return isOutnumbered(visiblePlayers, visibleAllies, level, tuning);
	}

	/**
	 * The backoff point on the ray away from the nearest counted player: {@code distance}
	 * blocks from the player when the monster is closer than that, otherwise one block
	 * further from the player than the monster is now. When the monster and the player
	 * share a horizontal position the direction falls back to +X.
	 */
	public static Destination destination(double mobX, double mobZ, double playerX, double playerZ, double distance) {
		return destination(mobX, mobZ, playerX, playerZ, distance, false, null);
	}

	/**
	 * The backoff point chosen from the seven candidate points around the nearest counted
	 * player, skipping dangerous destinations when {@code safePathing} is on. With safe
	 * pathing off this is exactly the straight-away point.
	 */
	public static Destination destination(double mobX, double mobZ, double playerX, double playerZ, double distance,
			boolean safePathing, boolean[] dangerous) {
		if (distance <= 0.0) {
			throw new IllegalArgumentException("The backoff distance must be positive: " + distance);
		}
		HidePoint.Point point = HidePoint.choose(mobX, mobZ, playerX, playerZ, distance, false, null, safePathing,
				dangerous);
		return new Destination(point.x(), point.z());
	}

	/** The game time at which the cooldown of a backoff that timed out ends. */
	public static long cooldownEnd(long now, NumbersTuning tuning) {
		return now + tuning.cooldownTicks();
	}

	/**
	 * Why an active backoff ends now, or null if it continues. The order gives priority to
	 * the mechanic being off, the monster leaving or dying, another behaviour taking over,
	 * the monster starting an attack, no longer being outnumbered, and finally the duration
	 * running out.
	 */
	public static NumbersEnd endReason(NumbersTuning tuning, long endTime, long now, boolean mobAlive, boolean inLevel,
			boolean retreating, boolean searching, boolean givingUpCooldown, boolean vanillaEscape, boolean hasTarget,
			boolean outnumbered) {
		if (!tuning.enabled()) {
			return NumbersEnd.DISABLED;
		}
		if (!inLevel) {
			return NumbersEnd.LEFT_LEVEL;
		}
		if (!mobAlive) {
			return NumbersEnd.DIED;
		}
		if (retreating) {
			return NumbersEnd.RETREATING;
		}
		if (searching) {
			return NumbersEnd.SEARCHING;
		}
		if (givingUpCooldown) {
			return NumbersEnd.GIVING_UP;
		}
		if (vanillaEscape) {
			return NumbersEnd.VANILLA_ESCAPE;
		}
		if (hasTarget) {
			return NumbersEnd.ATTACKING;
		}
		if (!outnumbered) {
			return NumbersEnd.NOT_OUTNUMBERED;
		}
		if (now >= endTime) {
			return NumbersEnd.TIMED_OUT;
		}
		return null;
	}

	/** Whether ending for this reason starts the cooldown before another backoff. */
	public static boolean startsCooldown(NumbersEnd end) {
		return end == NumbersEnd.TIMED_OUT;
	}

	/** Whether ending for this reason must stop the monster's navigation. */
	public static boolean stopsNavigation(NumbersEnd end) {
		return end == NumbersEnd.DISABLED || end == NumbersEnd.ATTACKING
				|| end == NumbersEnd.NOT_OUTNUMBERED || end == NumbersEnd.TIMED_OUT;
	}
}
