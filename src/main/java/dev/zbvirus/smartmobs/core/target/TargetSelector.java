package dev.zbvirus.smartmobs.core.target;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;

/**
 * Pure target selection over memory, senses, profile, and rules. No world queries.
 * Implements grudge recency, 60-tick attack window, 20-tick switch grace, 20% score
 * margin, most-recent-direct-attacker precedence, and 45s last-known search.
 */
public final class TargetSelector {
	public static final int DEFAULT_ATTACK_RECENCY_TICKS = 60;
	public static final int DEFAULT_SWITCH_GRACE_TICKS = 20;
	public static final double DEFAULT_SWITCH_MARGIN = 0.20;
	public static final int DEFAULT_LAST_KNOWN_TTL_TICKS = 900;

	private final int attackRecencyTicks;
	private final int switchGraceTicks;
	private final double switchMargin;
	private final int lastKnownTtlTicks;

	public TargetSelector() {
		this(DEFAULT_ATTACK_RECENCY_TICKS, DEFAULT_SWITCH_GRACE_TICKS, DEFAULT_SWITCH_MARGIN,
				DEFAULT_LAST_KNOWN_TTL_TICKS);
	}

	public TargetSelector(int attackRecencyTicks, int switchGraceTicks, double switchMargin) {
		this(attackRecencyTicks, switchGraceTicks, switchMargin, DEFAULT_LAST_KNOWN_TTL_TICKS);
	}

	public TargetSelector(int attackRecencyTicks, int switchGraceTicks, double switchMargin, int lastKnownTtlTicks) {
		if (attackRecencyTicks < 0 || switchGraceTicks < 0 || lastKnownTtlTicks < 0) {
			throw new IllegalArgumentException("tick windows must be non-negative");
		}
		if (!Double.isFinite(switchMargin) || switchMargin < 0.0) {
			throw new IllegalArgumentException("switchMargin must be finite and non-negative");
		}
		this.attackRecencyTicks = attackRecencyTicks;
		this.switchGraceTicks = switchGraceTicks;
		this.switchMargin = switchMargin;
		this.lastKnownTtlTicks = lastKnownTtlTicks;
	}

	public Optional<TargetSelection> select(DecisionContext ctx, EntityRef currentTarget, long currentTargetSinceTick) {
		Objects.requireNonNull(ctx, "ctx");
		return select(ctx, currentTarget, currentTargetSinceTick, null);
	}

	public Optional<TargetSelection> select(DecisionContext ctx, EntityRef currentTarget, long currentTargetSinceTick,
			String levelKey) {
		Objects.requireNonNull(ctx, "ctx");
		if (currentTargetSinceTick < 0) {
			throw new IllegalArgumentException("currentTargetSinceTick must be non-negative");
		}
		return selectInternal(ctx.self(), ctx.profile(), ctx.senses(), ctx.memory(), ctx.rules(), ctx.gameTime(),
				legacyIncumbent(currentTarget, currentTargetSinceTick), levelKey, null);
	}

	public Optional<TargetSelection> select(DecisionContext ctx, TargetIncumbent incumbent, String levelKey) {
		return select(ctx, incumbent, levelKey, null);
	}

	/**
	 * Selects a target while skipping candidates the caller reports as not loaded in the
	 * active level. The incumbent grace path is preserved for an unloaded incumbent.
	 */
	public Optional<TargetSelection> select(DecisionContext ctx, TargetIncumbent incumbent, String levelKey,
			Predicate<UUID> candidateLoaded) {
		Objects.requireNonNull(ctx, "ctx");
		return selectInternal(ctx.self(), ctx.profile(), ctx.senses(), ctx.memory(), ctx.rules(), ctx.gameTime(),
				incumbent, levelKey, candidateLoaded);
	}

	public Optional<TargetSelection> select(DecisionContext ctx, TargetIncumbent incumbent) {
		return select(ctx, incumbent, null);
	}

	public Optional<TargetSelection> select(EntityRef self, ResolvedProfile selfProfile, SenseSnapshot senses,
			MemoryView memory, RuleSnapshot rules, long now, EntityRef currentTarget, long currentTargetSinceTick,
			String levelKey) {
		if (currentTargetSinceTick < 0) {
			throw new IllegalArgumentException("currentTargetSinceTick must be non-negative");
		}
		return selectInternal(self, selfProfile, senses, memory, rules, now,
				legacyIncumbent(currentTarget, currentTargetSinceTick), levelKey, null);
	}

