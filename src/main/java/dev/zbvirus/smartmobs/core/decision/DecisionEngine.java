package dev.zbvirus.smartmobs.core.decision;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.random.RandomGenerator;

import dev.zbvirus.smartmobs.core.api.Behavior;
import dev.zbvirus.smartmobs.core.api.BehaviorCatalog;
import dev.zbvirus.smartmobs.core.api.DecisionContext;
import dev.zbvirus.smartmobs.core.api.DecisionModifier;
import dev.zbvirus.smartmobs.core.api.DecisionPolicy;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.Urgency;

/**
 * Stateless weighted-stochastic decision engine with hysteresis, cooldown, and urgent
 * bypass. Behavior changes are event-driven only; no committed timer is kept.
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
		return decide(ctx, state, false);
	}

	/**
	 * Decides the next intent, optionally in an externally signalled emergency state.
	 *
	 * <p>Urgent ({@link Urgency#SURVIVAL}/{@link Urgency#EMERGENCY}) proposals always bypass
	 * hysteresis and cooldown. When {@code emergency} is true and no urgent proposal exists,
	 * the best normal proposal may still replace a missing/stale current intent immediately.
	 */
	public DecisionResult decide(DecisionContext ctx, DecisionState state, boolean emergency) {
		Objects.requireNonNull(ctx, "ctx");
		Objects.requireNonNull(state, "state");

		List<ScoredIntent> candidates = evaluate(ctx);

		DecisionState effectiveState = state;
		if (state.currentIntent() != null && isSuppressed(state.currentIntent().intent().kind(), ctx)) {
			effectiveState = new DecisionState(null, state.lastTransitionTick());
		}

		List<ScoredIntent> urgent = new ArrayList<>();
		List<ScoredIntent> normal = new ArrayList<>();
		for (ScoredIntent candidate : candidates) {
			if (DecisionPolicy.urgentBypass(candidate.intent().urgency())) {
				urgent.add(candidate);
			} else {
				normal.add(candidate);
			}
		}

		ScoredIntent current = effectiveState.currentIntent();
		long lastTransition = effectiveState.lastTransitionTick();
		long now = ctx.gameTime();

		// A current intent that no behavior proposes anymore is stale; its stored score must
		// not keep hysteresis/cooldown blocking forever.
		boolean currentProposed = current == null
				|| containsKind(candidates, current.intent().kind());
		double hysteresisScore = current == null || !currentProposed ? 0.0 : current.score();

		if (!urgent.isEmpty()) {
			ScoredIntent picked = pickWeighted(urgent);
			return applyUrgent(picked, current, lastTransition, now, candidates);
		}

		if (normal.isEmpty()) {
			if (current == null) {
				ScoredIntent idle = idleIntent(0.0);
				return new DecisionResult(idle, new DecisionState(idle, lastTransition), candidates, false);
			}
			if (current.intent().kind() == IntentKind.IDLE) {
				return new DecisionResult(current, effectiveState, candidates, false);
			}
			if (!currentProposed) {
				if (emergency || canReturnToIdle(lastTransition, now)) {
					ScoredIntent idle = idleIntent(0.0);
					return new DecisionResult(idle, new DecisionState(idle, now), candidates, true);
				}
			}
			return new DecisionResult(current, effectiveState, candidates, false);
		}

		if (current != null && !currentProposed && emergency) {
			// No survival/emergency candidate: allow the best normal candidate to replace a
			// missing/stale current intent immediately.
			ScoredIntent picked = pickBest(normal);
			if (picked.intent().kind() == IntentKind.IDLE) {
				return new DecisionResult(picked, new DecisionState(picked, lastTransition), candidates, true);
			}
			return new DecisionResult(picked, new DecisionState(picked, now), candidates, true);
		}

		ScoredIntent picked = pickWeighted(normal);
		if (current == null) {
			if (picked.intent().kind() == IntentKind.IDLE) {
				return new DecisionResult(picked, new DecisionState(picked, lastTransition), candidates, false);
			}
			return new DecisionResult(picked, new DecisionState(picked, now), candidates, true);
		}

		if (picked.intent().kind() == current.intent().kind()) {
			DecisionState nextState = new DecisionState(picked, lastTransition);
			return new DecisionResult(picked, nextState, candidates, false);
		}

		if (DecisionPolicy.canTransition(current.intent().kind(), hysteresisScore, lastTransition, now, picked)) {
			DecisionState nextState = new DecisionState(picked, now);
			return new DecisionResult(picked, nextState, candidates, true);
		}

		return new DecisionResult(current, effectiveState, candidates, false);
	}

	private static boolean containsKind(List<ScoredIntent> candidates, IntentKind kind) {
		for (int i = 0; i < candidates.size(); i++) {
			if (candidates.get(i).intent().kind() == kind) {
				return true;
			}
		}
		return false;
	}

	private static boolean canReturnToIdle(long lastTransition, long now) {
		if (now < lastTransition) {
			return false;
		}
		return now - lastTransition >= DecisionPolicy.TRANSITION_COOLDOWN_TICKS;
	}

	private ScoredIntent pickBest(List<ScoredIntent> options) {
		ScoredIntent best = options.get(0);
		for (int i = 1; i < options.size(); i++) {
			ScoredIntent option = options.get(i);
			double score = option.score();
			double bestScore = best.score();
			if (score > bestScore || (score == bestScore
					&& option.intent().kind().ordinal() < best.intent().kind().ordinal())) {
				best = option;
			}
		}
		return best;
	}

	private DecisionResult applyUrgent(ScoredIntent picked, ScoredIntent current, long lastTransition, long now,
			List<ScoredIntent> candidates) {
		if (current == null) {
			if (picked.intent().kind() == IntentKind.IDLE) {
				return new DecisionResult(picked, new DecisionState(picked, lastTransition), candidates, false);
			}
			return new DecisionResult(picked, new DecisionState(picked, now), candidates, true);
		}
		if (picked.intent().kind() == current.intent().kind()) {
			return new DecisionResult(picked, new DecisionState(picked, lastTransition), candidates, false);
		}
		// Urgent intents bypass hysteresis and cooldown by contract.
		return new DecisionResult(picked, new DecisionState(picked, now), candidates, true);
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

	public static ScoredIntent idleIntent(double score) {
		return new ScoredIntent(
				new Intent(IntentKind.IDLE, Urgency.IDLE, null, null, null, 0.0, "idle fallback"),
				score);
	}
}
