package io.github.zbvirus.smartmobs.memory;

import java.util.Objects;
import java.util.UUID;

import net.minecraft.core.BlockPos;

/**
 * What one mob remembers. A mechanic gets the record of its mob from
 * {@link MemoryStore#memory} and reads and writes the fields it needs.
 *
 * <p>Every entry that expires stores the game time at which it was set, next to its value.
 * The caller passes the current game time and the entry's lifetime to the read method, which
 * returns nothing once the entry is older than that. Nothing is removed by a pass over the
 * mobs: an expired entry is simply not returned.
 *
 * <p>The record holds only what the core mechanics share. A mechanic that needs more state
 * adds its own fields here in its own change.
 */
public final class MobMemory {
	/** The place tier and the pressure level before they were computed for the first time. */
	public static final int NO_LEVEL = 0;

	/** Receives the last-seen writes of a record so the store can index them by target. */
	interface LastSeenSink {
		void lastSeenRemembered(UUID mob, UUID target, BlockPos position, long now);

		void lastSeenForgotten(UUID mob, UUID target, long time);
	}

	private final UUID owner;
	private final LastSeenSink lastSeenSink;
	private UUID attacker;
	private long attackerTime;
	private BlockPos lastSeenPosition;
	private UUID lastSeenTarget;
	private long lastSeenTime;
	private int pressureLevel = NO_LEVEL;
	private int placeTier = NO_LEVEL;
	private long levelTime;
	private long nextRetreatStart;
	private long nextAlarmTime;
	private int grudgeLevel;
	private long grudgeAgeStep;

	/** A record that is not owned by a store and has no last-seen index. */
	public MobMemory() {
		this(null, null);
	}

	MobMemory(UUID owner, LastSeenSink lastSeenSink) {
		this.owner = owner;
		this.lastSeenSink = lastSeenSink;
	}

	/**
	 * Remembers the attacker that last hurt the mob.
	 *
	 * @param attacker the attacker
	 * @param now      the current game time
	 */
	public void rememberAttacker(UUID attacker, long now) {
		this.attacker = Objects.requireNonNull(attacker, "attacker");
		this.attackerTime = checkTime(now);
	}

	/** Forgets the remembered attacker. */
	public void forgetAttacker() {
		this.attacker = null;
		this.attackerTime = 0;
	}

	/**
	 * The attacker the mob remembers, or null if there is none or the memory has expired.
	 *
	 * @param now         the current game time
	 * @param memoryTicks how long the memory lasts, in ticks
	 * @return the attacker's UUID, or null
	 */
	public UUID attacker(long now, long memoryTicks) {
		return expired(attackerTime, now, memoryTicks) ? null : attacker;
	}

	/** The game time at which the current attacker was remembered, or 0 if there is none. */
	public long attackerTime() {
		return attacker == null ? 0 : attackerTime;
	}

	/**
	 * Remembers the position where the mob last saw its target, without recording which
	 * entity it was.
	 *
	 * @param position the position
	 * @param now      the current game time
	 */
	public void rememberLastSeen(BlockPos position, long now) {
		rememberLastSeen(position, null, now);
	}

	/**
	 * Remembers the position where the mob last saw its target and which target it was.
	 *
	 * @param position the position
	 * @param target   the target's UUID, or null if unknown
	 * @param now      the current game time
	 */
	public void rememberLastSeen(BlockPos position, UUID target, long now) {
		UUID oldTarget = this.lastSeenTarget;
		long oldTime = this.lastSeenTime;
		this.lastSeenPosition = Objects.requireNonNull(position, "position");
		this.lastSeenTarget = target;
		this.lastSeenTime = checkTime(now);
		if (lastSeenSink != null && owner != null) {
			if (oldTarget != null && (target == null || !oldTarget.equals(target))) {
				lastSeenSink.lastSeenForgotten(owner, oldTarget, oldTime);
			}
			if (target != null) {
				lastSeenSink.lastSeenRemembered(owner, target, position, now);
			}
		}
	}

	/** Forgets the last position at which the target was seen. */
	public void forgetLastSeen() {
		UUID oldTarget = this.lastSeenTarget;
		long oldTime = this.lastSeenTime;
		this.lastSeenPosition = null;
		this.lastSeenTarget = null;
		this.lastSeenTime = 0;
		if (lastSeenSink != null && owner != null && oldTarget != null) {
			lastSeenSink.lastSeenForgotten(owner, oldTarget, oldTime);
		}
	}

	/**
	 * The last position at which the mob saw its target, or null if there is none or it has
	 * expired.
	 *
	 * @param now         the current game time
	 * @param memoryTicks how long the memory lasts, in ticks
	 * @return the position, or null
	 */
	public BlockPos lastSeenPosition(long now, long memoryTicks) {
		return expired(lastSeenTime, now, memoryTicks) ? null : lastSeenPosition;
	}

	/** The game time at which the last-seen position was remembered, or 0 if there is none. */
	public long lastSeenTime() {
		return lastSeenPosition == null ? 0 : lastSeenTime;
	}

