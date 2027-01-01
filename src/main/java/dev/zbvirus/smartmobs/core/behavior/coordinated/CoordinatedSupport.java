package dev.zbvirus.smartmobs.core.behavior.coordinated;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DestinationCandidate;
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.EntityObservation;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.MemoryView;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.SenseSnapshot;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;

/** Shared pure helpers for coordinated behavior strategies. */
final class CoordinatedSupport {
	private static final Comparator<EntityRef> ENTITY_ORDER = Comparator
			.comparing((EntityRef ref) -> ref.id())
			.thenComparingInt(ref -> ref.kind().ordinal());

	private CoordinatedSupport() {
	}

	/** A coordinated group requires an actual leader reference and a valid organization tier. */
	static boolean isLeaderGroup(GroupView group) {
		Objects.requireNonNull(group, "group");
		return group.leader().isPresent()
				&& group.organizationTier() >= OrganizationProfile.MIN_TIER
				&& group.organizationTier() <= OrganizationProfile.MAX_TIER;
	}

	/**
	 * Whether an active directive authority lane applies to this decision. Active means the
	 * plan applies to self and its lease has not expired at the decision tick.
	 */
	static boolean hasActiveDirective(DecisionContext ctx) {
		Objects.requireNonNull(ctx, "ctx");
		return ctx.groupAuthority().directive()
				.filter(authority -> authority.appliesToSelf()
						&& ctx.gameTime() <= authority.leaseExpiresAtTick())
				.isPresent();
	}

	static Optional<OrganizationProfile> organization(GroupView group) {
		if (!isLeaderGroup(group)) {
			return Optional.empty();
		}
		return Optional.of(OrganizationProfile.forTier(group.organizationTier()));
	}

	/** Returns nearby distinct allies excluding self (includes leader when self is a follower). */
	static Set<EntityRef> allies(GroupView group, EntityRef self) {
		Objects.requireNonNull(group, "group");
		Objects.requireNonNull(self, "self");
		Set<EntityRef> allies = new LinkedHashSet<>();
		group.leader().ifPresent(leader -> {
			if (!leader.equals(self)) {
				allies.add(leader);
			}
		});
		for (EntityRef member : group.members()) {
			if (member != null && !member.equals(self)) {
				allies.add(member);
			}
		}
		for (EntityRef ally : group.sameTypeAllies()) {
			if (ally != null && !ally.equals(self)) {
				allies.add(ally);
			}
		}
		return allies;
	}

	static Optional<ThreatFact> freshestThreat(List<ThreatFact> facts) {
		Objects.requireNonNull(facts, "facts");
		ThreatFact best = null;
		for (ThreatFact fact : facts) {
			if (fact == null) {
				continue;
			}
			if (best == null || ThreatFact.PRECEDENCE.compare(fact, best) < 0) {
				best = fact;
			}
		}
		return Optional.ofNullable(best);
	}

	/** Resolves the target from directive, current senses, threats, grudges, or last-known memory. */
	static Optional<EntityRef> effectiveTarget(DecisionContext ctx) {
		Objects.requireNonNull(ctx, "ctx");
		Optional<GroupDirective> directive = ctx.group().directive();
		if (directive.isPresent() && directive.get().target() != null) {
			return Optional.of(directive.get().target());
		}
		if (ctx.senses().currentTarget() != null) {
			return Optional.of(ctx.senses().currentTarget().entity());
		}
		Optional<ThreatFact> threat = freshestThreat(ctx.senses().threats());
		if (threat.isPresent()) {
			return Optional.of(threat.get().target());
		}
		Optional<ThreatFact> grudge = freshestThreat(ctx.memory().attackerGrudges());
		if (grudge.isPresent()) {
			return Optional.of(grudge.get().target());
		}
		Optional<ThreatFact> lastKnown = freshestThreat(ctx.memory().lastKnownPositions());
		return lastKnown.map(ThreatFact::target);
	}

