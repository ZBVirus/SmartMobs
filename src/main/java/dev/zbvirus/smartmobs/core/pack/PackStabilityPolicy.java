package dev.zbvirus.smartmobs.core.pack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.PackAlphaReason;
import dev.zbvirus.smartmobs.core.explain.PackStatusReason;

/**
 * Pure wild pack membership and alpha stability policy.
 *
 * <p>Pack identity is store-assigned and stable across alpha changes. Membership uses a
 * 16-block join radius, 20-block retention radius, and 60-tick unloaded/out-of-range grace.
 * Alpha changes honor tenure and a 15% health margin; an unavailable alpha is held for 40
 * ticks before replacement. Packs below two members enter a 60-tick pending dissolve.
 */
public final class PackStabilityPolicy {
	/** Pack join radius in blocks. */
	public static final double PACK_JOIN_RADIUS = PackAlphaPolicy.PACK_RADIUS;

	/** Existing member retention radius in blocks. */
	public static final double PACK_LEAVE_RADIUS = 20.0;

	/** Grace in ticks for an unloaded or out-of-range member before leaving. */
	public static final int PACK_MEMBER_LEAVE_GRACE_TICKS = 60;

	/** Grace in ticks before a singleton pack dissolves. */
	public static final int PACK_DISSOLVE_GRACE_TICKS = 60;

	/** Refresh cadence in ticks per pack. */
	public static final int PACK_REFRESH_INTERVAL_TICKS = 20;

	/** Minimum alpha tenure before a healthier challenger may replace it. */
	public static final int PACK_ALPHA_MIN_TENURE_TICKS = 40;

	/** Challenger health must be at least 115% of the incumbent alpha's health. */
	public static final double PACK_ALPHA_SWITCH_MARGIN = 0.15;

	/** Grace in ticks for an unloaded or out-of-range alpha before replacement. */
	public static final int PACK_ALPHA_GRACE_TICKS = 40;

	/** Maximum members in one pack including the alpha. */
	public static final int MAX_PACK_MEMBERS = 32;

	private static final Comparator<EntityRef> ENTITY_ORDER = Comparator
			.comparing((EntityRef ref) -> ref.id())
			.thenComparingInt(ref -> ref.kind().ordinal());

	private PackStabilityPolicy() {
	}

	/**
	 * Caller-supplied pack member observation.
	 *
	 * @param entity member entity
	 * @param position current position
	 * @param healthFraction current health fraction in {@code [0, 1]}
	 * @param profile resolved dynamic profile
	 * @param levelKey dimension/level key
	 * @param loaded whether the member is loaded/observed
	 */
	public record MemberObservation(
			EntityRef entity,
			Vec3 position,
			double healthFraction,
			ResolvedProfile profile,
			String levelKey,
			boolean loaded) {
		public MemberObservation {
			Objects.requireNonNull(entity, "entity");
			Objects.requireNonNull(position, "position");
			if (!Double.isFinite(healthFraction) || healthFraction < 0.0 || healthFraction > 1.0) {
				throw new IllegalArgumentException("healthFraction must be in [0, 1]");
			}
			Objects.requireNonNull(profile, "profile");
			Objects.requireNonNull(levelKey, "levelKey");
			if (levelKey.isBlank()) {
				throw new IllegalArgumentException("levelKey must not be blank");
			}
		}

		public EntityRef ref() {
			return entity;
		}
	}