	private static TargetIncumbent legacyIncumbent(EntityRef currentTarget, long currentTargetSinceTick) {
		if (currentTarget == null) {
			return null;
		}
		return new TargetIncumbent(currentTarget, currentTargetSinceTick, null, true, TargetSource.TARGET_SELECTOR);
	}

	private Optional<TargetSelection> selectInternal(EntityRef self, ResolvedProfile selfProfile,
			SenseSnapshot senses, MemoryView memory, RuleSnapshot rules, long now, TargetIncumbent incumbent,
			String levelKey, Predicate<UUID> candidateLoaded) {
		Objects.requireNonNull(self, "self");
		Objects.requireNonNull(selfProfile, "selfProfile");
		Objects.requireNonNull(senses, "senses");
		Objects.requireNonNull(memory, "memory");
		Objects.requireNonNull(rules, "rules");
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		if (incumbent != null && incumbent.sinceTick() < 0) {
			throw new IllegalArgumentException("sinceTick must be non-negative");
		}
		if (!selfProfile.alive() || selfProfile.has(MobCapability.BOSS)
				|| ProtectionPolicy.isUnknownFallback(selfProfile)) {
			return Optional.empty();
		}
		if (rules.peaceful() && selfProfile.base().category() == MobCategory.MONSTER) {
			return Optional.empty();
		}

		EntityRef requestedTarget = incumbent == null ? null : incumbent.target();
		long currentTargetSinceTick = incumbent == null ? 0 : incumbent.sinceTick();
		Map<UUID, Candidate> candidates = new HashMap<>();
		java.util.Set<UUID> deadTargets = new java.util.HashSet<>();
		java.util.Set<UUID> directTargets = new java.util.HashSet<>();
		EntityObservation currentObservation = senses.currentTarget();
		if (currentObservation != null && !currentObservation.profile().alive()) {
			deadTargets.add(currentObservation.entity().id());
		}
		for (int i = 0; i < senses.nearbyEntities().size(); i++) {
			EntityObservation obs = senses.nearbyEntities().get(i);
			if (!obs.profile().alive()) {
				deadTargets.add(obs.entity().id());
			}
		}

		// Direct attacker grudges (timestamped). Identify direct attackers first so their
		// observations are eligible for retaliation even outside natural target kinds.
		for (int i = 0; i < memory.attackerGrudges().size(); i++) {
			ThreatFact fact = memory.attackerGrudges().get(i);
			if (levelKey != null && !levelKey.equals(fact.levelKey())) {
				continue;
			}
			if (!isCandidateLoaded(candidateLoaded, fact.target())) {
				continue;
			}
			if (isEligibleRef(self, selfProfile, fact.target(), rules)) {
				directTargets.add(fact.target().id());
			}
		}
		for (int i = 0; i < senses.threats().size(); i++) {
			ThreatFact fact = senses.threats().get(i);
			if (levelKey != null && !levelKey.equals(fact.levelKey())) {
				continue;
			}
			if (!isCandidateLoaded(candidateLoaded, fact.target())) {
				continue;
			}
			if (isEligibleRef(self, selfProfile, fact.target(), rules)) {
				directTargets.add(fact.target().id());
			}
		}

		// Current target observation.
		if (currentObservation != null) {
			if (isCandidateLoaded(candidateLoaded, currentObservation.entity())
					&& currentObservation.profile().alive()
					&& isEligible(self, selfProfile, currentObservation, rules,
							directTargets.contains(currentObservation.entity().id()))) {
				Candidate candidate = candidate(candidates, currentObservation.entity());
				candidate.observation = currentObservation;
				candidate.position = currentObservation.position();
				candidate.confidence = 1.0;
			}
		}

		// Direct attacker grudges (timestamped).
		for (int i = 0; i < memory.attackerGrudges().size(); i++) {
			ThreatFact fact = memory.attackerGrudges().get(i);
			if (levelKey != null && !levelKey.equals(fact.levelKey())) {
				continue;
			}
			if (!isCandidateLoaded(candidateLoaded, fact.target())) {
				continue;
			}
			if (!isEligibleRef(self, selfProfile, fact.target(), rules)) {
				continue;
			}
			Candidate candidate = candidate(candidates, fact.target());
			candidate.directAttacker = true;
			mergeFact(candidate, fact, true);
		}

		// Sense threat facts (observation timestamps/scoring).
		for (int i = 0; i < senses.threats().size(); i++) {
			ThreatFact fact = senses.threats().get(i);
			if (levelKey != null && !levelKey.equals(fact.levelKey())) {
				continue;
			}
			if (!isCandidateLoaded(candidateLoaded, fact.target())) {
				continue;
			}
			if (!isEligibleRef(self, selfProfile, fact.target(), rules)) {
				continue;
			}
			Candidate candidate = candidate(candidates, fact.target());
			candidate.directAttacker = true;
			mergeFact(candidate, fact, true);
		}

		// Last-known search positions bounded by 45s default TTL.
		for (int i = 0; i < memory.lastKnownPositions().size(); i++) {
			ThreatFact fact = memory.lastKnownPositions().get(i);
			if (!isRememberedTargetValid(fact, levelKey, now, lastKnownTtlTicks)) {
				continue;
			}
			if (!isCandidateLoaded(candidateLoaded, fact.target())) {
				continue;
			}
			if (!isEligibleRef(self, selfProfile, fact.target(), rules)) {
				continue;
			}
			Candidate candidate = candidate(candidates, fact.target());
			mergeFact(candidate, fact, false);
		}

		// Nearby target observations.
		for (int i = 0; i < senses.nearbyEntities().size(); i++) {
			EntityObservation obs = senses.nearbyEntities().get(i);
			if (!isCandidateLoaded(candidateLoaded, obs.entity())) {
				continue;
			}
			boolean direct = directTargets.contains(obs.entity().id());
			if (!isEligible(self, selfProfile, obs, rules, direct)) {
				continue;
			}
			if (!direct && selfProfile.base().category() == MobCategory.MONSTER
					&& obs.profile().base().category() == MobCategory.MONSTER
					&& selfProfile.base().id().equals(obs.profile().base().id())) {
				continue;
			}
			Candidate candidate = candidate(candidates, obs.entity());
			candidate.observation = obs;
			Vec3 pos = obs.position();
			if (candidate.position == null) {
				candidate.position = pos;
			}
		}

		// Seed a loaded incumbent that is absent from current observation, nearby, threats,
		// and remembered facts so switch grace and score margin still apply instead of
		// treating it as invalid/lost.
		if (incumbent != null && incumbent.loaded() && incumbent.lastKnownPosition() != null
				&& isEligibleRef(self, selfProfile, incumbent.target(), rules)
				&& !deadTargets.contains(incumbent.target().id())) {
			Candidate currentCandidate = candidate(candidates, incumbent.target());
			if (currentCandidate.position == null || currentCandidate.observation == null) {
				currentCandidate.position = incumbent.lastKnownPosition();
			}
			if (currentCandidate.confidence < 0.5) {
				currentCandidate.confidence = 0.5;
			}
			if (currentCandidate.levelKey == null) {
				currentCandidate.levelKey = levelKey;
			}
		}

		// Filter candidates with no position and score them.
		List<Candidate> valid = new ArrayList<>(candidates.size());
		for (Candidate candidate : candidates.values()) {
			if (candidate.position == null || deadTargets.contains(candidate.target.id())) {
				continue;
			}
			if (candidate.observation != null && !candidate.observation.profile().alive()) {
				continue;
			}
			if (levelKey != null && candidate.levelKey != null && !levelKey.equals(candidate.levelKey)) {
				continue;
			}
			candidate.score = score(candidate, senses.selfPosition(), now);
			candidate.current = requestedTarget != null && requestedTarget.id().equals(candidate.target.id());
			valid.add(candidate);
		}

		Candidate current = null;
		if (requestedTarget != null) {
			for (int i = 0; i < valid.size(); i++) {
				if (valid.get(i).target.id().equals(requestedTarget.id())) {
					current = valid.get(i);
					break;
				}
			}
		}

		if (current == null && incumbent != null && !incumbent.loaded()
				&& incumbent.lastKnownPosition() != null
				&& isEligibleRef(self, selfProfile, incumbent.target(), rules)
				&& !deadTargets.contains(incumbent.target().id())) {
			Candidate rival = valid.isEmpty() ? null : chooseBest(valid);
			return Optional.of(new TargetSelection(requestedTarget, incumbent.lastKnownPosition(), 0.0, -1L,
					false, false, false, "keeping current target while temporarily unloaded",
					rival == null ? Optional.empty() : Optional.of(rival.target),
					rival == null ? 0.0 : rival.score, 0.0, incumbent.source()));
		}

		if (valid.isEmpty()) {
			return Optional.empty();
		}

		TargetSource source = incumbent == null ? TargetSource.TARGET_SELECTOR : incumbent.source();
		Candidate chosen;
		String reason;
		Optional<EntityRef> rival = Optional.empty();
		double rivalScore = 0.0;
		double requiredScore = 0.0;
		if (current == null) {
			chosen = chooseBest(valid);
			reason = requestedTarget == null ? "initial target selection" : "current target invalid";
			Candidate second = bestOther(valid, chosen);
			if (second != null) {
				rival = Optional.of(second.target);
				rivalScore = second.score;
			}
			source = TargetSource.TARGET_SELECTOR;
		} else {
			Candidate best = chooseBest(valid);
			double marginThreshold = current.score <= 0.0 ? 0.0 : current.score * (1.0 + switchMargin);
			if (best == current || best.target.id().equals(current.target.id())) {
				chosen = current;
				reason = "keeping current target";
				Candidate other = bestOther(valid, current);
				if (other != null) {
					rival = Optional.of(other.target);
					rivalScore = other.score;
				}
				requiredScore = marginThreshold;
			} else {
				boolean currentRecent = current.directAttacker && current.hasAttackTick
						&& now - current.lastAttackTick <= attackRecencyTicks;
				boolean bestRecent = best.directAttacker && best.hasAttackTick
						&& now - best.lastAttackTick <= attackRecencyTicks;
				boolean newerAttack = best.directAttacker && bestRecent
						&& (!current.hasAttackTick || best.lastAttackTick > current.lastAttackTick
								|| (best.lastAttackTick == current.lastAttackTick
										&& compareObserver(best, current) < 0));
				boolean graceElapsed = now - currentTargetSinceTick >= switchGraceTicks;
				boolean marginCleared = best.score >= current.score * (1.0 + switchMargin)
						|| (current.score <= 0.0 && best.score > 0.0);
				// A stale current target may be replaced by any higher-scoring eligible target
				// once grace + margin clear; a recent direct attacker keeps highest precedence.
				if (!currentRecent && graceElapsed && marginCleared) {
					chosen = best;
					reason = newerAttack ? "switched to more recent attacker after grace"
							: "switched to higher-scoring target after grace";
					rival = Optional.of(current.target);
					rivalScore = current.score;
					requiredScore = marginThreshold;
					source = TargetSource.TARGET_SELECTOR;
				} else {
					chosen = current;
					rival = Optional.of(best.target);
					rivalScore = best.score;
					requiredScore = marginThreshold;
					if (currentRecent) {
						reason = "current target attacked recently";
					} else if (!graceElapsed) {
						reason = "switch grace not elapsed";
					} else {
						reason = "score margin not cleared";
					}
				}
			}
		}

		boolean switched = requestedTarget != null && !requestedTarget.id().equals(chosen.target.id());
		boolean recent = chosen.directAttacker && chosen.hasAttackTick
				&& now - chosen.lastAttackTick <= attackRecencyTicks;
		long attackedTick = chosen.hasAttackTick ? chosen.lastAttackTick : -1L;
		return Optional.of(new TargetSelection(chosen.target, chosen.position, chosen.score, attackedTick,
				chosen.directAttacker, recent, switched, reason, rival, rivalScore, requiredScore, source));
	}

