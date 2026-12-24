package dev.zbvirus.smartmobs.mc.special;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Pure gating and bounded obstacle-ray math for leader-commanded creeper demolition.
 * No blocks are ever modified here; execution uses only vanilla swell/explosion behavior.
 */
public final class CreeperDemolitionPolicy {
	public static final double DEFAULT_SEARCH_STEP = 0.5;
	public static final int DEFAULT_MAX_SAMPLES = 24;
	public static final double DEFAULT_MAX_SEARCH_DISTANCE = 12.0;
	public static final double PRIME_RANGE = 2.6;

	private CreeperDemolitionPolicy() {
	}

	/** All prerequisites for executing a DEMOLISH intent on a creeper. */
	public static boolean canExecute(ResolvedProfile profile, RuleSnapshot rules, boolean leaderGroup,
			boolean selfIsLeader, boolean hasTarget, boolean protectedState, boolean obstacleFound) {
		if (profile == null || rules == null) {
			return false;
		}
		if (!profile.alive() || profile.tamed() || profile.neutral() || profile.has(MobCapability.BOSS)) {
			return false;
		}
		if (!profile.has(MobCapability.CREEPER_DEMOLITION)) {
			return false;
		}
		if (!rules.mobGriefing()) {
			return false;
		}
		if (!leaderGroup || selfIsLeader) {
			return false;
		}
		if (!hasTarget || protectedState || !obstacleFound) {
			return false;
		}
		return true;
	}

	/**
	 * Walks a bounded ray from {@code from} toward {@code to} and returns the first sample
	 * whose predicate reports a solid obstacle. Deterministic and allocation-light.
	 */
	public static Optional<Vec3> firstSolid(Vec3 from, Vec3 to, double step, int maxSamples,
			double maxDistance, Predicate<Vec3> solid) {
		Objects.requireNonNull(solid, "solid");
		if (from == null || to == null || !(step > 0.0) || maxSamples <= 0 || !(maxDistance > 0.0)) {
			return Optional.empty();
		}
		double dx = to.x() - from.x();
		double dy = to.y() - from.y();
		double dz = to.z() - from.z();
		double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (distance < 1.0e-4) {
			return Optional.empty();
		}
		double limit = Math.min(distance, maxDistance);
		double ux = dx / distance;
		double uy = dy / distance;
		double uz = dz / distance;
		int count = Math.min(maxSamples, Math.max(1, (int) Math.ceil(limit / step)));
		for (int i = 1; i <= count; i++) {
			double d = i * step;
			if (d > limit + 1.0e-9) {
				break;
			}
			Vec3 point = new Vec3(from.x() + ux * d, from.y() + uy * d, from.z() + uz * d);
			if (solid.test(point)) {
				return Optional.of(point);
			}
		}
		return Optional.empty();
	}

	/** Whether the creeper is close enough to an obstacle for a vanilla explosion to clear it. */
	public static boolean withinPrimeRange(Vec3 creeperPos, Vec3 obstacle, double range) {
		if (creeperPos == null || obstacle == null || !(range > 0.0)) {
			return false;
		}
		return creeperPos.distanceSquared(obstacle) <= range * range;
	}
}
