package io.github.zbvirus.smartmobs.leader;

import java.util.ArrayList;
import java.util.List;

/**
 * The pure leader command rules: the distance band decision, the seven candidate positions
 * around the player at the keep distance in the shared danger-aware angle order, and the
 * destination choice that holds when none is safe. No Minecraft class is involved;
 * positions and danger facts are passed in by the server code.
 */
public final class LeaderCommandRules {
	/** How many candidate positions are checked for one leader move. */
	public static final int CANDIDATE_COUNT = 7;
	private static final double[] ANGLE_OFFSETS = {0.0, 30.0, -30.0, 60.0, -60.0, 90.0, -90.0};

	private LeaderCommandRules() {
	}

	/** A horizontal position. */
	public record Point(double x, double z) {
	}

	/** What the leader should do with the player at this distance. */
	public enum BandMove {
		/** Closer than keepDistance: move away from the player. */
		RETREAT,
		/** Farther than keepDistance + followBand: move toward the player. */
		FOLLOW,
		/** Inside the band (both edges included): hold still and look at the player. */
		HOLD
	}

	/**
	 * The band decision: the leader retreats when strictly closer than {@code keepDistance},
	 * follows when strictly farther than {@code keepDistance + followBand}, and holds inside
	 * the band, both edges included.
	 */
	public static BandMove bandMove(double distance, double keepDistance, double followBand) {
		if (keepDistance <= 0.0) {
			throw new IllegalArgumentException("The keep distance must be positive: " + keepDistance);
		}
		if (followBand < 0.0) {
			throw new IllegalArgumentException("The follow band must not be negative: " + followBand);
		}
		if (distance < keepDistance) {
			return BandMove.RETREAT;
		}
		if (distance > keepDistance + followBand) {
			return BandMove.FOLLOW;
		}
		return BandMove.HOLD;
	}

	/**
	 * The seven candidate positions around the player at {@code keepDistance}, in the shared
	 * angle order: the straight point on the line from the player through the leader, then 30,
	 * 60 and 90 degrees to either side. The straight point lies on the ray away from the
	 * player through the leader when the leader is closer than the keep distance, and on the
	 * segment toward the player when it is farther, so both retreating and following move to
	 * the same keep distance from the player. When the leader and the player share a
	 * horizontal position the straight direction falls back to +X.
	 */
	public static List<Point> candidates(double leaderX, double leaderZ, double playerX, double playerZ,
			double keepDistance) {
		if (keepDistance <= 0.0) {
			throw new IllegalArgumentException("The keep distance must be positive: " + keepDistance);
		}
		double dx = leaderX - playerX;
		double dz = leaderZ - playerZ;
		double length = Math.sqrt(dx * dx + dz * dz);
		if (length < 1.0e-6) {
			dx = 1.0;
			dz = 0.0;
			length = 1.0;
		}
		double unitX = dx / length;
		double unitZ = dz / length;
		double baseAngle = Math.atan2(unitZ, unitX);
		List<Point> points = new ArrayList<>(CANDIDATE_COUNT);
		for (double offset : ANGLE_OFFSETS) {
			double angle = baseAngle + Math.toRadians(offset);
			points.add(new Point(playerX + Math.cos(angle) * keepDistance, playerZ + Math.sin(angle) * keepDistance));
		}
		points.set(0, new Point(playerX + unitX * keepDistance, playerZ + unitZ * keepDistance));
		return List.copyOf(points);
	}

	/**
	 * The chosen destination among the seven candidates. Dangerous candidates are skipped in
	 * angle order when safe pathing is on; when every candidate is dangerous there is no
	 * safe point and the leader holds (null). With safe pathing off, the straight point is
	 * always chosen.
	 */
	public static Point destination(double leaderX, double leaderZ, double playerX, double playerZ,
			double keepDistance, boolean safePathing, boolean[] dangerous) {
		List<Point> candidates = candidates(leaderX, leaderZ, playerX, playerZ, keepDistance);
		if (!safePathing || dangerous == null || dangerous.length == 0) {
			return candidates.get(0);
		}
		for (int i = 0; i < candidates.size(); i++) {
			if (i >= dangerous.length || !dangerous[i]) {
				return candidates.get(i);
			}
		}
		return null;
	}
}
