package dev.zbvirus.smartmobs.core.decision;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.random.RandomGenerator;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.BehaviorCatalog;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DecisionModifier;
import dev.zbvirus.smartmobs.core.api.DecisionPolicy;
import dev.zbvirus.smartmobs.core.api.DirectiveAuthority;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.DecisionMethod;
import dev.zbvirus.smartmobs.core.explain.ExplanationText;
import dev.zbvirus.smartmobs.core.explain.ScoreComparison;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;

/**
 * Stateless decision engine with hysteresis, cooldown, identity-based commitment,
 * absence grace, and deterministic urgent/sustained lanes.
 */
public final class DecisionEngine {
	private static final Set<IntentKind> HOSTILE_KINDS = EnumSet.of(
			IntentKind.ENGAGE,
			IntentKind.KITE,
			IntentKind.SEEK_COVER,
			IntentKind.INVESTIGATE,
			IntentKind.RETREAT,
			IntentKind.WAIT_FOR_BACKUP,
			IntentKind.FLANK,
			IntentKind.PACK_HUNT,
			IntentKind.DEMOLISH);
	private static final Set<IntentKind> LEADER_KINDS = EnumSet.of(
			IntentKind.WAIT_FOR_BACKUP,
			IntentKind.FLANK,
			IntentKind.PACK_HUNT,
			IntentKind.DEMOLISH);

	private final BehaviorCatalog catalog;
	private final List<DecisionModifier> modifiers;
	private final RandomGenerator random;

	public DecisionEngine(BehaviorCatalog catalog, RandomGenerator random) {
		this(catalog, List.of(), random);
	}

	public DecisionEngine(BehaviorCatalog catalog, List<DecisionModifier> modifiers, RandomGenerator random) {
		this.catalog = Objects.requireNonNull(catalog, "catalog");
		Objects.requireNonNull(modifiers, "modifiers");
		this.modifiers = List.copyOf(modifiers);
		this.random = Objects.requireNonNull(random, "random");
	}

	public DecisionEngine withCatalog(BehaviorCatalog newCatalog) {
		return new DecisionEngine(newCatalog, modifiers, random);
	}

	public DecisionEngine withModifiers(List<DecisionModifier> newModifiers) {
		return new DecisionEngine(catalog, newModifiers, random);
	}

	public DecisionEngine withAddedModifier(DecisionModifier modifier) {
		Objects.requireNonNull(modifier, "modifier");
		List<DecisionModifier> next = new ArrayList<>(modifiers.size() + 1);
		next.addAll(modifiers);
		next.add(modifier);
		return new DecisionEngine(catalog, next, random);
	}

	public DecisionResult decide(DecisionContext ctx, DecisionState state) {
		return decide(ctx, state, false, DecisionPolicy.BALANCED_DECISION_INTERVAL_TICKS);
	}

	public DecisionResult decide(DecisionContext ctx, DecisionState state, boolean emergency) {
		return decide(ctx, state, emergency, DecisionPolicy.BALANCED_DECISION_INTERVAL_TICKS);
	}

