package io.github.zbvirus.smartmobs.cover;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The pure advancing-under-cover rules: the candidate standing points around the monster,
 * the waypoint choice given safety, danger-spot, detour and hiding facts, the progress and
 * stall rules, the start and end conditions, the cooldown and the per-level values. No
 * Minecraft class is involved; block checks, raycasts and distances are passed in by the
 * server code.
 */
public final class CoverRules {
	/** The pressure level below which the mechanic never runs. */
	public static final int MIN_LEVEL = 2;
	/** How many directions each ring samples. */
	public static final int DIRECTIONS = 8;
	/** The cap on candidate standing points checked for one monster in one pass. */
	public static final int MAX_CANDIDATES = 16;
	/** How far the monster must move toward its waypoint to count as progress, in blocks. */
	public static final double PROGRESS_DISTANCE = 1.0;
	/** How close to a waypoint counts as reaching it, in blocks. */
	public static final double ARRIVAL_DISTANCE = 1.5;
	private static final double[] RING_FRACTIONS = {0.5, 1.0};

	private CoverRules() {
	}

	/** A standing point used by the pure rules. */
	public record Point(int x, int y, int z) {
	}

	/** The facts of one candidate standing point. */
	public record Candidate(Point point, boolean safe, boolean dangerSpot, double targetDistance,
			boolean hiddenFully, boolean hiddenAtEye) {
	}

	/** The progress state of one waypoint. */
	public record Progress(double anchorDistance, long lastProgressTime, boolean progressed, boolean stalled) {
	}

	/**
	 * The candidate standing points around the monster's block: eight directions at half and
	 * full radius, nearest first, deduplicated, at most {@link #MAX_CANDIDATES}. All points
	 * lie within {@code radius} blocks of the monster's block and none is the monster's own
	 * block.
	 */
	public static List<Point> candidatePoints(int mobX, int mobY, int mobZ, int radius) {
		if (radius < 1) {
			throw new IllegalArgumentException("The cover search radius must be positive: " + radius);
		}
		double radiusSquared = (double) radius * radius;
		List<CandidatePoint> points = new ArrayList<>();
		Set<Point> seen = new HashSet<>();
		for (double fraction : RING_FRACTIONS) {
			int ring = Math.max(1, (int) Math.round(radius * fraction));
			int diagonal = (int) Math.floor(ring / Math.sqrt(2.0));
			addOffset(points, seen, mobX, mobY, mobZ, ring, 0, radiusSquared);
			addOffset(points, seen, mobX, mobY, mobZ, -ring, 0, radiusSquared);
			addOffset(points, seen, mobX, mobY, mobZ, 0, ring, radiusSquared);
			addOffset(points, seen, mobX, mobY, mobZ, 0, -ring, radiusSquared);
			if (diagonal > 0) {
				addOffset(points, seen, mobX, mobY, mobZ, diagonal, diagonal, radiusSquared);
				addOffset(points, seen, mobX, mobY, mobZ, diagonal, -diagonal, radiusSquared);
				addOffset(points, seen, mobX, mobY, mobZ, -diagonal, diagonal, radiusSquared);
				addOffset(points, seen, mobX, mobY, mobZ, -diagonal, -diagonal, radiusSquared);
			}
		}
		points.sort((a, b) -> {
			int byDistance = Double.compare(a.distanceSq, b.distanceSq);
			if (byDistance != 0) {
				return byDistance;
			}
			int byX = Integer.compare(a.point.x(), b.point.x());
			if (byX != 0) {
				return byX;
			}
			return Integer.compare(a.point.z(), b.point.z());
		});
		List<Point> result = new ArrayList<>(Math.min(points.size(), MAX_CANDIDATES));
		int count = 0;
		for (CandidatePoint candidate : points) {
			if (count >= MAX_CANDIDATES) {
				break;
			}
			result.add(candidate.point);
			count++;
		}
		return List.copyOf(result);
	}

