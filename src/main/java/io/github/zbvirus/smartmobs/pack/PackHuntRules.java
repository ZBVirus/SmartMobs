package io.github.zbvirus.smartmobs.pack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The pure pack hunting rules: pack membership, the cut-off role, the cut-off point
 * geometry around the prey, the safe-candidate fallback, start and end conditions and
 * per-level checks. No Minecraft class is involved; positions, entity type ids, target
 * facts and per-level options are passed in by the server code.
 */
public final class PackHuntRules {
	/** The pressure level below which pack hunting never runs. */
	public static final int MIN_LEVEL = 2;
	/** A pack needs at least this many same-type hunters. */
	public static final int MIN_HUNTERS = 2;
	/** Horizontal distance from the prey at which steering stops and vanilla attack takes over. */
	public static final double MELEE_DISTANCE = 2.5;
	/** The number of candidate cut-off points around the prey. */
	public static final int CANDIDATE_COUNT = 4;
	private static final double EPSILON = 1.0e-6;

	private PackHuntRules() {
	}

	/** A horizontal point. */
	public record Point(double x, double z) {
	}

	/** One possible hunter of the pack, with the facts the membership rules need. */
	public record Hunter(int id, String typeId, double x, double z, boolean tamed) {
	}

	/** The pack selected nearest the prey first, up to the cap. The first member is the cut-off hunter. */
	public record Selection(List<Hunter> members) {
		public Selection {
			members = List.copyOf(members);
		}

		/** Whether this selection is a real pack: at least two same-type hunters. */
		public boolean formsPack() {
			return members.size() >= MIN_HUNTERS;
		}

		/** The hunter nearest the prey, which takes the cut-off point, or null when no pack formed. */
		public Hunter cutOff() {
			return members.isEmpty() ? null : members.get(0);
		}

		/** The id of the cut-off hunter, or -1 when no pack formed. */
		public int cutOffId() {
			return members.isEmpty() ? -1 : members.get(0).id();
		}

		/** Whether the hunter with this id is in the pack. */
		public boolean contains(int id) {
			return slotOf(id) >= 0;
		}

		/** The slot of the hunter with this id, nearest the prey first, or -1 when it is not selected. */
		public int slotOf(int id) {
			for (int i = 0; i < members.size(); i++) {
				if (members.get(i).id() == id) {
					return i;
				}
			}
			return -1;
		}
	}

	/** Whether the entity id counts as prey. */
	public static boolean isPrey(String entityTypeId, List<String> preyTypes) {
		return entityTypeId != null && preyTypes != null && preyTypes.contains(entityTypeId);
	}

	/**
	 * Selects the pack from the candidates sharing the prey target: the prey type must be
	 * allowed, tamed hunters and other entity types are left out, only hunters within
	 * {@code radius} of the prey count, and the pack needs at least {@link #MIN_HUNTERS}
	 * same-type hunters. The members are ordered nearest the prey first (ties by id) and
	 * capped at {@code maxHunters}. A group of fewer than two returns an empty selection.
	 */
	public static Selection selectPack(List<Hunter> candidates, String hunterTypeId, String preyTypeId,
			List<String> preyTypes, double preyX, double preyZ, int radius, int maxHunters) {
		if (maxHunters < 1) {
			throw new IllegalArgumentException("The hunter cap must be positive: " + maxHunters);
		}
		if (radius < 1) {
			throw new IllegalArgumentException("The pack radius must be positive: " + radius);
		}
		if (!isPrey(preyTypeId, preyTypes)) {
			return new Selection(List.of());
		}

		double radiusSquared = (double) radius * radius;
		List<Hunter> eligible = new ArrayList<>();
		for (Hunter hunter : candidates) {
			if (hunter.tamed() || !hunter.typeId().equals(hunterTypeId)) {
				continue;
			}
			double dx = hunter.x() - preyX;
			double dz = hunter.z() - preyZ;
			if (dx * dx + dz * dz <= radiusSquared) {
				eligible.add(hunter);
			}
		}
		if (eligible.size() < MIN_HUNTERS) {
			return new Selection(List.of());
		}

		eligible.sort(Comparator.comparingDouble((Hunter hunter) -> distanceSq(hunter.x(), hunter.z(), preyX, preyZ))
				.thenComparingInt(Hunter::id));
		if (eligible.size() > maxHunters) {
			eligible = new ArrayList<>(eligible.subList(0, maxHunters));
		}
		return new Selection(eligible);
	}

	/**
	 * The cut-off point for the cut-off hunter: {@code distance} blocks from the prey on
	 * the far side of the prey from the nearest other hunter (the pack-mate nearest the
	 * cut-off hunter, ties by id). When the nearest other hunter stands on the prey, the
	 * direction away from the cut-off hunter through the prey is used, and a coincident
	 * pair falls back to +X.
	 */
	public static Point interceptPoint(double preyX, double preyZ, double cutOffX, double cutOffZ, List<Hunter> others,
			double distance) {
		return candidatePoints(preyX, preyZ, cutOffX, cutOffZ, others, distance).get(0);
	}

