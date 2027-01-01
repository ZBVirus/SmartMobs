package dev.zbvirus.smartmobs.core.pack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.PackWhy;
import dev.zbvirus.smartmobs.core.api.PackTargetAuthority;
import dev.zbvirus.smartmobs.core.pack.PackStabilityPolicy.PackIncumbent;
import dev.zbvirus.smartmobs.core.pack.PackTargetIncumbentPolicy.PackTargetProposal;
import dev.zbvirus.smartmobs.core.explain.PackAlphaReason;
import dev.zbvirus.smartmobs.core.explain.PackStatusReason;
import dev.zbvirus.smartmobs.core.explain.PackTargetReason;

/**
 * Bounded pure pack state store.
 *
 * <p>The store assigns monotonic stable pack identities, maps members to packs, keeps
 * cached observations updated from decisions without world queries, bounds packs, members,
 * and target proposals, and produces immutable snapshots, decisions, and {@link PackWhy}.
 */
public final class PackStateStore {
	/** Maximum tracked packs in one level-scoped store. */
	public static final int MAX_PACKS = 256;

	/** Maximum members per pack including the alpha. */
	public static final int MAX_PACK_MEMBERS = PackStabilityPolicy.MAX_PACK_MEMBERS;

	/** Maximum bounded target proposals per pack. */
	public static final int MAX_PACK_TARGET_PROPOSALS =
			PackTargetIncumbentPolicy.MAX_PACK_TARGET_PROPOSALS;

	private static final Comparator<EntityRef> ENTITY_ORDER = Comparator
			.comparing((EntityRef ref) -> ref.id())
			.thenComparingInt(ref -> ref.kind().ordinal());

	private static final Comparator<PackTargetProposal> PROPOSAL_ORDER = (left, right) -> {
		int rank = Integer.compare(proposalRank(left), proposalRank(right));
		if (rank != 0) {
			return rank;
		}
		int tick = Long.compare(right.observedAtTick(), left.observedAtTick());
		if (tick != 0) {
			return tick;
		}
		int observer = left.observer().id().compareTo(right.observer().id());
		if (observer != 0) {
			return observer;
		}
		return ENTITY_ORDER.compare(left.target(), right.target());
	};

	private static int proposalRank(PackTargetProposal proposal) {
		return proposal.directAttacker() && proposal.legal() ? 0 : 1;
	}

	private final Map<Long, MutablePack> packs = new LinkedHashMap<>();
	private final Map<EntityRef, Long> memberToPack = new HashMap<>();
	private long nextPackId = 1L;

	/** Forms a new pack when at least two eligible loaded members are within the join radius. */
	public Optional<PackIncumbent> formPack(
			long now,
			String levelKey,
			String speciesId,
			Collection<PackStabilityPolicy.MemberObservation> observations) {
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		Objects.requireNonNull(levelKey, "levelKey");
		Objects.requireNonNull(speciesId, "speciesId");
		Objects.requireNonNull(observations, "observations");
		List<PackStabilityPolicy.MemberObservation> available = new ArrayList<>(observations.size());
		for (PackStabilityPolicy.MemberObservation observation : observations) {
			if (observation == null) {
				throw new NullPointerException("observations must not contain null");
			}
			if (memberToPack.containsKey(observation.entity())) {
				continue;
			}
			available.add(observation);
		}
		long candidateId = nextPackId;
		Optional<PackIncumbent> formed = PackStabilityPolicy.form(candidateId, now, levelKey,
				speciesId, available);
		if (formed.isEmpty()) {
			return Optional.empty();
		}
		if (packs.size() >= MAX_PACKS) {
			evictOldestPack();
		}
		nextPackId++;
		PackIncumbent incumbent = formed.get();
		MutablePack state = new MutablePack();
		state.packId = incumbent.packId();
		state.levelKey = incumbent.levelKey();
		state.speciesId = incumbent.speciesId();
		state.alpha = incumbent.alpha();
		state.followers = new ArrayList<>(incumbent.followers());
		state.formedAtTick = incumbent.formedAtTick();
		state.alphaSinceTick = incumbent.alphaSinceTick();
		state.lastRefreshTick = incumbent.lastRefreshTick();
		state.dissolveSinceTick = incumbent.dissolveSinceTick();
		state.alphaInvalidSinceTick = -1;
		state.alphaReason = PackAlphaReason.INITIAL;
		state.status = PackStatusReason.FORMED;
		state.target = null;
		List<EntityRef> formedMembers = incumbent.members();
		for (PackStabilityPolicy.MemberObservation observation : available) {
			if (formedMembers.contains(observation.entity())) {
				state.cache.put(observation.entity(), observation);
			}
		}
		packs.put(state.packId, state);
		for (EntityRef member : incumbent.members()) {
			memberToPack.put(member, state.packId);
		}
		return Optional.of(snapshot(state));
	}

