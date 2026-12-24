package dev.zbvirus.smartmobs.runtime;

/**
 * Pure destination quality formulas. Every method returns a finite value in {@code [0, 1]}.
 * Safety is a caller-supplied value in {@code [0, 1]} where 1 is completely safe.
 */
public final class DestinationScoring {
	private DestinationScoring() {
	}

	public static double clamp01(double value) {
		if (!Double.isFinite(value)) {
			return 0.0;
		}
		if (value <= 0.0) {
			return 0.0;
		}
		if (value >= 1.0) {
			return 1.0;
		}
		return value;
	}

	public static double normalize(double value, double scale) {
		if (!Double.isFinite(value) || !Double.isFinite(scale) || scale <= 0.0) {
			return 0.0;
		}
		return clamp01(value / scale);
	}

	public static double escapeQuality(double threatDistanceGain, double safety) {
		return clamp01(0.75 * normalize(threatDistanceGain, 12.0) + 0.25 * clamp01(safety));
	}

	public static double safePointQuality(double safety, double distanceFromThreat) {
		return clamp01(0.55 + 0.25 * clamp01(safety) + 0.20 * normalize(distanceFromThreat, 16.0));
	}

	public static double hideQuality(boolean occluded, double distanceFromThreat, double safety) {
		double base = occluded ? 0.55 : 0.15;
		return clamp01(base + 0.25 * normalize(distanceFromThreat, 16.0) + 0.20 * clamp01(safety));
	}

	public static double shadeQuality(boolean shaded, double safety) {
		if (!shaded) {
			return 0.0;
		}
		return clamp01(0.65 + 0.35 * clamp01(safety));
	}

	public static double coverQuality(boolean occluded, double distanceToTarget, double safety) {
		if (!occluded) {
			return 0.0;
		}
		double closeness = 1.0 - normalize(distanceToTarget, 24.0);
		return clamp01(0.50 + 0.25 * clamp01(safety) + 0.25 * closeness);
	}

	public static double flankQuality(boolean sideOrBehind, double distanceToTarget, double safety) {
		if (!sideOrBehind) {
			return 0.0;
		}
		double closeness = 1.0 - normalize(distanceToTarget, 24.0);
		return clamp01(0.55 + 0.25 * clamp01(safety) + 0.20 * closeness);
	}

	public static double kiteQuality(boolean hasLineOfSight, double distanceToTarget,
			double preferredDistance, double safety) {
		if (!hasLineOfSight) {
			return 0.0;
		}
		double delta = Math.abs(distanceToTarget - preferredDistance);
		double distanceScore = 1.0 - normalize(delta, Math.max(1.0, preferredDistance));
		return clamp01(0.55 + 0.25 * clamp01(safety) + 0.20 * distanceScore);
	}

	/**
	 * Kite quality when the threat is only known from shared/last-known memory without line
	 * of sight. Uses distance to the known threat position without requiring visibility.
	 */
	public static double kiteKnownQuality(double distanceToTarget, double preferredDistance, double safety) {
		double delta = Math.abs(distanceToTarget - preferredDistance);
		double distanceScore = 1.0 - normalize(delta, Math.max(1.0, preferredDistance));
		return clamp01(0.45 + 0.25 * clamp01(safety) + 0.20 * distanceScore);
	}

	public static double rallyQuality(double distanceToLeader, double safety) {
		double closeness = 1.0 - normalize(distanceToLeader, 24.0);
		return clamp01(0.45 + 0.35 * closeness + 0.20 * clamp01(safety));
	}

	public static double golemQuality(double distanceToGolem, double safety) {
		double closeness = 1.0 - normalize(distanceToGolem, 24.0);
		return clamp01(0.50 + 0.30 * closeness + 0.20 * clamp01(safety));
	}
}
