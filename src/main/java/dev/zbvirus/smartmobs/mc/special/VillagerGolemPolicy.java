package dev.zbvirus.smartmobs.mc.special;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Vec3;

/** Pure helper for villager iron-golem refuge selection and protected-state gating. */
public final class VillagerGolemPolicy {
	public static final double DEFAULT_GOLEM_SEARCH_RADIUS = 24.0;

	private VillagerGolemPolicy() {
	}

	public record GolemCandidate(EntityRef ref, Vec3 position) {
		public GolemCandidate {
			Objects.requireNonNull(ref, "ref");
			Objects.requireNonNull(position, "position");
		}
	}

	/** Returns the nearest valid golem candidate within {@code maxDistance}, deterministic on ties. */
	public static Optional<GolemCandidate> nearestGolem(Vec3 selfPos, List<GolemCandidate> candidates,
			double maxDistance) {
		if (selfPos == null || candidates == null || candidates.isEmpty() || !(maxDistance > 0.0)) {
			return Optional.empty();
		}
		double maxSq = maxDistance * maxDistance;
		GolemCandidate best = null;
		double bestSq = Double.POSITIVE_INFINITY;
		for (GolemCandidate candidate : candidates) {
			if (candidate == null || candidate.ref().kind() != EntityKind.GOLEM) {
				continue;
			}
			double d = selfPos.distanceSquared(candidate.position());
			if (d > maxSq) {
				continue;
			}
			if (best == null || d < bestSq
					|| (d == bestSq && candidate.ref().id().compareTo(best.ref().id()) < 0)) {
				best = candidate;
				bestSq = d;
			}
		}
		return Optional.ofNullable(best);
	}

	/**
	 * Whether a villager may run to a golem refuge: only when threatened and not in a
	 * protected vanilla state (trading, sleeping, leashed, passenger, no-AI, in love, tamed).
	 */
	public static boolean canSeekRefuge(boolean threatened, boolean trading, boolean sleeping,
			boolean leashed, boolean passenger, boolean noAi, boolean inLove, boolean tamed) {
		if (!threatened) {
			return false;
		}
		if (trading || sleeping || leashed || passenger || noAi || inLove || tamed) {
			return false;
		}
		return true;
	}
}