	/**
	 * Immutable pack incumbent snapshot.
	 *
	 * @param packId store-assigned monotonic pack identity
	 * @param levelKey dimension/level key
	 * @param speciesId species identifier
	 * @param alpha current alpha
	 * @param followers pack followers excluding the alpha
	 * @param formedAtTick game time when the pack formed
	 * @param alphaSinceTick game time when the current alpha took over
	 * @param lastRefreshTick game time of the last refresh
	 * @param dissolveSinceTick first tick the pack became a pending dissolve, or {@code -1}
	 */
	public record PackIncumbent(
			long packId,
			String levelKey,
			String speciesId,
			EntityRef alpha,
			List<EntityRef> followers,
			long formedAtTick,
			long alphaSinceTick,
			long lastRefreshTick,
			long dissolveSinceTick) {
		public PackIncumbent {
			if (packId < 1) {
				throw new IllegalArgumentException("packId must be at least 1");
			}
			Objects.requireNonNull(levelKey, "levelKey");
			if (levelKey.isBlank()) {
				throw new IllegalArgumentException("levelKey must not be blank");
			}
			Objects.requireNonNull(speciesId, "speciesId");
			if (speciesId.isBlank()) {
				throw new IllegalArgumentException("speciesId must not be blank");
			}
			Objects.requireNonNull(alpha, "alpha");
			followers = List.copyOf(Objects.requireNonNull(followers, "followers"));
			for (EntityRef follower : followers) {
				if (follower == null) {
					throw new NullPointerException("followers must not contain null");
				}
				if (follower.equals(alpha)) {
					throw new IllegalArgumentException("alpha must not appear in followers");
				}
			}
			if (new HashSet<>(followers).size() != followers.size()) {
				throw new IllegalArgumentException("followers must be unique");
			}
			if (formedAtTick < 0 || alphaSinceTick < 0 || lastRefreshTick < 0) {
				throw new IllegalArgumentException("ticks must be non-negative");
			}
			if (dissolveSinceTick < -1) {
				throw new IllegalArgumentException("dissolveSinceTick must be >= -1");
			}
		}

		public List<EntityRef> members() {
			List<EntityRef> all = new ArrayList<>(followers.size() + 1);
			all.add(alpha);
			all.addAll(followers);
			return List.copyOf(all);
		}

		public int size() {
			return followers.size() + 1;
		}

		public PackIncumbent withAlpha(EntityRef newAlpha, long now) {
			Objects.requireNonNull(newAlpha, "newAlpha");
			if (newAlpha.equals(alpha)) {
				return this;
			}
			List<EntityRef> oldMembers = members();
			List<EntityRef> nextFollowers = new ArrayList<>();
			for (EntityRef member : oldMembers) {
				if (!member.equals(newAlpha)) {
					nextFollowers.add(member);
				}
			}
			nextFollowers.sort(ENTITY_ORDER);
			return new PackIncumbent(packId, levelKey, speciesId, newAlpha, nextFollowers,
					formedAtTick, now, lastRefreshTick, dissolveSinceTick);
		}

		public PackIncumbent withMembers(EntityRef alphaRef, List<EntityRef> followersRef, long now,
				long dissolveSince) {
			return new PackIncumbent(packId, levelKey, speciesId, alphaRef, followersRef,
					formedAtTick, alphaSinceTick, now, dissolveSince);
		}
	}

	/**
	 * Alpha reconciliation decision.
	 *
	 * @param alpha resulting alpha when present
	 * @param reason alpha stability reason
	 * @param alphaSinceTick game time when the resulting alpha took over
	 * @param invalidSinceTick first tick the alpha was unavailable, or {@code -1}
	 * @param changed whether the alpha identity changed
	 */
	public record PackAlphaDecision(
			Optional<EntityRef> alpha,
			PackAlphaReason reason,
			long alphaSinceTick,
			long invalidSinceTick,
			boolean changed) {
		public PackAlphaDecision {
			Objects.requireNonNull(alpha, "alpha");
			Objects.requireNonNull(reason, "reason");
			if (alphaSinceTick < 0) {
				throw new IllegalArgumentException("alphaSinceTick must be non-negative");
			}
			if (invalidSinceTick < -1) {
				throw new IllegalArgumentException("invalidSinceTick must be >= -1");
			}
		}
	}

	/**
	 * Membership reconciliation decision.
	 *
	 * @param members resulting members including the alpha
	 * @param followers resulting followers excluding the alpha
	 * @param status resulting pack status
	 * @param dissolveSinceTick first tick of pending dissolve, or {@code -1}
	 * @param leaveSinceTicks active leave grace timers by member
	 * @param nextRefreshTick next lazy refresh tick
	 */
	public record PackMembershipDecision(
			List<EntityRef> members,
			List<EntityRef> followers,
			PackStatusReason status,
			long dissolveSinceTick,
			Map<EntityRef, Long> leaveSinceTicks,
			long nextRefreshTick) {
		public PackMembershipDecision {
			members = List.copyOf(Objects.requireNonNull(members, "members"));
			followers = List.copyOf(Objects.requireNonNull(followers, "followers"));
			Objects.requireNonNull(status, "status");
			if (dissolveSinceTick < -1) {
				throw new IllegalArgumentException("dissolveSinceTick must be >= -1");
			}
			leaveSinceTicks = Map.copyOf(Objects.requireNonNull(leaveSinceTicks, "leaveSinceTicks"));
			if (nextRefreshTick < 0) {
				throw new IllegalArgumentException("nextRefreshTick must be non-negative");
			}
		}
	}

