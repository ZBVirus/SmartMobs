package dev.zbvirus.smartmobs.core.api;

import java.util.List;
import java.util.Objects;

/**
 * Immutable observation snapshot captured by the adapter for one decision.
 *
 * @param selfPosition position of the deciding entity
 * @param capturedAtTick game time when the snapshot was captured
 * @param threats threat observations in view, immutable bounded copy
 * @param visibleEntities currently visible entities, immutable bounded copy
 * @param healthFraction self health fraction in {@code [0, 1]}
 * @param exposedToSunBurn whether the entity is currently exposed to sun burn
 * @param currentTarget present only while the direct target has line of sight/visibility;
 *     nullable when no directly visible target exists
 * @param nearbyEntities immutable bounded list of nearby allies, young, prey, and other
 *     relevant observed mobs; runtime limits count
 * @param destinations immutable bounded list of precomputed destination candidates
 * @param projectiles immutable bounded list of incoming projectile threats on intersecting trajectories
 */
public record SenseSnapshot(
		Vec3 selfPosition,
		long capturedAtTick,
		List<ThreatFact> threats,
		List<EntityRef> visibleEntities,
		double healthFraction,
		boolean exposedToSunBurn,
		EntityObservation currentTarget,
		List<EntityObservation> nearbyEntities,
		List<DestinationCandidate> destinations,
		List<ProjectileThreat> projectiles) {
	public SenseSnapshot {
		Objects.requireNonNull(selfPosition, "selfPosition");
		if (capturedAtTick < 0) {
			throw new IllegalArgumentException("capturedAtTick must be non-negative");
		}
		threats = List.copyOf(Objects.requireNonNull(threats, "threats"));
		visibleEntities = List.copyOf(Objects.requireNonNull(visibleEntities, "visibleEntities"));
		if (!Double.isFinite(healthFraction) || healthFraction < 0.0 || healthFraction > 1.0) {
			throw new IllegalArgumentException("healthFraction must be in [0, 1]");
		}
		nearbyEntities = List.copyOf(Objects.requireNonNull(nearbyEntities, "nearbyEntities"));
		destinations = List.copyOf(Objects.requireNonNull(destinations, "destinations"));
		projectiles = List.copyOf(Objects.requireNonNull(projectiles, "projectiles"));
	}

	/** Convenience factory for an otherwise empty snapshot at full health with no observations. */
	public static SenseSnapshot empty(Vec3 selfPosition, long capturedAtTick) {
		return new SenseSnapshot(selfPosition, capturedAtTick, List.of(), List.of(), 1.0, false, null,
				List.of(), List.of(), List.of());
	}
}