	/** Resolves the best current or last-known position for a target entity. */
	static Optional<Vec3> targetPosition(DecisionContext ctx, EntityRef target) {
		Objects.requireNonNull(ctx, "ctx");
		Objects.requireNonNull(target, "target");
		SenseSnapshot senses = ctx.senses();
		if (senses.currentTarget() != null && senses.currentTarget().entity().equals(target)) {
			return Optional.of(senses.currentTarget().position());
		}
		for (EntityObservation observation : senses.nearbyEntities()) {
			if (observation != null && observation.entity().equals(target)) {
				return Optional.of(observation.position());
			}
		}
		Optional<ThreatFact> senseThreat = freshestForTarget(senses.threats(), target);
		if (senseThreat.isPresent()) {
			return Optional.of(senseThreat.get().lastKnownPosition());
		}
		MemoryView memory = ctx.memory();
		Optional<ThreatFact> grudge = freshestForTarget(memory.attackerGrudges(), target);
		if (grudge.isPresent()) {
			return Optional.of(grudge.get().lastKnownPosition());
		}
		Optional<ThreatFact> lastKnown = freshestForTarget(memory.lastKnownPositions(), target);
		return lastKnown.map(ThreatFact::lastKnownPosition);
	}

	private static Optional<ThreatFact> freshestForTarget(List<ThreatFact> facts, EntityRef target) {
		ThreatFact best = null;
		for (ThreatFact fact : facts) {
			if (fact == null || !fact.target().equals(target)) {
				continue;
			}
			if (best == null || ThreatFact.PRECEDENCE.compare(fact, best) < 0) {
				best = fact;
			}
		}
		return Optional.ofNullable(best);
	}

	/** Finds the highest-quality destination candidate among the given kinds in priority order. */
	static Optional<DestinationCandidate> bestDestination(SenseSnapshot senses, DestinationKind... kinds) {
		Objects.requireNonNull(senses, "senses");
		List<DestinationKind> allowed = List.of(kinds);
		DestinationCandidate best = null;
		int bestKindIndex = Integer.MAX_VALUE;
		for (DestinationCandidate candidate : senses.destinations()) {
			if (candidate == null) {
				continue;
			}
			int kindIndex = allowed.indexOf(candidate.kind());
			if (kindIndex < 0) {
				continue;
			}
			if (best == null
					|| candidate.quality() > best.quality()
					|| (candidate.quality() == best.quality() && kindIndex < bestKindIndex)
					|| (candidate.quality() == best.quality() && kindIndex == bestKindIndex
							&& comparePositions(candidate.position(), best.position()) < 0)) {
				best = candidate;
				bestKindIndex = kindIndex;
			}
		}
		return Optional.ofNullable(best);
	}

	private static int comparePositions(Vec3 left, Vec3 right) {
		int x = Double.compare(left.x(), right.x());
		if (x != 0) {
			return x;
		}
		int y = Double.compare(left.y(), right.y());
		if (y != 0) {
			return y;
		}
		return Double.compare(left.z(), right.z());
	}

	/** Counts distinct hostile threat references in view (current target plus sensed threats). */
	static int threatCount(SenseSnapshot senses) {
		Set<EntityRef> threats = new LinkedHashSet<>();
		if (senses.currentTarget() != null) {
			threats.add(senses.currentTarget().entity());
		}
		for (ThreatFact fact : senses.threats()) {
			if (fact != null) {
				threats.add(fact.target());
			}
		}
		return threats.size();
	}

	/** Infers the level key from threat or memory facts, or empty when none exist. */
	static Optional<String> inferLevelKey(DecisionContext ctx) {
		for (ThreatFact fact : ctx.senses().threats()) {
			if (fact != null) {
				return Optional.of(fact.levelKey());
			}
		}
		for (ThreatFact fact : ctx.memory().attackerGrudges()) {
			if (fact != null) {
				return Optional.of(fact.levelKey());
			}
		}
		for (ThreatFact fact : ctx.memory().lastKnownPositions()) {
			if (fact != null) {
				return Optional.of(fact.levelKey());
			}
		}
		return Optional.empty();
	}

	static List<EntityRef> sortedEntities(Set<EntityRef> entities) {
		List<EntityRef> sorted = new ArrayList<>(entities);
		sorted.sort(ENTITY_ORDER);
		return List.copyOf(sorted);
	}
}