	/** Returns whether the observation is a loaded-agnostic eligible wild adult pack hunter of the species/level. */
	public static boolean isEligiblePackHunter(
			MemberObservation observation, String levelKey, String speciesId) {
		Objects.requireNonNull(observation, "observation");
		Objects.requireNonNull(levelKey, "levelKey");
		Objects.requireNonNull(speciesId, "speciesId");
		if (!observation.levelKey().equals(levelKey)) {
			return false;
		}
		ResolvedProfile profile = observation.profile();
		if (!PackAlphaPolicy.isWildPackHunter(profile)) {
			return false;
		}
		if (profile.baby()) {
			return false;
		}
		return profile.base().id().equals(speciesId);
	}

	/** True when the trigger or refresh interval allows a lazy pack refresh. */
	public static boolean shouldRefresh(long now, long lastRefreshTick, PackRefreshTrigger trigger) {
		Objects.requireNonNull(trigger, "trigger");
		if (now < 0 || lastRefreshTick < 0) {
			throw new IllegalArgumentException("ticks must be non-negative");
		}
		if (trigger != PackRefreshTrigger.PASS) {
			return true;
		}
		return now - lastRefreshTick >= PACK_REFRESH_INTERVAL_TICKS;
	}

	/** Selects the highest-health eligible loaded member, ties by lower UUID then kind ordinal. */
	public static Optional<EntityRef> selectAlpha(
			Collection<MemberObservation> candidates, String levelKey, String speciesId) {
		Objects.requireNonNull(candidates, "candidates");
		Objects.requireNonNull(levelKey, "levelKey");
		Objects.requireNonNull(speciesId, "speciesId");
		MemberObservation best = null;
		for (MemberObservation candidate : candidates) {
			if (candidate == null) {
				throw new NullPointerException("candidates must not contain null");
			}
			if (!candidate.loaded() || !isEligiblePackHunter(candidate, levelKey, speciesId)) {
				continue;
			}
			if (best == null || alphaOrder(candidate, best) < 0) {
				best = candidate;
			}
		}
		return best == null ? Optional.empty() : Optional.of(best.entity());
	}

	/**
	 * Forms a new pack anchored on an eligible loaded alpha candidate.
	 *
	 * @return formed incumbent when at least two eligible members are within the join radius
	 */
	public static Optional<PackIncumbent> form(
			long packId,
			long now,
			String levelKey,
			String speciesId,
			Collection<MemberObservation> candidates) {
		if (packId < 1) {
			throw new IllegalArgumentException("packId must be at least 1");
		}
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		Objects.requireNonNull(levelKey, "levelKey");
		Objects.requireNonNull(speciesId, "speciesId");
		Objects.requireNonNull(candidates, "candidates");
		List<MemberObservation> eligible = new ArrayList<>();
		for (MemberObservation candidate : candidates) {
			if (candidate == null) {
				throw new NullPointerException("candidates must not contain null");
			}
			if (candidate.loaded() && isEligiblePackHunter(candidate, levelKey, speciesId)) {
				eligible.add(candidate);
			}
		}
		if (eligible.size() < 2) {
			return Optional.empty();
		}
		eligible.sort(PackStabilityPolicy::alphaOrder);
		MemberObservation alpha = eligible.get(0);
		Vec3 alphaPosition = alpha.position();
		List<MemberObservation> local = new ArrayList<>();
		for (MemberObservation candidate : eligible) {
			if (candidate == alpha
					|| alphaPosition.distance(candidate.position()) <= PACK_JOIN_RADIUS) {
				local.add(candidate);
			}
		}
		if (local.size() < 2) {
			return Optional.empty();
		}
		List<MemberObservation> followerCandidates = new ArrayList<>(local);
		followerCandidates.remove(alpha);
		followerCandidates.sort((left, right) -> {
			double leftDistance = alphaPosition.distanceSquared(left.position());
			double rightDistance = alphaPosition.distanceSquared(right.position());
			int distance = Double.compare(leftDistance, rightDistance);
			if (distance != 0) {
				return distance;
			}
			return ENTITY_ORDER.compare(left.entity(), right.entity());
		});
		int followerLimit = Math.min(followerCandidates.size(), MAX_PACK_MEMBERS - 1);
		List<EntityRef> followers = new ArrayList<>(followerLimit);
		for (int i = 0; i < followerLimit; i++) {
			followers.add(followerCandidates.get(i).entity());
		}
		followers.sort(ENTITY_ORDER);
		return Optional.of(new PackIncumbent(packId, levelKey, speciesId, alpha.entity(),
				followers, now, now, now, -1));
	}

