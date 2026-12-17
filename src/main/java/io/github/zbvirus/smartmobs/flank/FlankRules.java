package io.github.zbvirus.smartmobs.flank;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The pure flanking and encircling rules: slot angles, the approach point around the
 * target, the safe-candidate fallback, member selection and caps, start and end conditions
 * and per-level checks. No Minecraft class is involved; positions, targets, danger facts
 * and leader facts are passed in by the server code.
 */
public final class FlankRules {
	/** The pressure level below which flanking never runs. */
	public static final int MIN_LEVEL = 2;
	/** Horizontal distance from the target of the approach point, in blocks. */
	public static final double MELEE_DISTANCE = 2.5;
	private static final double EPSILON = 1.0e-6;

	private FlankRules() {
	}

	/** A horizontal point. */
	public record Point(double x, double z) {
	}

	/** One monster sharing the group's target, with the facts the member rules need. */
	public record Member(int id, double x, double z) {
	}

	/** The flankers selected nearest the target, up to the cap, in slot order. */
	public record Selection(List<Member> members) {
		public Selection {
			members = List.copyOf(members);
		}

		/** Whether the monster with this id is among the selected flankers. */
		public boolean contains(int id) {
			return slotOf(id) >= 0;
		}

		/** The slot of the monster with this id, or -1 when it is not selected. */
		public int slotOf(int id) {
			for (int i = 0; i < members.size(); i++) {
				if (members.get(i).id() == id) {
					return i;
				}
			}
			return -1;
		}
	}

	/**
	 * Selects the flankers from the candidates sharing the target: ordered nearest the
	 * target first (ties by id) and capped at {@code maxFlankers}. The order is the slot
	 * order.
	 */
	public static Selection selectGroup(List<Member> candidates, double targetX, double targetZ,
			int maxFlankers) {
		if (maxFlankers < 1) {
			throw new IllegalArgumentException("The flanker cap must be positive: " + maxFlankers);
		}
		List<Member> ordered = new ArrayList<>(candidates);
		ordered.sort(Comparator.comparingDouble((Member member) -> distanceSq(member, targetX, targetZ))
				.thenComparingInt(Member::id));
		if (ordered.size() > maxFlankers) {
			ordered = new ArrayList<>(ordered.subList(0, maxFlankers));
		}
		return new Selection(ordered);
	}

	private static double distanceSq(Member member, double targetX, double targetZ) {
		double dx = member.x() - targetX;
		double dz = member.z() - targetZ;
		return dx * dx + dz * dz;
	}

	/**
	 * The angle offset in degrees of a slot, relative to the straight line to the target.
	 * The order is 0, +spread/2, -spread/2, +spread/4, -spread/4, +3*spread/4,
	 * -3*spread/4, +spread/8, ...: the first slot takes the straight line, then the two
	 * sides alternately, with finer subdivision after the outer points. With the default
	 * spread of 180 degrees the slots are 0, +90, -90, +45, -45, +135, -135, and so on.
	 * Angles are wrapped into (-180, 180].
	 */
	public static double slotAngle(int slot, double angleSpread) {
		if (slot < 0) {
			throw new IllegalArgumentException("The slot must not be negative: " + slot);
		}
		if (!(angleSpread >= 0.0 && angleSpread <= 360.0)) {
			throw new IllegalArgumentException("The flank angle spread must be from 0 to 360 degrees: " + angleSpread);
		}
		if (slot == 0 || angleSpread == 0.0) {
			return 0.0;
		}
		int pair = (slot - 1) / 2;
		int level = floorLog2(pair + 1) + 1;
		int firstPairOfLevel = (1 << (level - 1)) - 1;
		int indexInLevel = pair - firstPairOfLevel;
		double fraction = (2.0 * indexInLevel + 1.0) / (1 << level);
		double sign = slot % 2 == 1 ? 1.0 : -1.0;
		return wrapDegrees(sign * fraction * angleSpread);
	}

	private static int floorLog2(int value) {
		return 31 - Integer.numberOfLeadingZeros(value);
	}

	private static double wrapDegrees(double degrees) {
		double wrapped = degrees % 360.0;
		if (wrapped > 180.0) {
			wrapped -= 360.0;
		} else if (wrapped <= -180.0) {
			wrapped += 360.0;
		}
		return wrapped;
	}

	/**
	 * The approach point around the target for one slot: {@link #MELEE_DISTANCE} blocks
	 * from the target on the ray from the target through the monster, rotated by the
	 * slot's {@link #slotAngle}. When the monster shares the target's horizontal position
	 * the straight line falls back to +X.
	 */
	public static Point approachPoint(double targetX, double targetZ, double mobX, double mobZ, int slot,
			double angleSpread) {
		double dx = mobX - targetX;
		double dz = mobZ - targetZ;
		double length = Math.sqrt(dx * dx + dz * dz);
		double baseX;
		double baseZ;
		if (length < EPSILON) {
			baseX = 1.0;
			baseZ = 0.0;
		} else {
			baseX = dx / length;
			baseZ = dz / length;
		}
		double baseAngle = Math.atan2(baseZ, baseX);
		double angle = baseAngle + Math.toRadians(slotAngle(slot, angleSpread));
		return new Point(targetX + Math.cos(angle) * MELEE_DISTANCE, targetZ + Math.sin(angle) * MELEE_DISTANCE);
	}

