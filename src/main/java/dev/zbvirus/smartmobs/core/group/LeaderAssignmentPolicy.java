package dev.zbvirus.smartmobs.core.group;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.OrganizationProfile;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.LeaderAssignmentReason;

/**
 * Pure leader-assignment stability policy with incumbent retention, switch grace, and
 * bounded loss grace.
 *
 * <p>A structural leader always self-assigns and is never a follower. Callers supply the
 * eligible loaded leader options (each carrying its cluster tier and current assignment
 * radius) and the hard-clear flag for the incumbent. The policy never queries the world.
 */
public final class LeaderAssignmentPolicy {
	/** Minimum incumbent tenure before a closer challenger may switch leadership assignment. */
	public static final int LEADER_SWITCH_GRACE_TICKS = 20;

	/** Challenger must be at most 80% of the incumbent distance to switch. */
	public static final double LEADER_SWITCH_MARGIN = 0.20;

	/** Grace in ticks for an incumbent that is out of range or unloaded. */
	public static final int LEADER_LOSS_GRACE_TICKS = 40;

	private LeaderAssignmentPolicy() {
	}

	/**
	 * Incumbent leader assignment state.
	 *
	 * @param leader assigned leader
	 * @param sinceTick game time when the assignment began
	 * @param invalidSinceTick first tick the incumbent became invalid, or {@code -1} when valid
	 * @param tier organization tier of the leader's cluster
	 */
	public record Incumbent(EntityRef leader, long sinceTick, long invalidSinceTick, int tier) {
		public Incumbent {
			Objects.requireNonNull(leader, "leader");
			if (sinceTick < 0) {
				throw new IllegalArgumentException("sinceTick must be non-negative");
			}
			if (invalidSinceTick < -1) {
				throw new IllegalArgumentException("invalidSinceTick must be >= -1");
			}
			if (tier < 0 || tier > OrganizationProfile.MAX_TIER) {
				throw new IllegalArgumentException("tier must be in [0, " + OrganizationProfile.MAX_TIER + "]");
			}
		}

		public boolean graceActive() {
			return invalidSinceTick >= 0;
		}
	}

	/**
	 * Caller-supplied eligible loaded leader option.
	 *
	 * @param candidate leader candidate with level and last known position
	 * @param tier organization tier of the leader's current cluster
	 * @param assignmentRadius shared-knowledge radius of the leader's current cluster
	 */
	public record Option(LeaderCandidate candidate, int tier, double assignmentRadius) {
		public Option {
			Objects.requireNonNull(candidate, "candidate");
			if (tier < 1 || tier > OrganizationProfile.MAX_TIER) {
				throw new IllegalArgumentException("tier must be in [1, " + OrganizationProfile.MAX_TIER + "]");
			}
			if (!Double.isFinite(assignmentRadius) || assignmentRadius < 0.0) {
				throw new IllegalArgumentException("assignmentRadius must be finite and non-negative");
			}
		}
	}

	/**
	 * Assignment decision for one resolve tick.
	 *
	 * @param incumbent resulting incumbent when assigned
	 * @param reason assignment reason
	 * @param changed whether the assignment state changed (identity, tier, or grace state)
	 */
	public record Decision(Optional<Incumbent> incumbent, LeaderAssignmentReason reason, boolean changed) {
		public Decision {
			Objects.requireNonNull(incumbent, "incumbent");
			Objects.requireNonNull(reason, "reason");
		}
	}

	/** Self-assignment decision for a structural leader. */
	public static Decision selfAssign(EntityRef self, long now, int tier) {
		Objects.requireNonNull(self, "self");
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		return new Decision(Optional.of(new Incumbent(self, now, -1, tier)),
				LeaderAssignmentReason.SELF, true);
	}