	/**
	 * Reconciles pack alpha stability.
	 *
	 * @param pack incumbent pack
	 * @param now current game time
	 * @param alphaInvalidSinceTick first tick the alpha was unavailable, or {@code -1}
	 * @param alphaObservation fresh alpha observation when available
	 * @param alphaHardInvalid caller-supplied hard invalidation (removed/tamed/baby/level change)
	 * @param candidates other member observations
	 */
	public static PackAlphaDecision reconcileAlpha(
			PackIncumbent pack,
			long now,
			long alphaInvalidSinceTick,
			Optional<MemberObservation> alphaObservation,
			boolean alphaHardInvalid,
			Collection<MemberObservation> candidates) {
		Objects.requireNonNull(pack, "pack");
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		if (alphaInvalidSinceTick < -1) {
			throw new IllegalArgumentException("alphaInvalidSinceTick must be >= -1");
		}
		Objects.requireNonNull(alphaObservation, "alphaObservation");
		Objects.requireNonNull(candidates, "candidates");
		List<MemberObservation> others = validated(candidates);

		MemberObservation alphaObs = alphaObservation.orElse(null);
		boolean observationHardInvalid = alphaObs != null
				&& !isEligiblePackHunter(alphaObs, pack.levelKey(), pack.speciesId());
		boolean hardInvalid = alphaHardInvalid || observationHardInvalid;
		boolean unavailable = false;
		if (!hardInvalid) {
			if (alphaObs == null || !alphaObs.loaded()
					|| !alphaObs.entity().equals(pack.alpha())) {
				unavailable = true;
			} else if (outOfRangeAlpha(pack, alphaObs, others)) {
				unavailable = true;
			}
		}

		if (hardInvalid) {
			return replaceAlpha(pack, now, others, alphaObs, PackAlphaReason.CHANGED_ALPHA_LOST);
		}
		if (unavailable) {
			long since = alphaInvalidSinceTick >= 0 ? alphaInvalidSinceTick : now;
			if (now - since < PACK_ALPHA_GRACE_TICKS) {
				boolean changed = alphaInvalidSinceTick != since;
				return new PackAlphaDecision(Optional.of(pack.alpha()), PackAlphaReason.HELD_GRACE,
						pack.alphaSinceTick(), since, changed);
			}
			// The old alpha is unavailable (unloaded or strayed out of range), so its position
			// must not filter out local pack members during replacement.
			return replaceAlpha(pack, now, others, null, PackAlphaReason.CHANGED_ALPHA_LOST);
		}

		boolean resetGrace = alphaInvalidSinceTick != -1;
		MemberObservation bestChallenger = bestChallenger(pack, others, alphaObs);
		long tenure = now - pack.alphaSinceTick();
		if (bestChallenger == null) {
			return new PackAlphaDecision(Optional.of(pack.alpha()), PackAlphaReason.RETAINED_TENURE,
					pack.alphaSinceTick(), -1, resetGrace);
		}
		if (tenure < PACK_ALPHA_MIN_TENURE_TICKS) {
			return new PackAlphaDecision(Optional.of(pack.alpha()), PackAlphaReason.RETAINED_TENURE,
					pack.alphaSinceTick(), -1, resetGrace);
		}
		double required = alphaObs.healthFraction() * (1.0 + PACK_ALPHA_SWITCH_MARGIN);
		if (bestChallenger.healthFraction() >= required) {
			return new PackAlphaDecision(Optional.of(bestChallenger.entity()),
					PackAlphaReason.CHANGED_HEALTH, now, -1, true);
		}
		return new PackAlphaDecision(Optional.of(pack.alpha()), PackAlphaReason.RETAINED_MARGIN,
				pack.alphaSinceTick(), -1, resetGrace);
	}