	/**
	 * Decides the next intent.
	 *
	 * @param ctx decision context
	 * @param state previous decision state
	 * @param emergency externally signalled emergency state
	 * @param effectiveDecisionIntervalTicks effective scheduler interval used for commitment ticks
	 * @return immutable decision result
	 */
	public DecisionResult decide(DecisionContext ctx, DecisionState state, boolean emergency,
			int effectiveDecisionIntervalTicks) {
		Objects.requireNonNull(ctx, "ctx");
		Objects.requireNonNull(state, "state");
		if (effectiveDecisionIntervalTicks < 1) {
			throw new IllegalArgumentException("effectiveDecisionIntervalTicks must be positive");
		}

		List<ScoredIntent> candidates = evaluate(ctx);
		long now = ctx.gameTime();
		long lastTransition = state.lastTransitionTick();

		IntentKind originalKind = state.currentIntent() == null
				? null
				: state.currentIntent().intent().kind();

		ScoredIntent current = state.currentIntent();
		int absent = state.absentDecisions();
		if (current != null && isSuppressed(current.intent().kind(), ctx)) {
			current = null;
			absent = 0;
		}

		List<ScoredIntent> aggregated = aggregate(candidates, current);
		ScoredIntent incumbentCandidate = current == null ? null : findByKind(aggregated, current.intent().kind());
		boolean incumbentPresent = incumbentCandidate != null;
		int nextAbsent = current == null ? 0 : (incumbentPresent ? 0 : absent + 1);
		double liveIncumbentScore = current == null ? 0.0
				: (incumbentPresent ? incumbentCandidate.score() : current.score());

		List<ScoredIntent> immediate = new ArrayList<>();
		List<ScoredIntent> sustained = new ArrayList<>();
		List<ScoredIntent> normal = new ArrayList<>();
		for (int i = 0; i < aggregated.size(); i++) {
			ScoredIntent option = aggregated.get(i);
			Urgency urgency = option.intent().urgency();
			if (urgency == Urgency.EMERGENCY) {
				immediate.add(option);
			} else if (urgency == Urgency.SURVIVAL) {
				sustained.add(option);
			} else {
				normal.add(option);
			}
		}

		// Emergency overload: with no urgent proposal and the incumbent kind no longer proposed,
		// replace it immediately with the deterministic best normal (or IDLE), bypassing absence
		// grace, commitment, and cooldown. While the incumbent is still proposed, hysteresis stays intact.
		if (emergency && immediate.isEmpty() && sustained.isEmpty() && state.currentIntent() != null
				&& !incumbentPresent) {
			if (normal.isEmpty()) {
				ScoredIntent idle = idleIntent(0.0);
				return resultChoice(idle, lastTransition, now, 0, originalKind, candidates,
						ChangeCause.EMERGENCY_RECONSIDERED, DecisionMethod.DETERMINISTIC, 0.0, 0.0,
						normal.size(), null,
						new DecisionResult.HoldOutcome(DecisionResult.HoldKind.EMERGENCY, false));
			}
			ScoredIntent picked = pickBestDeterministic(normal);
			return resultChoice(picked, lastTransition, now, 0, originalKind, candidates,
					ChangeCause.EMERGENCY_RECONSIDERED, DecisionMethod.DETERMINISTIC,
					secondBestScore(normal, picked), 0.0, normal.size(), null,
					new DecisionResult.HoldOutcome(DecisionResult.HoldKind.EMERGENCY, false));
		}

		// Immediate lane: EMERGENCY proposals and an EMERGENCY incumbent bypass all gates.
		boolean incumbentImmediate = current != null && current.intent().urgency() == Urgency.EMERGENCY;
		if (!immediate.isEmpty() || incumbentImmediate) {
			if (incumbentImmediate) {
				if (incumbentPresent) {
					ScoredIntent challenger = bestChallenger(immediate, current.intent().kind(), liveIncumbentScore,
							DecisionPolicy.URGENT_SWITCH_MARGIN);
					if (challenger != null) {
						return resultChoice(challenger, lastTransition, now, 0, originalKind, candidates,
								ChangeCause.EMERGENCY_SWITCH, DecisionMethod.DETERMINISTIC,
								liveIncumbentScore, 0.0, immediate.size(), null);
					}
					return result(incumbentCandidate, lastTransition, now, 0, originalKind, candidates,
							DecisionResult.HoldKind.URGENT, false);
				}
				// Immediate incumbent absent: release immediately with no grace.
				if (!immediate.isEmpty()) {
					ScoredIntent picked = pickBestDeterministic(immediate);
					return resultChoice(picked, lastTransition, now, 0, originalKind, candidates,
							ChangeCause.EMERGENCY_SWITCH, DecisionMethod.DETERMINISTIC,
							secondBestScore(immediate, picked), 0.0, immediate.size(), null);
				}
				// Released: fall through to sustained/normal lanes as if no incumbent.
				current = null;
				incumbentPresent = false;
				incumbentCandidate = null;
				nextAbsent = 0;
				liveIncumbentScore = 0.0;
			} else if (!immediate.isEmpty()) {
				ScoredIntent picked = pickBestDeterministic(immediate);
				if (current != null && picked.intent().kind() == current.intent().kind()) {
					return result(picked, lastTransition, now, nextAbsent, originalKind, candidates,
							DecisionResult.HoldKind.URGENT, false);
				}
				return resultChoice(picked, lastTransition, now, 0, originalKind, candidates,
						ChangeCause.EMERGENCY_SWITCH, DecisionMethod.DETERMINISTIC,
						secondBestScore(immediate, picked), 0.0, immediate.size(), null);
			}
		}

		// DODGE is an immediate-release incumbent when absent: an absent DODGE proposal ends
		// the episode at the next decision without absence grace, then the remaining lane
		// rules pick the replacement (or IDLE) as if no incumbent were held.
		if (current != null && current.intent().kind() == IntentKind.DODGE && !incumbentPresent) {
			current = null;
			incumbentPresent = false;
			incumbentCandidate = null;
			nextAbsent = 0;
			liveIncumbentScore = 0.0;
		}

		// Directive authority lane: an unexpired order that applies to self selects the
		// matching produced intent before sustained/normal lanes, bypassing cooldown,
		// commitment, hysteresis, and absence grace. Emergency/DODGE and personal RETREAT
		// survival remain higher priority. Conflicting individual behaviors also suppress
		// their proposals while an active directive applies to self.
		DirectiveAuthority authority = ctx.groupAuthority().directive()
				.filter(candidateAuthority -> candidateAuthority.appliesToSelf()
						&& now <= candidateAuthority.leaseExpiresAtTick())
				.orElse(null);
		if (authority != null) {
			GroupDirective directive = authority.directive();
			IntentKind orderedKind = directiveIntentKind(directive.kind());
			if (orderedKind != null) {
				List<ScoredIntent> dodgeCandidates = filterByKind(candidates, IntentKind.DODGE);
				if (!dodgeCandidates.isEmpty()) {
					ScoredIntent picked = aggregate(dodgeCandidates, current).get(0);
					if (current != null && picked.intent().kind() == current.intent().kind()) {
						return result(picked, lastTransition, now, 0, originalKind, candidates,
								DecisionResult.HoldKind.DIRECTIVE, false);
					}
					return directiveChoice(picked, lastTransition, now, 0, originalKind, candidates,
							picked.intent().urgency() == Urgency.SURVIVAL
									? ChangeCause.SUSTAINED_SURVIVAL : null,
							DecisionMethod.DETERMINISTIC, secondBestScore(dodgeCandidates, picked),
							0.0, dodgeCandidates.size(), null);
				}
				if (directive.kind() == DirectiveKind.FOCUS_TARGET
						|| directive.kind() == DirectiveKind.SEEK_COVER) {
					List<ScoredIntent> personalRetreats = filterPersonalRetreat(candidates);
					if (!personalRetreats.isEmpty()) {
						ScoredIntent picked = aggregate(personalRetreats, current).get(0);
						if (current != null && picked.intent().kind() == current.intent().kind()) {
							return result(picked, lastTransition, now, 0, originalKind, candidates,
									DecisionResult.HoldKind.DIRECTIVE, false);
						}
						return directiveChoice(picked, lastTransition, now, 0, originalKind, candidates,
								ChangeCause.SUSTAINED_SURVIVAL, DecisionMethod.DETERMINISTIC,
								secondBestScore(personalRetreats, picked), 0.0,
								personalRetreats.size(), null);
					}
				}
				List<ScoredIntent> matching = filterByKind(candidates, orderedKind);
				if (!matching.isEmpty()) {
					List<ScoredIntent> payloadMatched = new ArrayList<>();
					for (int i = 0; i < matching.size(); i++) {
						ScoredIntent option = matching.get(i);
						if (matchesDirectivePayload(option.intent(), directive)) {
							payloadMatched.add(option);
						}
					}
					List<ScoredIntent> preferred = payloadMatched.isEmpty() ? matching : payloadMatched;
					ScoredIntent selected = aggregate(preferred, current).get(0);
					String detail = "follows leader order: "
							+ ExplanationText.label(directive.kind());
					return directiveResult(selected, lastTransition, now, originalKind, candidates,
							detail, preferred.size());
				}
			}
		}

		// Sustained lane: SURVIVAL proposals and a SURVIVAL incumbent.
		boolean incumbentSustained = current != null && current.intent().urgency() == Urgency.SURVIVAL;
		if (incumbentSustained) {
			if (incumbentPresent) {
				ScoredIntent challenger = null;
				if (now >= lastTransition
						&& now - lastTransition >= DecisionPolicy.SURVIVAL_SWITCH_DWELL_TICKS) {
					challenger = bestChallenger(sustained, current.intent().kind(), liveIncumbentScore,
							DecisionPolicy.URGENT_SWITCH_MARGIN);
				}
				if (challenger != null) {
					return resultChoice(challenger, lastTransition, now, 0, originalKind, candidates,
							ChangeCause.SUSTAINED_SURVIVAL, DecisionMethod.DETERMINISTIC,
							liveIncumbentScore, 0.0, sustained.size(), null);
				}
				return result(incumbentCandidate, lastTransition, now, 0, originalKind, candidates,
						DecisionResult.HoldKind.URGENT, false);
			}
			if (nextAbsent <= DecisionPolicy.ABSENCE_GRACE_DECISIONS) {
				return result(current, lastTransition, now, nextAbsent, originalKind, candidates,
						DecisionResult.HoldKind.ABSENT_GRACE, false);
			}
			if (!sustained.isEmpty()) {
				ScoredIntent picked = pickBestDeterministic(sustained);
				return resultChoice(picked, lastTransition, now, 0, originalKind, candidates,
						ChangeCause.SUSTAINED_SURVIVAL, DecisionMethod.DETERMINISTIC,
						secondBestScore(sustained, picked), 0.0, sustained.size(), null);
			}
			// Stale sustained incumbent with no substitution: release to normal using stale
			// rules: deterministic best normal after the 10-tick cooldown, else IDLE once cooldown permits.
			if (normal.isEmpty()) {
				if (canReturnToIdle(lastTransition, now)) {
					ScoredIntent idle = idleIntent(0.0);
					return resultChoice(idle, lastTransition, now, 0, originalKind, candidates,
							ChangeCause.URGENCY_RELEASED, DecisionMethod.DETERMINISTIC, 0.0, 0.0, 0, null);
				}
				return result(current, lastTransition, now, nextAbsent, originalKind, candidates,
						DecisionResult.HoldKind.STALE_COOLDOWN, false);
			}
			if (!satisfiesDwell(lastTransition, now, DecisionPolicy.TRANSITION_COOLDOWN_TICKS)) {
				return result(current, lastTransition, now, nextAbsent, originalKind, candidates,
						DecisionResult.HoldKind.STALE_COOLDOWN, false);
			}
			ScoredIntent picked = pickBestDeterministic(normal);
			return resultChoice(picked, lastTransition, now, 0, originalKind, candidates,
					ChangeCause.STALE_PROPOSAL, DecisionMethod.DETERMINISTIC,
					secondBestScore(normal, picked), 0.0, normal.size(), null);
		} else if (!sustained.isEmpty()) {
			ScoredIntent picked = pickBestDeterministic(sustained);
			if (current != null && picked.intent().kind() == current.intent().kind()) {
				return result(picked, lastTransition, now, nextAbsent, originalKind, candidates,
						DecisionResult.HoldKind.URGENT, false);
			}
			return resultChoice(picked, lastTransition, now, 0, originalKind, candidates,
					ChangeCause.SUSTAINED_SURVIVAL, DecisionMethod.DETERMINISTIC,
					secondBestScore(sustained, picked), 0.0, sustained.size(), null);
		}

		// Normal lane.
		if (normal.isEmpty()) {
			if (current == null) {
				ScoredIntent idle = idleIntent(0.0);
				return result(idle, lastTransition, now, 0, originalKind, candidates,
						DecisionResult.HoldKind.NO_CHALLENGER, false);
			}
			if (current.intent().kind() == IntentKind.IDLE) {
				return result(current, lastTransition, now, 0, originalKind, candidates,
						DecisionResult.HoldKind.NO_CHALLENGER, false);
			}
			if (nextAbsent <= DecisionPolicy.ABSENCE_GRACE_DECISIONS) {
				return result(current, lastTransition, now, nextAbsent, originalKind, candidates,
						DecisionResult.HoldKind.ABSENT_GRACE, false);
			}
			if (canReturnToIdle(lastTransition, now)) {
				ScoredIntent idle = idleIntent(0.0);
				return resultChoice(idle, lastTransition, now, 0, originalKind, candidates,
						ChangeCause.URGENCY_RELEASED, DecisionMethod.DETERMINISTIC, 0.0, 0.0, 0, null);
			}
			return result(current, lastTransition, now, nextAbsent, originalKind, candidates,
					DecisionResult.HoldKind.STALE_COOLDOWN, false);
		}

		if (current == null) {
			// Only weighted-draw case: initial or released normal choice.
			ScoredIntent picked = pickWeighted(normal);
			return resultChoice(picked, lastTransition, now, 0, originalKind, candidates,
					ChangeCause.WEIGHTED_CHOICE, DecisionMethod.WEIGHTED,
					secondBestScore(normal, picked), 0.0, normal.size(), null);
		}

		// Leaving IDLE (synthesized or proposed) requires cooldown + hysteresis, no commitment,
		// and never waits on absence grace or stale replacement.
		if (current.intent().kind() == IntentKind.IDLE) {
			ScoredIntent idleRepresentative = incumbentPresent ? incumbentCandidate : current;
			double liveIdleScore = incumbentPresent ? liveIncumbentScore : current.score();
			long idleGateTicks = HoldGates.requiredHoldTicks(IntentKind.IDLE, Urgency.IDLE,
					effectiveDecisionIntervalTicks);
			if (!satisfiesDwell(lastTransition, now, idleGateTicks)) {
				return result(idleRepresentative, lastTransition, now, 0, originalKind, candidates,
						DecisionResult.HoldKind.COOLDOWN, false);
			}
			ScoredIntent challenger = bestChallenger(normal, IntentKind.IDLE, liveIdleScore,
					DecisionPolicy.HYSTERESIS_FRACTION);
			if (challenger == null) {
				boolean evaluated = hasRival(normal, IntentKind.IDLE);
				return result(idleRepresentative, lastTransition, now, 0, originalKind, candidates,
						evaluated ? DecisionResult.HoldKind.BELOW_MARGIN
								: DecisionResult.HoldKind.NO_CHALLENGER,
						evaluated);
			}
			return resultChoice(challenger, lastTransition, now, 0, originalKind, candidates,
					ChangeCause.STRONGER_OPTION, DecisionMethod.DETERMINISTIC, liveIdleScore, 0.0,
					normal.size(), null);
		}

		if (incumbentPresent) {
			long gateTicks = HoldGates.requiredHoldTicks(current.intent().kind(),
					current.intent().urgency(), effectiveDecisionIntervalTicks);
			if (!satisfiesDwell(lastTransition, now, gateTicks)) {
				long elapsed = now >= lastTransition ? now - lastTransition : 0L;
				DecisionResult.HoldKind holdKind = elapsed < DecisionPolicy.TRANSITION_COOLDOWN_TICKS
						? DecisionResult.HoldKind.COOLDOWN : DecisionResult.HoldKind.COMMITMENT;
				return result(incumbentCandidate, lastTransition, now, 0, originalKind, candidates,
						holdKind, false);
			}
			ScoredIntent challenger = bestChallenger(normal, current.intent().kind(), liveIncumbentScore,
					DecisionPolicy.HYSTERESIS_FRACTION);
			if (challenger == null) {
				boolean evaluated = hasRival(normal, current.intent().kind());
				return result(incumbentCandidate, lastTransition, now, 0, originalKind, candidates,
						evaluated ? DecisionResult.HoldKind.BELOW_MARGIN
								: DecisionResult.HoldKind.NO_CHALLENGER,
						evaluated);
			}
			return resultChoice(challenger, lastTransition, now, 0, originalKind, candidates,
					ChangeCause.STRONGER_OPTION, DecisionMethod.DETERMINISTIC, liveIncumbentScore,
					0.0, normal.size(), null);
		}

		// Normal incumbent absent.
		if (nextAbsent <= DecisionPolicy.ABSENCE_GRACE_DECISIONS) {
			return result(current, lastTransition, now, nextAbsent, originalKind, candidates,
					DecisionResult.HoldKind.ABSENT_GRACE, false);
		}
		// Stale: ignore hysteresis/commitment but keep the 10-tick cooldown.
		if (!satisfiesDwell(lastTransition, now, DecisionPolicy.TRANSITION_COOLDOWN_TICKS)) {
			return result(current, lastTransition, now, nextAbsent, originalKind, candidates,
					DecisionResult.HoldKind.STALE_COOLDOWN, false);
		}
		ScoredIntent picked = pickBestDeterministic(normal);
		return resultChoice(picked, lastTransition, now, 0, originalKind, candidates,
				ChangeCause.STALE_PROPOSAL, DecisionMethod.DETERMINISTIC,
				secondBestScore(normal, picked), 0.0, normal.size(), null);
	}

