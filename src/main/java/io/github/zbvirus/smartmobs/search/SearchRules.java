package io.github.zbvirus.smartmobs.search;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The pure search rules: when a search starts, which position the monster walks to, the
 * look-around cycle, the values at each pressure level and when a search ends. No
 * Minecraft class is involved; line of sight, target validity and arrival are fed as facts.
 */
public final class SearchRules {
	/** How many directions the look-around cycle uses before it repeats. */
	public static final int LOOK_CYCLE = 4;
	/** How far from the last-seen position the look-around cycle looks, in blocks. */
	public static final int LOOK_RADIUS = 2;
	/** Horizontal distance from the move target at which the mob is considered to have arrived. */
	public static final double ARRIVAL_DISTANCE = 1.5;

	private static final int[][] CARDINALS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
	private static final int[][] DIAGONALS = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
	private static final int[][] LOOK_DIRECTIONS = {{0, 1}, {1, 0}, {0, -1}, {-1, 0}};

	private SearchRules() {
	}

	/**
	 * Whether a monster that has lost its target starts a search: the mechanic is on, the
	 * type is not skipped, the mob is not retreating, backing off under strength in numbers
	 * or cautious (hesitating or backing off) under threat assessment, the mob has no
	 * target, its pressure level is at the first search step or higher, and the last-seen
	 * position is still fresh.
	 */
	public static boolean canStart(SearchTuning tuning, int level, String entityTypeId, boolean hasTarget,
			boolean lastSeenFresh, boolean retreating, boolean numbersBackoff, boolean threatCautious) {
		if (!tuning.enabled() || tuning.isSkipped(entityTypeId) || hasTarget || retreating || numbersBackoff
				|| threatCautious || !lastSeenFresh) {
			return false;
		}

		return level >= tuning.baseLevel();
	}

	/** A fresh search state at {@code now}, with the level's duration and the move target taken. */
	public static SearchState startState(SearchPoint lastSeen, SearchPoint moveTarget, UUID lostTargetId, int level,
			long now, SearchTuning tuning) {
		return new SearchState(now, now + tuning.durationTicksFor(level), level, lastSeen, moveTarget, lostTargetId);
	}

	/**
	 * The candidate standing points around the last-seen position, nearest first: the four
	 * cardinal directions and the diagonals one block away, then the same directions on a
	 * ring at {@code radius} blocks when the radius is greater than one. Points beyond the
	 * radius are never returned.
	 */
	public static List<SearchPoint> candidates(SearchPoint lastSeen, int radius) {
		if (radius < 1) {
			throw new IllegalArgumentException("The search radius must be at least 1: " + radius);
		}

		Set<SearchPoint> points = new LinkedHashSet<>();
		for (int[] direction : CARDINALS) {
			points.add(new SearchPoint(lastSeen.x() + direction[0], lastSeen.y(), lastSeen.z() + direction[1]));
		}
		for (int[] direction : DIAGONALS) {
			SearchPoint point = new SearchPoint(lastSeen.x() + direction[0], lastSeen.y(),
					lastSeen.z() + direction[1]);
			if (distanceSquared(point, lastSeen) <= (double) radius * radius) {
				points.add(point);
			}
		}

		if (radius > 1) {
			for (int[] direction : CARDINALS) {
				points.add(new SearchPoint(lastSeen.x() + direction[0] * radius, lastSeen.y(),
						lastSeen.z() + direction[1] * radius));
			}

			int diagonal = (int) Math.floor(radius / Math.sqrt(2.0));
			for (int[] direction : DIAGONALS) {
				if (diagonal > 0) {
					points.add(new SearchPoint(lastSeen.x() + direction[0] * diagonal, lastSeen.y(),
							lastSeen.z() + direction[1] * diagonal));
				}
			}
		}

		List<SearchPoint> sorted = new ArrayList<>(points);
		sorted.sort(Comparator.comparingDouble(point -> distanceSquared(point, lastSeen)));
		return List.copyOf(sorted);
	}

	/**
	 * The position a searching monster walks to. With {@code attackPosition} off, or when
	 * no candidate is usable, it is the last-seen position itself; otherwise it is the
	 * first candidate in {@link #candidates} order for which {@code usable} is true.
	 */
	public static SearchPoint chooseMoveTarget(SearchPoint lastSeen, int radius, boolean attackPosition,
			Predicate<SearchPoint> usable) {
		if (!attackPosition || usable == null) {
			return lastSeen;
		}

		for (SearchPoint candidate : candidates(lastSeen, radius)) {
			if (usable.test(candidate)) {
				return candidate;
			}
		}

		return lastSeen;
	}

	/**
	 * The point the mob looks at on one step of the repeating look-around cycle: north,
	 * east, south and west around the last-seen position, one block above it.
	 */
	public static SearchPoint lookTarget(SearchPoint lastSeen, int step) {
		int[] direction = LOOK_DIRECTIONS[Math.floorMod(step, LOOK_CYCLE)];
		return new SearchPoint(lastSeen.x() + direction[0] * LOOK_RADIUS, lastSeen.y() + 1,
				lastSeen.z() + direction[1] * LOOK_RADIUS);
	}

	/** Whether the mob has arrived within the arrival distance of its move target. */
	public static boolean arrived(double mobX, double mobY, double mobZ, SearchPoint moveTarget) {
		double dx = mobX - (moveTarget.x() + 0.5);
		double dz = mobZ - (moveTarget.z() + 0.5);
		return dx * dx + dz * dz <= ARRIVAL_DISTANCE * ARRIVAL_DISTANCE && Math.abs(mobY - moveTarget.y()) <= 2.0;
	}

	/** Whether a target is visible for the search: always when line of sight is not required. */
	public static boolean visible(SearchTuning tuning, boolean hasLineOfSight) {
		return !tuning.requiresLineOfSight() || hasLineOfSight;
	}

	/**
	 * Why an active search ends now, or null if it continues. The order gives priority to
	 * the mechanic being off, the mob leaving or dying, abandoning for a retreat, getting a
	 * target again, seeing the lost target again and finally the duration running out.
	 */
	public static SearchEnd endReason(SearchTuning tuning, SearchState state, long now, boolean mobAlive,
			boolean inLevel, boolean hasTarget, boolean retreating, boolean targetValid, boolean targetVisible) {
		if (!tuning.enabled()) {
			return SearchEnd.DISABLED;
		}
		if (!inLevel) {
			return SearchEnd.LEFT_LEVEL;
		}
		if (!mobAlive) {
			return SearchEnd.DIED;
		}
		if (retreating) {
			return SearchEnd.RETREATED;
		}
		if (hasTarget) {
			return SearchEnd.NEW_TARGET;
		}
		if (targetValid && targetVisible) {
			return SearchEnd.FOUND_TARGET;
		}
		if (now >= state.endTime()) {
			return SearchEnd.FINISHED_NOT_FOUND;
		}
		return null;
	}

	/** Whether ending for this reason must stop the mob's navigation. */
	public static boolean stopsNavigation(SearchEnd end) {
		return end != SearchEnd.RETREATED && end != SearchEnd.DIED && end != SearchEnd.LEFT_LEVEL;
	}

	private static double distanceSquared(SearchPoint a, SearchPoint b) {
		double dx = a.x() - b.x();
		double dy = a.y() - b.y();
		double dz = a.z() - b.z();
		return dx * dx + dy * dy + dz * dz;
	}
}
