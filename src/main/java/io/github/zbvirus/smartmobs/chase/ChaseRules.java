package io.github.zbvirus.smartmobs.chase;

import java.util.UUID;

/**
 * The pure giving-up rules: whether a mob is tracked, which limits apply at a pressure
 * level, when a chase starts or restarts, when it ends by time or distance, and how the
 * revenge cooldown is respected. No Minecraft class is involved; positions, target ids and
 * times are fed as facts.
 */
public final class ChaseRules {
	private ChaseRules() {
	}

	/** The time and distance limits of a chase at one pressure level. */
	public record Limits(long timeTicks, int distance) {
	}

	/** Whether the entity id is skipped by the mechanic. */
	public static boolean isSkipped(String entityTypeId, ChaseTuning tuning) {
		return tuning.isSkipped(entityTypeId);
	}

	/** Whether the mechanic tracks a mob of this entity type. */
	public static boolean trackable(String entityTypeId, ChaseTuning tuning) {
		return tuning.enabled() && !isSkipped(entityTypeId, tuning);
	}

	/** The time and distance limits at a pressure level, with the level kept from the chase start. */
	public static Limits limitsFor(int level, ChaseTuning tuning) {
		return new Limits((long) tuning.secondsFor(level) * ChaseTuning.TICKS_PER_SECOND, tuning.distanceFor(level));
	}

	/**
	 * Whether a chase starts or restarts now: there is no current chase, the mob has no
	 * active target (the previous chase was given up), a new hit landed on the mob, or the
	 * target changed.
	 */
	public static boolean startsNewChase(ChaseState current, UUID targetId, boolean newHit) {
		return current == null || newHit || current.targetId() == null || !current.targetId().equals(targetId);
	}

	/** A freshly started chase at {@code now}, with the mob's position and level taken. */
	public static ChaseState startChase(UUID targetId, double mobX, double mobY, double mobZ, int level, long now) {
		return new ChaseState(now, mobX, mobY, mobZ, targetId, level, 0);
	}

	/** Whether the chase has lasted at least its time limit for the level it started at. */
	public static boolean endsByTime(ChaseState state, long now, ChaseTuning tuning) {
		Limits limits = limitsFor(state.level(), tuning);
		return now >= state.startTime() && now - state.startTime() >= limits.timeTicks();
	}

	/**
	 * Whether the target is farther than the distance limit for the level the chase started
	 * at, measured from where the mob was when the chase started.
	 */
	public static boolean endsByDistance(ChaseState state, double targetX, double targetY, double targetZ,
			ChaseTuning tuning) {
		Limits limits = limitsFor(state.level(), tuning);
		double dx = targetX - state.startX();
		double dy = targetY - state.startY();
		double dz = targetZ - state.startZ();
		double limit = limits.distance();
		return dx * dx + dy * dy + dz * dz > limit * limit;
	}

	/** Whether the chase ends now by either the time limit or the distance limit. */
	public static boolean givesUp(ChaseState state, double targetX, double targetY, double targetZ, long now,
			ChaseTuning tuning) {
		return endsByTime(state, now, tuning) || endsByDistance(state, targetX, targetY, targetZ, tuning);
	}

	/** The game time at which a chase given up at {@code now} may be re-acquired by revenge. */
	public static long cooldownEnd(long now, ChaseTuning tuning) {
		return now + tuning.cooldownTicks();
	}

	/** Whether revenge must still skip this monster for its given-up target. */
	public static boolean inCooldown(long giveUpUntil, long now) {
		return now < giveUpUntil;
	}

	/** Whether a record without a target must be kept for its cooldown at {@code now}. */
	public static boolean keepsCooldown(long giveUpUntil, long now) {
		return inCooldown(giveUpUntil, now);
	}

	/** Whether a record with no active target can be dropped at {@code now}. */
	public static boolean shouldDrop(boolean hasTarget, long giveUpUntil, long now) {
		return !hasTarget && !keepsCooldown(giveUpUntil, now);
	}
}