	private static IntentKind directiveIntentKind(DirectiveKind kind) {
		return switch (kind) {
			case RETREAT -> IntentKind.RETREAT;
			case SEEK_COVER -> IntentKind.SEEK_COVER;
			case FOCUS_TARGET -> IntentKind.ENGAGE;
			default -> null;
		};
	}

	private static List<ScoredIntent> filterByKind(List<ScoredIntent> candidates, IntentKind kind) {
		List<ScoredIntent> matching = new ArrayList<>();
		for (int i = 0; i < candidates.size(); i++) {
			ScoredIntent candidate = candidates.get(i);
			if (candidate.intent().kind() == kind) {
				matching.add(candidate);
			}
		}
		return matching;
	}

	private static List<ScoredIntent> filterPersonalRetreat(List<ScoredIntent> candidates) {
		List<ScoredIntent> matching = new ArrayList<>();
		for (int i = 0; i < candidates.size(); i++) {
			ScoredIntent candidate = candidates.get(i);
			if (candidate.intent().kind() == IntentKind.RETREAT
					&& candidate.intent().urgency() == Urgency.SURVIVAL) {
				matching.add(candidate);
			}
		}
		return matching;
	}

	private static boolean matchesDirectivePayload(Intent intent, GroupDirective directive) {
		switch (directive.kind()) {
			case RETREAT:
			case SEEK_COVER:
				if (directive.destination() != null
						&& !Objects.equals(intent.destination(), directive.destination())) {
					return false;
				}
				return true;
			case FOCUS_TARGET:
				if (directive.target() != null
						&& !Objects.equals(intent.target(), directive.target())) {
					return false;
				}
				if (directive.destination() != null
						&& !Objects.equals(intent.destination(), directive.destination())) {
					return false;
				}
				return true;
			default:
				return false;
		}
	}

