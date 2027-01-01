package dev.zbvirus.smartmobs.core.group;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupDirective;

/**
 * Pure resolution rules for conflicting leader directives and deterministic maneuver slot
 * planning.
 *
 * <p>Conflict rule: the newer {@code issuedAtTick} wins; on equal ticks the lower issuer
 * UUID wins. The lowest-UUID leader plans maneuver slots deterministically.
 */
public final class DirectiveResolver {
	private static final Comparator<GroupDirective> DIRECTIVE_PRECEDENCE = Comparator
			.comparingLong(GroupDirective::issuedAtTick).reversed()
			.thenComparing(directive -> directive.issuer().id())
			.thenComparingInt(directive -> directive.issuer().kind().ordinal())
			.thenComparingInt(directive -> directive.kind().ordinal())
			.thenComparingInt(directive -> directive.urgency().ordinal());

	private static final Comparator<EntityRef> ENTITY_ORDER = Comparator
			.comparing((EntityRef ref) -> ref.id())
			.thenComparingInt(ref -> ref.kind().ordinal());

	private DirectiveResolver() {
	}

	/**
	 * Returns whether {@code candidate} strictly supersedes {@code incumbent}.
	 *
	 * <p>Equal precedence (same tick and same issuer UUID) does not supersede.
	 */
	public static boolean supersedes(GroupDirective candidate, GroupDirective incumbent) {
		Objects.requireNonNull(candidate, "candidate");
		Objects.requireNonNull(incumbent, "incumbent");
		if (candidate.issuedAtTick() != incumbent.issuedAtTick()) {
			return candidate.issuedAtTick() > incumbent.issuedAtTick();
		}
		int issuerCompare = candidate.issuer().id().compareTo(incumbent.issuer().id());
		if (issuerCompare != 0) {
			return issuerCompare < 0;
		}
		return false;
	}

	/** Returns the winning directive, with {@code candidate} replacing {@code incumbent} when it supersedes. */
	public static GroupDirective resolve(GroupDirective incumbent, GroupDirective candidate) {
		Objects.requireNonNull(incumbent, "incumbent");
		Objects.requireNonNull(candidate, "candidate");
		return supersedes(candidate, incumbent) ? candidate : incumbent;
	}

	/** Resolves a conflict across an optional incumbent directive. */
	public static Optional<GroupDirective> resolve(Optional<GroupDirective> incumbent, GroupDirective candidate) {
		Objects.requireNonNull(incumbent, "incumbent");
		Objects.requireNonNull(candidate, "candidate");
		if (incumbent.isEmpty()) {
			return Optional.of(candidate);
		}
		return Optional.of(resolve(incumbent.get(), candidate));
	}

	/** Resolves the highest-precedence directive from a collection, or empty when none exist. */
	public static Optional<GroupDirective> resolveAll(Collection<GroupDirective> directives) {
		Objects.requireNonNull(directives, "directives");
		GroupDirective best = null;
		for (GroupDirective directive : directives) {
			if (directive == null) {
				throw new NullPointerException("directives must not contain null");
			}
			if (best == null || comparePrecedence(directive, best) < 0) {
				best = directive;
			}
		}
		return Optional.ofNullable(best);
	}

	/** Deterministic comparator: lower value means higher precedence. */
	private static int comparePrecedence(GroupDirective left, GroupDirective right) {
		int tick = Long.compare(right.issuedAtTick(), left.issuedAtTick());
		if (tick != 0) {
			return tick;
		}
		int issuer = left.issuer().id().compareTo(right.issuer().id());
		if (issuer != 0) {
			return issuer;
		}
		int kind = Integer.compare(left.issuer().kind().ordinal(), right.issuer().kind().ordinal());
		if (kind != 0) {
			return kind;
		}
		int directiveKind = Integer.compare(left.kind().ordinal(), right.kind().ordinal());
		if (directiveKind != 0) {
			return directiveKind;
		}
		return Integer.compare(left.urgency().ordinal(), right.urgency().ordinal());
	}

	/** Lowest-UUID leader plans maneuver slots deterministically. */
	public static Optional<EntityRef> planningLeader(Collection<EntityRef> leaders) {
		Objects.requireNonNull(leaders, "leaders");
		EntityRef best = null;
		for (EntityRef leader : leaders) {
			if (leader == null) {
				throw new NullPointerException("leaders must not contain null");
			}
			if (best == null || ENTITY_ORDER.compare(leader, best) < 0) {
				best = leader;
			}
		}
		return Optional.ofNullable(best);
	}

	/**
	 * Allocates at most {@code slotCount} maneuver slots to eligible entities in deterministic
	 * ascending UUID order, skipping nulls and duplicates.
	 */
	public static List<EntityRef> allocateSlots(Collection<EntityRef> candidates, int slotCount) {
		Objects.requireNonNull(candidates, "candidates");
		if (slotCount < 0) {
			throw new IllegalArgumentException("slotCount must be non-negative");
		}
		List<EntityRef> ordered = new ArrayList<>();
		for (EntityRef candidate : candidates) {
			if (candidate == null) {
				throw new NullPointerException("candidates must not contain null");
			}
			if (!ordered.contains(candidate)) {
				ordered.add(candidate);
			}
		}
		ordered.sort(ENTITY_ORDER);
		if (ordered.size() <= slotCount) {
			return List.copyOf(ordered);
		}
		return List.copyOf(ordered.subList(0, slotCount));
	}

	/**
	 * Allocates maneuver slots to group members, excluding the supplied leader and up to
	 * {@code maxFlankers} slots.
	 */
	public static List<EntityRef> allocateSlots(Collection<EntityRef> members, EntityRef leader, int maxFlankers) {
		Objects.requireNonNull(members, "members");
		Objects.requireNonNull(leader, "leader");
		List<EntityRef> eligible = new ArrayList<>();
		for (EntityRef member : members) {
			if (member == null) {
				throw new NullPointerException("members must not contain null");
			}
			if (!member.equals(leader) && !eligible.contains(member)) {
				eligible.add(member);
			}
		}
		eligible.sort(ENTITY_ORDER);
		int limit = Math.max(0, Math.min(maxFlankers, eligible.size()));
		return List.copyOf(eligible.subList(0, limit));
	}

	/** Exposed immutable comparator for callers needing the same deterministic ordering. */
	public static Comparator<GroupDirective> directivePrecedence() {
		return DIRECTIVE_PRECEDENCE;
	}
}
