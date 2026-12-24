package dev.zbvirus.smartmobs.runtime;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.alert.Alert;
import dev.zbvirus.smartmobs.core.alert.AlertKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DecisionState;
import dev.zbvirus.smartmobs.core.memory.MobMemory;

/**
 * Per-mob runtime state. Created lazily when a smart-capable mob loads and removed on unload,
 * death, exclusion, or server stop. No static collection retains these objects.
 */
public final class MobBrain {
	public static final int MAX_PENDING_ALERTS = 4;

	public record PendingAlert(AlertKind kind, EntityRef target, Vec3 position, long createdAtTick,
			Alert incoming) {
		public PendingAlert {
			Objects.requireNonNull(kind, "kind");
		}

		public PendingAlert(AlertKind kind, EntityRef target, Vec3 position, long createdAtTick) {
			this(kind, target, position, createdAtTick, null);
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
	final MobMemory memory = new MobMemory();
	EntityRef targetRef;
	long targetSinceTick;
	Vec3 lastTargetPos;
	Optional<EntityRef> lastLeader = Optional.empty();
	int lastOrganizationTier;
	final Deque<PendingAlert> pendingAlerts = new ArrayDeque<>(MAX_PENDING_ALERTS);
	boolean urgent;
	boolean emergencyBypass;
	boolean lastBurning;
	double lastHealthFraction = 1.0;
	boolean demolitionPriming;
	boolean demolitionSafe;
	Vec3 demolitionObstacle;
	Vec3 demolitionApproach;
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