	private static void addOffset(List<CandidatePoint> points, Set<Point> seen, int mobX, int mobY, int mobZ, int dx,
			int dz, double radiusSquared) {
		if (dx == 0 && dz == 0) {
			return;
		}
		double distanceSq = (double) dx * dx + (double) dz * dz;
		if (distanceSq > radiusSquared) {
			return;
		}
		Point point = new Point(mobX + dx, mobY, mobZ + dz);
		if (seen.add(point)) {
			points.add(new CandidatePoint(point, distanceSq));
		}
	}

	private static final class CandidatePoint {
		private final Point point;
		private final double distanceSq;

		private CandidatePoint(Point point, double distanceSq) {
			this.point = point;
			this.distanceSq = distanceSq;
		}
	}

	/**
	 * The chosen waypoint among candidates in the order they are checked (nearest first).
	 * A candidate must be safe, outside a remembered danger spot, no farther than
	 * {@code maxDetour} blocks beyond the monster's current horizontal distance to the target
	 * and hidden from the target at the monster's eye height. A fully hidden candidate (also
	 * hidden at feet height) wins over one that is only hidden at eye height; among each kind
	 * the first in order wins. Returns empty when no candidate qualifies.
	 */
	public static Optional<Point> choose(List<Candidate> candidates, double currentTargetDistance, double maxDetour) {
		if (candidates == null) {
			throw new IllegalArgumentException("The candidate list must not be null");
		}
		if (!(maxDetour >= 0.0)) {
			throw new IllegalArgumentException("The detour limit must not be negative: " + maxDetour);
		}
		Candidate fallback = null;
		for (Candidate candidate : candidates) {
			if (!candidate.safe() || candidate.dangerSpot() || !candidate.hiddenAtEye()) {
				continue;
			}
			if (candidate.targetDistance() > currentTargetDistance + maxDetour) {
				continue;
			}
			if (candidate.hiddenFully()) {
				return Optional.of(candidate.point());
			}
			if (fallback == null) {
				fallback = candidate;
			}
		}
		return fallback == null ? Optional.empty() : Optional.of(fallback.point());
	}

	/** Progress state for a freshly chosen waypoint at {@code now}. */
	public static Progress startProgress(double distanceToWaypoint, long now) {
		if (distanceToWaypoint < 0.0) {
			throw new IllegalArgumentException("The waypoint distance must not be negative: " + distanceToWaypoint);
		}
		return new Progress(distanceToWaypoint, now, false, false);
	}

	/**
	 * Advances the progress state with the current horizontal distance to the waypoint. A
	 * movement of at least {@link #PROGRESS_DISTANCE} blocks closer than the anchor resets
	 * the anchor and the progress time. If the time since the last progress reaches
	 * {@code stallTicks} without progress, the state reports stalled.
	 */
	public static Progress advanceProgress(Progress progress, double distanceToWaypoint, long now, int stallTicks) {
		if (stallTicks < 1) {
			throw new IllegalArgumentException("The stall time must be positive: " + stallTicks);
		}
		if (distanceToWaypoint <= progress.anchorDistance() - PROGRESS_DISTANCE) {
			return new Progress(distanceToWaypoint, now, true, false);
		}
		if (now >= progress.lastProgressTime() && now - progress.lastProgressTime() >= stallTicks) {
			return new Progress(progress.anchorDistance(), progress.lastProgressTime(), false, true);
		}
		return progress;
	}

	/** Whether the monster is close enough horizontally to count as having reached the waypoint. */
	public static boolean hasReached(double distanceToWaypoint) {
		if (distanceToWaypoint < 0.0) {
			throw new IllegalArgumentException("The waypoint distance must not be negative: " + distanceToWaypoint);
		}
		return distanceToWaypoint <= ARRIVAL_DISTANCE;
	}

	/** The consecutive-unreachable count after one waypoint fails or is reached. */
	public static int strikesAfter(int previousStrikes, boolean reached, boolean unreachable) {
		if (previousStrikes < 0) {
			throw new IllegalArgumentException("The strike count must not be negative: " + previousStrikes);
		}
		if (reached) {
			return 0;
		}
		if (unreachable) {
			return previousStrikes + 1;
		}
		return previousStrikes;
	}

	/** Whether two unreachable waypoints in a row stop steering for the cooldown. */
	public static boolean cooldownAfterUnreachable(int strikes) {
		return strikes >= 2;
	}

