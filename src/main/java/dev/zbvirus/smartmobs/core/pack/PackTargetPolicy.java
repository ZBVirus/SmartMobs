package dev.zbvirus.smartmobs.core.pack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Pure wild pack target policy.
 *
 * <p>Packs hunt vanilla prey or retaliate against a direct attacker. They never proactively
 * hunt players, never target tamed pets or babies, and never target bosses. Babies are
 * excluded from both prey and targeting (including observed direct attackers). Target
 * selection is deterministic: direct attackers first (newest grudge, ties lower observer
 * UUID), then the nearest eligible prey (ties lower UUID).
 */
public final class PackTargetPolicy {
	private static final Comparator<EntityRef> ENTITY_ORDER = Comparator
			.comparing((EntityRef ref) -> ref.id())
			.thenComparingInt(ref -> ref.kind().ordinal());

	private PackTargetPolicy() {
	}

	/** Returns whether a profile is vanilla prey eligible for a wild pack hunt. */
	public static boolean isVanillaPrey(ResolvedProfile profile) {
		if (profile == null) {
			return false;
		}
		if (!profile.alive() || profile.tamed() || profile.baby() || profile.neutral()) {
			return false;
		}
		if (profile.has(MobCapability.BOSS)) {
			return false;
		}
		if (profile.base().category() != MobCategory.ANIMAL) {
			return false;
		}
		return profile.has(MobCapability.SMALL_PREY);
	}

	/** Returns whether a target is legal for a pack member right now. */
	public static boolean canTarget(EntityRef target, ResolvedProfile targetProfile, boolean directAttacker) {
		if (target == null || targetProfile == null) {
			return false;
		}
		if (!targetProfile.alive() || targetProfile.tamed() || targetProfile.baby()) {
			return false;
		}
		if (target.kind() == EntityKind.TAMED_PET || targetProfile.has(MobCapability.BOSS)) {
			return false;
		}
		if (directAttacker) {
			return true;
		}
		if (target.kind() == EntityKind.PLAYER) {
			return false;
		}
		return isVanillaPrey(targetProfile);
	}

	/** Convenience overload using an observation profile. */
	public static boolean canTarget(EntityObservation observation, boolean directAttacker) {
		Objects.requireNonNull(observation, "observation");
		return canTarget(observation.entity(), observation.profile(), directAttacker);
	}

	/** Returns whether the target has a fresh direct-attacker grudge from the memory view. */
	public static boolean isDirectAttacker(
			EntityRef target,
			MemoryView memory,
			String levelKey,
			long now,
			int staleAfterTicks) {
		Objects.requireNonNull(target, "target");
		Optional<ThreatFact> fact = findDirectAttackerFor(target, memory, levelKey, now, staleAfterTicks);
		return fact.isPresent();
	}

	/**
	 * Finds the highest-precedence fresh attacker grudge in the same level key, ignoring
	 * tamed pets and bosses.
	 */
	public static Optional<ThreatFact> findDirectAttacker(
			MemoryView memory,
			String levelKey,
			long now,
			int staleAfterTicks) {
		Objects.requireNonNull(memory, "memory");
		validateLevelAndWindow(levelKey, now, staleAfterTicks);
		ThreatFact best = null;
		for (ThreatFact fact : memory.attackerGrudges()) {
			if (fact == null) {
				throw new NullPointerException("attackerGrudges must not contain null");
			}
			if (!isFreshAttackerFact(fact, levelKey, now, staleAfterTicks)) {
				continue;
			}
			if (best == null || ThreatFact.PRECEDENCE.compare(fact, best) < 0) {
				best = fact;
			}
		}
		return Optional.ofNullable(best);
	}

	/** Overload using configured grudge TTL. */
	public static Optional<ThreatFact> findDirectAttacker(
			MemoryView memory,
			String levelKey,
			long now,
			SmartMobsConfig config) {
		Objects.requireNonNull(config, "config");
		return findDirectAttacker(memory, levelKey, now, config.memoryAttackerGrudgeTicks());
	}

	/** Selects the best pack target: retaliation against a direct attacker, else nearest prey. */
	public static Optional<EntityRef> selectTarget(
			Vec3 selfPosition,
			SenseSnapshot senses,
			MemoryView memory,
			String levelKey,
			long now,
			int attackerGrudgeTtl) {
		Objects.requireNonNull(selfPosition, "selfPosition");
		Objects.requireNonNull(senses, "senses");
		Objects.requireNonNull(memory, "memory");
		validateLevelAndWindow(levelKey, now, attackerGrudgeTtl);

		List<ThreatFact> attackerFacts = new ArrayList<>();
		for (ThreatFact fact : memory.attackerGrudges()) {
			if (fact == null) {
				throw new NullPointerException("attackerGrudges must not contain null");
			}
			if (isFreshAttackerFact(fact, levelKey, now, attackerGrudgeTtl)) {
				attackerFacts.add(fact);
			}
		}
		attackerFacts.sort(ThreatFact.PRECEDENCE);
		for (ThreatFact attackerFact : attackerFacts) {
			EntityRef attacker = attackerFact.target();
			Optional<EntityObservation> observation = observationFor(senses, attacker);
			if (observation.isEmpty() || canTarget(observation.get(), true)) {
				return Optional.of(attacker);
			}
		}

		Optional<EntityObservation> prey = selectPreyObservation(selfPosition, senses);
		return prey.map(EntityObservation::entity);
	}

