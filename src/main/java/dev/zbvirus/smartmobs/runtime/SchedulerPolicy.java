package dev.zbvirus.smartmobs.runtime;

import java.util.Objects;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.PerformanceProfile;

/**
 * Pure scheduler math for stagger, level-of-detail intervals, and per-tick budgets.
 *
 * <p>No wall-clock or Minecraft types are used so the calculations can be unit tested.
 * Offsets are deterministic per entity UUID and interval.
 */
public final class SchedulerPolicy {
	public static final int BALANCED_DECISION_INTERVAL_TICKS = 10;
	public static final int BALANCED_DECISION_BUDGET = 64;
	public static final int BALANCED_EMERGENCY_BUDGET = 16;
	public static final int BALANCED_PATH_BUDGET = 8;

	public static final double NEAR_PLAYER_DISTANCE = 32.0;
	public static final double MID_PLAYER_DISTANCE = 64.0;

	/** Maximum effective interval after LOD scaling. */
	public static final int MAX_EFFECTIVE_INTERVAL_TICKS = 160;

	private SchedulerPolicy() {
	}

	/** LOD tier derived from the distance to the nearest player. */
	public enum Lod {
		NEAR,
		MID,
		DORMANT
	}

	public static Lod lodFor(double nearestPlayerDistance) {
		if (!Double.isFinite(nearestPlayerDistance) || nearestPlayerDistance > MID_PLAYER_DISTANCE) {
			return Lod.DORMANT;
		}
		if (nearestPlayerDistance > NEAR_PLAYER_DISTANCE) {
			return Lod.MID;
		}
		return Lod.NEAR;
	}

	public static int lodFactor(Lod lod) {
		Objects.requireNonNull(lod, "lod");
		return switch (lod) {
			case NEAR -> 1;
			case MID -> 2;
			case DORMANT -> 4;
		};
	}

	public static int decisionInterval(PerformanceProfile profile) {
		Objects.requireNonNull(profile, "profile");
		return switch (profile) {
			case LOW -> 20;
			case BALANCED -> BALANCED_DECISION_INTERVAL_TICKS;
			case HIGH -> 5;
		};
	}

	public static int effectiveInterval(PerformanceProfile profile, Lod lod) {
		long base = decisionInterval(profile);
		long scaled = base * lodFactor(lod);
		return (int) Math.min(MAX_EFFECTIVE_INTERVAL_TICKS, Math.max(1L, scaled));
	}

	/**
	 * Adaptive interval that keeps worst-case due demand within the normal decision budget.
	 * Typical populations (active brains &lt;= budget * base interval) keep the base/LOD
	 * interval unchanged; very large populations are spread out so no unbounded backlog forms.
	 */
	public static int adaptiveInterval(PerformanceProfile profile, Lod lod, int activeBrains) {
		return adaptiveInterval(profile, lod, activeBrains, decisionBudget(profile));
	}

	/** Adaptive interval for an explicit per-tick decision budget. */
	public static int adaptiveInterval(PerformanceProfile profile, Lod lod, int activeBrains,
			int decisionBudget) {
		int base = effectiveInterval(profile, lod);
		if (activeBrains <= 0 || decisionBudget <= 0) {
			return base;
		}
		long required = ((long) activeBrains + decisionBudget - 1L) / decisionBudget;
		long bounded = Math.min(MAX_EFFECTIVE_INTERVAL_TICKS, Math.max(1L, required));
		return (int) Math.max(base, bounded);
	}

	public static int decisionBudget(PerformanceProfile profile) {
		Objects.requireNonNull(profile, "profile");
		return switch (profile) {
			case LOW -> 32;
			case BALANCED -> BALANCED_DECISION_BUDGET;
			case HIGH -> 96;
		};
	}

	public static int emergencyBudget(PerformanceProfile profile) {
		Objects.requireNonNull(profile, "profile");
		return switch (profile) {
			case LOW -> 8;
			case BALANCED -> BALANCED_EMERGENCY_BUDGET;
			case HIGH -> 24;
		};
	}

	public static int pathBudget(PerformanceProfile profile) {
		Objects.requireNonNull(profile, "profile");
		return switch (profile) {
			case LOW -> 4;
			case BALANCED -> BALANCED_PATH_BUDGET;
			case HIGH -> 12;
		};
	}

	public static double nearbyRadius(PerformanceProfile profile) {
		Objects.requireNonNull(profile, "profile");
		return switch (profile) {
			case LOW -> 12.0;
			case BALANCED -> 16.0;
			case HIGH -> 20.0;
		};
	}

	public static int maxNearbyEntities(PerformanceProfile profile) {
		Objects.requireNonNull(profile, "profile");
		return switch (profile) {
			case LOW -> 16;
			case BALANCED -> 24;
			case HIGH -> 32;
		};
	}

	public static int maxDestinations(PerformanceProfile profile) {
		Objects.requireNonNull(profile, "profile");
		return switch (profile) {
			case LOW -> 16;
			case BALANCED -> 24;
			case HIGH -> 32;
		};
	}

	public static int maxLineOfSightChecks(PerformanceProfile profile) {
		Objects.requireNonNull(profile, "profile");
		return switch (profile) {
			case LOW -> 3;
			case BALANCED -> 4;
			case HIGH -> 6;
		};
	}

	/** Deterministic offset in {@code [0, interval)} for one entity and interval. */
	public static int staggerOffset(UUID entityId, int interval) {
		Objects.requireNonNull(entityId, "entityId");
		if (interval <= 1) {
			return 0;
		}
		long mixed = entityId.getMostSignificantBits() * 0x9E3779B97F4A7C15L
				^ Long.rotateLeft(entityId.getLeastSignificantBits(), 17);
		mixed ^= mixed >>> 33;
		mixed *= 0xFF51AFD7ED558CCDL;
		mixed ^= mixed >>> 33;
		return (int) Math.floorMod(mixed, (long) interval);
	}

	public static boolean isDue(long now, UUID entityId, int interval) {
		Objects.requireNonNull(entityId, "entityId");
		if (interval <= 1) {
			return true;
		}
		return Math.floorMod(now + staggerOffset(entityId, interval), interval) == 0;
	}

	/** Smallest tick {@code >= tick} at which the entity is due. */
	public static long nextDueAtOrAfter(long tick, UUID entityId, int interval) {
		Objects.requireNonNull(entityId, "entityId");
		if (interval <= 1) {
			return tick;
		}
		int offset = staggerOffset(entityId, interval);
		int rem = (int) Math.floorMod(tick + offset, interval);
		int delta = (interval - rem) % interval;
		return tick + delta;
	}

	/** Smallest tick strictly greater than {@code tick} at which the entity is due. */
	public static long nextDueAfter(long tick, UUID entityId, int interval) {
		return nextDueAtOrAfter(tick + 1, entityId, interval);
	}
}
