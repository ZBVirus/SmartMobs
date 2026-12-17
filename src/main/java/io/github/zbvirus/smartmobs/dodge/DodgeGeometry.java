package io.github.zbvirus.smartmobs.dodge;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The pure straight-line prediction geometry for dodging projectiles: where a projectile's
 * current velocity takes it over the lookahead, and whether that path comes near a monster
 * and is heading toward it. No Minecraft class is involved; positions, velocities, tick
 * counts and bounding boxes are plain numbers.
 */
public final class DodgeGeometry {
	private static final double EPSILON = 1.0e-6;

	private DodgeGeometry() {
	}

	/** A point or velocity in three dimensions. */
	public record Vec3(double x, double y, double z) {
	}

	/** An axis-aligned bounding box, such as a mob's bounding box. */
	public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
		public Box {
			if (minX > maxX || minY > maxY || minZ > maxZ) {
				throw new IllegalArgumentException("The box minimums must not exceed the maximums: " + this);
			}
		}
	}

	/**
	 * The closest the predicted path comes to a box and where along the path it happens
	 * (0 at the start, 1 at the end).
	 */
	public record Approach(double distance, double parameter) {
	}

	/** The point the projectile reaches after {@code lookaheadTicks} ticks at its current velocity. */
	public static Vec3 endpoint(Vec3 origin, Vec3 velocity, int lookaheadTicks) {
		if (lookaheadTicks < 1) {
			throw new IllegalArgumentException("The lookahead must be at least one tick: " + lookaheadTicks);
		}
		return new Vec3(origin.x() + velocity.x() * lookaheadTicks, origin.y() + velocity.y() * lookaheadTicks,
				origin.z() + velocity.z() * lookaheadTicks);
	}

	/**
	 * The closest approach of the straight path from {@code origin} along {@code velocity}
	 * for {@code lookaheadTicks} to {@code box}. The path is a finite segment, so a closest
	 * approach at parameter 0 means the projectile is already at its nearest point and moving
	 * no closer, for example when it has passed the monster or is flying away.
	 */
	public static Approach closestApproach(Vec3 origin, Vec3 velocity, int lookaheadTicks, Box box) {
		if (lookaheadTicks < 1) {
			throw new IllegalArgumentException("The lookahead must be at least one tick: " + lookaheadTicks);
		}
		double dx = velocity.x() * lookaheadTicks;
		double dy = velocity.y() * lookaheadTicks;
		double dz = velocity.z() * lookaheadTicks;

		List<Double> breaks = new ArrayList<>(8);
		breaks.add(0.0);
		breaks.add(1.0);
		addBreaks(breaks, origin.x(), dx, box.minX(), box.maxX());
		addBreaks(breaks, origin.y(), dy, box.minY(), box.maxY());
		addBreaks(breaks, origin.z(), dz, box.minZ(), box.maxZ());
		Collections.sort(breaks);

		double bestDistanceSq = distanceSq(origin.x(), origin.y(), origin.z(), box);
		double bestParameter = 0.0;
		for (double parameter : breaks) {
			double distanceSq = distanceSq(origin.x() + dx * parameter, origin.y() + dy * parameter,
					origin.z() + dz * parameter, box);
			if (distanceSq < bestDistanceSq - 1.0e-12
					|| (Math.abs(distanceSq - bestDistanceSq) <= 1.0e-12 && parameter > bestParameter)) {
				bestDistanceSq = distanceSq;
				bestParameter = parameter;
			}
		}
		for (int i = 0; i + 1 < breaks.size(); i++) {
			double a = breaks.get(i);
			double b = breaks.get(i + 1);
			if (b - a < 1.0e-12) {
				continue;
			}
			double middle = (a + b) / 2.0;
			double[] x = squareTerms(origin.x(), dx, box.minX(), box.maxX(), middle);
			double[] y = squareTerms(origin.y(), dy, box.minY(), box.maxY(), middle);
			double[] z = squareTerms(origin.z(), dz, box.minZ(), box.maxZ(), middle);
			double quadraticA = x[0] + y[0] + z[0];
			double quadraticB = 2.0 * (x[1] + y[1] + z[1]);
			double candidate = quadraticA > 1.0e-18 ? -quadraticB / (2.0 * quadraticA) : middle;
			if (candidate < a) {
				candidate = a;
			} else if (candidate > b) {
				candidate = b;
			}
			double distanceSq = distanceSq(origin.x() + dx * candidate, origin.y() + dy * candidate,
					origin.z() + dz * candidate, box);
			if (distanceSq < bestDistanceSq - 1.0e-12
					|| (Math.abs(distanceSq - bestDistanceSq) <= 1.0e-12 && candidate > bestParameter)) {
				bestDistanceSq = distanceSq;
				bestParameter = candidate;
			}
		}
		return new Approach(Math.sqrt(Math.max(0.0, bestDistanceSq)), bestParameter);
	}

	/** Distance from the predicted path segment to the box, in blocks. */
	public static double pathDistance(Vec3 origin, Vec3 velocity, int lookaheadTicks, Box box) {
		return closestApproach(origin, velocity, lookaheadTicks, box).distance();
	}

	/**
	 * Whether a projectile at {@code origin} with {@code velocity} is heading at the box:
	 * its straight predicted path comes within {@code radius} of the box and its velocity
	 * points toward that nearest point (not away from it). A stationary projectile is never
	 * heading at anything.
	 */
	public static boolean isHeadingAt(Vec3 origin, Vec3 velocity, int lookaheadTicks, Box box, double radius) {
		if (radius < 0.0) {
			throw new IllegalArgumentException("The dodge radius must not be negative: " + radius);
		}
		if (velocity.x() * velocity.x() + velocity.y() * velocity.y() + velocity.z() * velocity.z() < 1.0e-12) {
			return false;
		}
		Approach approach = closestApproach(origin, velocity, lookaheadTicks, box);
		return approach.parameter() > EPSILON && approach.distance() <= radius;
	}

	private static void addBreaks(List<Double> breaks, double origin, double delta, double min, double max) {
		if (Math.abs(delta) < 1.0e-12) {
			return;
		}
		addBreak(breaks, (min - origin) / delta);
		addBreak(breaks, (max - origin) / delta);
	}

	private static void addBreak(List<Double> breaks, double value) {
		if (value > 0.0 && value < 1.0) {
			breaks.add(value);
		}
	}

	/**
	 * The quadratic coefficients of the squared distance contribution of one coordinate over
	 * an interval where the coordinate is outside the box interval, in {@code s}. Returns
	 * {@code {a, b}} for {@code a * s^2 + b * s} plus a constant; returns zeros when the
	 * coordinate at {@code middle} is inside the box interval.
	 */
	private static double[] squareTerms(double origin, double delta, double min, double max, double middle) {
		double value = origin + delta * middle;
		double constant;
		double slope;
		if (value > max) {
			constant = origin - max;
			slope = delta;
		} else if (value < min) {
			constant = min - origin;
			slope = -delta;
		} else {
			return new double[] {0.0, 0.0};
		}
		return new double[] {slope * slope, constant * slope};
	}

	private static double distanceSq(double x, double y, double z, Box box) {
		double ex = x < box.minX() ? box.minX() - x : x > box.maxX() ? x - box.maxX() : 0.0;
		double ey = y < box.minY() ? box.minY() - y : y > box.maxY() ? y - box.maxY() : 0.0;
		double ez = z < box.minZ() ? box.minZ() - z : z > box.maxZ() ? z - box.maxZ() : 0.0;
		return ex * ex + ey * ey + ez * ez;
	}
}