	/**
	 * The candidate cut-off points around the prey, in fallback order. All lie
	 * {@code distance} blocks from the prey. The first is the far-side point; then the
	 * other three sides of a square around the prey anchored on that far-side direction:
	 * +90 degrees, -90 degrees, and the near side at 180 degrees. This is nearest to the
	 * far-side point first, at most {@link #CANDIDATE_COUNT} candidates.
	 */
	public static List<Point> candidatePoints(double preyX, double preyZ, double cutOffX, double cutOffZ,
			List<Hunter> others, double distance) {
		if (!(distance > 0.0) || Double.isNaN(distance)) {
			throw new IllegalArgumentException("The intercept distance must be positive: " + distance);
		}

		Hunter nearestOther = null;
		double nearestSquared = Double.POSITIVE_INFINITY;
		if (others != null) {
			for (Hunter other : others) {
				double dx = other.x() - cutOffX;
				double dz = other.z() - cutOffZ;
				double squared = dx * dx + dz * dz;
				if (squared < nearestSquared - EPSILON
						|| (Math.abs(squared - nearestSquared) <= EPSILON
								&& (nearestOther == null || other.id() < nearestOther.id()))) {
					nearestSquared = squared;
					nearestOther = other;
				}
			}
		}

		double dirX = 1.0;
		double dirZ = 0.0;
		if (nearestOther != null) {
			double dx = preyX - nearestOther.x();
			double dz = preyZ - nearestOther.z();
			double length = Math.hypot(dx, dz);
			if (length >= EPSILON) {
				dirX = dx / length;
				dirZ = dz / length;
			} else {
				dx = preyX - cutOffX;
				dz = preyZ - cutOffZ;
				length = Math.hypot(dx, dz);
				if (length >= EPSILON) {
					dirX = dx / length;
					dirZ = dz / length;
				}
			}
		}

		double baseAngle = Math.atan2(dirZ, dirX);
		double[] offsets = {0.0, Math.PI / 2.0, -Math.PI / 2.0, Math.PI};
		List<Point> points = new ArrayList<>(CANDIDATE_COUNT);
		for (double offset : offsets) {
			double angle = baseAngle + offset;
			points.add(new Point(preyX + Math.cos(angle) * distance, preyZ + Math.sin(angle) * distance));
		}
		return List.copyOf(points);
	}

	/**
	 * The first candidate point that is not dangerous, in order. Returns empty when every
	 * candidate is dangerous, meaning nobody cuts off this pass. A null danger array treats
	 * every candidate as safe.
	 */
	public static Optional<Point> safeInterceptPoint(List<Point> candidates, boolean[] dangerous) {
		for (int i = 0; i < candidates.size(); i++) {
			if (dangerous == null || i >= dangerous.length || !dangerous[i]) {
				return Optional.of(candidates.get(i));
			}
		}
		return Optional.empty();
	}

	/**
	 * Whether a hunter may start cutting off now: the mechanic is on and active at the
	 * pressure level (never at level 1), the type is not skipped, the hunter is not tamed,
	 * the target is a valid prey animal, the hunter is the cut-off role of a pack of at
	 * least two same-type hunters, another behaviour is not yielding or in control, no
	 * vanilla attack or panic goal is busy, and the prey is farther than melee distance.
	 */
	public static boolean canStart(PackHuntTuning tuning, int level, String hunterTypeId, boolean validPrey,
			boolean tamed, boolean hasTarget, boolean packFormed, boolean cutOff, double distanceToPrey,
			boolean yielding, boolean vanillaBusy) {
		if (!tuning.activeAt(level) || tuning.isSkipped(hunterTypeId) || tamed) {
			return false;
		}
		if (!(hasTarget && validPrey && packFormed && cutOff)) {
			return false;
		}
		if (yielding || vanillaBusy) {
			return false;
		}
		return distanceToPrey > MELEE_DISTANCE;
	}

	/**
	 * Why an active cut-off hunter stops being steered now, or null if it continues. The
	 * order gives priority to the mechanic being off, the hunter leaving or dying, losing
	 * its target or prey type, being tamed, yielding to another behaviour, losing its pack
	 * or cut-off role, entering melee range and a vanilla attack or panic goal being busy.
	 */
	public static PackHuntEnd endReason(PackHuntTuning tuning, boolean alive, boolean inLevel, boolean hasTarget,
			boolean validPrey, boolean tamed, boolean yielding, boolean packFormed, boolean cutOff,
			double distanceToPrey, boolean vanillaBusy) {
		if (!tuning.enabled()) {
			return PackHuntEnd.DISABLED;
		}
		if (!inLevel) {
			return PackHuntEnd.LEFT_LEVEL;
		}
		if (!alive) {
			return PackHuntEnd.DIED;
		}
		if (!hasTarget) {
			return PackHuntEnd.NO_TARGET;
		}
		if (!validPrey) {
			return PackHuntEnd.INVALID_TARGET;
		}
		if (tamed) {
			return PackHuntEnd.TAMED;
		}
		if (yielding) {
			return PackHuntEnd.YIELDING;
		}
		if (!packFormed) {
			return PackHuntEnd.NO_PACK;
		}
		if (!cutOff) {
			return PackHuntEnd.NOT_CUT_OFF;
		}
		if (!(distanceToPrey > MELEE_DISTANCE)) {
			return PackHuntEnd.IN_ATTACK_RANGE;
		}
		if (vanillaBusy) {
			return PackHuntEnd.VANILLA_BUSY;
		}
		return null;
	}

	/** Whether ending for this reason must stop the navigation move pack hunting issued. */
	public static boolean stopsNavigation(PackHuntEnd end) {
		return switch (end) {
			case DISABLED, NO_TARGET, INVALID_TARGET, TAMED, NO_PACK, NOT_CUT_OFF -> true;
			case LEFT_LEVEL, DIED, YIELDING, IN_ATTACK_RANGE, VANILLA_BUSY -> false;
		};
	}

	private static double distanceSq(double x, double z, double otherX, double otherZ) {
		double dx = x - otherX;
		double dz = z - otherZ;
		return dx * dx + dz * dz;
	}
}