	private static boolean isCandidateLoaded(Predicate<UUID> candidateLoaded, EntityRef target) {
		return candidateLoaded == null || target == null || candidateLoaded.test(target.id());
	}

	private Candidate bestOther(List<Candidate> valid, Candidate excluded) {
		Candidate best = null;
		for (int i = 0; i < valid.size(); i++) {
			Candidate candidate = valid.get(i);
			if (candidate == excluded || candidate.target.id().equals(excluded.target.id())) {
				continue;
			}
			if (best == null || compareCandidates(candidate, best) < 0) {
				best = candidate;
			}
		}
		return best;
	}

	private Candidate chooseBest(List<Candidate> valid) {
		Candidate best = valid.get(0);
		for (int i = 1; i < valid.size(); i++) {
			Candidate candidate = valid.get(i);
			if (compareCandidates(candidate, best) < 0) {
				best = candidate;
			}
		}
		return best;
	}

	private int compareCandidates(Candidate a, Candidate b) {
		if (a.directAttacker != b.directAttacker) {
			return a.directAttacker ? -1 : 1;
		}
		if (a.directAttacker) {
			if (a.hasAttackTick != b.hasAttackTick) {
				return a.hasAttackTick ? -1 : 1;
			}
			if (a.hasAttackTick && a.lastAttackTick != b.lastAttackTick) {
				return a.lastAttackTick > b.lastAttackTick ? -1 : 1;
			}
			int observerCompare = compareObserver(a, b);
			if (observerCompare != 0) {
				return observerCompare;
			}
		}
		if (a.score != b.score) {
			return a.score > b.score ? -1 : 1;
		}
		int idCompare = a.target.id().compareTo(b.target.id());
		if (idCompare != 0) {
			return idCompare;
		}
		return a.target.kind().compareTo(b.target.kind());
	}

