package io.github.zbvirus.smartmobs.sun;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The pure sun shelter rules: when a run starts and ends, the candidate point geometry
 * around a mob, the choice of the nearest usable shelter given shade and water facts, the
 * per-level values and the cooldown. No Minecraft class is involved; the daylight, sky
 * light, water, standability and shade facts are passed in by the server code.
 */
public final class SunShelterRules {
	/** The fixed cap on block candidate checks per mob per search. */
	public static final int CANDIDATE_CHECKS = 48;
	/** How many points lie on each sampling ring. */
	public static final int RING_POINTS = 16;
	private static final double[] RING_FRACTIONS = {0.5, 0.75, 1.0};

	private SunShelterRules() {
	}

	/** A block position used by the pure rules, with no Minecraft class involved. */
	public record Point(int x, int y, int z) {
	}

	/** One sampled candidate standing position and its horizontal squared distance from the mob's block. */
	public record Candidate(Point pos, double distanceSq) {
	}

	/** The facts of one sampled position: whether a mob can stand there, whether sky light misses it and whether it is water. */
	public record ShelterFact(Point pos, double distanceSq, boolean standable, boolean shaded, boolean water) {
	}

	/**
	 * Whether a mob may start a shelter run now: the mechanic is on, the type is not
	 * skipped, it is at the base pressure level or higher, not already sheltering, in
	 * daylight with sky light reaching it, not in water or rain, not moved by a vanilla goal,
	 * a shelter point was found and the cooldown has passed.
	 */
	public static boolean canStart(SunShelterTuning tuning, int level, String entityTypeId, boolean alreadySheltering,
			boolean daylight, boolean skyReaches, boolean inWaterOrRain, boolean vanillaBusy, boolean shelterFound,
			long now, long nextAllowed) {
		if (!tuning.enabled() || alreadySheltering || tuning.isSkipped(entityTypeId)) {
			return false;
		}
		if (vanillaBusy || !daylight || !skyReaches || inWaterOrRain || !shelterFound) {
			return false;
		}
		if (level < tuning.baseLevel()) {
			return false;
		}
		return now >= nextAllowed;
	}

	/**
	 * The sampled candidate points around the mob's block at its current Y, nearest first.
	 * There are {@link #RING_POINTS} angles on each of three radii at half, three quarters
	 * and the full search radius, at most {@link #CANDIDATE_CHECKS} points in total, all
	 * within the search radius and with no duplicates.
	 */
	public static List<Candidate> candidatePoints(int mobX, int mobY, int mobZ, int radius) {
		if (radius < 1) {
			throw new IllegalArgumentException("The sun shelter radius must be positive: " + radius);
		}
		double radiusSquared = (double) radius * radius;
		List<Candidate> candidates = new ArrayList<>();
		Set<Point> seen = new HashSet<>();
		for (double fraction : RING_FRACTIONS) {
			int ringRadius = Math.max(1, (int) Math.round(radius * fraction));
			for (int i = 0; i < RING_POINTS; i++) {
				double angle = 2.0 * Math.PI * i / RING_POINTS;
				int dx = (int) Math.round(Math.cos(angle) * ringRadius);
				int dz = (int) Math.round(Math.sin(angle) * ringRadius);
				if (dx == 0 && dz == 0) {
					continue;
				}
				double distanceSq = (double) dx * dx + (double) dz * dz;
				if (distanceSq > radiusSquared) {
					continue;
				}
				Point point = new Point(mobX + dx, mobY, mobZ + dz);
				if (seen.add(point)) {
					candidates.add(new Candidate(point, distanceSq));
				}
			}
		}
		candidates.sort(Comparator.comparingDouble(Candidate::distanceSq)
				.thenComparingInt(candidate -> candidate.pos().x())
				.thenComparingInt(candidate -> candidate.pos().z()));
		if (candidates.size() > CANDIDATE_CHECKS) {
			return List.copyOf(candidates.subList(0, CANDIDATE_CHECKS));
		}
		return List.copyOf(candidates);
	}

	/** Whether the fact describes a usable shelter: the mob can stand there, and it is shaded or in water. */
	public static boolean isUsable(ShelterFact fact) {
		return fact.standable() && (fact.shaded() || fact.water());
	}

	/** The nearest usable shelter among the facts, or empty when none is usable. */
	public static Optional<Point> chooseShelter(List<ShelterFact> facts) {
		ShelterFact best = null;
		for (ShelterFact fact : facts) {
			if (!isUsable(fact)) {
				continue;
			}
			if (best == null || fact.distanceSq() < best.distanceSq()) {
				best = fact;
			}
		}
		return best == null ? Optional.empty() : Optional.of(best.pos());
	}

	/** A fresh shelter run at {@code now}, keeping the pressure level it started with. */
	public static SunShelterState startState(int level, Point target, long now) {
		return new SunShelterState(level, target, now);
	}

	/**
	 * Why an active shelter run ends now, or null if it continues. The order gives priority
	 * to the mechanic being off, the mob leaving or dying, being attacked, and finally no
	 * longer burning (night, rain, water or shade).
	 */
	public static SunShelterEnd endReason(SunShelterTuning tuning, boolean mobAlive, boolean inLevel, boolean daylight,
			boolean skyReaches, boolean inWaterOrRain, boolean attacked) {
		if (!tuning.enabled()) {
			return SunShelterEnd.DISABLED;
		}
		if (!inLevel) {
			return SunShelterEnd.LEFT_LEVEL;
		}
		if (!mobAlive) {
			return SunShelterEnd.DIED;
		}
		if (attacked) {
			return SunShelterEnd.ATTACKED;
		}
		if (!daylight || !skyReaches || inWaterOrRain) {
			return SunShelterEnd.NO_LONGER_BURNS;
		}
		return null;
	}

	/** The game time at which the cooldown after a shelter run ends. */
	public static long cooldownEnd(long now, SunShelterTuning tuning) {
		return now + tuning.cooldownTicks();
	}

	/** Whether ending for this reason starts the cooldown before another shelter run. */
	public static boolean startsCooldown(SunShelterEnd end) {
		return end == SunShelterEnd.ATTACKED || end == SunShelterEnd.NO_LONGER_BURNS;
	}

	/** Whether ending for this reason must stop the mob's navigation. */
	public static boolean stopsNavigation(SunShelterEnd end) {
		return end != SunShelterEnd.DIED && end != SunShelterEnd.LEFT_LEVEL;
	}
}
