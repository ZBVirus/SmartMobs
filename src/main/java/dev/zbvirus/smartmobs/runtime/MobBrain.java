package dev.zbvirus.smartmobs.runtime;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import dev.zbvirus.smartmobs.core.alert.Alert;
import dev.zbvirus.smartmobs.core.alert.AlertKind;
import dev.zbvirus.smartmobs.core.api.DecisionPolicy;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobWhy;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.ScoredIntent;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DecisionEngine;
import dev.zbvirus.smartmobs.core.decision.DecisionResult;
import dev.zbvirus.smartmobs.core.decision.DecisionState;
import dev.zbvirus.smartmobs.core.decision.DestinationCommitment;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.ChangeLog;
import dev.zbvirus.smartmobs.core.explain.DecisionMethod;
import dev.zbvirus.smartmobs.core.explain.ScoreComparison;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.core.memory.MobMemory;
import dev.zbvirus.smartmobs.core.target.TargetSelection;
import dev.zbvirus.smartmobs.core.target.TargetSource;

/**
 * Per-mob runtime state. Created lazily when a smart-capable mob loads and removed on unload,
 * death, exclusion, or server stop. No static collection retains these objects.
 */
public final class MobBrain {
	public static final int MAX_PENDING_ALERTS = 4;
	/** Grace period an unloaded same-level target is retained as incumbent. */
	public static final int TARGET_UNLOADED_GRACE_TICKS = 40;
	/** Bounded cadence for revalidating committed destinations against WorldSafety. */
	public static final int DESTINATION_VALIDATION_INTERVAL_TICKS = 20;
	private static final long NO_TICK = Long.MIN_VALUE / 4;

	public record PendingAlert(AlertKind kind, EntityRef target, Vec3 position, long createdAtTick,
			Alert incoming) {
		public PendingAlert {
			Objects.requireNonNull(kind, "kind");
		}

		public PendingAlert(AlertKind kind, EntityRef target, Vec3 position, long createdAtTick) {
			this(kind, target, position, createdAtTick, null);
		}
	}

	/**
	 * Lightweight semantic group key used only to diff group/directive/flank changes for
	 * ChangeLog emission. Authorities themselves stay owned by LeaderSystem.
	 */
	public record GroupSemanticKey(
			Optional<UUID> leaderId,
			boolean selfLeader,
			int tier,
			long directiveEpoch,
			String directiveSignature,
			boolean directiveApplies,
			boolean onCommandRoster,
			int flankSlot,
			int flankMax,
			String flankReason) {
		public GroupSemanticKey {
			leaderId = leaderId == null ? Optional.empty() : leaderId;
			directiveSignature = directiveSignature == null ? "" : directiveSignature;
			flankReason = flankReason == null ? "" : flankReason;
		}

		public static GroupSemanticKey empty() {
			return new GroupSemanticKey(Optional.empty(), false, 0, 0L, "", false, false, 0, 0, "");
		}
	}

	/**
	 * Lightweight wild-pack semantic key used only to diff pack lifecycle, alpha, and
	 * shared-target changes for ChangeLog emission. Member counts, reasons, and lease
	 * renewals are deliberately excluded.
	 */
	public record PackSemanticKey(
			boolean present,
			Optional<UUID> alphaId,
			Optional<UUID> targetId) {
		public PackSemanticKey {
			alphaId = alphaId == null ? Optional.empty() : alphaId;
			targetId = targetId == null ? Optional.empty() : targetId;
		}

		public static PackSemanticKey empty() {
			return new PackSemanticKey(false, Optional.empty(), Optional.empty());
		}
	}

