package dev.zbvirus.smartmobs.core.pack;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupView;
import dev.zbvirus.smartmobs.core.api.KnowledgeBoard;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.ThreatFact;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.leader.LeaderKnowledgePolicy;

/**
 * Pack coordination helpers and an event-driven, bounded pack cache.
 *
 * <p>Follower sightings are reported into the shared {@link KnowledgeBoard} so the alpha can
 * know a target without line of sight. Packs reuse fitting coordinated rules through
 * {@link PackGroup#toGroupView()} but explicitly disallow creeper demolition.
 */
public final class PackCoordinator {
	/** Maximum tracked pack memberships in one coordinator instance. */
	public static final int MAX_TRACKED_MEMBERS = 1024;

	private final Map<EntityRef, PackGroup> packsByMember;

	public PackCoordinator() {
		this.packsByMember = new LinkedHashMap<>(64, 0.75f, true) {
			private static final long serialVersionUID = 1L;

			@Override
			protected boolean removeEldestEntry(Map.Entry<EntityRef, PackGroup> eldest) {
				return size() > MAX_TRACKED_MEMBERS;
			}
		};
	}

	/** Forms a pack snapshot from an anchor candidate and local candidates. */
	public static Optional<PackGroup> formPack(
			PackCandidate anchor,
			Collection<PackCandidate> candidates,
			double radius) {
		Objects.requireNonNull(anchor, "anchor");
		Objects.requireNonNull(candidates, "candidates");
		Optional<EntityRef> alpha = PackAlphaPolicy.selectAlpha(anchor, candidates, radius);
		if (alpha.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(new PackGroup(
				alpha.get(),
				PackAlphaPolicy.selectFollowers(anchor, candidates, radius),
				anchor.levelKey(),
				anchor.speciesId()));
	}

	/**
	 * Recomputes and caches the pack containing the anchor members. Call only on damage,
	 * health change, or scheduler pass, never per tick.
	 */
	public Optional<PackGroup> refresh(
			PackCandidate anchor,
			Collection<PackCandidate> candidates,
			double radius) {
		Objects.requireNonNull(anchor, "anchor");
		Objects.requireNonNull(candidates, "candidates");
		Optional<PackGroup> formed = formPack(anchor, candidates, radius);
		// Remove stale mappings for every candidate in this local refresh window.
		packsByMember.remove(anchor.entity());
		for (PackCandidate candidate : candidates) {
			if (candidate == null) {
				throw new NullPointerException("candidates must not contain null");
			}
			packsByMember.remove(candidate.entity());
		}
		if (formed.isEmpty()) {
			return Optional.empty();
		}
		PackGroup group = formed.get();
		for (EntityRef member : group.allMembers()) {
			packsByMember.put(member, group);
		}
		return Optional.of(group);
	}

	/** Returns the cached pack containing the member, if any. */
	public Optional<PackGroup> packOf(EntityRef member) {
		Objects.requireNonNull(member, "member");
		return Optional.ofNullable(packsByMember.get(member));
	}

	/** Removes a member from the bounded cache (for example on death or despawn). */
	public void remove(EntityRef member) {
		Objects.requireNonNull(member, "member");
		PackGroup group = packsByMember.remove(member);
		if (group != null) {
			packsByMember.remove(group.alpha());
			for (EntityRef follower : group.followers()) {
				packsByMember.remove(follower);
			}
		}
	}

	public void clear() {
		packsByMember.clear();
	}

	public int trackedMembers() {
		return packsByMember.size();
	}

	/** Reports a follower sighting into the shared knowledge board (alpha need not see target). */
	public static boolean reportFollowerSighting(
			KnowledgeBoard board,
			EntityRef follower,
			EntityRef target,
			Vec3 position,
			long observedAtTick,
			String levelKey,
			double confidence,
			long now,
			int staleAfterTicks) {
		return LeaderKnowledgePolicy.reportSighting(board, follower, target, position, observedAtTick,
				levelKey, confidence, now, staleAfterTicks);
	}

	/** Reports a follower sighting using the configured last-known TTL. */
	public static boolean reportFollowerSighting(
			KnowledgeBoard board,
			EntityRef follower,
			EntityRef target,
			Vec3 position,
			long observedAtTick,
			String levelKey,
			double confidence,
			long now,
			SmartMobsConfig config) {
		Objects.requireNonNull(config, "config");
		return reportFollowerSighting(board, follower, target, position, observedAtTick, levelKey,
				confidence, now, config.memoryLastKnownTicks());
	}

	/** Returns the alpha's shared target knowledge from the board. */
	public static Optional<ThreatFact> alphaKnownTarget(
			KnowledgeBoard board,
			EntityRef target,
			long now,
			int staleAfterTicks) {
		return LeaderKnowledgePolicy.leaderKnownTarget(board, target, now, staleAfterTicks);
	}

	/** Returns a group view for coordinated pack behaviors. */
	public static GroupView toGroupView(PackGroup group) {
		Objects.requireNonNull(group, "group");
		return group.toGroupView();
	}

	/** Packs never allow coordinated creeper demolition. */
	public static boolean allowsDemolition(PackGroup group) {
		Objects.requireNonNull(group, "group");
		return false;
	}
}
