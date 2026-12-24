package dev.zbvirus.smartmobs.core.pack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Pure wild pack alpha selection policy.
 *
 * <p>Wild packs are same-species local groups within {@value #PACK_RADIUS} blocks in the same
 * level key. Tamed pets and babies are excluded. The alpha is the highest-health eligible
 * wild adult; ties go to the lower UUID. Callers recompute only on damage, health change,
 * or scheduler pass, never per tick.
 */
public final class PackAlphaPolicy {
	/** Maximum local pack radius in blocks. */
	public static final double PACK_RADIUS = 16.0;

	private static final Comparator<EntityRef> ENTITY_ORDER = Comparator
			.comparing((EntityRef ref) -> ref.id())
			.thenComparingInt(ref -> ref.kind().ordinal());

	private static final Comparator<PackCandidate> ALPHA_ORDER = Comparator
			.comparingDouble(PackCandidate::currentHealth).reversed()
			.thenComparing(candidate -> candidate.entity().id())
			.thenComparingInt(candidate -> candidate.entity().kind().ordinal());

	private PackAlphaPolicy() {
	}

	/** Returns whether the profile is a wild (non-tamed) living pack hunter species. */
	public static boolean isWildPackHunter(ResolvedProfile profile) {
		if (profile == null) {
			return false;
		}
		return profile.alive()
				&& profile.wild()
				&& !profile.tamed()
				&& profile.has(MobCapability.PACK_HUNTER);
	}

	/** Returns whether the candidate can belong to a wild pack (adult, wild, same level/species/radius). */
	public static boolean isEligiblePackCandidate(
			PackCandidate candidate,
			String levelKey,
			String speciesId,
			Vec3 center,
			double radius) {
		Objects.requireNonNull(candidate, "candidate");
		Objects.requireNonNull(levelKey, "levelKey");
		Objects.requireNonNull(speciesId, "speciesId");
		Objects.requireNonNull(center, "center");
		validateRadius(radius);
		if (!candidate.levelKey().equals(levelKey)) {
			return false;
		}
		if (!candidate.profile().base().id().equals(speciesId)) {
			return false;
		}
		if (!isWildPackHunter(candidate.profile())) {
			return false;
		}
		if (candidate.profile().baby()) {
			return false;
		}
		return center.distanceSquared(candidate.position()) <= radius * radius;
	}

	/** Returns whether the trigger requires recomputation. All listed triggers are event-driven. */
	public static boolean shouldRecompute(PackRefreshTrigger trigger) {
		Objects.requireNonNull(trigger, "trigger");
		return trigger.recomputesAlpha();
	}

	/** Selects the wild adult alpha for the pack anchored at {@code anchor}. */
	public static Optional<EntityRef> selectAlpha(
			PackCandidate anchor,
			Collection<PackCandidate> candidates,
			double radius) {
		Objects.requireNonNull(anchor, "anchor");
		return selectAlpha(anchor.levelKey(), anchor.speciesId(), anchor.position(), candidates, radius);
	}

	/** Selects the wild adult alpha for a species/level/local radius. */
	public static Optional<EntityRef> selectAlpha(
			String levelKey,
			String speciesId,
			Vec3 center,
			Collection<PackCandidate> candidates,
			double radius) {
		Objects.requireNonNull(levelKey, "levelKey");
		Objects.requireNonNull(speciesId, "speciesId");
		Objects.requireNonNull(center, "center");
		Objects.requireNonNull(candidates, "candidates");
		validateRadius(radius);
		PackCandidate best = null;
		for (PackCandidate candidate : candidates) {
			if (candidate == null) {
				throw new NullPointerException("candidates must not contain null");
			}
			if (!isEligiblePackCandidate(candidate, levelKey, speciesId, center, radius)) {
				continue;
			}
			if (best == null || ALPHA_ORDER.compare(candidate, best) < 0) {
				best = candidate;
			}
		}
		return best == null ? Optional.empty() : Optional.of(best.entity());
	}

	/** Selects all eligible wild adult pack members within the local radius, sorted by UUID. */
	public static List<PackCandidate> selectPackMembers(
			PackCandidate anchor,
			Collection<PackCandidate> candidates,
			double radius) {
		Objects.requireNonNull(anchor, "anchor");
		Objects.requireNonNull(candidates, "candidates");
		validateRadius(radius);
		List<PackCandidate> members = new ArrayList<>();
		for (PackCandidate candidate : candidates) {
			if (candidate == null) {
				throw new NullPointerException("candidates must not contain null");
			}
			if (isEligiblePackCandidate(candidate, anchor.levelKey(), anchor.speciesId(), anchor.position(), radius)) {
				members.add(candidate);
			}
		}
		members.sort(Comparator.comparing(PackCandidate::entity, ENTITY_ORDER));
		return List.copyOf(members);
	}

	/** Selects followers (eligible members excluding the selected alpha), sorted by UUID. */
	public static List<EntityRef> selectFollowers(
			PackCandidate anchor,
			Collection<PackCandidate> candidates,
			double radius) {
		Optional<EntityRef> alpha = selectAlpha(anchor, candidates, radius);
		if (alpha.isEmpty()) {
			return List.of();
		}
		List<EntityRef> followers = new ArrayList<>();
		for (PackCandidate member : selectPackMembers(anchor, candidates, radius)) {
			if (!member.entity().equals(alpha.get()) && !followers.contains(member.entity())) {
				followers.add(member.entity());
			}
		}
		followers.sort(ENTITY_ORDER);
		return List.copyOf(followers);
	}

	/** Returns whether two candidates belong to the same local same-species pack. */
	public static boolean samePack(PackCandidate anchor, PackCandidate other, double radius) {
		Objects.requireNonNull(anchor, "anchor");
		Objects.requireNonNull(other, "other");
		validateRadius(radius);
		return isEligiblePackCandidate(other, anchor.levelKey(), anchor.speciesId(), anchor.position(), radius)
				&& isEligiblePackCandidate(anchor, other.levelKey(), other.speciesId(), other.position(), radius);
	}

	private static void validateRadius(double radius) {
		if (!Double.isFinite(radius) || radius < 0.0) {
			throw new IllegalArgumentException("radius must be finite and non-negative");
		}
	}
}