	final UUID entityId;
	EntityRef selfRef;
	ResolvedProfile profile;
	DecisionState decisionState = DecisionState.initial();
	Intent currentIntent;
	double currentIntentScore;
	long lastDecisionTick;
	long nextDecisionTick;
	boolean intentMarginEvaluated = true;
	DecisionResult.HoldKind lastHoldKind;
	boolean decisionHoldSuppressed;
	final MobMemory memory = new MobMemory();
	EntityRef targetRef;
	long targetSinceTick;
	Vec3 lastTargetPos;
	TargetSelection targetSelection;
	TargetSource targetSource = TargetSource.TARGET_SELECTOR;
	long targetUnloadedSinceTick = NO_TICK;
	final ChangeLog changeLog = new ChangeLog();
	private Consumer<ChangeExplanation> changeListener;
	DestinationCommitment destinationCommitment;
	int destinationRevision;
	boolean destinationSatisfied;
	long destinationValidatedTick = NO_TICK;
	long destinationValidationDueTick = NO_TICK;
	long destinationValidationQueuedTick = NO_TICK;
	int effectiveDecisionIntervalTicks = DecisionPolicy.BALANCED_DECISION_INTERVAL_TICKS;
	Optional<EntityRef> lastLeader = Optional.empty();
	int lastOrganizationTier;
	GroupSemanticKey lastGroupSemantic = GroupSemanticKey.empty();
	PackSemanticKey lastPackSemantic = PackSemanticKey.empty();
	final Deque<PendingAlert> pendingAlerts = new ArrayDeque<>(MAX_PENDING_ALERTS);
	boolean urgent;
	boolean emergencyBypass;
	boolean lastBurning;
	double lastHealthFraction = 1.0;
	boolean demolitionPriming;
	boolean demolitionSafe;
	Vec3 demolitionObstacle;
	Vec3 demolitionApproach;
	EntityRef demolitionIntentTarget;
	Vec3 demolitionDirectiveDestination;
	Vec3 demolitionDecisionTargetPos;
	long demolitionPrimeDwellStartTick = NO_TICK;
	long demolitionReleaseDwellStartTick = NO_TICK;
	long demolitionLastVerifyTick = NO_TICK;
	long demolitionLastObstacleLostTick = NO_TICK;
	long rangedReleaseDwellStartTick = NO_TICK;
	UUID rangedReleaseDwellTargetId;
	long sharedProtectionEvalTick = NO_TICK;
	boolean sharedProtectionValue;
	int dodgeSide;
	EntityRef dodgeOwner;
	long dodgeStartTick = NO_TICK;
	long dodgeLastThreatTick = NO_TICK;
	EntityRef dodgeThreatOwner;
	Vec3 dodgeThreatPosition;
	Vec3 dodgeThreatVelocity;
	boolean vanillaTargetOwned;
	EntityRef vanillaTargetRef;
	boolean protectionCached;
	boolean protectedCachedValue;
	long protectionCheckedTick = Long.MIN_VALUE / 4;
	long lastSightingTick = Long.MIN_VALUE / 4;
	UUID lastSightingTarget;
	UUID lastPanicTarget;
	long lastPanicTick = Long.MIN_VALUE / 4;
	long lastAttackTick = Long.MIN_VALUE / 4;
	long lastDebugIntentTick = Long.MIN_VALUE / 4;
	IntentKind lastDebugIntent;
	UUID lastDebugTarget;
	UUID lastDebugLeader;
	boolean debugInitialized;

	/** Whether the intent kind owns a committed destination under the destination authority policy. */
	public static boolean usesDestinationCommitment(IntentKind kind) {
		if (kind == null) {
			return false;
		}
		return switch (kind) {
			case FLEE, HIDE, RETREAT, SEEK_SHADE, SEEK_GOLEM, PROTECT_YOUNG, KITE, SEEK_COVER,
					INVESTIGATE, DODGE -> true;
			default -> false;
		};
	}

	/** Whether the committed destination is stored relative to a moving anchor target. */
	public static boolean isTargetRelativeDestination(IntentKind kind) {
		return kind == IntentKind.KITE || kind == IntentKind.SEEK_COVER
				|| kind == IntentKind.PROTECT_YOUNG;
	}

	/** Computes the desired world point for a commitment given the current anchor position. */
	public static Vec3 resolveCommittedPoint(DestinationCommitment commitment, Vec3 anchorPosition) {
		Objects.requireNonNull(commitment, "commitment");
		if (!commitment.targetRelative()) {
			return commitment.point();
		}
		if (anchorPosition == null) {
			return commitment.point();
		}
		return anchorPosition.add(commitment.targetOffset());
	}

	MobBrain(UUID entityId, EntityRef selfRef, ResolvedProfile profile) {
		this.entityId = Objects.requireNonNull(entityId, "entityId");
		this.selfRef = selfRef;
		this.profile = profile;
	}