	/** The stored last-seen position without an expiry check, for the store's target index. */
	BlockPos storedLastSeenPosition() {
		return lastSeenPosition;
	}

	/** The entity the mob last saw at the remembered position, or null if it is not known. */
	public UUID lastSeenTarget() {
		return lastSeenPosition == null ? null : lastSeenTarget;
	}

	/**
	 * Stores a freshly computed place tier and pressure level.
	 *
	 * @param pressureLevel the pressure level, from 1 to 4
	 * @param placeTier     the place tier it was computed from, from 1 to 4
	 * @param now           the current game time
	 */
	public void storeLevel(int pressureLevel, int placeTier, long now) {
		this.pressureLevel = checkLevel(pressureLevel);
		this.placeTier = checkLevel(placeTier);
		this.levelTime = checkTime(now);
	}

	/**
	 * The pressure level the mob had when the level was last computed, or {@link #NO_LEVEL}
	 * before the first computation. A behaviour that starts keeps this level until it ends,
	 * even if the mob's level is computed again in the meantime.
	 */
	public int pressureLevel() {
		return pressureLevel;
	}

	/** The place tier the mob was at when the level was last computed, or {@link #NO_LEVEL}. */
	public int placeTier() {
		return placeTier;
	}

	/** The game time at which the level was last computed, or 0 if it never was. */
	public long levelTime() {
		return pressureLevel == NO_LEVEL ? 0 : levelTime;
	}

	/**
	 * Whether the level must be computed again before a mechanic uses it: it has never been
	 * computed, or it is at least {@code refreshTicks} old.
	 *
	 * @param now          the current game time
	 * @param refreshTicks the age at which the level is stale
	 */
	public boolean levelExpired(long now, int refreshTicks) {
		return pressureLevel == NO_LEVEL || expired(levelTime, now, refreshTicks);
	}

	/** Forgets the computed level, so that the next request computes it again. */
	public void clearLevel() {
		this.pressureLevel = NO_LEVEL;
		this.placeTier = NO_LEVEL;
		this.levelTime = 0;
	}

	/**
	 * Sets the earliest game time at which the mob may start its next retreat.
	 *
	 * @param time the game time
	 */
	public void setNextRetreatStart(long time) {
		this.nextRetreatStart = checkTime(time);
	}

	/** The earliest game time at which the mob may start its next retreat. */
	public long nextRetreatStart() {
		return nextRetreatStart;
	}

	/**
	 * Whether a retreat may start now.
	 *
	 * @param now the current game time
	 */
	public boolean retreatAllowed(long now) {
		return now >= nextRetreatStart;
	}

	/**
	 * Sets the earliest game time at which the mob may be alarmed again.
	 *
	 * @param time the game time
	 */
	public void setNextAlarmTime(long time) {
		this.nextAlarmTime = checkTime(time);
	}

	/** The earliest game time at which the mob may be alarmed again. */
	public long nextAlarmTime() {
		return nextAlarmTime;
	}

	/**
	 * Whether the mob may be alarmed now.
	 *
	 * @param now the current game time
	 */
	public boolean alarmAllowed(long now) {
		return now >= nextAlarmTime;
	}

	/**
	 * Sets the pressure level of the mob's current grudge, or {@link #NO_LEVEL} when it has
	 * none. The level is taken when the mob is hit and kept until the grudge ends.
	 *
	 * @param level a pressure level from 1 to 4, or {@link #NO_LEVEL}
	 */
	public void setGrudgeLevel(int level) {
		if (level < NO_LEVEL || level > 4) {
			throw new IllegalArgumentException("A grudge level is from 0 to 4, not " + level);
		}

		this.grudgeLevel = level;
	}

	/** The pressure level of the mob's current grudge, or {@link #NO_LEVEL} if it has none. */
	public int grudgeLevel() {
		return grudgeLevel;
	}

	/**
	 * Sets the world's age step when the current grudge started. The age step is taken
	 * together with the hit and kept until the grudge ends.
	 *
	 * @param ageStep the age step, never negative
	 */
	public void setGrudgeAgeStep(long ageStep) {
		this.grudgeAgeStep = checkTime(ageStep);
	}

	/** The age step taken when the current grudge started, or 0 if it has none. */
	public long grudgeAgeStep() {
		return grudgeAgeStep;
	}

	/**
	 * Whether an entry set at {@code setTime} has expired at {@code now}. An entry lives for
	 * {@code lifetime} ticks and expires the moment it reaches that age. A game time that
	 * lies before the time the entry was set does not expire it.
	 */
	static boolean expired(long setTime, long now, long lifetime) {
		if (lifetime < 0) {
			throw new IllegalArgumentException("A lifetime must not be negative: " + lifetime);
		}

		return now >= setTime && now - setTime >= lifetime;
	}

	private static long checkTime(long now) {
		if (now < 0) {
			throw new IllegalArgumentException("The game time must not be negative: " + now);
		}

		return now;
	}

	private static int checkLevel(int level) {
		if (level < 1 || level > 4) {
			throw new IllegalArgumentException("A pressure level and a place tier are from 1 to 4, not " + level);
		}

		return level;
	}
}
