package io.github.zbvirus.smartmobs.flee;

import java.util.Comparator;
import java.util.List;

/**
 * The pure herd alarm rules: which animals a fleeing animal alarms, whether an alarm may
 * start, and what flee state an alarmed animal gets. No Minecraft class is involved.
 */
public final class HerdAlarmRules {
	private HerdAlarmRules() {
	}

	/**
	 * Whether an animal near a fleeing animal is alarmed by it. It must be of the same type,
	 * inside the alarm radius, not already fleeing, not skipped by flee, not running a vanilla
	 * escape goal, and past its alarm cooldown.
	 */
	public static boolean eligible(AlarmCandidate candidate, HerdAlarmTuning tuning, long now) {
		if (!tuning.enabled()) {
			return false;
		}
		if (!candidate.sameType() || candidate.alreadyFleeing() || candidate.skipped() || candidate.vanillaEscape()) {
			return false;
		}
		if (now < candidate.nextAlarmTime()) {
			return false;
		}
		double radius = tuning.radius();
		return candidate.distanceSq() <= radius * radius;
	}

	/**
	 * The animals one alarm affects: the eligible ones, nearest first, at most
	 * {@code tuning.max()}.
	 */
	public static List<AlarmCandidate> choose(List<AlarmCandidate> candidates, HerdAlarmTuning tuning, long now) {
		return candidates.stream()
				.filter(candidate -> eligible(candidate, tuning, now))
				.sorted(Comparator.comparingDouble(AlarmCandidate::distanceSq)
						.thenComparing(candidate -> candidate.id().toString()))
				.limit(tuning.max())
				.toList();
	}

	/**
	 * Whether a herd-mate can be alarmed by the chain: same type, inside
	 * {@code herdAlarmHopDistance}, visible, not already fleeing, not skipped by flee, not
	 * running a vanilla escape goal, and past its alarm cooldown.
	 */
	public static boolean chainEligible(AlarmCandidate candidate, HerdAlarmTuning tuning, long now) {
		return candidate.visible() && chainEligibleWithoutSight(candidate, tuning, now);
	}

	/**
	 * The chain eligibility checks other than line of sight, so the server can check sight
	 * only for the nearest candidates and keep the raycasts bounded by the cap.
	 */
	public static boolean chainEligibleWithoutSight(AlarmCandidate candidate, HerdAlarmTuning tuning, long now) {
		if (!tuning.enabled()) {
			return false;
		}
		if (!candidate.sameType() || candidate.alreadyFleeing() || candidate.skipped() || candidate.vanillaEscape()) {
			return false;
		}
		if (now < candidate.nextAlarmTime()) {
			return false;
		}
		double hop = tuning.hopDistance();
		return candidate.distanceSq() <= hop * hop;
	}

	/**
	 * The animals one alarmed animal passes the alarm on to: the chain-eligible ones that it
	 * can see, nearest first, at most {@code tuning.max()}.
	 */
	public static List<AlarmCandidate> chooseChain(List<AlarmCandidate> candidates, HerdAlarmTuning tuning,
			long now) {
		return candidates.stream()
				.filter(candidate -> chainEligible(candidate, tuning, now))
				.sorted(Comparator.comparingDouble(AlarmCandidate::distanceSq)
						.thenComparing(candidate -> candidate.id().toString()))
				.limit(tuning.max())
				.toList();
	}

	/**
	 * Whether an animal's flee start also alarms the herd by distance. Only a real flee
	 * start can alarm, and only at or above the herd alarm's own base pressure level. An
	 * animal that is itself only alarmed never starts a distance-only ring; it passes the
	 * alarm on by line of sight instead.
	 */
	public static boolean startsAlarm(FleeAction action, int alarmBaseLevel) {
		return action.kind() == FleeAction.Kind.START && action.state() != null && !action.state().alarmed()
				&& action.state().level() >= alarmBaseLevel;
	}

	/**
	 * The flee state of an alarmed animal using the straight-away point. It flees from the
	 * threat position of the animal that alarmed it, and the state keeps the alarming
	 * animal's pressure level.
	 */
	public static FleeState alarmedState(int level, long now, int minFleeTicks, double animalX, double animalZ,
			double threatX, double threatZ, double fleeDistance) {
		return alarmedState(level, now, minFleeTicks, animalX, animalZ, threatX, threatZ, fleeDistance, false, null);
	}

	/**
	 * The flee state of an alarmed animal, using the same hiding choice as a normal flee:
	 * the escape point is {@code fleeDistance} away from the threat position it was given,
	 * and the first of the seven candidates the threat cannot see wins when
	 * {@code tryToHide} is on. The state keeps the alarming animal's pressure level.
	 */
	public static FleeState alarmedState(int level, long now, int minFleeTicks, double animalX, double animalZ,
			double threatX, double threatZ, double fleeDistance, boolean tryToHide, boolean[] hidden) {
		return alarmedState(level, now, minFleeTicks, animalX, animalZ, threatX, threatZ, fleeDistance, tryToHide,
				hidden, false, null);
	}

	/**
	 * The flee state of an alarmed animal, using the same hiding and danger-aware choice as
	 * a normal flee. The state keeps the alarming animal's pressure level.
	 */
	public static FleeState alarmedState(int level, long now, int minFleeTicks, double animalX, double animalZ,
			double threatX, double threatZ, double fleeDistance, boolean tryToHide, boolean[] hidden,
			boolean safePathing, boolean[] dangerous) {
		HidePoint.Point destination = HidePoint.choose(animalX, animalZ, threatX, threatZ, fleeDistance, tryToHide,
				hidden, safePathing, dangerous);
		return new FleeState(level, now, now + minFleeTicks, destination.x(), destination.z(), true);
	}

	/** The earliest game time at which an animal alarmed at {@code now} may be alarmed again. */
	public static long nextAlarmTime(long now, int cooldownTicks) {
		return now + cooldownTicks;
	}
}