	public UUID entityId() {
		return entityId;
	}

	public EntityRef selfRef() {
		return selfRef;
	}

	public ResolvedProfile profile() {
		return profile;
	}

	public Intent currentIntent() {
		return currentIntent;
	}

	public double currentIntentScore() {
		return currentIntentScore;
	}

	public long lastDecisionTick() {
		return lastDecisionTick;
	}

	public long nextDecisionTick() {
		return nextDecisionTick;
	}

	public Optional<EntityRef> lastLeader() {
		return lastLeader;
	}

	public int lastOrganizationTier() {
		return lastOrganizationTier;
	}

	public GroupSemanticKey lastGroupSemantic() {
		return lastGroupSemantic;
	}

	public void setLastGroupSemantic(GroupSemanticKey key) {
		this.lastGroupSemantic = key == null ? GroupSemanticKey.empty() : key;
	}

	public PackSemanticKey lastPackSemantic() {
		return lastPackSemantic;
	}

	public void setLastPackSemantic(PackSemanticKey key) {
		this.lastPackSemantic = key == null ? PackSemanticKey.empty() : key;
	}

	public EntityRef targetRef() {
		return targetRef;
	}

	public Vec3 lastTargetPos() {
		return lastTargetPos;
	}

	public boolean isUrgent() {
		return urgent;
	}

	public boolean isEmergencyBypass() {
		return emergencyBypass;
	}

	public boolean isDemolitionPriming() {
		return demolitionPriming;
	}

	public void setDemolitionPriming(boolean priming) {
		this.demolitionPriming = priming;
	}

	public boolean isDemolitionSafe() {
		return demolitionSafe;
	}

	public void setDemolitionSafe(boolean safe) {
		this.demolitionSafe = safe;
	}

	public Vec3 demolitionObstacle() {
		return demolitionObstacle;
	}

	public void setDemolitionObstacle(Vec3 obstacle) {
		this.demolitionObstacle = obstacle;
	}

	public Vec3 demolitionApproach() {
		return demolitionApproach;
	}

	public void setDemolitionApproach(Vec3 approach) {
		this.demolitionApproach = approach;
	}

	public EntityRef demolitionIntentTarget() {
		return demolitionIntentTarget;
	}

	public void setDemolitionIntentTarget(EntityRef target) {
		this.demolitionIntentTarget = target;
	}

	public Vec3 demolitionDirectiveDestination() {
		return demolitionDirectiveDestination;
	}

	public void setDemolitionDirectiveDestination(Vec3 destination) {
		this.demolitionDirectiveDestination = destination;
	}

	/** Decision-time target position used by CreeperDemolishBehavior for the DEMOLISH intent. */
	public Vec3 demolitionDecisionTargetPos() {
		return demolitionDecisionTargetPos;
	}

	public void setDemolitionDecisionTargetPos(Vec3 position) {
		this.demolitionDecisionTargetPos = position;
	}

	public long demolitionPrimeDwellStartTick() {
		return demolitionPrimeDwellStartTick;
	}

	public void setDemolitionPrimeDwellStartTick(long tick) {
		this.demolitionPrimeDwellStartTick = tick;
	}

	public long updateDemolitionPrimeDwell(boolean withinPrimeRange, long now) {
		if (!withinPrimeRange) {
			demolitionPrimeDwellStartTick = NO_TICK;
			return NO_TICK;
		}
		if (demolitionPrimeDwellStartTick == NO_TICK) {
			demolitionPrimeDwellStartTick = now;
		}
		return demolitionPrimeDwellStartTick;
	}

	public long demolitionReleaseDwellStartTick() {
		return demolitionReleaseDwellStartTick;
	}

	public void setDemolitionReleaseDwellStartTick(long tick) {
		this.demolitionReleaseDwellStartTick = tick;
	}

	public long updateDemolitionReleaseDwell(boolean outsideHoldRange, long now) {
		if (!outsideHoldRange) {
			demolitionReleaseDwellStartTick = NO_TICK;
			return NO_TICK;
		}
		if (demolitionReleaseDwellStartTick == NO_TICK) {
			demolitionReleaseDwellStartTick = now;
		}
		return demolitionReleaseDwellStartTick;
	}

	public long demolitionLastVerifyTick() {
		return demolitionLastVerifyTick;
	}

