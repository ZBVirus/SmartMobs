package dev.zbvirus.smartmobs.mc.projectile;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.ProjectileThreat;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Pure deterministic projectile trajectory math and threat filtering.
 *
 * <p>Motion is modeled as a straight per-tick displacement {@code p + t * v} (matching
 * Minecraft's per-tick delta movement) and intersected with a target sphere using the
 * quadratic formula. No Minecraft types are used so this can be unit tested directly.
 */
public final class ProjectileThreatGeometry {
	public static final int DEFAULT_MAX_TICKS = 40;
	public static final double MIN_SPEED_SQR = 1.0e-6;

	private ProjectileThreatGeometry() {
	}

	/** Bounded expected impact derived from a trajectory/sphere intersection. */
	public record Impact(Vec3 point, int ticksToImpact) {
		public Impact {
			Objects.requireNonNull(point, "point");
			if (ticksToImpact < 0) {
				throw new IllegalArgumentException("ticksToImpact must be non-negative");
			}
		}
	}

	/** Candidate projectile observation prior to filtering and geometry. */
	public record Candidate(
			UUID projectileId,
			EntityRef projectile,
			UUID ownerId,
			EntityRef owner,
			Vec3 position,
			Vec3 velocity) {
		public Candidate {
			Objects.requireNonNull(projectileId, "projectileId");
			Objects.requireNonNull(projectile, "projectile");
			Objects.requireNonNull(position, "position");
			Objects.requireNonNull(velocity, "velocity");
		}
	}

	/**
	 * Finds the earliest intersection of a linear trajectory with a target sphere within
	 * {@code maxTicks}. Returns empty for stationary/parallel trajectories, trajectories
	 * moving away (behind), misses, and impacts beyond the horizon.
	 */
	public static Optional<Impact> intersect(Vec3 position, Vec3 velocity, Vec3 center, double radius,
			int maxTicks) {
		if (position == null || velocity == null || center == null) {
			return Optional.empty();
		}
		if (!(radius > 0.0) || maxTicks < 0) {
			return Optional.empty();
		}
		double vx = velocity.x();
		double vy = velocity.y();
		double vz = velocity.z();
		double a = vx * vx + vy * vy + vz * vz;
		if (a < MIN_SPEED_SQR) {
			return Optional.empty();
		}
		double fx = position.x() - center.x();
		double fy = position.y() - center.y();
		double fz = position.z() - center.z();
		double c = fx * fx + fy * fy + fz * fz - radius * radius;
		double b = 2.0 * (fx * vx + fy * vy + fz * vz);
		double discriminant = b * b - 4.0 * a * c;
		if (discriminant < 0.0) {
			return Optional.empty();
		}
		double sqrt = Math.sqrt(discriminant);
		double t1 = (-b - sqrt) / (2.0 * a);
		double t2 = (-b + sqrt) / (2.0 * a);
		double t;
		if (c <= 0.0) {
			t = 0.0;
		} else if (t1 >= 0.0) {
			t = t1;
		} else if (t2 >= 0.0) {
			// Moving away from a sphere that was already passed; treat as not incoming.
			return Optional.empty();
		} else {
			return Optional.empty();
		}
		if (t > maxTicks + 1.0e-9) {
			return Optional.empty();
		}
		double clamped = Math.max(0.0, t);
		Vec3 point = new Vec3(position.x() + velocity.x() * clamped,
				position.y() + velocity.y() * clamped,
				position.z() + velocity.z() * clamped);
		int ticks = (int) Math.ceil(clamped - 1.0e-9);
		if (ticks < 0) {
			ticks = 0;
		}
		return Optional.of(new Impact(point, ticks));
	}

	/** Convenience boolean form of {@link #intersect} for urgent-impact checks. */
	public static boolean intersectsWithin(Vec3 position, Vec3 velocity, Vec3 center, double radius,
			int maxTicks) {
		return intersect(position, velocity, center, radius, maxTicks).isPresent();
	}

	/**
	 * Filters projectile candidates to those owned by an allowed target/attacker (never self)
	 * and on an intersecting trajectory, sorted by soonest impact and bounded.
	 */
	public static List<ProjectileThreat> selectThreats(List<Candidate> candidates, UUID selfId,
			Set<UUID> allowedOwners, Vec3 targetCenter, double targetRadius, int maxTicks, int maxThreats) {
		if (candidates == null || candidates.isEmpty() || selfId == null || allowedOwners == null
				|| allowedOwners.isEmpty() || targetCenter == null || maxThreats <= 0) {
			return List.of();
		}
		List<ProjectileThreat> threats = new ArrayList<>();
		for (Candidate candidate : candidates) {
			if (candidate == null || candidate.ownerId() == null || candidate.owner() == null) {
				continue;
			}
			if (candidate.ownerId().equals(selfId) || !allowedOwners.contains(candidate.ownerId())) {
				continue;
			}
			Optional<Impact> impact = intersect(candidate.position(), candidate.velocity(), targetCenter,
					targetRadius, maxTicks);
			if (impact.isEmpty()) {
				continue;
			}
			threats.add(new ProjectileThreat(candidate.projectile(), candidate.owner(), candidate.position(),
					candidate.velocity(), impact.get().point(), impact.get().ticksToImpact()));
		}
		threats.sort(Comparator
				.comparingInt(ProjectileThreat::ticksToImpact)
				.thenComparing(threat -> threat.projectile().id()));
		if (threats.size() > maxThreats) {
			return List.copyOf(new ArrayList<>(threats.subList(0, maxThreats)));
		}
		return List.copyOf(threats);
	}
}
