package dev.zbvirus.smartmobs.core.behavior.individual;

import java.util.List;

import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DeathSiteMemory;
import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.core.target.TargetSelection;

final class IndividualSupport {
	static final double DEATH_SITE_AVOID_RADIUS = 16.0;
	static final double MAX_DEATH_PENALTY = 0.75;

	private IndividualSupport() {
	}

	static boolean aliveAndNotBoss(DecisionContext ctx) {
		if (ctx == null || ctx.profile() == null || ctx.senses() == null || ctx.memory() == null
				|| ctx.rules() == null) {
			return false;
		}
		return ctx.profile().alive() && !ctx.profile().has(MobCapability.BOSS);
	}

	static double lowHealthFactor(double healthFraction) {
		double factor = (0.5 - healthFraction) / 0.5;
		if (factor < 0.0) {
			return 0.0;
		}
		if (factor > 1.0) {
			return 1.0;
		}
		return factor;
	}

	static double deathSitePenalty(DecisionContext ctx, Vec3 position) {
		if (ctx.profile().tamed()) {
			return 0.0;
		}
		List<DeathSiteMemory> sites = ctx.memory().deathSites();
		double penalty = 0.0;
		for (int i = 0; i < sites.size(); i++) {
			DeathSiteMemory site = sites.get(i);
			double distance = site.position().distance(position);
			if (distance < DEATH_SITE_AVOID_RADIUS) {
				penalty += 0.30 * (1.0 - distance / DEATH_SITE_AVOID_RADIUS);
			}
		}
		return Math.min(MAX_DEATH_PENALTY, penalty);
	}

	static double effectiveQuality(DecisionContext ctx, DestinationCandidate candidate) {
		double quality = candidate.quality() - deathSitePenalty(ctx, candidate.position());
		if (quality < 0.0) {
			return 0.0;
		}
		if (quality > 1.0) {
			return 1.0;
		}
		return quality;
	}

	static DestinationCandidate bestDestination(DecisionContext ctx, DestinationKind... kinds) {
		List<DestinationCandidate> destinations = ctx.senses().destinations();
		DestinationCandidate best = null;
		double bestQuality = -1.0;
		for (int i = 0; i < destinations.size(); i++) {
			DestinationCandidate candidate = destinations.get(i);
			if (!matches(candidate.kind(), kinds)) {
				continue;
			}
			double quality = effectiveQuality(ctx, candidate);
			if (quality > bestQuality) {
				bestQuality = quality;
				best = candidate;
			}
		}
		return best;
	}

	static DestinationCandidate nearestDestination(DecisionContext ctx, DestinationKind kind) {
		List<DestinationCandidate> destinations = ctx.senses().destinations();
		DestinationCandidate best = null;
		double bestDistance = Double.POSITIVE_INFINITY;
		double bestQuality = -1.0;
		Vec3 origin = ctx.senses().selfPosition();
		for (int i = 0; i < destinations.size(); i++) {
			DestinationCandidate candidate = destinations.get(i);
			if (candidate.kind() != kind) {
				continue;
			}
			double distance = origin.distanceSquared(candidate.position());
			double quality = effectiveQuality(ctx, candidate);
			if (distance < bestDistance || (distance == bestDistance && quality > bestQuality)) {
				bestDistance = distance;
				bestQuality = quality;
				best = candidate;
			}
		}
		return best;
	}

	private static boolean matches(DestinationKind kind, DestinationKind[] kinds) {
		for (int i = 0; i < kinds.length; i++) {
			if (kind == kinds[i]) {
				return true;
			}
		}
		return false;
	}

	static ThreatInfo threatInfo(DecisionContext ctx, boolean forAnimal) {
		return threatInfo(ctx, forAnimal, true);
	}

	/** Threat lookup restricted to grudges, threat facts, and the current target (no nearby scan). */
	static ThreatInfo threatInfoDirect(DecisionContext ctx, boolean forAnimal) {
		return threatInfo(ctx, forAnimal, false);
	}