	private static int compareObserver(Candidate a, Candidate b) {
		if (a.observerId == null && b.observerId == null) {
			return 0;
		}
		if (a.observerId == null) {
			return 1;
		}
		if (b.observerId == null) {
			return -1;
		}
		return a.observerId.compareTo(b.observerId);
	}

	private void mergeFact(Candidate candidate, ThreatFact fact, boolean countsAsAttack) {
		ThreatFact existing = candidate.bestFact;
		if (existing == null || ThreatFact.PRECEDENCE.compare(fact, existing) < 0) {
			candidate.bestFact = fact;
			candidate.observerId = fact.observer().id();
			candidate.position = fact.lastKnownPosition();
			candidate.levelKey = fact.levelKey();
			candidate.confidence = Math.max(candidate.confidence, fact.confidence());
		}
		if (countsAsAttack && (!candidate.hasAttackTick || fact.observedAtTick() > candidate.lastAttackTick)) {
			candidate.hasAttackTick = true;
			candidate.lastAttackTick = fact.observedAtTick();
		}
	}

	private double score(Candidate candidate, Vec3 selfPosition, long now) {
		double distance = selfPosition.distance(candidate.position);
		double proximity = 1.0 / (1.0 + distance / 16.0);
		double score = 10.0 + candidate.confidence * 20.0 + proximity * 15.0;
		if (candidate.hasAttackTick) {
			score += 5.0;
			if (now - candidate.lastAttackTick <= attackRecencyTicks) {
				score += 10.0;
			}
		}
		return score;
	}