	/**
	 * Resolves leader assignment for one follower tick.
	 *
	 * @param self inspected entity
	 * @param selfPosition current position of {@code self}
	 * @param levelKey self dimension/level key
	 * @param now current game time
	 * @param incumbent current assignment when present
	 * @param selfIsStructuralLeader whether {@code self} is a structural leader
	 * @param selfTier tier to record when self-leading
	 * @param incumbentHardInvalid whether the incumbent is dead, removed, tamed, protected,
	 *        configured off, or out of eligibility (immediate hard clear)
	 * @param options loaded eligible same-level leader options with their current radii
	 * @return assignment decision
	 */
	public static Decision reconcile(
			EntityRef self,
			Vec3 selfPosition,
			String levelKey,
			long now,
			Optional<Incumbent> incumbent,
			boolean selfIsStructuralLeader,
			int selfTier,
			boolean incumbentHardInvalid,
			Collection<Option> options) {
		Objects.requireNonNull(self, "self");
		Objects.requireNonNull(selfPosition, "selfPosition");
		Objects.requireNonNull(levelKey, "levelKey");
		if (levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
		if (now < 0) {
			throw new IllegalArgumentException("now must be non-negative");
		}
		Objects.requireNonNull(incumbent, "incumbent");
		Objects.requireNonNull(options, "options");
		if (selfIsStructuralLeader && (selfTier < 1 || selfTier > OrganizationProfile.MAX_TIER)) {
			throw new IllegalArgumentException("selfTier must be in [1, " + OrganizationProfile.MAX_TIER + "]");
		}
		List<Option> ordered = validatedOptions(options);

		if (selfIsStructuralLeader) {
			Incumbent existing = incumbent.orElse(null);
			if (existing != null && existing.leader().equals(self) && existing.tier() == selfTier
					&& existing.invalidSinceTick() == -1) {
				return new Decision(Optional.of(existing), LeaderAssignmentReason.SELF, false);
			}
			return new Decision(Optional.of(new Incumbent(self, now, -1, selfTier)),
					LeaderAssignmentReason.SELF, true);
		}

		Incumbent current = incumbent.orElse(null);
		if (current == null) {
			Optional<Selected> best = selectNearest(self, selfPosition, levelKey, null, ordered);
			if (best.isPresent()) {
				return new Decision(Optional.of(new Incumbent(best.get().option.candidate().leader(), now, -1,
						best.get().option.tier())), LeaderAssignmentReason.INITIAL, true);
			}
			return new Decision(Optional.empty(), LeaderAssignmentReason.NONE, false);
		}

		boolean hardInvalid = incumbentHardInvalid || current.leader().equals(self);
		if (hardInvalid) {
			if (current.leader().equals(self) && selfIsStructuralLeader) {
				// Unreachable: handled above, kept for clarity.
				return new Decision(Optional.of(new Incumbent(self, now, -1, selfTier)),
						LeaderAssignmentReason.SELF, true);
			}
			return reassign(self, selfPosition, levelKey, now, ordered, current.leader(),
					LeaderAssignmentReason.SWITCHED, LeaderAssignmentReason.LOST);
		}

		Selected incumbentOption = findOption(current.leader(), selfPosition, ordered);
		if (incumbentOption != null) {
			boolean loaded = incumbentOption.option.candidate().levelKey().equals(levelKey);
			boolean inRange = loaded && incumbentOption.distanceSquared <= square(
					incumbentOption.option.assignmentRadius());
			if (inRange) {
				boolean changed = current.invalidSinceTick() != -1 || current.tier() != incumbentOption.option.tier();
				Incumbent valid = new Incumbent(current.leader(), current.sinceTick(), -1,
						incumbentOption.option.tier());
				long tenure = now - current.sinceTick();
				if (tenure >= LEADER_SWITCH_GRACE_TICKS) {
					Optional<Selected> challenger = selectNearest(self, selfPosition, levelKey,
							current.leader(), ordered);
					if (challenger.isPresent()) {
						double challengerDistance = Math.sqrt(challenger.get().distanceSquared);
						double incumbentDistance = Math.sqrt(incumbentOption.distanceSquared);
						double threshold = incumbentDistance * (1.0 - LEADER_SWITCH_MARGIN);
						if (challengerDistance < incumbentDistance && challengerDistance <= threshold) {
							return new Decision(Optional.of(new Incumbent(
									challenger.get().option.candidate().leader(), now, -1,
									challenger.get().option.tier())), LeaderAssignmentReason.SWITCHED, true);
						}
					}
				}
				return new Decision(Optional.of(valid), LeaderAssignmentReason.RETAINED, changed);
			}
			return applyGrace(self, selfPosition, levelKey, now, current, ordered,
					LeaderAssignmentReason.OUT_OF_RANGE_GRACE);
		}
		return applyGrace(self, selfPosition, levelKey, now, current, ordered,
				LeaderAssignmentReason.UNLOADED_GRACE);
	}

	private static Decision applyGrace(
			EntityRef self,
			Vec3 selfPosition,
			String levelKey,
			long now,
			Incumbent current,
			List<Option> options,
			LeaderAssignmentReason graceReason) {
		long invalidSince = current.invalidSinceTick() >= 0 ? current.invalidSinceTick() : now;
		if (now - invalidSince >= LEADER_LOSS_GRACE_TICKS) {
			return reassign(self, selfPosition, levelKey, now, options, current.leader(),
					LeaderAssignmentReason.SWITCHED, LeaderAssignmentReason.LOST);
		}
		boolean changed = current.invalidSinceTick() != invalidSince;
		Incumbent grace = new Incumbent(current.leader(), current.sinceTick(), invalidSince, current.tier());
		return new Decision(Optional.of(grace), graceReason, changed);
	}

	private static Decision reassign(
			EntityRef self,
			Vec3 selfPosition,
			String levelKey,
			long now,
			List<Option> options,
			EntityRef excludeLeader,
			LeaderAssignmentReason switchReason,
			LeaderAssignmentReason lostReason) {
		Optional<Selected> best = selectNearest(self, selfPosition, levelKey, excludeLeader, options);
		if (best.isPresent()) {
			return new Decision(Optional.of(new Incumbent(best.get().option.candidate().leader(), now, -1,
					best.get().option.tier())), switchReason, true);
		}
		return new Decision(Optional.empty(), lostReason, true);
	}

	private static List<Option> validatedOptions(Collection<Option> options) {
		List<Option> list = new ArrayList<>(options.size());
		for (Option option : options) {
			if (option == null) {
				throw new NullPointerException("options must not contain null");
			}
			list.add(option);
		}
		return list;
	}

	private static Optional<Selected> selectNearest(
			EntityRef self,
			Vec3 selfPosition,
			String levelKey,
			EntityRef excludeLeader,
			List<Option> options) {
		List<Selected> candidates = new ArrayList<>();
		for (Option option : options) {
			if (!option.candidate().levelKey().equals(levelKey)) {
				continue;
			}
			if (option.candidate().leader().equals(self)) {
				continue;
			}
			if (excludeLeader != null && option.candidate().leader().equals(excludeLeader)) {
				continue;
			}
			double distanceSquared = selfPosition.distanceSquared(option.candidate().position());
			if (distanceSquared > square(option.assignmentRadius())) {
				continue;
			}
			candidates.add(new Selected(option, distanceSquared));
		}
		if (candidates.isEmpty()) {
			return Optional.empty();
		}
		candidates.sort((left, right) -> {
			int distance = Double.compare(left.distanceSquared, right.distanceSquared);
			if (distance != 0) {
				return distance;
			}
			int uuid = left.option.candidate().leader().id()
					.compareTo(right.option.candidate().leader().id());
			if (uuid != 0) {
				return uuid;
			}
			return Integer.compare(left.option.candidate().leader().kind().ordinal(),
					right.option.candidate().leader().kind().ordinal());
		});
		return Optional.of(candidates.get(0));
	}

	private static Selected findOption(EntityRef leader, Vec3 selfPosition, List<Option> options) {
		for (Option option : options) {
			if (option.candidate().leader().equals(leader)) {
				return new Selected(option, selfPosition.distanceSquared(option.candidate().position()));
			}
		}
		return null;
	}

	private static double square(double value) {
		return value * value;
	}

	private static final class Selected {
		private final Option option;
		private final double distanceSquared;

		private Selected(Option option, double distanceSquared) {
			this.option = option;
			this.distanceSquared = distanceSquared;
		}
	}
}
