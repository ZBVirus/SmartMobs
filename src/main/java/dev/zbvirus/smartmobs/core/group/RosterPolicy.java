package dev.zbvirus.smartmobs.core.group;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Vec3;

/**
 * Pure leader command-roster stability policy.
 *
 * <p>Members join within the leader command radius. Existing members are retained with a
 * 4-block leave hysteresis or a 40-tick unloaded/unseen grace. Incumbents are never
 * displaced by newcomers; vacancies fill in deterministic distance/UUID/kind order.
 */
public final class RosterPolicy {
	/** Maximum command roster size. */
	public static final int ROSTER_MAX_MEMBERS = 12;

	/** Refresh cadence hint in ticks. */
	public static final int ROSTER_REFRESH_TICKS = 20;

	/** Leave hysteresis in blocks beyond the command radius. */
	public static final double ROSTER_LEAVE_HYSTERESIS_BLOCKS = 4.0;

	/** Grace in ticks for an unloaded or unseen incumbent. */
	public static final int ROSTER_LEAVE_GRACE_TICKS = 40;

	private static final Comparator<EntityRef> ENTITY_ORDER = Comparator
			.comparing((EntityRef ref) -> ref.id())
			.thenComparingInt(ref -> ref.kind().ordinal());

	private RosterPolicy() {
	}

	/**
	 * Roster member state.
	 *
	 * @param member member reference
	 * @param joinedAtTick game time when the member joined the roster
	 * @param unseenSinceTick first tick the member was unseen/unloaded, or {@code -1}
	 */
	public record RosterMember(EntityRef member, long joinedAtTick, long unseenSinceTick) {
		public RosterMember {
			Objects.requireNonNull(member, "member");
			if (joinedAtTick < 0) {
				throw new IllegalArgumentException("joinedAtTick must be non-negative");
			}
			if (unseenSinceTick < -1) {
				throw new IllegalArgumentException("unseenSinceTick must be >= -1");
			}
		}
	}

	/**
	 * Caller-supplied observed member state.
	 *
	 * @param member member reference
	 * @param position current position
	 * @param eligible whether the member is alive, adult/valid, not tamed/protected
	 * @param loaded whether the member is currently loaded/seen
	 * @param structuralLeader whether the entity is a structural leader (never a follower)
	 */
	public record MemberInput(
			EntityRef member,
			Vec3 position,
			boolean eligible,
			boolean loaded,
			boolean structuralLeader) {
		public MemberInput {
			Objects.requireNonNull(member, "member");
			Objects.requireNonNull(position, "position");
		}
	}

	/** Roster reconciliation result. */
	public record RosterResult(
			List<RosterMember> members,
			List<EntityRef> joined,
			List<EntityRef> left,
			boolean changed) {
		public RosterResult {
			members = List.copyOf(Objects.requireNonNull(members, "members"));
			joined = List.copyOf(Objects.requireNonNull(joined, "joined"));
			left = List.copyOf(Objects.requireNonNull(left, "left"));
		}
	}

