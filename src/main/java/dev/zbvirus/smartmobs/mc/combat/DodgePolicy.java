package dev.zbvirus.smartmobs.mc.combat;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Pure projectile dodge episode policy: deterministic side choice and release grace.
 * No Minecraft types are used.
 */
public final class DodgePolicy {
	public static final int DODGE_RELEASE_GRACE_TICKS = 10;
	public static final long NO_TICK = Long.MIN_VALUE / 4;
	private static final double EPSILON = 1.0e-6;

	private DodgePolicy() {
	}

	/**
	 * Chooses a deterministic dodge side (+1/-1) from projectile velocity and relative
	 * geometry, falling back to a stable UUID hash when geometry is degenerate.
	 */
	public static int chooseSide(Vec3 selfPosition, Vec3 threatPosition, Vec3 threatVelocity,
			UUID fallbackId) {
		if (selfPosition != null && threatPosition != null && threatVelocity != null) {
			double relX = selfPosition.x() - threatPosition.x();
			double relZ = selfPosition.z() - threatPosition.z();
			double vx = threatVelocity.x();
			double vz = threatVelocity.z();
			double cross = vx * relZ - vz * relX;
			if (Math.abs(cross) > EPSILON) {
				return cross > 0.0 ? 1 : -1;
			}
		}
		int hash = fallbackId == null ? 0 : fallbackId.hashCode();
		return (hash & 1) == 0 ? 1 : -1;
	}

	/**
	 * Scales the release grace with the mob's effective decision interval so a threat sensed
	 * at one decision does not expire before the next decision can refresh it.
	 */
	public static int releaseGraceTicks(int baseGraceTicks, int decisionIntervalTicks) {
		long base = Math.max(0L, baseGraceTicks);
		long scaled = decisionIntervalTicks > 0 ? (long) decisionIntervalTicks + 2L : 0L;
		return (int) Math.min(Integer.MAX_VALUE, Math.max(base, scaled));
	}

	public static int releaseGraceTicks(int decisionIntervalTicks) {
		return releaseGraceTicks(DODGE_RELEASE_GRACE_TICKS, decisionIntervalTicks);
	}

	/** Whether a confirmed threat is still within the release grace window. */
	public static boolean threatActive(long lastThreatTick, long now, int graceTicks) {
		if (lastThreatTick == NO_TICK || graceTicks < 0 || now < lastThreatTick) {
			return false;
		}
		return now - lastThreatTick < graceTicks;
	}

	/** Whether the dodge episode has expired after the release grace. */
	public static boolean releaseExpired(long lastThreatTick, long now, int graceTicks) {
		if (lastThreatTick == NO_TICK) {
			return true;
		}
		if (graceTicks < 0 || now < lastThreatTick) {
			return false;
		}
		return now - lastThreatTick >= graceTicks;
	}

	/** Normalizes any side value to the deterministic +/-1 side convention. */
	public static int normalizeSide(int side) {
		return side < 0 ? -1 : 1;
	}

	/**
	 * Resolves a stored dodge side, preserving a stored negative side and using the fallback
	 * only when no side was stored.
	 */
	public static int resolveStoredSide(int storedSide, int fallbackSide) {
		return storedSide == 0 ? normalizeSide(fallbackSide) : normalizeSide(storedSide);
	}

	/**
	 * Chooses a usable side from a preferred side, falling back to the opposite side when
	 * the preferred side fails the safety predicate. Returns 0 when neither side is usable.
	 */
	public static int chooseUsableSide(int preferredSide, Predicate<Integer> usable) {
		int primary = normalizeSide(preferredSide);
		if (usable == null) {
			return primary;
		}
		if (usable.test(primary)) {
			return primary;
		}
		int opposite = -primary;
		return usable.test(opposite) ? opposite : 0;
	}

	/** Chooses a geometry-derived side, then verifies it with opposite-side fallback. */
	public static int chooseUsableSide(Vec3 selfPosition, Vec3 threatPosition, Vec3 threatVelocity,
			UUID fallbackId, Predicate<Integer> usable) {
		int preferred = chooseSide(selfPosition, threatPosition, threatVelocity, fallbackId);
		return chooseUsableSide(preferred, usable);
	}

	/** Deterministic sideways point at {@code offset} blocks perpendicular to facing threat. */
	public static Vec3 sidePoint(Vec3 selfPosition, Vec3 threatPosition, int side, double offset) {
		Objects.requireNonNull(selfPosition, "selfPosition");
		double dx = 0.0;
		double dz = 1.0;
		if (threatPosition != null) {
			double tx = threatPosition.x() - selfPosition.x();
			double tz = threatPosition.z() - selfPosition.z();
			double len = Math.sqrt(tx * tx + tz * tz);
			if (len > EPSILON) {
				dx = tx / len;
				dz = tz / len;
			}
		}
		int resolvedSide = normalizeSide(side);
		double sideX = -dz * resolvedSide;
		double sideZ = dx * resolvedSide;
		return new Vec3(selfPosition.x() + sideX * offset, selfPosition.y(),
				selfPosition.z() + sideZ * offset);
	}

	/** Whether a side is usable according to a bounded safety predicate. */
	public static boolean isSideUsable(Vec3 selfPosition, Vec3 threatPosition, int side, double offset,
			Predicate<Vec3> safe) {
		if (safe == null) {
			return true;
		}
		return safe.test(sidePoint(selfPosition, threatPosition, side, offset));
	}
}