	private static Candidate candidate(Map<UUID, Candidate> map, EntityRef target) {
		return map.computeIfAbsent(target.id(), id -> new Candidate(target));
	}

	private static boolean isEligible(EntityRef self, ResolvedProfile selfProfile, EntityObservation obs,
			RuleSnapshot rules) {
		return isEligible(self, selfProfile, obs, rules, false);
	}

	private static boolean isEligible(EntityRef self, ResolvedProfile selfProfile, EntityObservation obs,
			RuleSnapshot rules, boolean directAttacker) {
		if (obs == null) {
			return false;
		}
		return ProtectionPolicy.canTarget(self, selfProfile, obs.entity(), obs.profile(), rules, directAttacker);
	}

	private static boolean isEligibleRef(EntityRef self, ResolvedProfile selfProfile, EntityRef target,
			RuleSnapshot rules) {
		if (ProtectionPolicy.isUnknownFallback(selfProfile)) {
			return false;
		}
		if (target == null || self.id().equals(target.id())) {
			return false;
		}
		if (target.kind() == dev.zbvirus.smartmobs.core.api.EntityKind.BOSS
				|| target.kind() == dev.zbvirus.smartmobs.core.api.EntityKind.PROJECTILE) {
			return false;
		}
		if (selfProfile.has(MobCapability.BOSS)) {
			return false;
		}
		if (ProtectionPolicy.isOwner(selfProfile, target)) {
			return false;
		}
		if (rules.peaceful() && selfProfile.base().category() == MobCategory.MONSTER) {
			return false;
		}
		return true;
	}