	private static ThreatInfo threatInfo(DecisionContext ctx, boolean forAnimal, boolean includeNearby) {
		ThreatInfo bestGrudge = null;
		List<ThreatFact> grudges = ctx.memory().attackerGrudges();
		ThreatFact bestFact = null;
		for (int i = 0; i < grudges.size(); i++) {
			ThreatFact fact = grudges.get(i);
			if (bestFact == null || ThreatFact.PRECEDENCE.compare(fact, bestFact) < 0) {
				bestFact = fact;
			}
		}
		if (bestFact != null && !ProtectionPolicy.isOwner(ctx.profile(), bestFact.target())) {
			bestGrudge = new ThreatInfo(bestFact.lastKnownPosition(), bestFact.target());
		}

		ThreatFact bestThreat = null;
		List<ThreatFact> threats = ctx.senses().threats();
		for (int i = 0; i < threats.size(); i++) {
			ThreatFact fact = threats.get(i);
			if (isExcludedOwner(ctx, fact.target())) {
				continue;
			}
			if (bestThreat == null || ThreatFact.PRECEDENCE.compare(fact, bestThreat) < 0) {
				bestThreat = fact;
			}
		}
		if (bestThreat != null) {
			return new ThreatInfo(bestThreat.lastKnownPosition(), bestThreat.target());
		}
		if (bestGrudge != null) {
			return bestGrudge;
		}

		EntityObservation current = ctx.senses().currentTarget();
		if (current != null && current.profile().alive() && isExcludedOwner(ctx, current.entity()) == false
				&& (isDangerous(ctx, current, forAnimal)
						|| (forAnimal && current.entity().kind() == EntityKind.PLAYER))) {
			return new ThreatInfo(current.position(), current.entity());
		}

		if (forAnimal) {
			// Panic/fear for wild animals may rely on a last-known fact delivered by a
			// FLEEING/sighting alert (no attacker grudge is created). Consult the freshest
			// eligible remembered fact, including a known-dangerous player.
			ThreatFact panic = freshestEligibleLastKnown(ctx);
			if (panic != null) {
				return new ThreatInfo(panic.lastKnownPosition(), panic.target());
			}
		}

		if (forAnimal && includeNearby) {
			EntityObservation nearest = null;
			double bestDistance = Double.POSITIVE_INFINITY;
			List<EntityObservation> nearby = ctx.senses().nearbyEntities();
			for (int i = 0; i < nearby.size(); i++) {
				EntityObservation obs = nearby.get(i);
				if (!obs.profile().alive() || isExcludedOwner(ctx, obs.entity()) || !isDangerous(ctx, obs, true)) {
					continue;
				}
				double distance = ctx.senses().selfPosition().distanceSquared(obs.position());
				if (distance < bestDistance) {
					bestDistance = distance;
					nearest = obs;
				}
			}
			if (nearest != null) {
				return new ThreatInfo(nearest.position(), nearest.entity());
			}
		}
		return null;
	}

	private static ThreatFact freshestEligibleLastKnown(DecisionContext ctx) {
		ThreatFact best = null;
		List<ThreatFact> known = ctx.memory().lastKnownPositions();
		for (int i = 0; i < known.size(); i++) {
			ThreatFact fact = known.get(i);
			if (fact == null || !isEligibleAnimalThreat(ctx, fact.target())) {
				continue;
			}
			if (best == null || ThreatFact.PRECEDENCE.compare(fact, best) < 0) {
				best = fact;
			}
		}
		return best;
	}

