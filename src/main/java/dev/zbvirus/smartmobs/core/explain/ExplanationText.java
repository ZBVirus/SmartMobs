package dev.zbvirus.smartmobs.core.explain;

import java.util.Locale;
import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.target.TargetSource;

/**
 * Owns all player-facing labels and wording for explanations.
 *
 * <p>Weighted choices are always described as weighted picks and must never be called
 * "best" or "strongest". Only deterministic and threshold decisions may use those words.
 */
public final class ExplanationText {
	private ExplanationText() {
	}

	public static String label(ChangeCause cause) {
		Objects.requireNonNull(cause, "cause");
		return switch (cause) {
			case INITIAL_CHOICE -> "chose initial option";
			case WEIGHTED_CHOICE -> "picked by weighted choice";
			case STRONGER_OPTION -> "switched to stronger option";
			case BELOW_MARGIN -> "stayed: rival did not clear the margin";
			case COMMITMENT_HOLD -> "stayed: commitment still active";
			case COOLDOWN_HOLD -> "stayed: transition cooldown still active";
			case PROPOSAL_MISSING -> "stayed: proposal temporarily missing";
			case STALE_PROPOSAL -> "current proposal went stale";
			case EMERGENCY_SWITCH -> "emergency switch";
			case SUSTAINED_SURVIVAL -> "entered sustained survival";
			case URGENCY_RELEASED -> "released urgent intent";
			case EMERGENCY_RECONSIDERED -> "emergency reconsidered";
			case TARGET_ACQUIRED -> "target acquired";
			case TARGET_SWITCHED -> "switched target";
			case TARGET_HELD -> "keeping current target";
			case TARGET_LOST -> "target lost";
			case TARGET_TEMPORARILY_UNAVAILABLE -> "keeping current target while temporarily unloaded";
			case DESTINATION_COMMITTED -> "destination committed";
			case DESTINATION_HELD -> "destination held";
			case DESTINATION_CHANGED -> "destination changed";
			case DESTINATION_REACHED -> "destination reached";
			case DESTINATION_INVALID -> "destination invalid";
			case RANGED_REPOSITION_STARTED -> "ranged reposition started";
			case RANGED_REPOSITION_RELEASED -> "ranged reposition released";
			case CREEPER_OBSTACLE_LOCKED -> "creeper obstacle locked";
			case CREEPER_OBSTACLE_LOST -> "creeper obstacle lost";
			case CREEPER_PRIMING -> "creeper priming";
			case CREEPER_DEFUSED -> "creeper defused";
			case DODGE_STARTED -> "dodge started";
			case DODGE_SIDE_CHANGED -> "dodge side changed";
			case DODGE_ENDED -> "dodge ended";
			case DIRECTIVE_TARGET -> "group directive target";
			case RUNTIME_PAUSED -> "runtime paused";
			case DIRECTIVE_ISSUED -> "group directive issued";
			case DIRECTIVE_CHANGED -> "group directive changed";
			case DIRECTIVE_EXPIRED -> "group directive expired";
			case DIRECTIVE_CLEARED -> "group directive cleared";
			case DIRECTIVE_ORDER -> "group directive order";
			case LEADER_ASSIGNED -> "leader assigned";
			case LEADER_SWITCHED -> "leader switched";
			case LEADER_LOST -> "leader lost";
			case LEADER_TIER_CHANGED -> "group tier changed";
			case FLANK_SLOT_ASSIGNED -> "flank slot assigned";
			case FLANK_SLOT_RELEASED -> "flank slot released";
			case PACK_FORMED -> "pack formed";
			case PACK_DISSOLVED -> "pack dissolved";
			case PACK_ALPHA_CHANGED -> "pack alpha changed";
			case PACK_TARGET_ACQUIRED -> "pack target acquired";
			case PACK_TARGET_CHANGED -> "pack target changed";
			case PACK_TARGET_LOST -> "pack target lost";
		};
	}

	public static String label(ChangeDomain domain) {
		Objects.requireNonNull(domain, "domain");
		return switch (domain) {
			case INTENT -> "intent";
			case TARGET -> "target";
			case DESTINATION -> "destination";
			case RANGED -> "ranged";
			case CREEPER -> "creeper";
			case DODGE -> "dodge";
			case DIRECTIVE -> "directive";
			case GROUP -> "group";
			case PACK -> "pack";
			case RUNTIME -> "runtime";
		};
	}

	public static String label(TriggerSource source) {
		Objects.requireNonNull(source, "source");
		return switch (source) {
			case DECISION_ENGINE -> "decision engine";
			case TARGET_SELECTOR -> "target selector";
			case BEHAVIOR -> "behavior";
			case SENSOR -> "sensor";
			case PROJECTILE_SENSOR -> "projectile sensor";
			case RUNTIME -> "runtime";
			case GROUP_DIRECTIVE -> "group directive";
			case MECHANIC -> "mechanic";
		};
	}