	/** Lazily refreshes one pack at most once per refresh interval unless an event triggers it. */
	public Optional<PackIncumbent> refresh(
			long now,
			long packId,
			PackRefreshTrigger trigger,
			Collection<PackStabilityPolicy.MemberObservation> observations) {
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		Objects.requireNonNull(trigger, "trigger");
		Objects.requireNonNull(observations, "observations");
		MutablePack state = packs.get(packId);
		if (state == null) {
			return Optional.empty();
		}
		if (!PackStabilityPolicy.shouldRefresh(now, state.lastRefreshTick, trigger)) {
			return Optional.of(snapshot(state));
		}
		List<PackStabilityPolicy.MemberObservation> filtered = new ArrayList<>(observations.size());
		for (PackStabilityPolicy.MemberObservation observation : observations) {
			if (observation == null) {
				throw new NullPointerException("observations must not contain null");
			}
			Long mappedPack = memberToPack.get(observation.entity());
			if (mappedPack != null && mappedPack != packId) {
				continue;
			}
			filtered.add(observation);
			state.cache.put(observation.entity(), observation);
		}
		Map<EntityRef, PackStabilityPolicy.MemberObservation> effective = new LinkedHashMap<>();
		List<EntityRef> currentMembersBeforeAlpha = state.members();
		for (EntityRef member : currentMembersBeforeAlpha) {
			PackStabilityPolicy.MemberObservation cached = state.cache.get(member);
			if (cached != null) {
				effective.put(member, cached);
			}
		}
		for (PackStabilityPolicy.MemberObservation observation : filtered) {
			effective.put(observation.entity(), observation);
		}

		PackIncumbent incumbent = snapshot(state);
		Optional<PackStabilityPolicy.MemberObservation> alphaObservation = Optional.ofNullable(
				effective.get(state.alpha));
		List<PackStabilityPolicy.MemberObservation> others = new ArrayList<>();
		for (EntityRef member : currentMembersBeforeAlpha) {
			if (member.equals(state.alpha)) {
				continue;
			}
			PackStabilityPolicy.MemberObservation observation = effective.get(member);
			if (observation != null) {
				others.add(observation);
			}
		}
		PackStabilityPolicy.PackAlphaDecision alphaDecision = PackStabilityPolicy.reconcileAlpha(
				incumbent, now, state.alphaInvalidSinceTick, alphaObservation, false, others);
		if (alphaDecision.alpha().isEmpty()) {
			removePack(packId);
			return Optional.empty();
		}
		EntityRef newAlpha = alphaDecision.alpha().get();
		if (!newAlpha.equals(state.alpha)) {
			List<EntityRef> members = new ArrayList<>(state.members());
			if (!members.contains(newAlpha)) {
				members.add(newAlpha);
			}
			List<EntityRef> nextFollowers = new ArrayList<>();
			for (EntityRef member : members) {
				if (!member.equals(newAlpha)) {
					nextFollowers.add(member);
				}
			}
			nextFollowers.sort(ENTITY_ORDER);
			state.alpha = newAlpha;
			state.followers = nextFollowers;
			state.alphaSinceTick = alphaDecision.alphaSinceTick();
			state.alphaInvalidSinceTick = -1;
		} else {
			state.alphaInvalidSinceTick = alphaDecision.invalidSinceTick();
		}
		state.alphaReason = alphaDecision.reason();

		List<EntityRef> currentMembers = state.members();
		PackStabilityPolicy.PackMembershipDecision membership =
				PackStabilityPolicy.reconcileMembership(now, state.levelKey, state.speciesId,
						state.alpha, currentMembers, state.leaveSince, state.dissolveSinceTick,
						effective.values());
		if (membership.status() == PackStatusReason.DISSOLVED) {
			removePack(packId);
			return Optional.empty();
		}
		List<EntityRef> oldMembers = state.members();
		state.followers = new ArrayList<>(membership.followers());
		state.dissolveSinceTick = membership.dissolveSinceTick();
		state.status = membership.status();
		state.lastRefreshTick = now;
		state.leaveSince.clear();
		state.leaveSince.putAll(membership.leaveSinceTicks());
		List<EntityRef> newMembers = state.members();
		for (EntityRef old : oldMembers) {
			if (!newMembers.contains(old)) {
				memberToPack.remove(old, packId);
			}
		}
		state.cache.keySet().removeIf(member -> !newMembers.contains(member));
		for (EntityRef member : newMembers) {
			memberToPack.put(member, packId);
		}
		return Optional.of(snapshot(state));
	}

