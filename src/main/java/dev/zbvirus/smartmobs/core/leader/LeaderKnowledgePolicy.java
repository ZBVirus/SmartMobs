package dev.zbvirus.smartmobs.core.leader;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.KnowledgeBoard;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Pure leader knowledge policy around the frozen {@link KnowledgeBoard}.
 *
 * <p>Followers and leaders report sightings to a shared board; a leader may therefore know a
 * target without line of sight. Newest observation wins, ties go to the lower observer UUID,
 * last-known entries expire according to the configured memory TTL, and death or level
 * change invalidates an observation.
 */
public final class LeaderKnowledgePolicy {
	private static final Comparator<ThreatFact> FACT_ORDER = ThreatFact.PRECEDENCE
			.thenComparing(fact -> fact.target().id())
			.thenComparingInt(fact -> fact.target().kind().ordinal());

	private LeaderKnowledgePolicy() {
	}

	/**
	 * Merges a sighting into the shared board when it has higher precedence than the
	 * existing valid observation for the same target.
	 *
	 * @return true when the board was updated
	 */
	public static boolean reportSighting(
			KnowledgeBoard board,
			ThreatFact fact,
			long now,
			int staleAfterTicks) {
		Objects.requireNonNull(board, "board");
		Objects.requireNonNull(fact, "fact");
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		if (staleAfterTicks < 0) {
			throw new IllegalArgumentException("staleAfterTicks must be non-negative");
		}
		Optional<ThreatFact> existing = board.threatFor(fact.target(), now, staleAfterTicks);
		if (existing.isPresent()) {
			ThreatFact current = existing.get();
			if (!current.levelKey().equals(fact.levelKey())
					&& fact.observedAtTick() > current.observedAtTick()) {
				board.recordThreat(fact);
				return true;
			}
			if (ThreatFact.PRECEDENCE.compare(fact, current) >= 0) {
				return false;
			}
		}
		board.recordThreat(fact);
		return true;
	}

	/** Creates and reports a sighting fact from raw observer/target data. */
	public static boolean reportSighting(
			KnowledgeBoard board,
			EntityRef observer,
			EntityRef target,
			Vec3 position,
			long observedAtTick,
			String levelKey,
			double confidence,
			long now,
			int staleAfterTicks) {
		ThreatFact fact = new ThreatFact(target, position, observedAtTick, observer, levelKey, confidence);
		return reportSighting(board, fact, now, staleAfterTicks);
	}

	/** Reports a sighting using the configured last-known TTL. */
	public static boolean reportSighting(
			KnowledgeBoard board,
			ThreatFact fact,
			long now,
			SmartMobsConfig config) {
		Objects.requireNonNull(config, "config");
		return reportSighting(board, fact, now, config.memoryLastKnownTicks());
	}

	/**
	 * Returns the shared last-known fact for a target. A leader needs no line of sight; it
	 * only needs an entry on the board within the supplied TTL.
	 */
	public static Optional<ThreatFact> leaderKnownTarget(
			KnowledgeBoard board,
			EntityRef target,
			long now,
			int staleAfterTicks) {
		Objects.requireNonNull(board, "board");
		Objects.requireNonNull(target, "target");
		return board.threatFor(target, now, staleAfterTicks);
	}

	/** Returns the configured-TTL last-known fact for a target. */
	public static Optional<ThreatFact> leaderKnownTarget(
			KnowledgeBoard board,
			EntityRef target,
			long now,
			SmartMobsConfig config) {
		Objects.requireNonNull(config, "config");
		return leaderKnownTarget(board, target, now, config.memoryLastKnownTicks());
	}

	/** Returns whether a leader can know the target from shared knowledge within TTL. */
	public static boolean leaderKnowsTarget(
			KnowledgeBoard board,
			EntityRef target,
			long now,
			SmartMobsConfig config) {
		return leaderKnownTarget(board, target, now, config).isPresent();
	}