	private static PackAlphaDecision replaceAlpha(PackIncumbent pack, long now,
			List<MemberObservation> others, MemberObservation alphaObservation, PackAlphaReason reason) {
		MemberObservation best = null;
		for (MemberObservation candidate : others) {
			if (!isAlphaCandidate(pack, candidate, alphaObservation)) {
				continue;
			}
			if (best == null || alphaOrder(candidate, best) < 0) {
				best = candidate;
			}
		}
		if (best == null) {
			return new PackAlphaDecision(Optional.empty(), reason, pack.alphaSinceTick(), -1, true);
		}
		return new PackAlphaDecision(Optional.of(best.entity()), reason, now, -1, true);
	}

	private static MemberObservation bestChallenger(PackIncumbent pack, List<MemberObservation> others,
			MemberObservation alphaObservation) {
		MemberObservation best = null;
		for (MemberObservation candidate : others) {
			if (!isAlphaCandidate(pack, candidate, alphaObservation)) {
				continue;
			}
			if (best == null || alphaOrder(candidate, best) < 0) {
				best = candidate;
			}
		}
		return best;
	}

	/**
	 * Returns whether the observation may be promoted as alpha: it must be a currently
	 * loaded, eligible pack member (not the alpha) within the leave radius of the alpha
	 * observation when one is available.
	 */
	private static boolean isAlphaCandidate(PackIncumbent pack, MemberObservation candidate,
			MemberObservation alphaObservation) {
		if (!candidate.loaded()
				|| !isEligiblePackHunter(candidate, pack.levelKey(), pack.speciesId())
				|| candidate.entity().equals(pack.alpha())
				|| !pack.members().contains(candidate.entity())) {
			return false;
		}
		return alphaObservation == null
				|| alphaObservation.position().distance(candidate.position()) <= PACK_LEAVE_RADIUS;
	}

	private static boolean outOfRangeAlpha(PackIncumbent pack, MemberObservation alphaObs,
			List<MemberObservation> others) {
		boolean anyObservedFollower = false;
		for (MemberObservation candidate : others) {
			if (!candidate.loaded()
					|| !isEligiblePackHunter(candidate, pack.levelKey(), pack.speciesId())
					|| candidate.entity().equals(pack.alpha())
					|| !pack.members().contains(candidate.entity())) {
				continue;
			}
			anyObservedFollower = true;
			if (alphaObs.position().distance(candidate.position()) <= PACK_LEAVE_RADIUS) {
				return false;
			}
		}
		return anyObservedFollower;
	}