	private static DecisionResult directiveResult(ScoredIntent chosen, long lastTransition, long now,
			IntentKind originalKind, List<ScoredIntent> candidates, String detail, int optionCount) {
		IntentKind previousKind = originalKind == null ? IntentKind.IDLE : originalKind;
		boolean initial = originalKind == null;
		boolean transitioned = chosen.intent().kind() != previousKind;
		long transitionTick = (initial || transitioned) ? now : lastTransition;
		Optional<ChangeExplanation> change = Optional.empty();
		if (initial || transitioned) {
			ScoreComparison comparison = new ScoreComparison(chosen.score(),
					secondBestScore(candidates, chosen), 0.0, DecisionMethod.STATE,
					Math.max(0, optionCount));
			change = Optional.of(new ChangeExplanation(now, ChangeDomain.INTENT,
					ChangeCause.DIRECTIVE_ORDER, TriggerSource.DECISION_ENGINE,
					originalKind == null ? "" : originalKind.name(), chosen.intent().kind().name(),
					detail, Optional.of(comparison)));
		}
		Optional<DecisionResult.HoldOutcome> hold = Optional.of(
				new DecisionResult.HoldOutcome(DecisionResult.HoldKind.DIRECTIVE, false));
		return new DecisionResult(chosen, new DecisionState(chosen, transitionTick, 0), candidates,
				transitioned, change, hold);
	}