	/** Overload using configured grudge TTL. */
	public static Optional<EntityRef> selectTarget(
			Vec3 selfPosition,
			SenseSnapshot senses,
			MemoryView memory,
			String levelKey,
			long now,
			SmartMobsConfig config) {
		Objects.requireNonNull(config, "config");
		return selectTarget(selfPosition, senses, memory, levelKey, now, config.memoryAttackerGrudgeTicks());
	}

	/** Selects the nearest legal vanilla-prey observation, ties by lower UUID. */
	public static Optional<EntityObservation> selectPreyObservation(Vec3 selfPosition, SenseSnapshot senses) {
		Objects.requireNonNull(selfPosition, "selfPosition");
		Objects.requireNonNull(senses, "senses");
		List<EntityObservation> candidates = new ArrayList<>();
		for (EntityObservation observation : senses.nearbyEntities()) {
			if (observation == null) {
				throw new NullPointerException("nearbyEntities must not contain null");
			}
			candidates.add(observation);
		}
		if (senses.currentTarget() != null && !containsEntity(candidates, senses.currentTarget().entity())) {
			candidates.add(senses.currentTarget());
		}
		EntityObservation best = null;
		double bestDistanceSquared = Double.POSITIVE_INFINITY;
		for (EntityObservation candidate : candidates) {
			if (!canTarget(candidate.entity(), candidate.profile(), false)) {
				continue;
			}
			double distanceSquared = selfPosition.distanceSquared(candidate.position());
			if (best == null
					|| distanceSquared < bestDistanceSquared
					|| (distanceSquared == bestDistanceSquared
							&& ENTITY_ORDER.compare(candidate.entity(), best.entity()) < 0)) {
				best = candidate;
				bestDistanceSquared = distanceSquared;
			}
		}
		return Optional.ofNullable(best);
	}

	/** Returns the last-known fact position for an attacker target, if present. */
	public static Optional<Vec3> attackerLastKnownPosition(
			MemoryView memory,
			EntityRef target,
			String levelKey,
			long now,
			int staleAfterTicks) {
		Optional<ThreatFact> fact = findDirectAttackerFor(target, memory, levelKey, now, staleAfterTicks);
		return fact.map(ThreatFact::lastKnownPosition);
	}

	private static Optional<ThreatFact> findDirectAttackerFor(
			EntityRef target,
			MemoryView memory,
			String levelKey,
			long now,
			int staleAfterTicks) {
		Objects.requireNonNull(memory, "memory");
		validateLevelAndWindow(levelKey, now, staleAfterTicks);
		ThreatFact best = null;
		for (ThreatFact fact : memory.attackerGrudges()) {
			if (fact == null) {
				throw new NullPointerException("attackerGrudges must not contain null");
			}
			if (!fact.target().equals(target)) {
				continue;
			}
			if (!isFreshAttackerFact(fact, levelKey, now, staleAfterTicks)) {
				continue;
			}
			if (best == null || ThreatFact.PRECEDENCE.compare(fact, best) < 0) {
				best = fact;
			}
		}
		return Optional.ofNullable(best);
	}

	private static boolean isFreshAttackerFact(
			ThreatFact fact,
			String levelKey,
			long now,
			int staleAfterTicks) {
		if (!fact.levelKey().equals(levelKey)) {
			return false;
		}
		if (fact.target().kind() == EntityKind.TAMED_PET || fact.target().kind() == EntityKind.BOSS) {
			return false;
		}
		long age = now - fact.observedAtTick();
		return age >= 0 && age <= staleAfterTicks;
	}

	private static Optional<EntityObservation> observationFor(SenseSnapshot senses, EntityRef target) {
		if (senses.currentTarget() != null && senses.currentTarget().entity().equals(target)) {
			return Optional.of(senses.currentTarget());
		}
		for (EntityObservation observation : senses.nearbyEntities()) {
			if (observation.entity().equals(target)) {
				return Optional.of(observation);
			}
		}
		return Optional.empty();
	}

	private static boolean containsEntity(List<EntityObservation> observations, EntityRef entity) {
		for (EntityObservation observation : observations) {
			if (observation.entity().equals(entity)) {
				return true;
			}
		}
		return false;
	}

	private static void validateLevelAndWindow(String levelKey, long now, int staleAfterTicks) {
		Objects.requireNonNull(levelKey, "levelKey");
		if (levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		if (staleAfterTicks < 0) {
			throw new IllegalArgumentException("staleAfterTicks must be non-negative");
		}
	}
}