	private static boolean isEligibleAnimalThreat(DecisionContext ctx, EntityRef target) {
		if (target == null || target.id().equals(ctx.self().id()) || isExcludedOwner(ctx, target)) {
			return false;
		}
		if (target.kind() == EntityKind.BOSS || target.kind() == EntityKind.TAMED_PET
				|| target.kind() == EntityKind.PROJECTILE || target.kind() == EntityKind.VILLAGER
				|| target.kind() == EntityKind.GOLEM) {
			return false;
		}
		EntityObservation obs = observationFor(ctx, target);
		if (obs != null) {
			if (!obs.profile().alive() || obs.profile().tamed() || obs.profile().neutral()
					|| obs.profile().has(MobCapability.BOSS)
					|| ProtectionPolicy.isUnknownFallback(obs.profile())) {
				return false;
			}
			if (obs.entity().kind() == EntityKind.PLAYER) {
				return true;
			}
			return isDangerous(ctx, obs, true);
		}
		// Without a live observation, accept only known dangerous target kinds recorded by
		// panic/sighting alerts; tamed/neutral/boss filtering happened before recording.
		return target.kind() == EntityKind.PLAYER || target.kind() == EntityKind.HOSTILE_MOB
				|| target.kind() == EntityKind.PASSIVE_MOB;
	}

	private static EntityObservation observationFor(DecisionContext ctx, EntityRef target) {
		EntityObservation current = ctx.senses().currentTarget();
		if (current != null && current.entity().id().equals(target.id())) {
			return current;
		}
		List<EntityObservation> nearby = ctx.senses().nearbyEntities();
		for (int i = 0; i < nearby.size(); i++) {
			EntityObservation obs = nearby.get(i);
			if (obs != null && obs.entity().id().equals(target.id())) {
				return obs;
			}
		}
		return null;
	}

	static boolean isDangerous(DecisionContext ctx, EntityObservation obs, boolean forAnimal) {
		if (!forAnimal) {
			return obs.profile().alive();
		}
		if (obs.profile().tamed() || obs.profile().has(MobCapability.BOSS) || obs.profile().neutral()) {
			return false;
		}
		// Players are threats only via grudge/threat facts, the current target, or alerts;
		// an arbitrary nearby player is not automatically a danger.
		if (obs.entity().kind() == EntityKind.PLAYER) {
			return false;
		}
		ResolvedProfile obsProfile = obs.profile();
		if (obsProfile.base().category() == MobCategory.MONSTER
				|| obsProfile.has(MobCapability.OVERWORLD_HOSTILE)) {
			return true;
		}
		return obsProfile.has(MobCapability.PACK_HUNTER)
				&& !obsProfile.base().id().equals(ctx.profile().base().id());
	}

	static boolean isExcludedOwner(DecisionContext ctx, EntityRef entity) {
		return ProtectionPolicy.isOwner(ctx.profile(), entity);
	}

	static double proximity(Vec3 origin, Vec3 target) {
		if (target == null) {
			return 0.0;
		}
		return 1.0 / (1.0 + origin.distance(target) / 8.0);
	}

	static EntityObservation nearestYoung(DecisionContext ctx) {
		List<EntityObservation> nearby = ctx.senses().nearbyEntities();
		EntityObservation bestSame = null;
		double bestSameDistance = Double.POSITIVE_INFINITY;
		String selfId = ctx.profile().base().id();
		Vec3 origin = ctx.senses().selfPosition();
		for (int i = 0; i < nearby.size(); i++) {
			EntityObservation obs = nearby.get(i);
			if (!obs.profile().baby() || !obs.profile().alive() || obs.profile().tamed()
					|| obs.profile().has(MobCapability.BOSS)
					|| obs.profile().base().category() != MobCategory.ANIMAL
					|| obs.profile().has(MobCapability.VILLAGER)
					|| "minecraft:iron_golem".equals(obs.profile().base().id())
					|| !obs.profile().base().id().equals(selfId)
					|| obs.entity().id().equals(ctx.self().id())) {
				continue;
			}
			double distance = origin.distanceSquared(obs.position());
			if (distance < bestSameDistance) {
				bestSameDistance = distance;
				bestSame = obs;
			}
		}
		return bestSame;
	}