	/**
	 * Directive-lane choice that also carries DIRECTIVE lane metadata across transitions so
	 * runtime explanations never fall back to legacy cooldown/commitment inference.
	 */
	private static DecisionResult directiveChoice(ScoredIntent chosen, long lastTransition, long now,
			int absentDecisions, IntentKind originalKind, List<ScoredIntent> candidates,
			ChangeCause requestedCause, DecisionMethod method, double rivalScore, double requiredScore,
			int optionCount, String detail) {
		DecisionResult base = resultChoice(chosen, lastTransition, now, absentDecisions, originalKind,
				candidates, requestedCause, method, rivalScore, requiredScore, optionCount, detail);
		return new DecisionResult(base.chosen(), base.nextState(), base.candidates(), base.transitioned(),
				base.change(), Optional.of(new DecisionResult.HoldOutcome(
						DecisionResult.HoldKind.DIRECTIVE, false)));
	}

	private static boolean satisfiesDwell(long lastTransition, long now, long requiredTicks) {
		if (now < lastTransition) {
			return false;
		}
		return now - lastTransition >= requiredTicks;
	}

	private static DecisionResult result(ScoredIntent chosen, long lastTransition, long now, int absentDecisions,
			IntentKind originalKind, List<ScoredIntent> candidates, DecisionResult.HoldKind holdKind,
			boolean marginEvaluated) {
		return resultChoice(chosen, lastTransition, now, absentDecisions, originalKind, candidates,
				null, DecisionMethod.DETERMINISTIC, 0.0, 0.0, candidates.size(), null,
				holdKind == null ? null : new DecisionResult.HoldOutcome(holdKind, marginEvaluated));
	}