	public void markDemolitionVerified(long now) {
		demolitionLastVerifyTick = now;
	}

	public long demolitionLastObstacleLostTick() {
		return demolitionLastObstacleLostTick;
	}

	/** Marks an obstacle-loss event, returning true only for the first loss in this tick. */
	public boolean markDemolitionObstacleLost(long now) {
		if (demolitionLastObstacleLostTick == now) {
			return false;
		}
		demolitionLastObstacleLostTick = now;
		return true;
	}

	public void clearDemolitionObstacleLost() {
		demolitionLastObstacleLostTick = NO_TICK;
	}

	public long rangedReleaseDwellStartTick() {
		return rangedReleaseDwellStartTick;
	}

	public void setRangedReleaseDwellStartTick(long tick) {
		rangedReleaseDwellStartTick = tick;
	}

	public UUID rangedReleaseDwellTargetId() {
		return rangedReleaseDwellTargetId;
	}

	public void setRangedReleaseDwellTargetId(UUID targetId) {
		this.rangedReleaseDwellTargetId = targetId;
	}

	public long updateRangedReleaseDwell(boolean releaseSatisfied, long now) {
		if (!releaseSatisfied) {
			rangedReleaseDwellStartTick = NO_TICK;
			return NO_TICK;
		}
		if (rangedReleaseDwellStartTick == NO_TICK) {
			rangedReleaseDwellStartTick = now;
		}
		return rangedReleaseDwellStartTick;
	}

	public void clearRangedReleaseDwell() {
		rangedReleaseDwellStartTick = NO_TICK;
		rangedReleaseDwellTargetId = null;
	}

	public void clearDemolitionEpisode(boolean keepObstacle) {
		demolitionPriming = false;
		demolitionSafe = false;
		demolitionPrimeDwellStartTick = NO_TICK;
		demolitionReleaseDwellStartTick = NO_TICK;
		if (!keepObstacle) {
			demolitionLastVerifyTick = NO_TICK;
			demolitionObstacle = null;
			demolitionApproach = null;
			demolitionIntentTarget = null;
			demolitionDirectiveDestination = null;
		}
	}

	public int dodgeSide() {
		return dodgeSide;
	}

	public EntityRef dodgeOwner() {
		return dodgeOwner;
	}

	public long dodgeStartTick() {
		return dodgeStartTick;
	}

	public long dodgeLastThreatTick() {
		return dodgeLastThreatTick;
	}

	public EntityRef dodgeThreatOwner() {
		return dodgeThreatOwner;
	}

	public Vec3 dodgeThreatPosition() {
		return dodgeThreatPosition;
	}

	public Vec3 dodgeThreatVelocity() {
		return dodgeThreatVelocity;
	}

	public boolean hasDodgeEpisode() {
		return dodgeStartTick != NO_TICK;
	}

	/** Records a confirmed incoming projectile and refreshes the last-threat timestamp. */
	public void recordDodgeThreat(EntityRef owner, Vec3 position, Vec3 velocity, long now) {
		this.dodgeThreatOwner = owner;
		this.dodgeThreatPosition = position;
		this.dodgeThreatVelocity = velocity;
		this.dodgeLastThreatTick = now;
	}

	public void beginDodgeEpisode(int side, EntityRef owner, long now) {
		this.dodgeSide = side >= 0 ? 1 : -1;
		this.dodgeOwner = owner;
		this.dodgeStartTick = now;
		if (dodgeLastThreatTick == NO_TICK) {
			this.dodgeLastThreatTick = now;
		}
	}

	public void updateDodgeSide(int side, EntityRef owner) {
		this.dodgeSide = side >= 0 ? 1 : -1;
		if (owner != null) {
			this.dodgeOwner = owner;
		}
	}

	public void endDodgeEpisode() {
		dodgeOwner = null;
		dodgeStartTick = NO_TICK;
		dodgeLastThreatTick = NO_TICK;
		dodgeThreatOwner = null;
		dodgeThreatPosition = null;
		dodgeThreatVelocity = null;
	}