	/** The approach points for every slot from 0 to {@code slotCount - 1}, in slot order. */
	public static List<Point> candidatePoints(double targetX, double targetZ, double mobX, double mobZ,
			int slotCount, double angleSpread) {
		if (slotCount < 1) {
			throw new IllegalArgumentException("There must be at least one flank slot: " + slotCount);
		}
		List<Point> points = new ArrayList<>(slotCount);
		for (int slot = 0; slot < slotCount; slot++) {
			points.add(approachPoint(targetX, targetZ, mobX, mobZ, slot, angleSpread));
		}
		return List.copyOf(points);
	}

	/**
	 * The approach point for a flanker, starting at its own slot and trying the next
	 * flank slots in order when the slot's point is dangerous, wrapping once round the
	 * slots. Returns empty when every candidate slot is dangerous, meaning the monster
	 * is not steered this pass. A null {@code dangerous} treats every slot as safe.
	 */
	public static Optional<Point> safeApproachPoint(double targetX, double targetZ, double mobX, double mobZ,
			int slot, int slotCount, double angleSpread, boolean[] dangerous) {
		if (slotCount < 1) {
			throw new IllegalArgumentException("There must be at least one flank slot: " + slotCount);
		}
		if (slot < 0 || slot >= slotCount) {
			throw new IllegalArgumentException("The slot " + slot + " is outside the slot count " + slotCount);
		}
		for (int offset = 0; offset < slotCount; offset++) {
			int candidateSlot = (slot + offset) % slotCount;
			if (dangerous == null || candidateSlot >= dangerous.length || !dangerous[candidateSlot]) {
				return Optional.of(approachPoint(targetX, targetZ, mobX, mobZ, candidateSlot, angleSpread));
			}
		}
		return Optional.empty();
	}

	/**
	 * Whether a monster may start flanking now: the mechanic is on and active at the
	 * pressure level (never at level 1), the type is not skipped, the monster has a target
	 * and a living leader is within range, the monster is among the selected flankers,
	 * another behaviour is not yielding or in control, no vanilla attack or panic goal is
	 * busy, and the target is farther than melee distance.
	 */
	public static boolean canStart(FlankTuning tuning, int level, String entityTypeId, boolean hasTarget,
			boolean hasLeader, boolean selected, double distanceToTarget, boolean yielding, boolean vanillaBusy) {
		if (!tuning.activeAt(level) || tuning.isSkipped(entityTypeId)) {
			return false;
		}
		if (!(hasTarget && hasLeader && selected)) {
			return false;
		}
		if (yielding || vanillaBusy) {
			return false;
		}
		return distanceToTarget > MELEE_DISTANCE;
	}

	/**
	 * Why an active flanker stops being steered now, or null if it continues. The order
	 * gives priority to the mechanic being off, the monster leaving or dying, losing its
	 * target, yielding to another behaviour, losing its leader or place in the group,
	 * entering melee range and a vanilla attack or panic goal being busy.
	 */
	public static FlankEnd endReason(FlankTuning tuning, boolean alive, boolean inLevel, boolean hasTarget,
			boolean hasLeader, boolean selected, boolean yielding, double distanceToTarget, boolean vanillaBusy) {
		if (!tuning.enabled()) {
			return FlankEnd.DISABLED;
		}
		if (!inLevel) {
			return FlankEnd.LEFT_LEVEL;
		}
		if (!alive) {
			return FlankEnd.DIED;
		}
		if (!hasTarget) {
			return FlankEnd.NO_TARGET;
		}
		if (yielding) {
			return FlankEnd.YIELDING;
		}
		if (!hasLeader) {
			return FlankEnd.NO_LEADER;
		}
		if (!selected) {
			return FlankEnd.NOT_SELECTED;
		}
		if (!(distanceToTarget > MELEE_DISTANCE)) {
			return FlankEnd.IN_ATTACK_RANGE;
		}
		if (vanillaBusy) {
			return FlankEnd.VANILLA_BUSY;
		}
		return null;
	}

	/** Whether ending for this reason must stop the navigation move flanking issued. */
	public static boolean stopsNavigation(FlankEnd end) {
		return switch (end) {
			case DISABLED, NO_TARGET, NO_LEADER, NOT_SELECTED -> true;
			case LEFT_LEVEL, DIED, YIELDING, IN_ATTACK_RANGE, VANILLA_BUSY -> false;
		};
	}
}