	/**
	 * Returns whether a remembered threat fact is still usable: same level (when known),
	 * not in the future, and within the last-known TTL.
	 */
	public static boolean isRememberedTargetValid(ThreatFact fact, String levelKey, long now, int ttlTicks) {
		Objects.requireNonNull(fact, "fact");
		if (now < 0 || ttlTicks < 0) {
			throw new IllegalArgumentException("ticks must be non-negative");
		}
		if (levelKey != null && !levelKey.equals(fact.levelKey())) {
			return false;
		}
		long age = now - fact.observedAtTick();
		return age >= 0 && age <= ttlTicks;
	}

	/** Returns the most recent attacker within the default 60-tick attack window. */
	public Optional<ThreatFact> recentAttacker(MemoryView memory, long now) {
		return recentAttacker(memory, now, attackRecencyTicks);
	}

	public Optional<ThreatFact> recentAttacker(MemoryView memory, long now, int windowTicks) {
		Objects.requireNonNull(memory, "memory");
		if (windowTicks < 0) {
			throw new IllegalArgumentException("windowTicks must be non-negative");
		}
		ThreatFact best = null;
		for (int i = 0; i < memory.attackerGrudges().size(); i++) {
			ThreatFact fact = memory.attackerGrudges().get(i);
			if (now >= fact.observedAtTick() && now - fact.observedAtTick() > windowTicks) {
				continue;
			}
			if (best == null || ThreatFact.PRECEDENCE.compare(fact, best) < 0) {
				best = fact;
			}
		}
		return Optional.ofNullable(best);
	}

	/** Returns the highest-precedence attacker grudge in the view. */
	public Optional<ThreatFact> mostRecentAttacker(MemoryView memory) {
		Objects.requireNonNull(memory, "memory");
		ThreatFact best = null;
		for (int i = 0; i < memory.attackerGrudges().size(); i++) {
			ThreatFact fact = memory.attackerGrudges().get(i);
			if (best == null || ThreatFact.PRECEDENCE.compare(fact, best) < 0) {
				best = fact;
			}
		}
		return Optional.ofNullable(best);
	}

	/** Returns the nearest eligible observation from the supplied list. */
	public Optional<EntityObservation> nearestCandidate(EntityRef self, ResolvedProfile selfProfile, Vec3 origin,
			List<EntityObservation> observations, RuleSnapshot rules) {
		Objects.requireNonNull(self, "self");
		Objects.requireNonNull(selfProfile, "selfProfile");
		Objects.requireNonNull(origin, "origin");
		Objects.requireNonNull(observations, "observations");
		Objects.requireNonNull(rules, "rules");
		EntityObservation best = null;
		double bestDistance = Double.POSITIVE_INFINITY;
		for (int i = 0; i < observations.size(); i++) {
			EntityObservation obs = observations.get(i);
			if (!isEligible(self, selfProfile, obs, rules)) {
				continue;
			}
			double distance = origin.distanceSquared(obs.position());
			if (distance < bestDistance || (distance == bestDistance && best != null
					&& obs.entity().id().compareTo(best.entity().id()) < 0)) {
				best = obs;
				bestDistance = distance;
			}
		}
		return Optional.ofNullable(best);
	}

	public int attackRecencyTicks() {
		return attackRecencyTicks;
	}

	public int switchGraceTicks() {
		return switchGraceTicks;
	}

	public double switchMargin() {
		return switchMargin;
	}

	private static final class Candidate {
		final EntityRef target;
		Vec3 position;
		double confidence = 0.5;
		double score;
		boolean directAttacker;
		boolean hasAttackTick;
		long lastAttackTick = -1L;
		String levelKey;
		UUID observerId;
		ThreatFact bestFact;
		EntityObservation observation;
		boolean current;

		Candidate(EntityRef target) {
			this.target = target;
		}
	}
}