	/** Records an immediate damage/health update into cached member state. */
	public void recordDamage(EntityRef member, long now, double healthFraction) {
		Objects.requireNonNull(member, "member");
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		if (!Double.isFinite(healthFraction) || healthFraction < 0.0 || healthFraction > 1.0) {
			throw new IllegalArgumentException("healthFraction must be in [0, 1]");
		}
		MutablePack state = stateOf(member);
		if (state == null) {
			return;
		}
		PackStabilityPolicy.MemberObservation cached = state.cache.get(member);
		if (cached == null) {
			return;
		}
		state.cache.put(member, new PackStabilityPolicy.MemberObservation(cached.entity(),
				cached.position(), healthFraction, cached.profile(), cached.levelKey(),
				cached.loaded()));
	}

	/** Alias for {@link #recordDamage(EntityRef, long, double)}. */
	public void healthChanged(EntityRef member, long now, double healthFraction) {
		recordDamage(member, now, healthFraction);
	}

	/** Marks a cached member observation as unloaded so grace timers can start. */
	public void recordUnload(EntityRef member, long now) {
		Objects.requireNonNull(member, "member");
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		MutablePack state = stateOf(member);
		if (state == null) {
			return;
		}
		PackStabilityPolicy.MemberObservation cached = state.cache.get(member);
		if (cached == null) {
			return;
		}
		state.cache.put(member, new PackStabilityPolicy.MemberObservation(cached.entity(),
				cached.position(), cached.healthFraction(), cached.profile(), cached.levelKey(),
				false));
	}

	/** Records a fresh member observation into the pack cache without a refresh pass. */
	public void recordObservation(long packId, PackStabilityPolicy.MemberObservation observation) {
		Objects.requireNonNull(observation, "observation");
		MutablePack state = packs.get(packId);
		if (state == null || !state.members().contains(observation.entity())) {
			return;
		}
		state.cache.put(observation.entity(), observation);
	}

	/** Removes a member from its pack, replacing an alpha when possible and tracking dissolution. */
	public void removeMember(EntityRef member, long now) {
		Objects.requireNonNull(member, "member");
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		Long packId = memberToPack.get(member);
		if (packId == null) {
			return;
		}
		MutablePack state = packs.get(packId);
		if (state == null) {
			memberToPack.remove(member);
			return;
		}
		if (member.equals(state.alpha)) {
			PackStabilityPolicy.MemberObservation replacement = null;
			for (EntityRef follower : state.followers) {
				PackStabilityPolicy.MemberObservation cached = state.cache.get(follower);
				if (cached == null || !cached.loaded()) {
					continue;
				}
				if (replacement == null
						|| cached.healthFraction() > replacement.healthFraction()
						|| (cached.healthFraction() == replacement.healthFraction()
								&& ENTITY_ORDER.compare(cached.entity(), replacement.entity()) < 0)) {
					replacement = cached;
				}
			}
			state.followers.remove(member);
			if (replacement == null) {
				removePack(packId);
				return;
			}
			state.alpha = replacement.entity();
			state.followers.remove(replacement.entity());
			state.followers.sort(ENTITY_ORDER);
			state.alphaSinceTick = now;
			state.alphaReason = PackAlphaReason.CHANGED_ALPHA_LOST;
			state.alphaInvalidSinceTick = -1;
			state.cache.remove(member);
			memberToPack.remove(member);
		} else {
			state.followers.remove(member);
			state.cache.remove(member);
			state.leaveSince.remove(member);
			memberToPack.remove(member);
		}
		if (state.size() < 2) {
			if (state.dissolveSinceTick < 0) {
				state.dissolveSinceTick = now;
			}
			state.status = PackStatusReason.PENDING_DISSOLVE;
		}
	}

