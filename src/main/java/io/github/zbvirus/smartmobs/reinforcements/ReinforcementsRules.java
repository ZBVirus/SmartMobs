package io.github.zbvirus.smartmobs.reinforcements;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * The pure reinforcement rules: the alert level, whether a leader is present, which mobs
 * are chosen with and without a leader and for mixed groups, and whether an alerted monster
 * targets the attacker at once. No Minecraft class is involved; type, distance, line of
 * sight and target validity are fed as facts.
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
	 * Whether a living leader of any type is within the radius of the mob that was hit. The
	 * victim itself may be the leader. A dead or removed leader does not count.
	 */
	public static boolean hasLeader(boolean victimIsLeader, List<LeaderCandidate> candidates, ReinforcementsTuning tuning) {
		if (victimIsLeader) {
			return true;
		}

		double radiusSq = (double) tuning.radius() * tuning.radius();
		for (LeaderCandidate candidate : candidates) {
			if (candidate.leader() && candidate.alive() && candidate.distanceSq() <= radiusSq) {
				return true;
			}
		}

		return false;
	}

	/**
	 * The leader an alert is attributed to, or null if none is in range. The victim itself
	 * is preferred when it is a leader; otherwise the nearest living leader of any type
	 * within the radius.
	 */
	public static LeaderCandidate nearestLeader(List<LeaderCandidate> candidates, ReinforcementsTuning tuning) {
		double radiusSq = (double) tuning.radius() * tuning.radius();
		LeaderCandidate best = null;
		for (LeaderCandidate candidate : candidates) {
			if (!candidate.leader() || !candidate.alive() || candidate.distanceSq() > radiusSq) {
				continue;
			}

			if (best == null || candidate.distanceSq() < best.distanceSq()) {
				best = candidate;
			}
		}

		return best;
	}

	/**
	 * Whether a hit starts an alert at all: an active alert level. Monsters now alert their
	 * group without a leader too, with the weaker no-leader chance and cap; animals need no
	 * leader because a herd takes its alarm from the animal that was hit.
	 */
	public static boolean mayAlert(int alertLevel, ReinforcementsTuning tuning) {
		return alertLevel > 0 && tuning.enabled();
	}

	/**
	 * Whether the leader may issue a reinforcement alert now. While the per-leader cooldown
	 * is running, the hit raises no alert at all: monsters are not alerted and no sound
	 * plays.
	 */
	public static boolean leaderMayAlert(long now, long nextAllowedTime) {
		return now >= nextAllowedTime;
	}

	/** The earliest game time at which the leader may issue its next alert after one at {@code now}. */
	public static long nextLeaderAlertTime(long now, int cooldownTicks) {
		return now + cooldownTicks;
	}

	/**
	 * The mobs a hit alerts. Without a leader (monsters) or for an animal, only same-type
	 * mobs within the radius are eligible, and monsters use the no-leader chance and cap.
	 * With a leader, same-type mobs are eligible with the leader chance and cap, and when
	 * mixed groups are active at the world stage, monsters of every type within the radius
	 * are. A monster alert only ever considers monsters; animals have their own alert path
	 * and only alert the same type. The eligible mobs are shuffled and each is rolled
	 * against the chance until the cap is reached.
	 *
	 * @param monster       whether the mob that was hit is a monster
	 * @param leaderPresent whether a living leader is within the radius (the victim may be it)
	 * @param mixedAllowed  whether the world stage lets a leader alert every type
	 */
	public static List<AlertCandidate> chooseResponders(List<AlertCandidate> candidates, int alertLevel, boolean monster,
			boolean leaderPresent, boolean mixedAllowed, ReinforcementsTuning tuning, Random random) {
		if (!tuning.enabled() || alertLevel <= 0) {
			return List.of();
		}

		double radiusSq = (double) tuning.radius() * tuning.radius();
		boolean mixed = monster && leaderPresent && mixedAllowed;
		List<AlertCandidate> eligible = new ArrayList<>();
		for (AlertCandidate candidate : candidates) {
			if (monster && !candidate.monster()) {
				continue;
			}
			if (!candidate.skipped() && candidate.distanceSq() <= radiusSq && (mixed || candidate.sameType())) {
				eligible.add(candidate);
			}
		}

		double chance;
		int cap;
		if (!monster) {
			chance = tuning.chanceFor(alertLevel);
			cap = tuning.maxFor(alertLevel);
		} else if (leaderPresent) {
			chance = tuning.chanceFor(alertLevel);
			cap = tuning.maxFor(alertLevel);
		} else {
			chance = tuning.noLeaderChance();
			cap = tuning.noLeaderMax();
		}

		Collections.shuffle(eligible, random);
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
}