	/**
	 * Reconciles pack membership with join/retain hysteresis and pending dissolve.
	 *
	 * @param now current game time
	 * @param levelKey dimension/level key
	 * @param speciesId species identifier
	 * @param alpha current alpha
	 * @param incumbents current members including alpha
	 * @param leaveSinceTicks active leave grace timers from the previous refresh
	 * @param dissolveSinceTick first tick of pending dissolve, or {@code -1}
	 * @param observations fresh member observations
	 * @return membership decision
	 */
	public static PackMembershipDecision reconcileMembership(
			long now,
			String levelKey,
			String speciesId,
			EntityRef alpha,
			List<EntityRef> incumbents,
			Map<EntityRef, Long> leaveSinceTicks,
			long dissolveSinceTick,
			Collection<MemberObservation> observations) {
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		Objects.requireNonNull(levelKey, "levelKey");
		Objects.requireNonNull(speciesId, "speciesId");
		Objects.requireNonNull(alpha, "alpha");
		Objects.requireNonNull(incumbents, "incumbents");
		Objects.requireNonNull(leaveSinceTicks, "leaveSinceTicks");
		Objects.requireNonNull(observations, "observations");
		if (dissolveSinceTick < -1) {
			throw new IllegalArgumentException("dissolveSinceTick must be >= -1");
		}
		Map<EntityRef, MemberObservation> byEntity = new LinkedHashMap<>();
		for (MemberObservation observation : observations) {
			if (observation == null) {
				throw new NullPointerException("observations must not contain null");
			}
			byEntity.putIfAbsent(observation.entity(), observation);
		}
		MemberObservation alphaObs = byEntity.get(alpha);
		boolean alphaMeasurable = alphaObs != null && alphaObs.loaded()
				&& isEligiblePackHunter(alphaObs, levelKey, speciesId);

		Set<EntityRef> incumbentSet = new HashSet<>();
		List<EntityRef> retained = new ArrayList<>();
		Map<EntityRef, Long> nextLeave = new LinkedHashMap<>();
		for (EntityRef member : incumbents) {
			if (member == null) {
				throw new NullPointerException("incumbents must not contain null");
			}
			if (!incumbentSet.add(member) || member.equals(alpha)) {
				continue;
			}
			MemberObservation observation = byEntity.get(member);
			if (observation != null && observation.loaded()) {
				if (!isEligiblePackHunter(observation, levelKey, speciesId)) {
					continue;
				}
				if (alphaMeasurable) {
					double distance = alphaObs.position().distance(observation.position());
					if (distance <= PACK_LEAVE_RADIUS) {
						retained.add(member);
						continue;
					}
				} else {
					retained.add(member);
					continue;
				}
			}
			long since = leaveSinceTicks.getOrDefault(member, now);
			if (now - since >= PACK_MEMBER_LEAVE_GRACE_TICKS) {
				continue;
			}
			retained.add(member);
			nextLeave.put(member, since);
		}

		List<JoinCandidate> joiners = new ArrayList<>();
		if (alphaMeasurable) {
			int slots = MAX_PACK_MEMBERS - 1 - retained.size();
			if (slots > 0) {
				for (MemberObservation observation : byEntity.values()) {
					EntityRef member = observation.entity();
					if (member.equals(alpha) || incumbentSet.contains(member)) {
						continue;
					}
					if (!observation.loaded()
							|| !isEligiblePackHunter(observation, levelKey, speciesId)) {
						continue;
					}
					double distance = alphaObs.position().distance(observation.position());
					if (distance <= PACK_JOIN_RADIUS) {
						joiners.add(new JoinCandidate(member, distance));
					}
				}
				joiners.sort((left, right) -> {
					int distance = Double.compare(left.distance, right.distance);
					if (distance != 0) {
						return distance;
					}
					return ENTITY_ORDER.compare(left.member, right.member);
				});
				int limit = Math.min(joiners.size(), slots);
				for (int i = 0; i < limit; i++) {
					retained.add(joiners.get(i).member);
				}
			}
		}

		int followerLimit = Math.max(0, MAX_PACK_MEMBERS - 1);
		List<EntityRef> followers = new ArrayList<>();
		for (EntityRef member : retained) {
			if (followers.size() >= followerLimit) {
				break;
			}
			if (!member.equals(alpha) && !followers.contains(member)) {
				followers.add(member);
			}
		}
		followers.sort(ENTITY_ORDER);
		int size = followers.size() + 1;

		List<EntityRef> members = new ArrayList<>(size);
		members.add(alpha);
		members.addAll(followers);

		PackStatusReason status;
		long nextDissolve;
		if (size < 2) {
			nextDissolve = dissolveSinceTick >= 0 ? dissolveSinceTick : now;
			if (now - nextDissolve >= PACK_DISSOLVE_GRACE_TICKS) {
				return new PackMembershipDecision(List.of(), List.of(), PackStatusReason.DISSOLVED,
						nextDissolve, Map.of(), now + PACK_REFRESH_INTERVAL_TICKS);
			}
			status = PackStatusReason.PENDING_DISSOLVE;
		} else {
			nextDissolve = -1;
			status = PackStatusReason.ACTIVE;
		}
		return new PackMembershipDecision(members, followers, status, nextDissolve, nextLeave,
				now + PACK_REFRESH_INTERVAL_TICKS);
	}

	private static List<MemberObservation> validated(Collection<MemberObservation> candidates) {
		List<MemberObservation> list = new ArrayList<>(candidates.size());
		for (MemberObservation candidate : candidates) {
			if (candidate == null) {
				throw new NullPointerException("candidates must not contain null");
			}
			list.add(candidate);
		}
		return list;
	}

	private static int alphaOrder(MemberObservation left, MemberObservation right) {
		int health = Double.compare(right.healthFraction(), left.healthFraction());
		if (health != 0) {
			return health;
		}
		return ENTITY_ORDER.compare(left.entity(), right.entity());
	}

	private static final class JoinCandidate {
		private final EntityRef member;
		private final double distance;

		private JoinCandidate(EntityRef member, double distance) {
			this.member = member;
			this.distance = distance;
		}
	}
}