	private static DecisionResult resultChoice(ScoredIntent chosen, long lastTransition, long now,
			int absentDecisions, IntentKind originalKind, List<ScoredIntent> candidates,
			ChangeCause requestedCause, DecisionMethod method, double rivalScore, double requiredScore,
			int optionCount, String detail) {
		return resultChoice(chosen, lastTransition, now, absentDecisions, originalKind, candidates,
				requestedCause, method, rivalScore, requiredScore, optionCount, detail, null);
	}

	private static DecisionResult resultChoice(ScoredIntent chosen, long lastTransition, long now,
			int absentDecisions, IntentKind originalKind, List<ScoredIntent> candidates,
			ChangeCause requestedCause, DecisionMethod method, double rivalScore, double requiredScore,
			int optionCount, String detail, DecisionResult.HoldOutcome hold) {
		IntentKind previousKind = originalKind == null ? IntentKind.IDLE : originalKind;
		boolean initial = originalKind == null;
		boolean transitioned = chosen.intent().kind() != previousKind;
		long transitionTick = (initial || transitioned) ? now : lastTransition;
		Optional<ChangeExplanation> change = Optional.empty();
		if (initial || transitioned) {
			ChangeCause cause;
			if (initial) {
				cause = ChangeCause.INITIAL_CHOICE;
			} else if (requestedCause != null) {
				cause = requestedCause;
			} else if (chosen.intent().kind() == IntentKind.IDLE) {
				cause = ChangeCause.URGENCY_RELEASED;
			} else {
				cause = ChangeCause.STRONGER_OPTION;
			}
			DecisionMethod effectiveMethod = method == null ? DecisionMethod.DETERMINISTIC : method;
			int options = Math.max(0, optionCount);
			ScoreComparison comparison = effectiveMethod == DecisionMethod.WEIGHTED
					? ScoreComparison.weighted(chosen.score(), rivalScore, requiredScore, options)
					: new ScoreComparison(chosen.score(), rivalScore, requiredScore, effectiveMethod, options);
			String changeDetail = detail != null ? detail : chosen.intent().reason();
			change = Optional.of(new ChangeExplanation(now, ChangeDomain.INTENT, cause,
					TriggerSource.DECISION_ENGINE,
					originalKind == null ? "" : originalKind.name(), chosen.intent().kind().name(),
					changeDetail, Optional.of(comparison)));
		}
		Optional<DecisionResult.HoldOutcome> holdOutcome = (initial || transitioned || hold == null)
				? Optional.empty() : Optional.of(hold);
		return new DecisionResult(chosen, new DecisionState(chosen, transitionTick, absentDecisions), candidates,
				transitioned, change, holdOutcome);
	}

	private static boolean hasRival(List<ScoredIntent> options, IntentKind incumbentKind) {
		for (int i = 0; i < options.size(); i++) {
			ScoredIntent option = options.get(i);
			if (option != null && option.intent().kind() != incumbentKind) {
				return true;
			}
		}
		return false;
	}

	private static double secondBestScore(List<ScoredIntent> options, ScoredIntent chosen) {
		double best = 0.0;
		for (int i = 0; i < options.size(); i++) {
			ScoredIntent option = options.get(i);
			if (option == chosen || option.intent().kind() == chosen.intent().kind()) {
				continue;
			}
			if (option.score() > best) {
				best = option.score();
			}
		}
		return best;
	}

	private static ScoredIntent findByKind(List<ScoredIntent> candidates, IntentKind kind) {
		for (int i = 0; i < candidates.size(); i++) {
			ScoredIntent candidate = candidates.get(i);
			if (candidate.intent().kind() == kind) {
				return candidate;
			}
		}
		return null;
	}

	private List<ScoredIntent> aggregate(List<ScoredIntent> evaluated, ScoredIntent incumbent) {
		Map<IntentKind, ScoredIntent> representatives = new LinkedHashMap<>();
		for (int i = 0; i < evaluated.size(); i++) {
			ScoredIntent candidate = evaluated.get(i);
			IntentKind kind = candidate.intent().kind();
			ScoredIntent existing = representatives.get(kind);
			if (existing == null || isBetterRepresentative(candidate, existing, incumbent)) {
				representatives.put(kind, candidate);
			}
		}
		return new ArrayList<>(representatives.values());
	}