	/** Clears all transient mechanic episode state on protection or lifecycle gates. */
	public void clearMechanicEpisodeState() {
		demolitionPriming = false;
		demolitionSafe = false;
		demolitionObstacle = null;
		demolitionApproach = null;
		demolitionIntentTarget = null;
		demolitionDirectiveDestination = null;
		demolitionDecisionTargetPos = null;
		demolitionPrimeDwellStartTick = NO_TICK;
		demolitionReleaseDwellStartTick = NO_TICK;
		demolitionLastVerifyTick = NO_TICK;
		demolitionLastObstacleLostTick = NO_TICK;
		rangedReleaseDwellStartTick = NO_TICK;
		rangedReleaseDwellTargetId = null;
		dodgeSide = 0;
		dodgeOwner = null;
		dodgeStartTick = NO_TICK;
		dodgeLastThreatTick = NO_TICK;
		dodgeThreatOwner = null;
		dodgeThreatPosition = null;
		dodgeThreatVelocity = null;
	}

	public boolean isVanillaTargetOwned() {
		return vanillaTargetOwned;
	}

	public EntityRef vanillaTargetRef() {
		return vanillaTargetRef;
	}

	public Optional<DecisionState> decisionState() {
		return Optional.of(decisionState);
	}

	public MobMemory memory() {
		return memory;
	}

	public void markAttack(long gameTime) {
		this.lastAttackTick = gameTime;
	}

	public long lastAttackTick() {
		return lastAttackTick;
	}

	public TargetSelection targetSelection() {
		return targetSelection;
	}

	public TargetSource targetSource() {
		return targetSource;
	}

	public long targetUnloadedSinceTick() {
		return targetUnloadedSinceTick;
	}

	public boolean isTargetUnloadedGraceActive() {
		return targetUnloadedSinceTick != NO_TICK;
	}

	public void clearTargetUnloadedGrace() {
		targetUnloadedSinceTick = NO_TICK;
	}

	public ChangeLog changeLog() {
		return changeLog;
	}

	public DestinationCommitment destinationCommitment() {
		return destinationCommitment;
	}

	public int destinationRevision() {
		return destinationRevision;
	}

	public boolean isDestinationSatisfied() {
		return destinationSatisfied;
	}

	public long destinationValidatedTick() {
		return destinationValidatedTick;
	}

	public long destinationValidationDueTick() {
		return destinationValidationDueTick;
	}

	public long destinationValidationQueuedTick() {
		return destinationValidationQueuedTick;
	}

	void markDestinationValidationQueued(long dueTick) {
		this.destinationValidationQueuedTick = dueTick;
	}

	public boolean isDestinationValidationDue(long now) {
		return destinationCommitment != null && (now < destinationValidatedTick
				|| now - destinationValidatedTick >= DESTINATION_VALIDATION_INTERVAL_TICKS);
	}

	public void markDestinationValidated(long now) {
		destinationValidatedTick = now;
		destinationValidationDueTick = now + DESTINATION_VALIDATION_INTERVAL_TICKS;
		destinationValidationQueuedTick = NO_TICK;
	}

	public int effectiveDecisionIntervalTicks() {
		return effectiveDecisionIntervalTicks;
	}

	public void setEffectiveDecisionIntervalTicks(int ticks) {
		if (ticks > 0) {
			this.effectiveDecisionIntervalTicks = ticks;
		}
	}

	public DestinationCommitment commitDestination(Vec3 point, IntentKind kind, EntityRef target,
			dev.zbvirus.smartmobs.core.api.DestinationKind candidateKind, boolean targetRelative,
			Vec3 targetOffset, long now) {
		Objects.requireNonNull(point, "point");
		Objects.requireNonNull(kind, "kind");
		int nextRevision = destinationRevision + 1;
		DestinationCommitment next = new DestinationCommitment(point, kind, target, candidateKind,
				targetRelative, targetOffset == null ? new Vec3(0.0, 0.0, 0.0) : targetOffset, now,
				nextRevision);
		destinationCommitment = next;
		destinationRevision = nextRevision;
		destinationSatisfied = false;
		destinationValidatedTick = now;
		destinationValidationDueTick = now + DESTINATION_VALIDATION_INTERVAL_TICKS;
		destinationValidationQueuedTick = NO_TICK;
		return next;
	}

