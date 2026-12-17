package io.github.zbvirus.smartmobs.villagers;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The pure village shelter rules: when a shelter run starts, which iron golem is chosen,
 * the standing point near the golem, the per-level values and the end conditions. No
 * Minecraft class is involved; the panic facts, the golem facts and the distances are
 * passed in by the server code.
 */
public final class VillageShelterRules {
	/** How many blocks from the iron golem the villager's standing point lies. */
	public static final double STANDING_DISTANCE = 2.0;
	private static final double EPSILON = 1.0e-6;

	private VillageShelterRules() {
	}

	/** A horizontal standing point near the golem. */
	public record StandingPoint(double x, double z) {
	}

	/** One iron golem candidate with the facts the nearest-golem rule needs. */
	public record GolemCandidate(UUID id, double x, double y, double z, double distanceSq, boolean alive) {
	}

	/**
	 * Whether a villager may start a shelter run now: the mechanic is on, the villager is
	 * panicking, it is not already sheltering, a golem was found within the radius for its
	 * pressure level, the level is at the base step or higher and the cooldown has passed.
	 */
	public static boolean canStart(VillageShelterTuning tuning, int level, boolean panicking,
			boolean alreadySheltering, long now, long nextAllowed, boolean golemFound) {
		if (!tuning.enabled() || alreadySheltering || !panicking || !golemFound) {
			return false;
		}
		if (level < tuning.baseLevel()) {
			return false;
		}
		return now >= nextAllowed;
	}

	/**
	 * The nearest living iron golem within {@code radius} blocks, or empty when there is
	 * none. A golem exactly at the radius counts; a dead or removed one is ignored.
	 */
	public static Optional<GolemCandidate> nearestGolem(List<GolemCandidate> candidates, double radius) {
		if (!(radius > 0.0)) {
			throw new IllegalArgumentException("The golem search radius must be positive: " + radius);
		}
		double radiusSquared = radius * radius;
		GolemCandidate best = null;
		for (GolemCandidate candidate : candidates) {
			if (!candidate.alive() || candidate.distanceSq() > radiusSquared) {
				continue;
			}
			if (best == null || candidate.distanceSq() < best.distanceSq()) {
				best = candidate;
			}
		}
		return Optional.ofNullable(best);
	}

	/** A fresh shelter run at {@code now}, keeping the pressure level and duration it started with. */
	public static VillageShelterState startState(int level, long now, VillageShelterTuning tuning) {
		return new VillageShelterState(level, now, now + tuning.shelterDurationTicks());
	}

	/**
	 * The standing point about {@link #STANDING_DISTANCE} blocks from the golem on the ray
	 * from the golem toward the villager. When the two share a horizontal position the
	 * direction falls back to +X.
	 */
	public static StandingPoint standingPoint(double villagerX, double villagerZ, double golemX, double golemZ) {
		double dx = villagerX - golemX;
		double dz = villagerZ - golemZ;
		double length = Math.sqrt(dx * dx + dz * dz);
		if (length < EPSILON) {
			return new StandingPoint(golemX + STANDING_DISTANCE, golemZ);
		}
		return new StandingPoint(golemX + dx / length * STANDING_DISTANCE,
				golemZ + dz / length * STANDING_DISTANCE);
	}

	/**
	 * Why an active shelter run ends now, or null if it continues. The order gives priority
	 * to the mechanic being off, the villager leaving or dying, the golem being gone or
	 * dead, the panic ending, the villager no longer being in panic activity and finally
	 * the duration running out.
	 */
	public static VillageShelterEnd endReason(VillageShelterTuning tuning, long endTime, long now,
			boolean villagerAlive, boolean inLevel, boolean golemPresent, boolean golemAlive, boolean panicking,
			boolean panicActive) {
		if (!tuning.enabled()) {
			return VillageShelterEnd.DISABLED;
		}
		if (!inLevel) {
			return VillageShelterEnd.LEFT_LEVEL;
		}
		if (!villagerAlive) {
			return VillageShelterEnd.DIED;
		}
		if (!golemPresent) {
			return VillageShelterEnd.GOLEM_GONE;
		}
		if (!golemAlive) {
			return VillageShelterEnd.GOLEM_DIED;
		}
		if (!panicking) {
			return VillageShelterEnd.PANIC_ENDED;
		}
		if (!panicActive) {
			return VillageShelterEnd.NOT_PANICKING;
		}
		if (now >= endTime) {
			return VillageShelterEnd.TIMED_OUT;
		}
		return null;
	}

	/** The game time at which the cooldown of a shelter run that timed out ends. */
	public static long cooldownEnd(long now, VillageShelterTuning tuning) {
		return now + tuning.cooldownTicks();
	}

	/** Whether ending for this reason starts the cooldown before another shelter run. */
	public static boolean startsCooldown(VillageShelterEnd end) {
		return end == VillageShelterEnd.TIMED_OUT;
	}

	/** Whether ending for this reason must clear the movement the shelter run set up. */
	public static boolean stopsNavigation(VillageShelterEnd end) {
		return end != VillageShelterEnd.DIED && end != VillageShelterEnd.LEFT_LEVEL;
	}
}