	private static boolean isBetterRepresentative(ScoredIntent candidate, ScoredIntent existing,
			ScoredIntent incumbent) {
		int urgency = Integer.compare(candidate.intent().urgency().ordinal(),
				existing.intent().urgency().ordinal());
		if (urgency != 0) {
			return urgency < 0;
		}
		int score = Double.compare(candidate.score(), existing.score());
		if (score != 0) {
			return score > 0;
		}
		if (incumbent != null) {
			boolean candidateMatches = payloadMatches(candidate.intent(), incumbent.intent());
			boolean existingMatches = payloadMatches(existing.intent(), incumbent.intent());
			if (candidateMatches != existingMatches) {
				return candidateMatches;
			}
		}
		int target = compareRef(candidate.intent().target(), existing.intent().target());
		if (target != 0) {
			return target < 0;
		}
		int destination = compareVec(candidate.intent().destination(), existing.intent().destination());
		if (destination != 0) {
			return destination < 0;
		}
		// Catalog order is preserved by keeping the existing representative on full ties.
		return false;
	}

	private static boolean payloadMatches(Intent candidate, Intent incumbent) {
		if (candidate.kind() != incumbent.kind()) {
			return false;
		}
		return Objects.equals(candidate.target(), incumbent.target())
				&& Objects.equals(candidate.destination(), incumbent.destination())
				&& Objects.equals(candidate.protectee(), incumbent.protectee())
				&& Double.compare(candidate.speed(), incumbent.speed()) == 0;
	}

	private static int compareRef(EntityRef a, EntityRef b) {
		if (a == null && b == null) {
			return 0;
		}
		if (a == null) {
			return 1;
		}
		if (b == null) {
			return -1;
		}
		int id = a.id().compareTo(b.id());
		if (id != 0) {
			return id;
		}
		return Integer.compare(a.kind().ordinal(), b.kind().ordinal());
	}

	private static int compareVec(Vec3 a, Vec3 b) {
		if (a == null && b == null) {
			return 0;
		}
		if (a == null) {
			return 1;
		}
		if (b == null) {
			return -1;
		}
		int x = Double.compare(a.x(), b.x());
		if (x != 0) {
			return x;
		}
		int y = Double.compare(a.y(), b.y());
		if (y != 0) {
			return y;
		}
		return Double.compare(a.z(), b.z());
	}

	private static ScoredIntent pickBestDeterministic(List<ScoredIntent> options) {
		ScoredIntent best = options.get(0);
		for (int i = 1; i < options.size(); i++) {
			ScoredIntent option = options.get(i);
			if (compareByScore(option, best) < 0) {
				best = option;
			}
		}
		return best;
	}

	private static ScoredIntent bestChallenger(List<ScoredIntent> options, IntentKind incumbentKind,
			double incumbentScore, double margin) {
		ScoredIntent best = null;
		for (int i = 0; i < options.size(); i++) {
			ScoredIntent option = options.get(i);
			if (option.intent().kind() == incumbentKind) {
				continue;
			}
			if (!clearsMargin(incumbentScore, option.score(), margin)) {
				continue;
			}
			if (best == null || compareByScore(option, best) < 0) {
				best = option;
			}
		}
		return best;
	}

	private static boolean clearsMargin(double incumbentScore, double candidateScore, double margin) {
		if (candidateScore <= 0.0) {
			return false;
		}
		if (incumbentScore <= 0.0) {
			return true;
		}
		return candidateScore >= incumbentScore * (1.0 + margin);
	}

	/** Lower return value means a stronger option (higher score, then lower kind ordinal). */
	private static int compareByScore(ScoredIntent a, ScoredIntent b) {
		int score = Double.compare(b.score(), a.score());
		if (score != 0) {
			return score;
		}
		return Integer.compare(a.intent().kind().ordinal(), b.intent().kind().ordinal());
	}

	private static boolean canReturnToIdle(long lastTransition, long now) {
		if (now < lastTransition) {
			return false;
		}
		return now - lastTransition >= DecisionPolicy.TRANSITION_COOLDOWN_TICKS;
	}

	private List<ScoredIntent> evaluate(DecisionContext ctx) {
		List<ScoredIntent> candidates = new ArrayList<>();
		if (!ctx.profile().alive()) {
			return candidates;
		}
		List<Behavior> behaviors = catalog.behaviors();
		for (int i = 0; i < behaviors.size(); i++) {
			Behavior behavior = behaviors.get(i);
			if (behavior == null) {
				continue;
			}
			Optional<ScoredIntent> proposal = behavior.propose(ctx);
			if (proposal == null || proposal.isEmpty()) {
				continue;
			}
			ScoredIntent raw = proposal.get();
			if (raw == null || raw.score() <= 0.0 || !Double.isFinite(raw.score())) {
				continue;
			}
			IntentKind kind = raw.intent().kind();
			if (isSuppressed(kind, ctx)) {
				continue;
			}
			double score = raw.score();
			for (int m = 0; m < modifiers.size(); m++) {
				DecisionModifier modifier = modifiers.get(m);
				if (modifier == null) {
					continue;
				}
				score = modifier.adjust(kind, score, ctx);
				if (!Double.isFinite(score)) {
					score = 0.0;
					break;
				}
			}
			if (score <= 0.0) {
				continue;
			}
			candidates.add(new ScoredIntent(raw.intent(), score));
		}
		return candidates;
	}