	public static String label(Urgency urgency) {
		Objects.requireNonNull(urgency, "urgency");
		return switch (urgency) {
			case EMERGENCY -> "emergency";
			case SURVIVAL -> "survival";
			case TACTICAL -> "tactical";
			case IDLE -> "idle";
		};
	}

	public static String label(IntentKind kind) {
		Objects.requireNonNull(kind, "kind");
		return switch (kind) {
			case IDLE -> "idle";
			case FLEE -> "fleeing";
			case HIDE -> "hiding";
			case RETREAT -> "retreating";
			case SEEK_SHADE -> "seeking shade";
			case INVESTIGATE -> "investigating";
			case SEEK_GOLEM -> "seeking a golem";
			case PROTECT_YOUNG -> "protecting its young";
			case DODGE -> "dodging";
			case ENGAGE -> "engaging";
			case KITE -> "kiting";
			case SEEK_COVER -> "seeking cover";
			case WAIT_FOR_BACKUP -> "waiting for backup";
			case FLANK -> "flanking";
			case PACK_HUNT -> "hunting as a pack";
			case DEMOLISH -> "demolishing";
		};
	}

	public static String label(DestinationKind kind) {
		Objects.requireNonNull(kind, "kind");
		return switch (kind) {
			case ESCAPE -> "escape spot";
			case HIDE -> "hiding spot";
			case SHADE -> "shade";
			case COVER -> "cover";
			case FLANK -> "flank position";
			case KITE -> "kiting spot";
			case RALLY -> "rally point";
			case GOLEM -> "golem refuge";
			case SAFE_POINT -> "safe point";
		};
	}

	public static String label(EntityKind kind) {
		Objects.requireNonNull(kind, "kind");
		return switch (kind) {
			case PLAYER -> "player";
			case HOSTILE_MOB -> "hostile mob";
			case PASSIVE_MOB -> "passive mob";
			case TAMED_PET -> "tamed pet";
			case VILLAGER -> "villager";
			case GOLEM -> "golem";
			case BOSS -> "boss";
			case PROJECTILE -> "projectile";
			case OTHER -> "other";
		};
	}

	public static String label(TargetSource source) {
		Objects.requireNonNull(source, "source");
		return switch (source) {
			case TARGET_SELECTOR -> "target selector";
			case BEHAVIOR_INTENT -> "behavior intent";
			case GROUP_DIRECTIVE -> "group directive";
			case PACK -> "pack";
			case VANILLA -> "vanilla";
			case SENSOR -> "sensor";
		};
	}

	public static String label(DirectiveKind kind) {
		Objects.requireNonNull(kind, "kind");
		return switch (kind) {
			case HOLD_POSITION -> "hold position";
			case FOCUS_TARGET -> "focus target";
			case FLANK -> "flank";
			case RETREAT -> "retreat";
			case SEEK_COVER -> "seek cover";
			case PROTECT_YOUNG -> "protect the young";
			case REGROUP -> "regroup";
			case INVESTIGATE -> "investigate";
		};
	}

	public static String label(LeaderAssignmentReason reason) {
		Objects.requireNonNull(reason, "reason");
		return switch (reason) {
			case SELF -> "leads itself";
			case INITIAL -> "assigned to nearby leader";
			case RETAINED -> "keeping current leader";
			case SWITCHED -> "switched to another leader";
			case OUT_OF_RANGE_GRACE -> "keeping leader during out-of-range grace";
			case UNLOADED_GRACE -> "keeping leader while it is temporarily unloaded";
			case LOST -> "leader lost";
			case NONE -> "no leader";
		};
	}

	public static String label(FlankReason reason) {
		Objects.requireNonNull(reason, "reason");
		return switch (reason) {
			case ASSIGNED -> "assigned flank slot";
			case RETAINED -> "kept flank slot";
			case RELEASED_ROSTER -> "released flank slot after leaving the roster";
			case RELEASED_CAP -> "released flank slot when the tier shrank";
			case CAP_FULL -> "no flank slot: flank cap reached";
			case NOT_ELIGIBLE -> "not eligible for a flank slot";
		};
	}

	public static String label(DirectiveRationale rationale) {
		Objects.requireNonNull(rationale, "rationale");
		return switch (rationale) {
			case LOW_HEALTH -> "low health";
			case COVER -> "seeking cover";
			case TARGET -> "focusing a target";
			case RETAINED_HEALTH_DWELL -> "keeping retreat order during health dwell";
			case RETAINED_COVER_DWELL -> "keeping cover order during dwell";
			case DESTINATION_HELD -> "keeping current destination";
			case DESTINATION_UNSAFE -> "current destination is unsafe";
			case NO_DESTINATION -> "no safe destination available";
			case TARGET_LOST -> "target lost";
			case NO_FOLLOWERS -> "no followers to command";
			case LEASE_EXPIRED -> "directive lease expired";
			case LEADER_INELIGIBLE -> "leader no longer eligible";
			case LEFT_ROSTER -> "follower left the roster";
			case LEADER_CHANGED -> "leader changed";
		};
	}