	/**
	 * Whether a monster may start cover steering now: the mechanic is on, the type is not
	 * skipped, the monster has a living target farther than the minimum distance while not
	 * in melee range, no other behaviour or vanilla attack or panic owns the movement, the
	 * level is at least 2 and at the first configured step, and the cooldown has passed.
	 */
	public static boolean canStart(CoverTuning tuning, int level, String entityTypeId, boolean alreadySteering,
			boolean hasTarget, double targetDistance, boolean inMeleeRange, boolean retreating, boolean recovering,
			boolean searching, boolean patrolling, boolean backingOff, boolean hesitating, boolean sheltering,
			boolean kiting, boolean givingUp, boolean vanillaBusy, long now, long nextAllowed) {
		if (!tuning.enabled() || alreadySteering || tuning.isSkipped(entityTypeId)) {
			return false;
		}
		if (!hasTarget || retreating || recovering || searching || patrolling || backingOff || hesitating
				|| sheltering || kiting || givingUp || vanillaBusy) {
			return false;
		}
		if (level < MIN_LEVEL || level < tuning.baseLevel()) {
			return false;
		}
		if (now < nextAllowed) {
			return false;
		}
		if (inMeleeRange || targetDistance <= tuning.minDistance()) {
			return false;
		}
		return true;
	}

	/**
	 * Why an active cover-steering run ends now, or null if it continues. The order gives
	 * priority to the mechanic being off, the monster leaving or dying, losing its target,
	 * another behaviour taking over, a vanilla attack or panic goal moving it, and finally
	 * the target coming within the minimum distance or melee range.
	 */
	public static CoverEnd endReason(CoverTuning tuning, boolean alive, boolean inLevel, boolean hasTarget,
			boolean retreating, boolean recovering, boolean searching, boolean patrolling, boolean backingOff,
			boolean hesitating, boolean sheltering, boolean kiting, boolean givingUp, boolean vanillaBusy,
			double targetDistance, boolean inMeleeRange) {
		if (!tuning.enabled()) {
			return CoverEnd.DISABLED;
		}
		if (!inLevel) {
			return CoverEnd.LEFT_LEVEL;
		}
		if (!alive) {
			return CoverEnd.DIED;
		}
		if (!hasTarget) {
			return CoverEnd.NO_TARGET;
		}
		if (retreating) {
			return CoverEnd.RETREATING;
		}
		if (recovering) {
			return CoverEnd.RECOVERING;
		}
		if (searching) {
			return CoverEnd.SEARCHING;
		}
		if (patrolling) {
			return CoverEnd.PATROLLING;
		}
		if (backingOff) {
			return CoverEnd.BACKING_OFF;
		}
		if (hesitating) {
			return CoverEnd.HESITATING;
		}
		if (sheltering) {
			return CoverEnd.SHELTERING;
		}
		if (kiting) {
			return CoverEnd.KITING;
		}
		if (givingUp) {
			return CoverEnd.GIVING_UP;
		}
		if (vanillaBusy) {
			return CoverEnd.VANILLA_BUSY;
		}
		if (inMeleeRange || targetDistance <= tuning.minDistance()) {
			return CoverEnd.TARGET_CLOSE;
		}
		return null;
	}

	/** Whether ending for this reason starts the cooldown before cover steering may start again. */
	public static boolean startsCooldown(CoverEnd end) {
		return end == CoverEnd.NO_CANDIDATE || end == CoverEnd.STALLED || end == CoverEnd.UNREACHABLE;
	}

	/** Whether ending for this reason must stop the navigation move cover steering issued. */
	public static boolean stopsNavigation(CoverEnd end) {
		return switch (end) {
			case DISABLED, NO_TARGET, TARGET_CLOSE, NO_CANDIDATE, STALLED, UNREACHABLE -> true;
			case LEFT_LEVEL, DIED, RETREATING, RECOVERING, SEARCHING, PATROLLING, BACKING_OFF, HESITATING, SHELTERING,
					KITING, GIVING_UP, VANILLA_BUSY -> false;
		};
	}
}