	public void clearDestination() {
		if (destinationCommitment != null) {
			destinationCommitment = null;
			destinationRevision++;
		}
		destinationSatisfied = false;
		destinationValidatedTick = NO_TICK;
		destinationValidationDueTick = NO_TICK;
		destinationValidationQueuedTick = NO_TICK;
	}

	/** Marks a retained commitment as reached; returns true only on the satisfied transition. */
	public boolean markDestinationReached() {
		if (destinationCommitment == null || destinationSatisfied) {
			return false;
		}
		destinationSatisfied = true;
		return true;
	}

	public void setChangeListener(Consumer<ChangeExplanation> listener) {
		this.changeListener = listener;
	}

	public void recordChange(ChangeExplanation change) {
		if (change == null) {
			return;
		}
		changeLog.add(change);
		Consumer<ChangeExplanation> listener = changeListener;
		if (listener != null) {
			try {
				listener.accept(change);
			} catch (RuntimeException ignored) {
				// Explanation listeners must never affect runtime behavior.
			}
		}
	}

	/** Records whether the last decision reached a rival/margin comparison for the held intent. */
	void updateDecisionHoldContext(DecisionResult result) {
		if (result == null) {
			return;
		}
		decisionHoldSuppressed = false;
		if (result.holdOutcome().isPresent()) {
			DecisionResult.HoldOutcome outcome = result.holdOutcome().get();
			this.lastHoldKind = outcome.kind();
			this.intentMarginEvaluated = outcome.marginEvaluated();
			return;
		}
		// Legacy results without a hold outcome fall back to candidate-based inference; a
		// transition (or initial choice) cleared any previous margin hold. Directive-order
		// transitions never use the legacy cooldown/commitment/margin gates.
		if (result.change().map(change -> change.cause() == ChangeCause.DIRECTIVE_ORDER)
				.orElse(false)) {
			this.lastHoldKind = DecisionResult.HoldKind.DIRECTIVE;
			this.intentMarginEvaluated = false;
			return;
		}
		IntentKind chosenKind = result.chosen().intent().kind();
		boolean rival = false;
		for (ScoredIntent candidate : result.candidates()) {
			if (candidate != null && candidate.intent().kind() != chosenKind) {
				rival = true;
				break;
			}
		}
		this.lastHoldKind = null;
		this.intentMarginEvaluated = rival && !result.transitioned() && result.change().isEmpty();
	}

	/** Clears stale hold context when an applied intent is overridden after the decision. */
	public void clearDecisionHoldContext() {
		this.lastHoldKind = null;
		this.intentMarginEvaluated = false;
		this.decisionHoldSuppressed = true;
	}

	public void clearTargetAuthority(long now) {
		EntityRef lost = targetRef;
		targetRef = null;
		targetSinceTick = now;
		lastTargetPos = null;
		targetSelection = null;
		targetSource = TargetSource.TARGET_SELECTOR;
		targetUnloadedSinceTick = NO_TICK;
		if (lost != null && destinationCommitment != null && destinationCommitment.target() != null
				&& destinationCommitment.target().id().equals(lost.id())) {
			DestinationCommitment old = destinationCommitment;
			clearDestination();
			recordChange(new ChangeExplanation(Math.max(0L, now), ChangeDomain.DESTINATION,
					ChangeCause.DESTINATION_INVALID, TriggerSource.RUNTIME,
					old.kind().name() + " rev " + old.revision(), "", "target lost",
					Optional.empty()));
		}
	}

	/** Clears all transient target/destination authority state on protection or pause gates. */
	public void resetAuthorityState() {
		targetRef = null;
		targetSinceTick = 0;
		lastTargetPos = null;
		targetSelection = null;
		targetSource = TargetSource.TARGET_SELECTOR;
		targetUnloadedSinceTick = NO_TICK;
		clearDestination();
		clearMechanicEpisodeState();
		lastGroupSemantic = GroupSemanticKey.empty();
		lastPackSemantic = PackSemanticKey.empty();
		changeLog.clear();
		lastHoldKind = null;
		intentMarginEvaluated = true;
		decisionHoldSuppressed = false;
	}

