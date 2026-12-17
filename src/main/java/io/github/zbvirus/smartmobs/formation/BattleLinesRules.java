package io.github.zbvirus.smartmobs.formation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The pure "front and back line" rules: member selection, the ranged standing point behind
 * the nearest melee ally, the melee centre point with distinct lateral offsets, the start
 * conditions, the end conditions and the per-level checks. No Minecraft class is involved;
 * positions, targets and the facts of the members are passed in by the server code.
 */
public final class BattleLinesRules {
	/** How far behind the nearest melee ally the ranged standing point lies, in blocks. */
	public static final double BEHIND_ALLY_DISTANCE = 2.0;
	/** A melee monster is left to vanilla when its target is within this distance, in blocks. */
	public static final double MELEE_STEER_MIN_DISTANCE = 2.5;
	/** How far the melee group's centre is nudged toward the target, in blocks. */
	public static final double TOWARD_TARGET_OFFSET = 0.5;
	/** Spacing between the lateral offsets that keep melee members off one block, in blocks. */
	public static final double LATERAL_SPACING = 0.4;
	private static final double EPSILON = 1.0e-6;

	private BattleLinesRules() {
	}

	/** A horizontal point. */
	public record Point(double x, double z) {
	}

	/** One monster sharing the group's target, with the facts the member rules need. */
	public record Member(int id, double x, double z, boolean ranged) {
	}

	/** The formation members selected nearest the target, up to the cap for each kind. */
	public record Selection(List<Member> melee, List<Member> ranged) {
		public Selection {
			melee = List.copyOf(melee);
			ranged = List.copyOf(ranged);
		}

		/** Whether the monster with this id is among the selected members of its kind. */
		public boolean contains(int id, boolean rangedKind) {
			List<Member> kind = rangedKind ? ranged : melee;
			for (Member member : kind) {
				if (member.id() == id) {
					return true;
				}
			}
			return false;
		}

		/** The other selected members of the given kind, nearest the target first. */
		public List<Member> others(int id, boolean rangedKind) {
			List<Member> kind = rangedKind ? ranged : melee;
			List<Member> others = new ArrayList<>(kind.size());
			for (Member member : kind) {
				if (member.id() != id) {
					others.add(member);
				}
			}
			return others;
		}
	}

	/**
	 * Selects the formation members from the candidates: melee and ranged are split, each
	 * kind is ordered nearest the target first (ties by id) and capped at {@code maxLineAllies}.
	 */
	public static Selection selectFormation(List<Member> candidates, double targetX, double targetZ,
			int maxLineAllies) {
		if (maxLineAllies < 1) {
			throw new IllegalArgumentException("The line ally cap must be positive: " + maxLineAllies);
		}
		List<Member> melee = new ArrayList<>();
		List<Member> ranged = new ArrayList<>();
		for (Member candidate : candidates) {
			if (candidate.ranged()) {
				ranged.add(candidate);
			} else {
				melee.add(candidate);
			}
		}
		Comparator<Member> order = Comparator
				.comparingDouble((Member member) -> distanceSq(member, targetX, targetZ))
				.thenComparingInt(Member::id);
		melee.sort(order);
		ranged.sort(order);
		return new Selection(limit(melee, maxLineAllies), limit(ranged, maxLineAllies));
	}

	private static List<Member> limit(List<Member> members, int cap) {
		if (members.size() <= cap) {
			return members;
		}
		return new ArrayList<>(members.subList(0, cap));
	}

	private static double distanceSq(Member member, double targetX, double targetZ) {
		double dx = member.x() - targetX;
		double dz = member.z() - targetZ;
		return dx * dx + dz * dz;
	}

	/**
	 * The ranged standing point: about {@link #BEHIND_ALLY_DISTANCE} blocks behind the
	 * nearest melee ally on the line from the target through the ally, so the ally stays
	 * between the ranged monster and the target, and never farther than {@code standoff}
	 * from the target. When the ally is at or beyond the standoff distance from the target
	 * there is no point behind the ally inside the standoff, so the ranged monster simply
	 * stays with the line and lets its normal ranged attack goal work. When the ally shares
	 * the target's horizontal position the direction falls back to +X.
	 */
	public static Optional<Point> rangedStandingPoint(double targetX, double targetZ, double allyX, double allyZ,
			double standoff) {
		if (!(standoff > 0.0)) {
			throw new IllegalArgumentException("The ranged standoff distance must be positive: " + standoff);
		}
		double dx = allyX - targetX;
		double dz = allyZ - targetZ;
		double distance = Math.sqrt(dx * dx + dz * dz);
		double unitX;
		double unitZ;
		if (distance < EPSILON) {
			unitX = 1.0;
			unitZ = 0.0;
			distance = 0.0;
		} else {
			unitX = dx / distance;
			unitZ = dz / distance;
		}
		if (distance >= standoff) {
			return Optional.empty();
		}
		double pointDistance = Math.min(distance + BEHIND_ALLY_DISTANCE, standoff);
		return Optional.of(new Point(targetX + unitX * pointDistance, targetZ + unitZ * pointDistance));
	}

