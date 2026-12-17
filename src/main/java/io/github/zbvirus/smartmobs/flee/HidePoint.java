package io.github.zbvirus.smartmobs.flee;

import java.util.ArrayList;
import java.util.List;

/**
 * The pure choice of where a fleeing animal or retreating monster runs to. Seven points
 * lie at the same distance from the threat as the straight-away escape point: straight
 * away, then 30, 60 and 90 degrees to either side, checked in that order. The first point
 * the threat cannot see wins; when none is hidden, the straight-away point is used. No
 * Minecraft class is involved: the server passes the visibility result for each angle in
 * as facts.
 */
public final class HidePoint {
	/** How many candidates are checked at most for one flee or retreat start. */
	public static final int CANDIDATE_COUNT = 7;

	private static final double[] ANGLE_OFFSETS = {0.0, 30.0, -30.0, 60.0, -60.0, 90.0, -90.0};

	private HidePoint() {
	}

	/** A horizontal point. */
	public record Point(double x, double z) {
	}

	/**
	 * The seven candidate escape points around the threat, in the order they are checked.
	 * They all lie at the distance from the threat of the straight-away point: {@code distance}
	 * blocks when the mob is closer than that, otherwise one block further from the threat
	 * than the mob is now. When the mob and the threat share a horizontal position the
	 * straight-away direction falls back to +X.
	 */
	public static List<Point> candidates(double mobX, double mobZ, double threatX, double threatZ, double distance) {
		double dx = mobX - threatX;
		double dz = mobZ - threatZ;
		double length = Math.sqrt(dx * dx + dz * dz);
		if (length < 1.0e-6) {
			dx = 1.0;
			dz = 0.0;
			length = 1.0;
		}

		double unitX = dx / length;
		double unitZ = dz / length;
		double straightX;
		double straightZ;
		if (length >= distance) {
			straightX = mobX + unitX;
			straightZ = mobZ + unitZ;
		} else {
			straightX = threatX + unitX * distance;
			straightZ = threatZ + unitZ * distance;
		}

		double radius = Math.hypot(straightX - threatX, straightZ - threatZ);
		double baseAngle = Math.atan2(unitZ, unitX);
		List<Point> points = new ArrayList<>(CANDIDATE_COUNT);
		for (double offset : ANGLE_OFFSETS) {
			double angle = baseAngle + Math.toRadians(offset);
			points.add(new Point(threatX + Math.cos(angle) * radius, threatZ + Math.sin(angle) * radius));
		}
		points.set(0, new Point(straightX, straightZ));

		return List.copyOf(points);
	}

	/**
	 * The escape point selected from the seven candidates. With {@code tryToHide} off, or
	 * when the threat can see every candidate, this is the straight-away point; otherwise
	 * it is the first candidate in {@link #candidates} order whose entry in {@code hidden}
	 * is true.
	 */
	public static Point choose(double mobX, double mobZ, double threatX, double threatZ, double distance,
			boolean tryToHide, boolean[] hidden) {
		List<Point> candidates = candidates(mobX, mobZ, threatX, threatZ, distance);
		if (!tryToHide) {
			return candidates.get(0);
		}

		for (int i = 0; i < candidates.size(); i++) {
			if (hidden != null && i < hidden.length && hidden[i]) {
				return candidates.get(i);
			}
		}

		return candidates.get(0);
	}
}
