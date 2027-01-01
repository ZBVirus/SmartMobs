package dev.zbvirus.smartmobs.runtime;

/**
 * Pure dead-target tombstone lifetime rules shared by runtime memory filtering.
 *
 * <p>A death tombstone must outlive every configured threat/last-known memory TTL, with a
 * small margin, so a dead target can never re-enter memory views, shared board facts, or
 * directives after the tombstone expires.
 */
public final class DeadTargetPolicy {
	/** Extra ticks past the longest memory TTL that a tombstone remains valid. */
	public static final int DEAD_TTL_MARGIN_TICKS = 40;

	private DeadTargetPolicy() {
	}

	/** Tombstone lifetime in ticks: at least the longest memory TTL plus a margin. */
	public static int ttlTicks(int attackerGrudgeTicks, int lastKnownTicks) {
		long max = Math.max(Math.max(0L, attackerGrudgeTicks), Math.max(0L, lastKnownTicks));
		long ttl = max + DEAD_TTL_MARGIN_TICKS;
		return (int) Math.min(Integer.MAX_VALUE, ttl);
	}

	/** Whether a target recorded dead at {@code deathTick} is still tombstoned at {@code now}. */
	public static boolean isDead(long deathTick, long now, int ttlTicks) {
		if (ttlTicks < 0) {
			throw new IllegalArgumentException("ttlTicks must be non-negative");
		}
		if (now < deathTick) {
			return true;
		}
		return now - deathTick <= ttlTicks;
	}

	/**
	 * Whether a live entity resolving to the tombstoned UUID clears the tombstone. UUID reuse
	 * (for example a respawned player) must not stay blocked by a prior life's death record.
	 */
	public static boolean clearsTombstone(boolean liveEntityPresent, boolean alive, boolean removed,
			boolean sameLevel) {
		return liveEntityPresent && alive && !removed && sameLevel;
	}
}