	/**
	 * Reconciles one leader roster.
	 *
	 * @param leader assigned leader
	 * @param leaderPosition leader position
	 * @param commandRadius leader command radius in blocks
	 * @param now current game time
	 * @param incumbents current roster members
	 * @param observed observed member states (loaded or unloaded)
	 * @return updated roster
	 */
	public static RosterResult reconcile(
			EntityRef leader,
			Vec3 leaderPosition,
			double commandRadius,
			long now,
			List<RosterMember> incumbents,
			Collection<MemberInput> observed) {
		Objects.requireNonNull(leader, "leader");
		Objects.requireNonNull(leaderPosition, "leaderPosition");
		if (!Double.isFinite(commandRadius) || commandRadius < 0.0) {
			throw new IllegalArgumentException("commandRadius must be finite and non-negative");
		}
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		Objects.requireNonNull(incumbents, "incumbents");
		Objects.requireNonNull(observed, "observed");

		Map<EntityRef, MemberInput> inputs = new LinkedHashMap<>();
		for (MemberInput input : observed) {
			if (input == null) {
				throw new NullPointerException("observed must not contain null");
			}
			inputs.putIfAbsent(input.member(), input);
		}

		Set<EntityRef> incumbentIds = new LinkedHashSet<>();
		for (RosterMember member : incumbents) {
			if (member == null) {
				throw new NullPointerException("incumbents must not contain null");
			}
			if (!incumbentIds.add(member.member())) {
				throw new IllegalArgumentException("incumbent roster members must be unique");
			}
		}

		List<RosterMember> retained = new ArrayList<>();
		Set<EntityRef> retainedIds = new LinkedHashSet<>();
		Set<EntityRef> left = new LinkedHashSet<>();

		for (RosterMember incumbent : incumbents) {
			EntityRef member = incumbent.member();
			if (member.equals(leader)) {
				left.add(member);
				continue;
			}
			MemberInput input = inputs.get(member);
			if (input != null) {
				if (input.structuralLeader() || !input.eligible()) {
					left.add(member);
					continue;
				}
				if (!input.loaded()) {
					RosterMember graced = applyUnseenGrace(incumbent, now);
					if (graced == null) {
						left.add(member);
					} else {
						retained.add(graced);
						retainedIds.add(member);
					}
					continue;
				}
				double distance = leaderPosition.distance(input.position());
				if (distance <= commandRadius + ROSTER_LEAVE_HYSTERESIS_BLOCKS) {
					retained.add(new RosterMember(member, incumbent.joinedAtTick(), -1));
					retainedIds.add(member);
				} else {
					left.add(member);
				}
			} else {
				RosterMember graced = applyUnseenGrace(incumbent, now);
				if (graced == null) {
					left.add(member);
				} else {
					retained.add(graced);
					retainedIds.add(member);
				}
			}
		}

		List<Candidate> candidates = new ArrayList<>();
		for (MemberInput input : inputs.values()) {
			EntityRef member = input.member();
			if (member.equals(leader) || input.structuralLeader() || !input.eligible()
					|| !input.loaded() || retainedIds.contains(member)) {
				continue;
			}
			double distance = leaderPosition.distance(input.position());
			if (distance <= commandRadius) {
				candidates.add(new Candidate(member, distance));
			}
		}
		candidates.sort((leftCandidate, rightCandidate) -> {
			int distance = Double.compare(leftCandidate.distance, rightCandidate.distance);
			if (distance != 0) {
				return distance;
			}
			return ENTITY_ORDER.compare(leftCandidate.member, rightCandidate.member);
		});

		List<RosterMember> result = new ArrayList<>(retained);
		List<EntityRef> joined = new ArrayList<>();
		for (Candidate candidate : candidates) {
			if (result.size() >= ROSTER_MAX_MEMBERS) {
				break;
			}
			result.add(new RosterMember(candidate.member, now, -1));
			joined.add(candidate.member);
		}

		boolean changed = !joined.isEmpty() || !left.isEmpty();
		return new RosterResult(result, joined, new ArrayList<>(left), changed);
	}

	private static RosterMember applyUnseenGrace(RosterMember incumbent, long now) {
		long since = incumbent.unseenSinceTick() >= 0 ? incumbent.unseenSinceTick() : now;
		if (now - since >= ROSTER_LEAVE_GRACE_TICKS) {
			return null;
		}
		return new RosterMember(incumbent.member(), incumbent.joinedAtTick(), since);
	}

	/** Returns whether the entity is currently on the roster. */
	public static boolean isMember(List<RosterMember> roster, EntityRef member) {
		Objects.requireNonNull(roster, "roster");
		Objects.requireNonNull(member, "member");
		for (RosterMember entry : roster) {
			if (entry.member().equals(member)) {
				return true;
			}
		}
		return false;
	}

	/** A member receives leader orders only when it is on the issuing leader's roster. */
	public static boolean receivesOrders(
			EntityRef member,
			EntityRef assignedLeader,
			EntityRef orderIssuer,
			List<RosterMember> roster) {
		Objects.requireNonNull(member, "member");
		Objects.requireNonNull(assignedLeader, "assignedLeader");
		Objects.requireNonNull(orderIssuer, "orderIssuer");
		return assignedLeader.equals(orderIssuer) && isMember(roster, member);
	}

	private static final class Candidate {
		private final EntityRef member;
		private final double distance;

		private Candidate(EntityRef member, double distance) {
			this.member = member;
			this.distance = distance;
		}
	}
}
