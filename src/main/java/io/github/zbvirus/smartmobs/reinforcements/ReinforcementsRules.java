package io.github.zbvirus.smartmobs.reinforcements;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * The pure reinforcement rules: whether a hit starts an alert, whether a leader enables
 * it, which same-type mobs are chosen, and whether an alerted monster targets the attacker
 * at once. No Minecraft class is involved; type, distance, line of sight and target
 * validity are fed as facts.
 */
public final class ReinforcementsRules {
	private ReinforcementsRules() {
	}

	/**
	 * The pressure level an alert uses, taken from the mob that was hit, or 0 if no alert
	 * runs: the mechanic is off, the type is skipped, the mob is neither a monster nor an
	 * animal, or its level is below the step that applies to it. Monsters use the first
	 * entry of {@code reinforcementsLevels}; animals use the first entry of
	 * {@code fleeLevels}, the level at which flee's base behaviour runs.
	 */
	public static int alertLevelForHit(int victimLevel, String entityTypeId, boolean monster, boolean animal,
			ReinforcementsTuning tuning) {
		if (!tuning.enabled() || tuning.isSkipped(entityTypeId)) {
			return 0;
		}

		if (monster && victimLevel >= tuning.baseLevel()) {
			return victimLevel;
		}

		if (animal && victimLevel >= tuning.animalBaseLevel()) {
			return victimLevel;
		}

		return 0;
	}

	/**
	 * Whether a living leader of the same type is within the radius of the mob that was hit.
	 * The victim itself may be the leader. A dead or removed leader does not count.
	 */
	public static boolean hasLeader(boolean victimIsLeader, List<LeaderCandidate> candidates, ReinforcementsTuning tuning) {
		if (victimIsLeader) {
			return true;
		}

		double radiusSq = (double) tuning.radius() * tuning.radius();
		for (LeaderCandidate candidate : candidates) {
			if (candidate.leader() && candidate.alive() && candidate.sameType() && candidate.distanceSq() <= radiusSq) {
				return true;
			}
		}

		return false;
	}

	/**
	 * The leader a monster alert is attributed to, or null if none is in range. The victim
	 * itself is preferred when it is a leader; otherwise the nearest living leader of the
	 * same type within the radius.
	 */
	public static LeaderCandidate nearestLeader(List<LeaderCandidate> candidates, ReinforcementsTuning tuning) {
		double radiusSq = (double) tuning.radius() * tuning.radius();
		LeaderCandidate best = null;
		for (LeaderCandidate candidate : candidates) {
			if (!candidate.leader() || !candidate.alive() || !candidate.sameType() || candidate.distanceSq() > radiusSq) {
				continue;
			}

			if (best == null || candidate.distanceSq() < best.distanceSq()) {
				best = candidate;
			}
		}

		return best;
	}

	/**
	 * Whether a hit starts an alert at all: an active alert level, and for a monster a
	 * living leader of the same type in range (the victim may be the leader). Animals need
	 * no leader, because a herd takes its alarm from the animal that was hit.
	 */
	public static boolean mayAlert(int alertLevel, boolean monster, boolean victimIsLeader, List<LeaderCandidate> candidates,
			ReinforcementsTuning tuning) {
		if (alertLevel <= 0 || !tuning.enabled()) {
			return false;
		}

		if (!monster) {
			return true;
		}

		return hasLeader(victimIsLeader, candidates, tuning);
	}

	/**
	 * The mobs a hit alerts: same type as the victim, within the radius, shuffled, then
	 * each rolled against the chance of the alert level until the cap is reached.
	 */
	public static List<AlertCandidate> chooseResponders(List<AlertCandidate> candidates, int alertLevel,
			ReinforcementsTuning tuning, Random random) {
		if (!tuning.enabled() || alertLevel <= 0) {
			return List.of();
		}

		double radiusSq = (double) tuning.radius() * tuning.radius();
		List<AlertCandidate> eligible = new ArrayList<>();
		for (AlertCandidate candidate : candidates) {
			if (candidate.sameType() && candidate.distanceSq() <= radiusSq) {
				eligible.add(candidate);
			}
		}

		Collections.shuffle(eligible, random);
		int cap = tuning.maxFor(alertLevel);
		double chance = tuning.chanceFor(alertLevel);
		List<AlertCandidate> chosen = new ArrayList<>(Math.min(cap, eligible.size()));
		for (AlertCandidate candidate : eligible) {
			if (chosen.size() >= cap) {
				break;
			}
			if (random.nextDouble() < chance) {
				chosen.add(candidate);
			}
		}

		return List.copyOf(chosen);
	}

	/**
	 * Whether an alerted monster sets the attacker as its target at once: only when it has
	 * no target, the attacker is a valid target and it can see the attacker. Otherwise it
	 * only remembers the attacker.
	 */
	public static boolean targetsOnAlert(boolean hasTarget, boolean attackerValid, boolean visible) {
		return !hasTarget && attackerValid && visible;
	}

	/** Whether a leader plays its alert sound for this alert. */
	public static boolean playsAlertSound(boolean reachedMonster, boolean leaderPresent, long now, long nextSoundTime) {
		return reachedMonster && leaderPresent && now >= nextSoundTime;
	}

	/** The earliest time a leader may play its alert sound again after playing at {@code now}. */
	public static long nextAlertSoundTime(long now, int cooldownTicks) {
		return now + cooldownTicks;
	}
}