	private boolean isSuppressed(IntentKind kind, DecisionContext ctx) {
		if (kind == IntentKind.IDLE) {
			return false;
		}
		if (!ctx.profile().alive()) {
			return true;
		}
		boolean leaderKind = LEADER_KINDS.contains(kind);
		boolean hostileKind = HOSTILE_KINDS.contains(kind);
		if (ctx.profile().has(MobCapability.BOSS) && (hostileKind || leaderKind)) {
			return true;
		}
		if (ctx.rules().peaceful() && (hostileKind || leaderKind)) {
			return true;
		}
		return false;
	}

	private ScoredIntent pickWeighted(List<ScoredIntent> options) {
		if (options.size() == 1) {
			return options.get(0);
		}
		double total = 0.0;
		for (int i = 0; i < options.size(); i++) {
			total += options.get(i).score();
		}
		if (total <= 0.0) {
			return options.get(0);
		}
		double draw = random.nextDouble() * total;
		double running = 0.0;
		for (int i = 0; i < options.size(); i++) {
			ScoredIntent option = options.get(i);
			running += option.score();
			if (draw < running) {
				return option;
			}
		}
		return options.get(options.size() - 1);
	}

	/**
	 * Shared pure gate predicates used by the decision engine and holding explanations so
	 * reported holds cannot drift from the actual lane/gate logic.
	 */
	public static final class HoldGates {
		private HoldGates() {
		}

		/** EMERGENCY and SURVIVAL lanes bypass cooldown and commitment gates. */
		public static boolean bypassesUrgentGates(IntentKind kind, Urgency urgency) {
			return DecisionPolicy.urgentBypass(urgency);
		}

		/**
		 * Cooldown applies to non-urgent tactical/IDLE intents, but is suppressed during
		 * absence grace for a non-IDLE incumbent and restored only for IDLE/present
		 * (absentDecisions == 0) or stale-absent (past absence grace) states. EMERGENCY
		 * bypasses cooldown; a stale SURVIVAL incumbent still uses the stale cooldown.
		 */
		public static boolean cooldownHoldApplies(IntentKind kind, Urgency urgency, int absentDecisions) {
			if (kind == null || urgency == null) {
				return false;
			}
			if (kind == IntentKind.IDLE) {
				return true;
			}
			if (urgency == Urgency.EMERGENCY) {
				return false;
			}
			if (urgency == Urgency.SURVIVAL) {
				return absentDecisions > DecisionPolicy.ABSENCE_GRACE_DECISIONS;
			}
			if (absentDecisions <= 0) {
				return true;
			}
			return absentDecisions > DecisionPolicy.ABSENCE_GRACE_DECISIONS;
		}

		/** Backwards-compatible overload treating the incumbent as present. */
		public static boolean cooldownHoldApplies(IntentKind kind, Urgency urgency) {
			return cooldownHoldApplies(kind, urgency, 0);
		}

		/** Commitment applies only while the incumbent is still present (no absences). */
		public static boolean commitmentHoldApplies(IntentKind kind, Urgency urgency, int absentDecisions) {
			return kind != null && urgency != null && kind != IntentKind.IDLE
					&& !bypassesUrgentGates(kind, urgency) && absentDecisions == 0;
		}

		/** Backwards-compatible overload treating the incumbent as present. */
		public static boolean commitmentHoldApplies(IntentKind kind, Urgency urgency) {
			return commitmentHoldApplies(kind, urgency, 0);
		}

		/**
		 * Margin holds apply only to non-urgent intents when the incumbent was still proposed
		 * and a rival/margin comparison actually occurred.
		 */
		public static boolean marginHoldApplies(IntentKind kind, Urgency urgency, int absentDecisions,
				boolean marginEvaluated) {
			if (kind == null || urgency == null || bypassesUrgentGates(kind, urgency)) {
				return false;
			}
			return absentDecisions == 0 && marginEvaluated;
		}

		/** Combined cooldown/commitment gate ticks before a normal/IDLE transition may switch. */
		public static long requiredHoldTicks(IntentKind kind, Urgency urgency, int intervalTicks) {
			int safeInterval = Math.max(1, intervalTicks);
			if (urgency != null && bypassesUrgentGates(kind, urgency)) {
				return 0L;
			}
			if (kind == IntentKind.IDLE) {
				return DecisionPolicy.TRANSITION_COOLDOWN_TICKS;
			}
			return Math.max(DecisionPolicy.TRANSITION_COOLDOWN_TICKS,
					DecisionPolicy.commitmentTicks(safeInterval));
		}
	}

	public static ScoredIntent idleIntent(double score) {
		return new ScoredIntent(
				new Intent(IntentKind.IDLE, Urgency.IDLE, null, null, null, 0.0, "idle fallback"),
				score);
	}
}