	/**
	 * Human-readable rationale label for player-facing output.
	 *
	 * <p>Returns a generic phrase when the rationale is absent and never falls back to a
	 * raw enum name.
	 */
	public static String rationaleLabel(DirectiveRationale rationale) {
		return rationale == null ? "no directive reason" : label(rationale);
	}

	public static String label(DirectiveChangeKind kind) {
		Objects.requireNonNull(kind, "kind");
		return switch (kind) {
			case ISSUED -> "directive issued";
			case CHANGED -> "directive changed";
			case RENEWED -> "directive renewed";
			case EXPIRED -> "directive expired";
			case CLEARED -> "directive cleared";
		};
	}

	public static String label(PackAlphaReason reason) {
		Objects.requireNonNull(reason, "reason");
		return switch (reason) {
			case INITIAL -> "initial pack alpha";
			case RETAINED_TENURE -> "keeping alpha during tenure";
			case RETAINED_MARGIN -> "keeping alpha: challenger below health margin";
			case CHANGED_HEALTH -> "alpha changed to a healthier member";
			case CHANGED_ALPHA_LOST -> "alpha changed after losing the previous alpha";
			case HELD_GRACE -> "keeping alpha during unload grace";
		};
	}

	public static String label(PackTargetReason reason) {
		Objects.requireNonNull(reason, "reason");
		return switch (reason) {
			case DIRECT_ATTACKER -> "responding to a direct attacker";
			case NEWER_ATTACKER -> "responding to a newer attack";
			case PREY_NEAREST -> "nearest prey chosen";
			case INCUMBENT_RETAINED -> "keeping current pack target";
			case RETAINED_MARGIN -> "keeping current pack target: challenger not close enough";
			case RETAINED_GRACE -> "keeping current pack target during unload grace";
			case LOST -> "pack target lost";
			case NONE -> "no pack target";
		};
	}

	public static String label(PackStatusReason status) {
		Objects.requireNonNull(status, "status");
		return switch (status) {
			case FORMED -> "pack formed";
			case ACTIVE -> "pack active";
			case PENDING_DISSOLVE -> "pack pending dissolve";
			case DISSOLVED -> "pack dissolved";
		};
	}

	/** Player-facing phrase for a weighted pick; never says best or strongest. */
	public static String weightedPickPhrase() {
		return "picked after a weighted choice";
	}

	public static String label(DecisionMethod method) {
		Objects.requireNonNull(method, "method");
		return switch (method) {
			case WEIGHTED -> "weighted";
			case DETERMINISTIC -> "deterministic";
			case THRESHOLD -> "threshold";
			case STATE -> "state";
		};
	}

	/** Wording for a weighted pick when the option count is unknown. */
	public static String weightedChoice(double score) {
		return "picked by weighted choice (score " + formatScore(score) + ")";
	}

	/** Wording for a weighted pick; never calls the option "best" or "strongest". */
	public static String weightedChoice(double score, int optionCount) {
		if (optionCount < 1) {
			throw new IllegalArgumentException("optionCount must be positive");
		}
		return "picked by weighted choice (score " + formatScore(score) + ", among " + optionCount + " options)";
	}

	/** Wording for a deterministic pick among alternatives. */
	public static String deterministicChoice(double score, double rivalScore, double requiredScore) {
		return "picked strongest option (score " + formatScore(score) + ", rival " + formatScore(rivalScore)
				+ ", required " + formatScore(requiredScore) + ")";
	}

	/** Wording for a threshold-clearing pick. */
	public static String thresholdChoice(double score, double requiredScore) {
		return "cleared required threshold (score " + formatScore(score) + ", required "
				+ formatScore(requiredScore) + ")";
	}

	public static String describeComparison(ScoreComparison comparison) {
		Objects.requireNonNull(comparison, "comparison");
		return switch (comparison.method()) {
			case WEIGHTED -> comparison.optionCount() > 0
					? weightedChoice(comparison.chosenScore(), comparison.optionCount())
					: weightedChoice(comparison.chosenScore());
			case DETERMINISTIC -> deterministicChoice(comparison.chosenScore(), comparison.rivalScore(),
					comparison.requiredScore());
			case THRESHOLD -> thresholdChoice(comparison.chosenScore(), comparison.requiredScore());
			case STATE -> "state-driven choice (score " + formatScore(comparison.chosenScore()) + ")";
		};
	}

	public static String describe(ChangeExplanation change) {
		Objects.requireNonNull(change, "change");
		StringBuilder builder = new StringBuilder();
		builder.append(label(change.cause()));
		builder.append(" [").append(label(change.domain())).append("]");
		if (!change.detail().isEmpty()) {
			builder.append(": ").append(change.detail());
		}
		if (change.comparison().isPresent()) {
			builder.append(" - ").append(describeComparison(change.comparison().get()));
		}
		return builder.toString();
	}

	private static String formatScore(double score) {
		return String.format(Locale.ROOT, "%.2f", score);
	}
}