	static EntityRef engageTarget(DecisionContext ctx) {
		TargetSelection authoritative = ctx.targetView().selection().orElse(null);
		if (authoritative != null) {
			// Runtime target selection is authoritative: never independently pick another target.
			return validTargetRef(ctx, authoritative.target()) ? authoritative.target() : null;
		}
		EntityObservation current = ctx.senses().currentTarget();
		if (current != null && current.profile().alive() && validTargetRef(ctx, current.entity())
				&& !ProtectionPolicy.isUnknownFallback(current.profile())) {
			return current.entity();
		}
		ThreatFact best = null;
		for (int i = 0; i < ctx.memory().attackerGrudges().size(); i++) {
			ThreatFact fact = ctx.memory().attackerGrudges().get(i);
			if (!validTargetRef(ctx, fact.target())) {
				continue;
			}
			if (best == null || ThreatFact.PRECEDENCE.compare(fact, best) < 0) {
				best = fact;
			}
		}
		if (best != null) {
			return best.target();
		}
		for (int i = 0; i < ctx.senses().threats().size(); i++) {
			ThreatFact fact = ctx.senses().threats().get(i);
			if (!validTargetRef(ctx, fact.target())) {
				continue;
			}
			if (best == null || ThreatFact.PRECEDENCE.compare(fact, best) < 0) {
				best = fact;
			}
		}
		if (best != null) {
			return best.target();
		}
		EntityObservation nearest = null;
		double bestDistance = Double.POSITIVE_INFINITY;
		Vec3 origin = ctx.senses().selfPosition();
		for (int i = 0; i < ctx.senses().nearbyEntities().size(); i++) {
			EntityObservation obs = ctx.senses().nearbyEntities().get(i);
			if (!obs.profile().alive() || !validTargetRef(ctx, obs.entity())
					|| !ProtectionPolicy.canTarget(ctx.self(), ctx.profile(), obs.entity(), obs.profile(),
							ctx.rules(), false)) {
				continue;
			}
			double distance = origin.distanceSquared(obs.position());
			if (distance < bestDistance) {
				bestDistance = distance;
				nearest = obs;
			}
		}
		return nearest == null ? null : nearest.entity();
	}

	static boolean validTargetRef(DecisionContext ctx, EntityRef target) {
		if (target == null || target.id().equals(ctx.self().id())) {
			return false;
		}
		if (target.kind() == EntityKind.BOSS || target.kind() == EntityKind.PROJECTILE) {
			return false;
		}
		if (ProtectionPolicy.isOwner(ctx.profile(), target)) {
			return false;
		}
		if (ctx.rules().peaceful() && ctx.profile().base().category() == MobCategory.MONSTER) {
			return false;
		}
		return true;
	}

	static Vec3 targetPosition(DecisionContext ctx, EntityRef target) {
		if (target == null) {
			return null;
		}
		TargetSelection authoritative = ctx.targetView().selection().orElse(null);
		if (authoritative != null && authoritative.target().id().equals(target.id())) {
			return authoritative.position();
		}
		EntityObservation current = ctx.senses().currentTarget();
		if (current != null && current.entity().id().equals(target.id())) {
			return current.position();
		}
		for (int i = 0; i < ctx.memory().attackerGrudges().size(); i++) {
			ThreatFact fact = ctx.memory().attackerGrudges().get(i);
			if (fact.target().id().equals(target.id())) {
				return fact.lastKnownPosition();
			}
		}
		for (int i = 0; i < ctx.senses().threats().size(); i++) {
			ThreatFact fact = ctx.senses().threats().get(i);
			if (fact.target().id().equals(target.id())) {
				return fact.lastKnownPosition();
			}
		}
		for (int i = 0; i < ctx.memory().lastKnownPositions().size(); i++) {
			ThreatFact fact = ctx.memory().lastKnownPositions().get(i);
			if (fact.target().id().equals(target.id())) {
				return fact.lastKnownPosition();
			}
		}
		return null;
	}

	record ThreatInfo(Vec3 position, EntityRef entity) {
	}
}