	/** Removes authority references to an evicted dead target without touching unrelated state. */
	public void onTargetEvicted(UUID evictedId, long now) {
		if (evictedId == null) {
			return;
		}
		if (targetRef != null && targetRef.id().equals(evictedId)) {
			EntityRef lost = targetRef;
			recordChange(new ChangeExplanation(Math.max(0L, now), ChangeDomain.TARGET,
					ChangeCause.TARGET_LOST, TriggerSource.RUNTIME, targetText(lost), "",
					"target evicted", Optional.empty()));
			clearTargetAuthority(now);
		}
		if (targetSelection != null && targetSelection.target().id().equals(evictedId)) {
			targetSelection = null;
		}
		if (destinationCommitment != null && destinationCommitment.target() != null
				&& destinationCommitment.target().id().equals(evictedId)) {
			DestinationCommitment old = destinationCommitment;
			clearDestination();
			recordChange(new ChangeExplanation(Math.max(0L, now), ChangeDomain.DESTINATION,
					ChangeCause.DESTINATION_INVALID, TriggerSource.RUNTIME,
					old.kind().name() + " rev " + old.revision(), "",
					"destination target evicted", Optional.empty()));
		}
	}

	/** Builds an immutable explanation snapshot from current brain state on demand. */
	public Optional<MobWhy> why(long tick) {
		if (selfRef == null) {
			return Optional.empty();
		}
		long safeTick = Math.max(0L, tick);
		List<ChangeExplanation> holdings = new ArrayList<>(2);
		TargetSelection selection = effectiveTargetSelection();
		if (selection != null && isHoldingReason(selection.reason())) {
			ChangeCause cause = selection.reason().contains("unloaded")
					? ChangeCause.TARGET_TEMPORARILY_UNAVAILABLE
					: ChangeCause.TARGET_HELD;
			ScoreComparison comparison = new ScoreComparison(selection.score(), selection.rivalScore(),
					selection.requiredScore(), DecisionMethod.THRESHOLD);
			holdings.add(new ChangeExplanation(safeTick, ChangeDomain.TARGET, cause,
					TriggerSource.TARGET_SELECTOR, "", targetText(selection.target()),
					selection.reason(), Optional.of(comparison)));
		}
		DestinationCommitment commitment = destinationCommitment;
		if (commitment != null) {
			String detail = destinationSatisfied
					? "destination reached; committed point retained"
					: "destination commitment active until invalidated or kind/target changes";
			holdings.add(new ChangeExplanation(safeTick, ChangeDomain.DESTINATION,
					ChangeCause.DESTINATION_HELD, TriggerSource.RUNTIME, "",
					commitment.kind().name() + " rev " + commitment.revision(), detail, Optional.empty()));
		}
		DecisionState state = decisionState;
		if (currentIntent != null && state != null) {
			long lastTransition = state.lastTransitionTick();
			long elapsed = safeTick >= lastTransition ? safeTick - lastTransition : 0L;
			int interval = Math.max(1, effectiveDecisionIntervalTicks);
			int commitmentTicks = DecisionPolicy.commitmentTicks(interval);
			IntentKind kind = currentIntent.kind();
			Urgency urgency = currentIntent.urgency();
			int absentDecisions = state.absentDecisions();
			Optional<ScoreComparison> comparison = Optional.of(new ScoreComparison(currentIntentScore,
					0.0, 0.0, DecisionMethod.THRESHOLD, 0));
			boolean outcomeKnown = lastHoldKind != null;
			boolean cooldownClaimed = !outcomeKnown
					|| lastHoldKind == DecisionResult.HoldKind.COOLDOWN
					|| lastHoldKind == DecisionResult.HoldKind.STALE_COOLDOWN;
			boolean commitmentClaimed = !outcomeKnown
					|| lastHoldKind == DecisionResult.HoldKind.COMMITMENT;
			boolean marginClaimed = !outcomeKnown
					|| lastHoldKind == DecisionResult.HoldKind.BELOW_MARGIN;
			boolean staleCooldownHold = lastHoldKind == DecisionResult.HoldKind.STALE_COOLDOWN;
			if (!decisionHoldSuppressed && cooldownClaimed
					&& (staleCooldownHold
							|| DecisionEngine.HoldGates.cooldownHoldApplies(kind, urgency, absentDecisions))
					&& elapsed < DecisionPolicy.TRANSITION_COOLDOWN_TICKS) {
				holdings.add(new ChangeExplanation(safeTick, ChangeDomain.INTENT,
						ChangeCause.COOLDOWN_HOLD, TriggerSource.DECISION_ENGINE, "",
						kind.name(),
						"transition cooldown active: " + elapsed + "/"
								+ DecisionPolicy.TRANSITION_COOLDOWN_TICKS + " ticks",
						comparison));
			}
			if (!decisionHoldSuppressed && commitmentClaimed
					&& DecisionEngine.HoldGates.commitmentHoldApplies(kind, urgency, absentDecisions)
					&& elapsed < commitmentTicks) {
				holdings.add(new ChangeExplanation(safeTick, ChangeDomain.INTENT,
						ChangeCause.COMMITMENT_HOLD, TriggerSource.DECISION_ENGINE, "",
						kind.name(),
						"commitment window active: " + elapsed + "/" + commitmentTicks + " ticks",
						comparison));
			}
			long holdTicks = DecisionEngine.HoldGates.requiredHoldTicks(kind, urgency, interval);
			if (!decisionHoldSuppressed && marginClaimed
					&& DecisionEngine.HoldGates.marginHoldApplies(kind, urgency, state.absentDecisions(),
							intentMarginEvaluated) && elapsed >= holdTicks) {
				holdings.add(new ChangeExplanation(safeTick, ChangeDomain.INTENT,
						ChangeCause.BELOW_MARGIN, TriggerSource.DECISION_ENGINE, "",
						kind.name(),
						"held current intent: rival did not clear the hysteresis margin",
						comparison));
			}
			if (!decisionHoldSuppressed && state.absentDecisions() > 0) {
				holdings.add(new ChangeExplanation(safeTick, ChangeDomain.INTENT,
						ChangeCause.PROPOSAL_MISSING, TriggerSource.DECISION_ENGINE, "",
						kind.name(),
						"current proposal absent for " + state.absentDecisions() + " decision(s)",
						comparison));
			}
		}
		return Optional.of(new MobWhy(selfRef, safeTick, currentIntent, currentIntentScore,
				Math.max(0L, lastDecisionTick), Optional.ofNullable(selection),
				Optional.ofNullable(commitment), changeLog.latest(), changeLog.snapshot(), holdings));
	}