	/** Resolves pending dissolves whose grace has elapsed. */
	public void pruneDissolves(long now) {
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		List<Long> expired = new ArrayList<>();
		for (MutablePack state : packs.values()) {
			if (state.status == PackStatusReason.PENDING_DISSOLVE && state.dissolveSinceTick >= 0
					&& now - state.dissolveSinceTick >= PackStabilityPolicy.PACK_DISSOLVE_GRACE_TICKS) {
				expired.add(state.packId);
			}
		}
		for (Long packId : expired) {
			removePack(packId);
		}
	}

	/** Stores a bounded target proposal for the pack. */
	public void addTargetProposal(long packId, PackTargetProposal proposal) {
		Objects.requireNonNull(proposal, "proposal");
		MutablePack state = packs.get(packId);
		if (state == null) {
			return;
		}
		state.proposals.add(proposal);
		state.proposals.sort(PROPOSAL_ORDER);
		while (state.proposals.size() > MAX_PACK_TARGET_PROPOSALS) {
			state.proposals.remove(state.proposals.size() - 1);
		}
	}

	/**
	 * Stores a refreshed proposal for the same observer+target, replacing any prior stored
	 * entry so direct-attacker updates do not duplicate or stay stale. Legal direct-attacker
	 * proposals remain ordered ahead of the newer-prey cap.
	 */
	public void replaceTargetProposal(long packId, PackTargetProposal proposal) {
		Objects.requireNonNull(proposal, "proposal");
		MutablePack state = packs.get(packId);
		if (state == null) {
			return;
		}
		state.proposals.removeIf(existing -> existing.observer().id().equals(proposal.observer().id())
				&& existing.target().id().equals(proposal.target().id()));
		addTargetProposal(packId, proposal);
	}

	/** Resolves the pack's shared target using stored and additional proposals. */
	public PackTargetIncumbentPolicy.PackTargetDecision resolveTarget(
			long now,
			long packId,
			boolean alphaRefresh,
			Optional<PackTargetIncumbentPolicy.TargetObservation> observation,
			Collection<PackTargetProposal> extraProposals) {
		Objects.requireNonNull(observation, "observation");
		Objects.requireNonNull(extraProposals, "extraProposals");
		MutablePack state = packs.get(packId);
		if (state == null) {
			return new PackTargetIncumbentPolicy.PackTargetDecision(Optional.empty(),
					PackTargetReason.NONE, false);
		}
		List<PackTargetProposal> combined = new ArrayList<>(state.proposals);
		for (PackTargetProposal proposal : extraProposals) {
			if (proposal == null) {
				throw new NullPointerException("extraProposals must not contain null");
			}
			combined.add(proposal);
		}
		PackStabilityPolicy.MemberObservation alphaObs = state.cache.get(state.alpha);
		if (alphaObs == null) {
			return new PackTargetIncumbentPolicy.PackTargetDecision(
					Optional.ofNullable(state.target), PackTargetReason.NONE, false);
		}
		PackTargetIncumbentPolicy.PackTargetDecision decision =
				PackTargetIncumbentPolicy.resolve(now, alphaRefresh, alphaObs.position(),
						Optional.ofNullable(state.target), observation, combined);
		state.target = decision.incumbent().orElse(null);
		if (alphaRefresh) {
			state.proposals.clear();
		}
		return decision;
	}

	/** Resolves the pack's shared target using stored proposals only. */
	public PackTargetIncumbentPolicy.PackTargetDecision resolveTarget(
			long now,
			long packId,
			boolean alphaRefresh,
			Optional<PackTargetIncumbentPolicy.TargetObservation> observation) {
		return resolveTarget(now, packId, alphaRefresh, observation, List.of());
	}

	/** Applies a direct-attacker proposal immediately. */
	public PackTargetIncumbentPolicy.PackTargetDecision reportDirectAttacker(
			long now,
			long packId,
			PackTargetProposal proposal,
			Optional<PackTargetIncumbentPolicy.TargetObservation> observation) {
		Objects.requireNonNull(proposal, "proposal");
		return resolveTarget(now, packId, false, observation, List.of(proposal));
	}

	/**
	 * Clears the pack's shared target when the final legality gate rejects it.
	 *
	 * <p>Only the pack containing {@code member} is touched; other packs are untouched.
	 * Stored target proposals for the rejected target are dropped in the same bounded
	 * pass so the target cannot be immediately reacquired from stale proposals. No world
	 * queries, cross-pack scans, or new persistent state are added.
	 */
	public void invalidateTarget(EntityRef member, EntityRef target, long now) {
		Objects.requireNonNull(member, "member");
		Objects.requireNonNull(target, "target");
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		MutablePack state = stateOf(member);
		if (state == null) {
			return;
		}
		if (state.target != null && state.target.target().equals(target)) {
			state.target = null;
		}
		state.proposals.removeIf(proposal -> proposal.target().equals(target));
	}