	/**
	 * The melee group's centre point for one member: the average position of the selected
	 * melee members (including the member itself), nudged {@link #TOWARD_TARGET_OFFSET}
	 * blocks toward the target, plus a small lateral offset perpendicular to the target
	 * direction. Members are ordered by id to pick their slots, so the offsets are distinct
	 * and two members of the same group do not choose the same block.
	 */
	public static Point meleeCentrePoint(double targetX, double targetZ, List<Member> group, int subjectId) {
		if (group.isEmpty()) {
			throw new IllegalArgumentException("A melee group needs at least one member");
		}
		List<Member> ordered = new ArrayList<>(group);
		ordered.sort(Comparator.comparingInt(Member::id));
		int slot = -1;
		for (int i = 0; i < ordered.size(); i++) {
			if (ordered.get(i).id() == subjectId) {
				slot = i;
				break;
			}
		}
		if (slot < 0) {
			throw new IllegalArgumentException("The subject " + subjectId + " is not in the melee group");
		}

		double centroidX = 0.0;
		double centroidZ = 0.0;
		for (Member member : ordered) {
			centroidX += member.x();
			centroidZ += member.z();
		}
		centroidX /= ordered.size();
		centroidZ /= ordered.size();

		double dx = centroidX - targetX;
		double dz = centroidZ - targetZ;
		double length = Math.sqrt(dx * dx + dz * dz);
		double unitX;
		double unitZ;
		double towardOffset;
		if (length < EPSILON) {
			unitX = 1.0;
			unitZ = 0.0;
			towardOffset = 0.0;
		} else {
			unitX = dx / length;
			unitZ = dz / length;
			towardOffset = TOWARD_TARGET_OFFSET;
		}
		double baseX = centroidX - unitX * towardOffset;
		double baseZ = centroidZ - unitZ * towardOffset;
		double lateral = lateralOffset(slot);
		double perpendicularX = -unitZ;
		double perpendicularZ = unitX;
		return new Point(baseX + perpendicularX * lateral, baseZ + perpendicularZ * lateral);
	}

	/** The lateral offset of a member in slot order: 0, +0.4, -0.4, +0.8, -0.8, and so on. */
	public static double lateralOffset(int slot) {
		if (slot < 0) {
			throw new IllegalArgumentException("The slot must not be negative: " + slot);
		}
		if (slot == 0) {
			return 0.0;
		}
		int rank = (slot + 1) / 2;
		double sign = slot % 2 == 1 ? 1.0 : -1.0;
		return sign * rank * LATERAL_SPACING;
	}

	/**
	 * Whether a ranged monster may hold its position behind the line now: the mechanic is on,
	 * the type is not skipped, the level is at the base step or higher, the monster has a
	 * target, there is at least one melee ally sharing that target and a living leader is
	 * within the leader radius.
	 */
	public static boolean canRangedFormation(BattleLinesTuning tuning, int level, String entityTypeId,
			boolean hasTarget, boolean hasMeleeAlly, boolean hasLeader) {
		if (!tuning.enabled() || tuning.isSkipped(entityTypeId)) {
			return false;
		}
		if (level < tuning.baseLevel()) {
			return false;
		}
		return hasTarget && hasMeleeAlly && hasLeader;
	}

	/**
	 * Whether a melee monster may steer toward the group centre now: the same conditions as
	 * the ranged formation, melee cohesion switched on, at least one other melee ally with
	 * the same target in range and the target farther than its vanilla attack range so the
	 * monster is not pulled out of an attack.
	 */
	public static boolean canMeleeFormation(BattleLinesTuning tuning, int level, String entityTypeId,
			boolean hasTarget, boolean hasMeleeAlly, boolean hasLeader, double distanceToTarget) {
		if (!tuning.enabled() || tuning.isSkipped(entityTypeId) || !tuning.meleeCohesionEnabled()) {
			return false;
		}
		if (level < tuning.baseLevel()) {
			return false;
		}
		if (!(hasTarget && hasMeleeAlly && hasLeader)) {
			return false;
		}
		return distanceToTarget > MELEE_STEER_MIN_DISTANCE;
	}

	/**
	 * Why an active formation member stops being steered now, or null if it continues. The
	 * order gives priority to the mechanic or cohesion being off, the monster leaving or
	 * dying, losing its target or leader, losing its ally or place in the formation, being in
	 * melee attack range, the vanilla ranged goal being busy and the line lying outside the
	 * standoff distance.
	 */
	public static BattleLinesEnd endReason(BattleLinesTuning tuning, boolean ranged, boolean alive, boolean inLevel,
			boolean hasTarget, boolean hasLeader, boolean hasAlly, boolean selected, boolean inAttackRange,
			boolean vanillaBusy, boolean outOfStandoff) {
		if (!tuning.enabled()) {
			return BattleLinesEnd.DISABLED;
		}
		if (!inLevel) {
			return BattleLinesEnd.LEFT_LEVEL;
		}
		if (!alive) {
			return BattleLinesEnd.DIED;
		}
		if (!hasTarget) {
			return BattleLinesEnd.NO_TARGET;
		}
		if (!hasLeader) {
			return BattleLinesEnd.NO_LEADER;
		}
		if (!ranged && !tuning.meleeCohesionEnabled()) {
			return BattleLinesEnd.COHESION_OFF;
		}
		if (!hasAlly) {
			return BattleLinesEnd.NO_ALLY;
		}
		if (!selected) {
			return BattleLinesEnd.NOT_SELECTED;
		}
		if (inAttackRange) {
			return BattleLinesEnd.IN_ATTACK_RANGE;
		}
		if (vanillaBusy) {
			return BattleLinesEnd.VANILLA_BUSY;
		}
		if (outOfStandoff) {
			return BattleLinesEnd.OUT_OF_STANDOFF;
		}
		return null;
	}

	/** Whether ending for this reason must stop the navigation move the formation issued. */
	public static boolean stopsNavigation(BattleLinesEnd end) {
		return switch (end) {
			case DISABLED, NO_TARGET, NO_LEADER, COHESION_OFF, NO_ALLY, NOT_SELECTED -> true;
			case LEFT_LEVEL, DIED, IN_ATTACK_RANGE, VANILLA_BUSY, OUT_OF_STANDOFF -> false;
		};
	}
}
