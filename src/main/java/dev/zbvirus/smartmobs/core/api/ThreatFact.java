package dev.zbvirus.smartmobs.core.api;

import java.util.Comparator;
import java.util.Objects;
import java.util.UUID;

/**
 * One observation of a threat or remembered entity position.
 *
 * @param target entity that was observed
 * @param lastKnownPosition observed position
 * @param observedAtTick game time of the observation
 * @param observer entity that made the observation
 * @param levelKey dimension/level key, for example {@code minecraft:overworld}
 * @param confidence observation confidence in {@code [0, 1]}
 */
public record ThreatFact(
		EntityRef target,
		Vec3 lastKnownPosition,
		long observedAtTick,
		EntityRef observer,
		String levelKey,
		double confidence) {
	/** Newest timestamp wins; ties go to the lower observer UUID. */
	public static final Comparator<ThreatFact> PRECEDENCE = Comparator
			.comparingLong(ThreatFact::observedAtTick)
			.reversed()
			.thenComparing(fact -> fact.observer().id());

	public ThreatFact {
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(lastKnownPosition, "lastKnownPosition");
		if (observedAtTick < 0) {
			throw new IllegalArgumentException("observedAtTick must be non-negative");
		}
		Objects.requireNonNull(observer, "observer");
		Objects.requireNonNull(levelKey, "levelKey");
		if (levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
		if (!Double.isFinite(confidence) || confidence < 0.0 || confidence > 1.0) {
			throw new IllegalArgumentException("confidence must be in [0, 1]");
		}
	}

	/** Returns the higher-precedence of two facts using {@link #PRECEDENCE}. */
	public static ThreatFact selectMostRecent(ThreatFact a, ThreatFact b) {
		Objects.requireNonNull(a, "a");
		Objects.requireNonNull(b, "b");
		return PRECEDENCE.compare(a, b) <= 0 ? a : b;
	}

	/** Lower observer UUID, matching the tie-break rule. */
	public static ThreatFact tieBreakByObserver(ThreatFact a, ThreatFact b) {
		UUID left = a.observer().id();
		UUID right = b.observer().id();
		return left.compareTo(right) <= 0 ? a : b;
	}
}