	/**
	 * Checks whether a remembered fact is still usable: same target, alive, same dimension
	 * (level key), and within TTL.
	 */
	public static boolean isUsable(
			ThreatFact fact,
			EntityRef expectedTarget,
			boolean targetAlive,
			String currentLevelKey,
			long now,
			int staleAfterTicks) {
		Objects.requireNonNull(fact, "fact");
		Objects.requireNonNull(expectedTarget, "expectedTarget");
		Objects.requireNonNull(currentLevelKey, "currentLevelKey");
		if (currentLevelKey.isBlank()) {
			throw new IllegalArgumentException("currentLevelKey must not be blank");
		}
		if (staleAfterTicks < 0) {
			throw new IllegalArgumentException("staleAfterTicks must be non-negative");
		}
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		if (!targetAlive) {
			return false;
		}
		if (!fact.target().equals(expectedTarget)) {
			return false;
		}
		if (!fact.levelKey().equals(currentLevelKey)) {
			return false;
		}
		long age = now - fact.observedAtTick();
		return age >= 0 && age <= staleAfterTicks;
	}

	/**
	 * Resolves a target from the board applying death, dimension-change, and TTL
	 * invalidation rules.
	 */
	public static Optional<ThreatFact> resolveKnownTarget(
			KnowledgeBoard board,
			EntityRef target,
			boolean targetAlive,
			String currentLevelKey,
			long now,
			int staleAfterTicks) {
		Optional<ThreatFact> fact = leaderKnownTarget(board, target, now, staleAfterTicks);
		if (fact.isEmpty()) {
			return Optional.empty();
		}
		if (!isUsable(fact.get(), target, targetAlive, currentLevelKey, now, staleAfterTicks)) {
			return Optional.empty();
		}
		return fact;
	}

	/** Resolves a target using configured last-known TTL. */
	public static Optional<ThreatFact> resolveKnownTarget(
			KnowledgeBoard board,
			EntityRef target,
			boolean targetAlive,
			String currentLevelKey,
			long now,
			SmartMobsConfig config) {
		Objects.requireNonNull(config, "config");
		return resolveKnownTarget(board, target, targetAlive, currentLevelKey, now, config.memoryLastKnownTicks());
	}

	/**
	 * Merges a batch of sightings deterministically. The board only accepts observations that
	 * win precedence, so batch order cannot change the final stored fact.
	 */
	public static int merge(
			KnowledgeBoard board,
			Collection<ThreatFact> facts,
			long now,
			int staleAfterTicks) {
		Objects.requireNonNull(board, "board");
		Objects.requireNonNull(facts, "facts");
		ArrayList<ThreatFact> ordered = new ArrayList<>();
		for (ThreatFact fact : facts) {
			if (fact == null) {
				throw new NullPointerException("facts must not contain null");
			}
			ordered.add(fact);
		}
		ordered.sort(FACT_ORDER.reversed());
		int updated = 0;
		for (ThreatFact fact : ordered) {
			if (reportSighting(board, fact, now, staleAfterTicks)) {
				updated++;
			}
		}
		return updated;
	}

	/** Returns the freshest fact among the supplied candidates using precedence rules. */
	public static Optional<ThreatFact> freshest(Collection<ThreatFact> facts) {
		Objects.requireNonNull(facts, "facts");
		ThreatFact best = null;
		for (ThreatFact fact : facts) {
			if (fact == null) {
				throw new NullPointerException("facts must not contain null");
			}
			if (best == null || ThreatFact.PRECEDENCE.compare(fact, best) < 0) {
				best = fact;
			}
		}
		return Optional.ofNullable(best);
	}

	/** Records a target death event on the shared board. */
	public static void reportTargetDeath(KnowledgeBoard board, Vec3 position, String levelKey, long gameTime) {
		Objects.requireNonNull(board, "board");
		board.recordDeath(position, levelKey, gameTime);
	}

	/** Clears all knowledge for a level key when dimension coordination ends/resets. */
	public static void invalidateLevel(KnowledgeBoard board, String levelKey) {
		Objects.requireNonNull(board, "board");
		Objects.requireNonNull(levelKey, "levelKey");
		board.clearLevel(levelKey);
	}
}