	/** Returns an immutable snapshot of one pack. */
	public Optional<PackIncumbent> snapshot(long packId) {
		MutablePack state = packs.get(packId);
		return state == null ? Optional.empty() : Optional.of(snapshot(state));
	}

	/** Returns immutable snapshots of all tracked packs in stable pack-id order. */
	public List<PackIncumbent> snapshots() {
		List<Long> ids = new ArrayList<>(packs.keySet());
		ids.sort(Long::compareTo);
		List<PackIncumbent> result = new ArrayList<>(ids.size());
		for (Long id : ids) {
			result.add(snapshot(packs.get(id)));
		}
		return List.copyOf(result);
	}

	public Optional<Long> packIdOf(EntityRef member) {
		Objects.requireNonNull(member, "member");
		return Optional.ofNullable(memberToPack.get(member));
	}

	public int packCount() {
		return packs.size();
	}

	public int trackedMembers() {
		return memberToPack.size();
	}

	public int proposalCount(long packId) {
		MutablePack state = packs.get(packId);
		return state == null ? 0 : state.proposals.size();
	}

	/** Builds the pack explanation snapshot for a member. */
	public Optional<PackWhy> why(EntityRef entity) {
		Objects.requireNonNull(entity, "entity");
		MutablePack state = stateOf(entity);
		if (state == null) {
			return Optional.empty();
		}
		Optional<PackTargetAuthority> authority = Optional.empty();
		if (state.target != null) {
			authority = Optional.of(new PackTargetAuthority(state.target.target(),
					state.target.lastKnownPosition(), state.target.reason(),
					state.target.sinceTick(), state.target.leaseExpiresAtTick()));
		}
		return Optional.of(new PackWhy(state.alpha, state.alpha.equals(entity),
				state.size(), state.formedAtTick, state.status, state.alphaReason,
				state.alphaSinceTick, authority));
	}

	/** Removes a pack by id. */
	public void dissolve(long packId) {
		removePack(packId);
	}

	public void clear() {
		packs.clear();
		memberToPack.clear();
	}

	private MutablePack stateOf(EntityRef member) {
		Long packId = memberToPack.get(member);
		return packId == null ? null : packs.get(packId);
	}

	private void evictOldestPack() {
		MutablePack oldest = null;
		for (MutablePack state : packs.values()) {
			if (oldest == null
					|| state.lastRefreshTick < oldest.lastRefreshTick
					|| (state.lastRefreshTick == oldest.lastRefreshTick
							&& state.packId < oldest.packId)) {
				oldest = state;
			}
		}
		if (oldest != null) {
			removePack(oldest.packId);
		}
	}

	private void removePack(long packId) {
		MutablePack state = packs.remove(packId);
		if (state == null) {
			return;
		}
		for (EntityRef member : state.members()) {
			memberToPack.remove(member, packId);
		}
	}

	private static PackIncumbent snapshot(MutablePack state) {
		return new PackIncumbent(state.packId, state.levelKey, state.speciesId, state.alpha,
				List.copyOf(state.followers), state.formedAtTick, state.alphaSinceTick,
				state.lastRefreshTick, state.dissolveSinceTick);
	}

	private static final class MutablePack {
		private long packId;
		private String levelKey;
		private String speciesId;
		private EntityRef alpha;
		private List<EntityRef> followers = new ArrayList<>();
		private long formedAtTick;
		private long alphaSinceTick;
		private long lastRefreshTick;
		private long dissolveSinceTick = -1;
		private long alphaInvalidSinceTick = -1;
		private PackAlphaReason alphaReason = PackAlphaReason.INITIAL;
		private PackStatusReason status = PackStatusReason.FORMED;
		private PackTargetIncumbentPolicy.PackTargetIncumbent target;
		private final List<PackTargetProposal> proposals = new ArrayList<>();
		private final Map<EntityRef, Long> leaveSince = new HashMap<>();
		private final Map<EntityRef, PackStabilityPolicy.MemberObservation> cache = new HashMap<>();

		private List<EntityRef> members() {
			List<EntityRef> all = new ArrayList<>(followers.size() + 1);
			all.add(alpha);
			all.addAll(followers);
			return all;
		}

		private int size() {
			return followers.size() + 1;
		}
	}
}