	/**
	 * Returns the selection matching current target authority, synthesizing one from the
	 * target ref/source/last-known position when the stored selection is missing or stale.
	 */
	public TargetSelection effectiveTargetSelection() {
		if (targetRef == null) {
			// Preserve legacy selection-only snapshots (authority clears selection together).
			return targetSelection;
		}
		TargetSelection current = targetSelection;
		if (current != null && current.target() != null
				&& current.target().id().equals(targetRef.id())) {
			return current;
		}
		Vec3 position = lastTargetPos != null ? lastTargetPos : new Vec3(0.0, 0.0, 0.0);
		TargetSource source = targetSource != null ? targetSource : TargetSource.TARGET_SELECTOR;
		return new TargetSelection(targetRef, position, 0.0, -1L, false, false, false,
				"current target", Optional.empty(), 0.0, 0.0, source);
	}

	private static boolean isHoldingReason(String reason) {
		if (reason == null || reason.isBlank()) {
			return false;
		}
		return reason.contains("keeping current target") || reason.contains("unloaded")
				|| reason.contains("switch grace") || reason.contains("score margin")
				|| reason.contains("attacked recently");
	}

	private static String targetText(EntityRef ref) {
		return ref == null ? "" : ref.id().toString();
	}

	public void enqueueAlert(AlertKind kind, EntityRef target, Vec3 position, long createdAtTick) {
		enqueuePending(new PendingAlert(kind, target, position, createdAtTick));
	}

	/** Queues an already-dispatched alert for one bounded relay hop. */
	public void enqueueRelay(Alert incoming) {
		if (incoming != null) {
			enqueuePending(new PendingAlert(incoming.kind(), incoming.target(), incoming.position(),
					incoming.createdAtTick(), incoming));
		}
	}

	private void enqueuePending(PendingAlert pending) {
		if (pendingAlerts.size() >= MAX_PENDING_ALERTS) {
			pendingAlerts.pollFirst();
		}
		pendingAlerts.addLast(pending);
	}

	Deque<PendingAlert> pendingAlerts() {
		return pendingAlerts;
	}
}
