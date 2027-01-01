package dev.zbvirus.smartmobs.mc.goals;

import java.util.EnumSet;
import java.util.Optional;
import java.util.UUID;

import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCapability;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.PathPriority;
import dev.zbvirus.smartmobs.core.api.PathStatus;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.RuleSnapshot;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DestinationCommitment;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.core.profile.ProtectionPolicy;
import dev.zbvirus.smartmobs.mc.combat.DodgePolicy;
import dev.zbvirus.smartmobs.mc.combat.RangedCombatSafety;
import dev.zbvirus.smartmobs.mc.entity.EntityAdapter;
import dev.zbvirus.smartmobs.mc.pathing.McPathingService;
import dev.zbvirus.smartmobs.mc.sensors.WorldSafety;
import dev.zbvirus.smartmobs.mc.special.CreeperDemolitionDriver;
import dev.zbvirus.smartmobs.mc.special.CreeperDemolitionPolicy;
import dev.zbvirus.smartmobs.mc.special.CreeperDemolitionState;
import dev.zbvirus.smartmobs.runtime.GapLeapPolicy;
import dev.zbvirus.smartmobs.runtime.LevelRuntime;
import dev.zbvirus.smartmobs.runtime.MobBrain;
import dev.zbvirus.smartmobs.runtime.PathCachePolicy;
import dev.zbvirus.smartmobs.runtime.SmartMobsRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;

/**
 * Priority-0 smart goal that executes non-IDLE, non-ENGAGE intents using only vanilla
 * movement controls and cached pathing. Protected vanilla states and IDLE/ENGAGE yield all
 * flags so vanilla goals and farms continue normally.
 */
public final class SmartMobGoal extends Goal {
	private static final long ATTACK_COOLDOWN_TICKS = 20L;
	private static final long JUMP_COOLDOWN_TICKS = 12L;
	private static final int OBSTACLE_RECHECK_TICKS = CreeperDemolitionPolicy.CREEPER_VERIFY_INTERVAL_TICKS;
	private static final int TARGET_DESTINATION_REFRESH_TICKS = 10;
	private static final int STATIC_DESTINATION_REFRESH_TICKS = 20;

	private final Mob mob;
	private IntentKind activeKind;
	private boolean requestedPath;
	private boolean abort;
	private long lastDodgeSideCheckTick = Long.MIN_VALUE / 4;
	private long lastJumpTick = Long.MIN_VALUE / 4;
	private Vec3 cachedObstacle;
	private Vec3 cachedApproach;
	private long nextObstacleCheckTick = Long.MIN_VALUE / 4;
	private boolean demolitionPriming;

	private boolean destinationCacheValid;
	private Vec3 cachedDestination;
	private IntentKind cachedDestinationKind;
	private EntityRef cachedDestinationTarget;
	private Vec3 cachedIntentDestination;
	private int cachedDestinationRevision = -1;
	private long cachedDestinationTick = Long.MIN_VALUE / 4;

	private boolean protectionCached;
	private boolean protectedCached;
	private long protectionCheckedTick = Long.MIN_VALUE / 4;

	public SmartMobGoal(Mob mob) {
		this.mob = mob;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
	}

	@Override
	public boolean canUse() {
		LevelRuntime lr = levelRuntime();
		if (lr == null || mob.isRemoved() || !mob.isAlive()) {
			return false;
		}
		MobBrain brain = lr.brain(mob.getUUID());
		if (brain == null) {
			return false;
		}
		Intent intent = brain.currentIntent();
		if (intent == null) {
			return false;
		}
		IntentKind kind = intent.kind();
		if (kind == IntentKind.IDLE || kind == IntentKind.ENGAGE) {
			return false;
		}
		ResolvedProfile profile = brain.profile();
		SmartMobsConfig config = lr.config();
		if (profile == null || profile.tamed() || profile.has(MobCapability.BOSS)) {
			return false;
		}
		if (!categoryEnabled(profile, config)) {
			return false;
		}
		long now = lr.gameTime();
		RuleSnapshot rules = lr.rules();
		if (rules.peaceful() && profile.base().category() == MobCategory.MONSTER) {
			return false;
		}
		if (kind == IntentKind.DEMOLISH && !rules.mobGriefing()) {
			return false;
		}
		if (isProtectedState(profile, now)) {
			return false;
		}
		if (kind == IntentKind.DODGE
				&& !DodgePolicy.threatActive(brain.dodgeLastThreatTick(), now,
						DodgePolicy.releaseGraceTicks(brain.effectiveDecisionIntervalTicks()))
				&& !brain.hasDodgeEpisode()) {
			return false;
		}
		if (requiresDestination(kind)) {
			Vec3 destination = resolveDestinationCached(brain, intent, lr, now);
			if (destination == null) {
				return false;
			}
			McPathingService pathing = lr.pathing();
			EntityRef ref = EntityAdapter.refOf(mob);
			if (!pathing.hasPath(ref) && !pathing.canPlan(ref, now)) {
				return false;
			}
		}
		return true;
	}

	@Override
	public boolean canContinueToUse() {
		if (abort) {
			return false;
		}
		LevelRuntime lr = levelRuntime();
		if (lr == null || mob.isRemoved() || !mob.isAlive()) {
			return false;
		}
		MobBrain brain = lr.brain(mob.getUUID());
		if (brain == null) {
			return false;
		}
		Intent intent = brain.currentIntent();
		if (intent == null || activeKind == null || intent.kind() != activeKind) {
			return false;
		}
		if (activeKind == IntentKind.IDLE || activeKind == IntentKind.ENGAGE) {
			return false;
		}
		ResolvedProfile profile = brain.profile();
		SmartMobsConfig config = lr.config();
		if (profile == null || profile.tamed() || profile.has(MobCapability.BOSS)) {
			return false;
		}
		if (!categoryEnabled(profile, config)) {
			return false;
		}
		long now = lr.gameTime();
		RuleSnapshot rules = lr.rules();
		if (rules.peaceful() && profile.base().category() == MobCategory.MONSTER) {
			return false;
		}
		if (activeKind == IntentKind.DEMOLISH && !rules.mobGriefing()) {
			return false;
		}
		if (isProtectedState(profile, now)) {
			return false;
		}
		if (activeKind == IntentKind.DODGE && !updateDodgeEpisode(lr, brain, intent, now)) {
			return false;
		}
		if (requiresDestination(activeKind) && resolveDestinationCached(brain, intent, lr, now) == null) {
			return false;
		}
		return true;
	}

	@Override
	public void start() {
		abort = false;
		lastDodgeSideCheckTick = Long.MIN_VALUE / 4;
		requestedPath = false;
		protectionCached = false;
		destinationCacheValid = false;
		cachedDestinationRevision = -1;
		LevelRuntime lr = levelRuntime();
		if (lr == null) {
			abort = true;
			activeKind = null;
			return;
		}
		MobBrain brain = lr.brain(mob.getUUID());
		if (brain == null || brain.currentIntent() == null) {
			abort = true;
			activeKind = null;
			return;
		}
		Intent intent = brain.currentIntent();
		activeKind = intent.kind();
		lastDodgeSideCheckTick = Long.MIN_VALUE / 4;
		if (activeKind == IntentKind.DODGE) {
			ensureDodgeEpisode(lr, brain, intent, lr.gameTime());
		}
		if (activeKind == IntentKind.WAIT_FOR_BACKUP) {
			Vec3 regroup = regroupDestination(brain, lr);
			if (regroup == null) {
				mob.getNavigation().stop();
			} else {
				requestInitialPath(lr, regroup, activeKind);
			}
			return;
		}
		if (requiresDestination(activeKind)) {
			Vec3 destination = resolveDestinationCached(brain, intent, lr, lr.gameTime());
			if (destination == null) {
				abort = true;
				return;
			}
			requestInitialPath(lr, destination, activeKind);
		}
	}

	@Override
	public void stop() {
		LevelRuntime lr = levelRuntime();
		if (requestedPath && lr != null) {
			McPathingService pathing = lr.pathing();
			EntityRef ref = EntityAdapter.refOf(mob);
			pathing.cancelPath(ref);
		}
		clearCreeperDemolitionState(lr, true);
		if (activeKind == IntentKind.DODGE && lr != null) {
			MobBrain dodgeBrain = lr.brain(mob.getUUID());
			if (dodgeBrain != null && dodgeBrain.hasDodgeEpisode()) {
				endDodgeEpisode(lr, dodgeBrain, lr.gameTime(), "dodge goal stopped", false);
			}
		}
		requestedPath = false;
		abort = false;
		lastDodgeSideCheckTick = Long.MIN_VALUE / 4;
		activeKind = null;
		demolitionPriming = false;
		cachedObstacle = null;
		cachedApproach = null;
		nextObstacleCheckTick = Long.MIN_VALUE / 4;
		invalidateDestinationCache();
		protectionCached = false;
		protectedCached = false;
		protectionCheckedTick = Long.MIN_VALUE / 4;
	}

	@Override
	public void tick() {
		if (abort) {
			return;
		}
		LevelRuntime lr = levelRuntime();
		if (lr == null || apiAbort()) {
			abort = true;
			return;
		}
		MobBrain brain = lr.brain(mob.getUUID());
		if (brain == null || brain.currentIntent() == null) {
			abort = true;
			return;
		}
		Intent intent = brain.currentIntent();
		ResolvedProfile profile = brain.profile();
		long now = lr.gameTime();
		Vec3 destination = null;
		// Bounded 20-tick destination revalidation independent of the adaptive decision cadence.
		// This is only a cheap due-tick check; WorldSafety blocks are queried only when due.
		if (brain.destinationCommitment() != null && brain.isDestinationValidationDue(now)) {
			lr.revalidateCommittedDestination(mob, brain, now);
		}
		if (activeKind == IntentKind.DODGE) {
			if (!updateDodgeEpisode(lr, brain, intent, now)) {
				abort = true;
				return;
			}
			ensureDodgeEpisode(lr, brain, intent, now);
		}

		if (activeKind == IntentKind.WAIT_FOR_BACKUP) {
			destination = regroupDestination(brain, lr);
			if (destination == null) {
				if (requestedPath) {
					lr.pathing().cancelPath(EntityAdapter.refOf(mob));
					requestedPath = false;
				}
				mob.getNavigation().stop();
			} else {
				moveToward(lr, brain, intent, destination, profile, now);
			}
		} else if (requiresDestination(activeKind)) {
			destination = resolveDestinationCached(brain, intent, lr, now);
			if (destination != null) {
				if (activeKind == IntentKind.DEMOLISH && mob instanceof Creeper creeper) {
					tickDemolition(lr, brain, intent, profile, creeper, destination, now);
				} else {
					moveToward(lr, brain, intent, destination, profile, now);
				}
			} else if (activeKind == IntentKind.DEMOLISH) {
				clearCreeperDemolitionState(lr, true);
				abort = true;
				return;
			} else if (activeKind == IntentKind.DODGE) {
				dodge(lr, brain, now);
			} else {
				abort = true;
				return;
			}
		} else if (activeKind == IntentKind.DODGE) {
			destination = resolveDestinationCached(brain, intent, lr, now);
			if (destination != null) {
				moveToward(lr, brain, intent, destination, profile, now);
			} else {
				dodge(lr, brain, now);
			}
		}

		if (abort) {
			return;
		}
		updateLook(lr, intent, destination);
		tryMeleeAttack(lr, brain, intent, profile, now);
	}

	private boolean apiAbort() {
		return mob.isRemoved() || !mob.isAlive();
	}

	private void moveToward(LevelRuntime lr, MobBrain brain, Intent intent, Vec3 destination,
			ResolvedProfile profile, long now) {
		McPathingService pathing = lr.pathing();
		EntityRef ref = EntityAdapter.refOf(mob);
		PathNavigation nav = mob.getNavigation();
		if (nav == null) {
			abort = true;
			return;
		}
		if (pathing.hasPath(ref)) {
			if (pathing.isDestinationDifferent(ref, destination) && pathing.canPlan(ref, now)) {
				// Destination change is only a replan trigger: keep the existing path and
				// navigation alive until a replan is actually allowed and succeeds.
				PathStatus status = pathing.requestPath(ref, destination, priorityFor(activeKind), now);
				handleReplanStatus(status);
				if (abort) {
					return;
				}
			}
		} else {
			if (!pathing.canPlan(ref, now)) {
				// Cooldown/backoff: wait without dropping the goal or path state.
				return;
			}
			PathStatus status = pathing.requestPath(ref, destination, priorityFor(activeKind), now);
			handleReplanStatus(status);
			if (abort) {
				return;
			}
		}
		if (!pathing.hasPath(ref)) {
			// Deferred/pending request: keep waiting; do not abort the goal.
			return;
		}
		Path path = nav.getPath();
		if (path == null || nav.isDone()) {
			double arrivalTolerance = intent.kind() == IntentKind.DEMOLISH
					? CreeperDemolitionPolicy.APPROACH_ARRIVAL_TOLERANCE : 1.5;
			if (near(destination, EntityAdapter.toVec3(mob), arrivalTolerance)) {
				pathing.cancelPath(ref);
				requestedPath = false;
				nav.stop();
				return;
			}
			pathing.invalidatePath(ref);
			requestedPath = false;
			if (!pathing.canPlan(ref, now)) {
				return;
			}
			PathStatus status = pathing.requestPath(ref, destination, priorityFor(activeKind), now);
			handleReplanStatus(status);
			return;
		}
		double speed = intent.speed() > 0.0 ? intent.speed() : 1.0;
		nav.setSpeedModifier(speed);
		tryGapLeap(profile, nav, now, lr);
	}

	private void handleReplanStatus(PathStatus status) {
		if (status == PathStatus.FOUND || status == PathStatus.PARTIAL) {
			requestedPath = true;
			return;
		}
		if (PathCachePolicy.isTerminalFailure(status)) {
			abort = true;
		}
		// PENDING/STALE: deferred; wait and keep existing path/navigation.
	}

	private void requestInitialPath(LevelRuntime lr, Vec3 destination, IntentKind kind) {
		McPathingService pathing = lr.pathing();
		EntityRef ref = EntityAdapter.refOf(mob);
		long now = lr.gameTime();
		if (!pathing.canPlan(ref, now)) {
			return;
		}
		PathStatus status = pathing.requestPath(ref, destination, priorityFor(kind), now);
		handleReplanStatus(status);
	}

	private void tryGapLeap(ResolvedProfile profile, PathNavigation nav, long now, LevelRuntime lr) {
		if (!profile.has(MobCapability.GAP_LEAP) || !mob.onGround() || now - lastJumpTick < JUMP_COOLDOWN_TICKS) {
			return;
		}
		Path path = nav.getPath();
		if (path == null) {
			return;
		}
		BlockPos next = path.getNextNodePos();
		if (next == null) {
			return;
		}
		if (!(mob.level() instanceof ServerLevel level)) {
			return;
		}
		double mobY = mob.getY();
		int feetY = (int) Math.floor(mobY);
		double mobHeight = mob.getBbHeight();
		double mobWidth = mob.getBbWidth();
		if (next.getY() > mobY + 0.5 && next.getY() <= feetY + 1.0) {
			// Existing step-up jump.
			if (WorldSafety.isSafeStandable(level, next.getX(), next.getY(), next.getZ(), mobHeight,
					mobWidth)) {
				mob.getJumpControl().jump();
				lastJumpTick = now;
			}
			return;
		}
		if (next.getY() != feetY) {
			return;
		}
		GapLeapPolicy.Grid grid = new GapLeapPolicy.Grid() {
			@Override
			public boolean safeLanding(GapLeapPolicy.Cell cell) {
				return WorldSafety.isSafeStandable(level, cell.x(), cell.y(), cell.z(), mobHeight,
						mobWidth);
			}

			@Override
			public boolean openGapCell(GapLeapPolicy.Cell cell) {
				return WorldSafety.isOpenGapCell(level, cell.x(), cell.y(), cell.z(), mobHeight,
						mobWidth);
			}

			@Override
			public boolean sweptCellClear(GapLeapPolicy.Cell cell) {
				return WorldSafety.isBodyClear(level, cell.x(), cell.y(), cell.z(), mobHeight,
						mobWidth);
			}
		};
		Optional<GapLeapPolicy.LeapPlan> plan = GapLeapPolicy.plan(mob.getX(), mob.getY(), mob.getZ(),
				next.getX(), next.getY(), next.getZ(), GapLeapPolicy.DEFAULT_MAX_GAP_BLOCKS, grid);
		if (plan.isPresent()) {
			mob.getJumpControl().jump();
			lastJumpTick = now;
		}
	}

	private void dodge(LevelRuntime lr, MobBrain brain, long now) {
		Intent intent = brain.currentIntent();
		Vec3 threatPos = resolveDodgeThreatPosition(lr, brain, intent);
		if (threatPos == null) {
			// No confirmed threat geometry: never strafe or jump blindly.
			return;
		}
		Vec3 selfPos = EntityAdapter.toVec3(mob);
		int storedSide = DodgePolicy.resolveStoredSide(brain.dodgeSide(), 1);
		int side = DodgePolicy.chooseUsableSide(storedSide,
				candidate -> isDodgeSideUsable(lr, selfPos, threatPos, candidate));
		if (side == 0) {
			return;
		}
		if (side != storedSide) {
			brain.updateDodgeSide(side, brain.dodgeOwner());
			recordDodgeChange(brain, now, ChangeCause.DODGE_SIDE_CHANGED,
					"side=" + storedSide, "side=" + side,
					"chosen dodge side was unusable");
		}
		mob.getMoveControl().strafe(0.0f, side * 0.8f);
		if (mob.onGround() && now - lastJumpTick >= JUMP_COOLDOWN_TICKS * 2) {
			mob.getJumpControl().jump();
			lastJumpTick = now;
		}
	}

	private LivingEntity resolveValidDodgeOwner(LevelRuntime lr, EntityRef ownerRef) {
		if (lr == null || ownerRef == null || ownerRef.id().equals(mob.getUUID())) {
			return null;
		}
		Entity entity = lr.findEntity(ownerRef.id());
		if (!(entity instanceof LivingEntity living) || living == mob || !living.isAlive()
				|| living.isRemoved() || living.level() != mob.level()) {
			return null;
		}
		if (living instanceof net.minecraft.server.level.ServerPlayer player && player.isSpectator()) {
			return null;
		}
		if (mob.isAlliedTo(living)) {
			return null;
		}
		ResolvedProfile selfProfile = EntityAdapter.profileOf(mob);
		if (selfProfile != null && ProtectionPolicy.isOwner(selfProfile, ownerRef)) {
			return null;
		}
		return living;
	}

	private Vec3 resolveDodgeThreatPosition(LevelRuntime lr, MobBrain brain, Intent intent) {
		Vec3 stored = brain.dodgeThreatPosition();
		if (stored != null) {
			return stored;
		}
		EntityRef ownerRef = brain.dodgeThreatOwner() != null ? brain.dodgeThreatOwner()
				: (intent == null ? null : intent.target());
		LivingEntity owner = resolveValidDodgeOwner(lr, ownerRef);
		if (owner == null && brain.dodgeThreatOwner() != null && intent != null
				&& !brain.dodgeThreatOwner().equals(intent.target())) {
			owner = resolveValidDodgeOwner(lr, intent.target());
		}
		return owner == null ? null : EntityAdapter.toVec3(owner);
	}

	private int chooseUsableDodgeSide(LevelRuntime lr, Vec3 selfPos, Vec3 threatPos, Vec3 threatVelocity,
			UUID fallback, int preferredSide) {
		if (threatPos == null) {
			return preferredSide != 0 ? DodgePolicy.normalizeSide(preferredSide)
					: DodgePolicy.chooseSide(selfPos, null, threatVelocity, fallback);
		}
		if (preferredSide != 0) {
			return DodgePolicy.chooseUsableSide(preferredSide,
					candidate -> isDodgeSideUsable(lr, selfPos, threatPos, candidate));
		}
		return DodgePolicy.chooseUsableSide(selfPos, threatPos, threatVelocity, fallback,
				candidate -> isDodgeSideUsable(lr, selfPos, threatPos, candidate));
	}

	private void ensureDodgeEpisode(LevelRuntime lr, MobBrain brain, Intent intent, long now) {
		EntityRef candidateOwner = brain.dodgeThreatOwner() != null ? brain.dodgeThreatOwner()
				: (intent == null ? null : intent.target());
		LivingEntity ownerEntity = resolveValidDodgeOwner(lr, candidateOwner);
		if (ownerEntity == null && brain.dodgeThreatOwner() != null && intent != null
				&& !brain.dodgeThreatOwner().equals(intent.target())) {
			candidateOwner = intent.target();
			ownerEntity = resolveValidDodgeOwner(lr, candidateOwner);
		}
		EntityRef threatOwner = ownerEntity != null ? EntityAdapter.refOf(ownerEntity) : null;
		Vec3 selfPos = EntityAdapter.toVec3(mob);
		Vec3 threatPos = brain.dodgeThreatPosition();
		if (threatPos == null && ownerEntity != null) {
			threatPos = EntityAdapter.toVec3(ownerEntity);
		}
		Vec3 threatVelocity = brain.dodgeThreatVelocity();
		if (!brain.hasDodgeEpisode()) {
			UUID fallback = threatOwner != null ? threatOwner.id() : mob.getUUID();
			int side = chooseUsableDodgeSide(lr, selfPos, threatPos, threatVelocity, fallback, 0);
			if (side == 0) {
				side = DodgePolicy.chooseSide(selfPos, threatPos, threatVelocity, fallback);
			}
			brain.beginDodgeEpisode(side, threatOwner, now);
			recordDodgeChange(brain, now, ChangeCause.DODGE_STARTED, "", "side=" + side,
					"projectile dodge episode started");
			lastDodgeSideCheckTick = now;
			return;
		}
		int currentSide = DodgePolicy.resolveStoredSide(brain.dodgeSide(), 1);
		EntityRef episodeOwner = brain.dodgeOwner();
		boolean ownerChanged = threatOwner != null
				&& (episodeOwner == null || !episodeOwner.id().equals(threatOwner.id()));
		if (ownerChanged) {
			UUID fallback = threatOwner.id();
			int newSide = chooseUsableDodgeSide(lr, selfPos, threatPos, threatVelocity, fallback, 0);
			if (newSide == 0) {
				// Neither geometric side is usable: retain the current side rather than
				// switching to an unusable one; dodge() still guards strafing every tick.
				newSide = currentSide;
			}
			if (newSide != currentSide) {
				brain.updateDodgeSide(newSide, threatOwner);
				recordDodgeChange(brain, now, ChangeCause.DODGE_SIDE_CHANGED,
						"side=" + currentSide, "side=" + newSide,
						"new projectile owner changed dodge side");
			} else {
				brain.updateDodgeSide(newSide, threatOwner);
			}
			lastDodgeSideCheckTick = now;
			return;
		}
		if (now < lastDodgeSideCheckTick || now - lastDodgeSideCheckTick >= 10L) {
			lastDodgeSideCheckTick = now;
			if (threatPos != null && !isDodgeSideUsable(lr, selfPos, threatPos, currentSide)) {
				int other = -currentSide;
				if (isDodgeSideUsable(lr, selfPos, threatPos, other)) {
					brain.updateDodgeSide(other, threatOwner != null ? threatOwner : episodeOwner);
					recordDodgeChange(brain, now, ChangeCause.DODGE_SIDE_CHANGED,
							"side=" + currentSide, "side=" + other,
							"chosen dodge side was unusable");
				}
			}
		}
	}

	private boolean isDodgeSideUsable(LevelRuntime lr, Vec3 selfPos, Vec3 threatPos, int side) {
		if (!(mob.level() instanceof ServerLevel level)) {
			return true;
		}
		return DodgePolicy.isSideUsable(selfPos, threatPos, side, 1.5, point -> {
			int bx = (int) Math.floor(point.x());
			int by = (int) Math.floor(point.y());
			int bz = (int) Math.floor(point.z());
			if (level.isOutsideBuildHeight(new BlockPos(bx, by, bz))) {
				return false;
			}
			return WorldSafety.isSafeStandable(level, bx, by, bz, mob.getBbHeight(), mob.getBbWidth());
		});
	}

	private boolean updateDodgeEpisode(LevelRuntime lr, MobBrain brain, Intent intent, long now) {
		int grace = DodgePolicy.releaseGraceTicks(brain.effectiveDecisionIntervalTicks());
		if (DodgePolicy.releaseExpired(brain.dodgeLastThreatTick(), now, grace)) {
			endDodgeEpisode(lr, brain, now, "dodge threat release grace expired", true);
			return false;
		}
		return true;
	}

	private void endDodgeEpisode(LevelRuntime lr, MobBrain brain, long now, String detail,
			boolean cancelPath) {
		if (brain == null || !brain.hasDodgeEpisode()) {
			return;
		}
		int side = brain.dodgeSide();
		if (cancelPath && lr != null) {
			lr.pathing().cancelPath(EntityAdapter.refOf(mob));
			requestedPath = false;
		}
		brain.endDodgeEpisode();
		recordDodgeChange(brain, now, ChangeCause.DODGE_ENDED, "side=" + side, "", detail);
	}

	private static void recordDodgeChange(MobBrain brain, long now, ChangeCause cause, String before,
			String after, String detail) {
		brain.recordChange(new ChangeExplanation(Math.max(0L, now), ChangeDomain.DODGE, cause,
				TriggerSource.MECHANIC, before, after, detail, Optional.empty()));
	}

	private void updateLook(LevelRuntime lr, Intent intent, Vec3 destination) {
		EntityRef targetRef = intent.target();
		if (targetRef != null) {
			Entity target = lr.findEntity(targetRef.id());
			if (target instanceof LivingEntity living && RangedCombatSafety.isLiveTarget(living)
					&& living.level() == mob.level()) {
				mob.getLookControl().setLookAt(living, 30.0f, 30.0f);
				return;
			}
			MobBrain brain = lr.brain(mob.getUUID());
			if (brain != null && brain.lastTargetPos() != null
					&& brain.targetRef() != null && brain.targetRef().id().equals(targetRef.id())) {
				Vec3 pos = brain.lastTargetPos();
				mob.getLookControl().setLookAt(pos.x(), pos.y() + 1.2, pos.z());
				return;
			}
		}
		if (destination != null) {
			mob.getLookControl().setLookAt(destination.x(), destination.y() + 1.2, destination.z());
		} else if (activeKind == IntentKind.WAIT_FOR_BACKUP) {
			MobBrain brain = lr.brain(mob.getUUID());
			if (brain != null && brain.lastLeader().isPresent()) {
				Entity leader = lr.findEntity(brain.lastLeader().get().id());
				if (leader != null) {
					Vec3 pos = EntityAdapter.toVec3(leader);
					mob.getLookControl().setLookAt(pos.x(), pos.y() + 1.5, pos.z());
				}
			}
		}
	}

	private void tryMeleeAttack(LevelRuntime lr, MobBrain brain, Intent intent, ResolvedProfile profile,
			long now) {
		if (!shouldMeleeAttack(activeKind) || !profile.has(MobCapability.MELEE)) {
			return;
		}
		if (intent.target() == null || now - brain.lastAttackTick() < ATTACK_COOLDOWN_TICKS) {
			return;
		}
		Entity targetEntity = lr.findEntity(intent.target().id());
		if (!(targetEntity instanceof LivingEntity living)
				|| !RangedCombatSafety.isLiveTarget(living)) {
			return;
		}
		if (living.level() != mob.level()) {
			return;
		}
		ResolvedProfile targetProfile = EntityAdapter.profileOf(living);
		RuleSnapshot rules = lr.rules();
		EntityRef selfRef = EntityAdapter.refOf(mob);
		if (!ProtectionPolicy.canTarget(selfRef, profile, intent.target(), targetProfile, rules)) {
			return;
		}
		double reach = 1.0 + mob.getBbWidth() + living.getBbWidth();
		if (mob.distanceToSqr(living) > reach * reach) {
			return;
		}
		if (!mob.canAttack(living)) {
			return;
		}
		if (!(mob.level() instanceof ServerLevel level)) {
			return;
		}
		mob.doHurtTarget(level, living);
		brain.markAttack(now);
	}

	private static boolean shouldMeleeAttack(IntentKind kind) {
		return kind == IntentKind.PACK_HUNT || kind == IntentKind.FLANK
				|| kind == IntentKind.PROTECT_YOUNG;
	}

	private Vec3 regroupDestination(MobBrain brain, LevelRuntime lr) {
		if (brain.lastLeader().isEmpty()) {
			return null;
		}
		Entity leader = lr.findEntity(brain.lastLeader().get().id());
		if (leader == null || !leader.isAlive() || leader.isRemoved()) {
			return null;
		}
		Vec3 leaderPos = EntityAdapter.toVec3(leader);
		if (EntityAdapter.toVec3(mob).distanceSquared(leaderPos) <= 64.0) {
			return null;
		}
		return leaderPos;
	}

	private Vec3 resolveDestinationCached(MobBrain brain, Intent intent, LevelRuntime lr, long now) {
		IntentKind kind = intent.kind();
		if (kind == IntentKind.PACK_HUNT && resolvePackHuntLivingTarget(intent, lr) == null) {
			invalidateDestinationCache();
			return null;
		}
		if (MobBrain.usesDestinationCommitment(kind)) {
			DestinationCommitment commitment = brain.destinationCommitment();
			if (commitment != null && commitment.kind() == kind
					&& (commitment.target() == null || kind == IntentKind.PROTECT_YOUNG
							|| sameTarget(commitment.target(), intent.target()))) {
				boolean keyChanged = !destinationCacheValid
						|| cachedDestinationRevision != brain.destinationRevision()
						|| cachedDestinationKind != kind
						|| !sameTarget(cachedDestinationTarget, intent.target());
				Vec3 computed;
				if (commitment.targetRelative()) {
					Vec3 anchor = resolveCommitmentAnchor(brain, commitment, lr, now);
					computed = anchor == null ? commitment.point()
							: anchor.add(commitment.targetOffset());
				} else {
					computed = commitment.point();
				}
				if (keyChanged || commitment.targetRelative()) {
					cachedDestination = computed;
					cachedDestinationRevision = brain.destinationRevision();
					cachedDestinationKind = kind;
					cachedDestinationTarget = intent.target();
					cachedIntentDestination = intent.destination();
					cachedDestinationTick = now;
					destinationCacheValid = true;
				}
				return computed;
			}
			// No matching commitment for a commitment-policy intent: never fall back to a
			// stale previously-applied destination; wait for the next decision to commit.
			return null;
		}
		IntentKind cachedKind = cachedDestinationKind;
		boolean intentChanged = !destinationCacheValid || cachedKind != kind
				|| !sameTarget(cachedDestinationTarget, intent.target())
				|| !sameVec(cachedIntentDestination, intent.destination());
		long refreshTicks = refreshInterval(kind);
		boolean periodicDue = !destinationCacheValid || now < cachedDestinationTick
				|| now - cachedDestinationTick >= refreshTicks;
		if (intentChanged || periodicDue) {
			cachedDestination = computeDestination(brain, intent, lr, now);
			cachedDestinationKind = kind;
			cachedDestinationTarget = intent.target();
			cachedIntentDestination = intent.destination();
			cachedDestinationRevision = brain.destinationRevision();
			cachedDestinationTick = now;
			destinationCacheValid = true;
		}
		return cachedDestination;
	}

	private Vec3 resolveCommitmentAnchor(MobBrain brain, DestinationCommitment commitment,
			LevelRuntime lr, long now) {
		if (commitment == null || commitment.target() == null) {
			return null;
		}
		return lr.resolveCommitmentAnchor(commitment.target(), brain, now);
	}

	private static long refreshInterval(IntentKind kind) {
		if (kind == IntentKind.DEMOLISH) {
			return OBSTACLE_RECHECK_TICKS;
		}
		if (kind == IntentKind.INVESTIGATE || kind == IntentKind.PACK_HUNT
				|| kind == IntentKind.PROTECT_YOUNG || kind == IntentKind.FLANK) {
			return TARGET_DESTINATION_REFRESH_TICKS;
		}
		return STATIC_DESTINATION_REFRESH_TICKS;
	}

	private static boolean sameTarget(EntityRef a, EntityRef b) {
		return a == null ? b == null : a.equals(b);
	}

	private static boolean sameVec(Vec3 a, Vec3 b) {
		if (a == null || b == null) {
			return a == b;
		}
		return a.distanceSquared(b) <= 1.0e-6;
	}

	private Vec3 computeDestination(MobBrain brain, Intent intent, LevelRuntime lr, long now) {
		IntentKind kind = intent.kind();
		if (kind == IntentKind.DEMOLISH) {
			return demolishDestination(brain, intent, lr, now);
		}
		if (kind == IntentKind.PACK_HUNT) {
			// The target guard dominates any decision-time destination shortcut: PACK_HUNT must
			// never path to a stale, unloaded, dead, spectator, or cross-level target point.
			LivingEntity liveTarget = resolvePackHuntLivingTarget(intent, lr);
			return liveTarget == null ? null : EntityAdapter.toVec3(liveTarget);
		}
		if (intent.destination() != null) {
			return intent.destination();
		}
		if (kind == IntentKind.DODGE || kind == IntentKind.WAIT_FOR_BACKUP
				|| kind == IntentKind.IDLE || kind == IntentKind.ENGAGE) {
			return null;
		}
		if (kind == IntentKind.INVESTIGATE || kind == IntentKind.PROTECT_YOUNG
				|| kind == IntentKind.FLANK) {
			if (intent.target() != null) {
				Entity target = lr.findEntity(intent.target().id());
				if (target instanceof LivingEntity living && RangedCombatSafety.isLiveTarget(living)
						&& living.level() == mob.level()) {
					return EntityAdapter.toVec3(living);
				}
				if (brain.targetRef() != null && brain.targetRef().id().equals(intent.target().id())
						&& brain.lastTargetPos() != null) {
					return brain.lastTargetPos();
				}
			}
		}
		return null;
	}

	/** PACK_HUNT destination target gate: loaded, live (non-spectator), same level. */
	public static boolean isPackHuntTargetDestinationValid(boolean targetPresent, boolean liveTarget,
			boolean sameLevel) {
		return targetPresent && liveTarget && sameLevel;
	}

	private LivingEntity resolvePackHuntLivingTarget(Intent intent, LevelRuntime lr) {
		if (intent == null || intent.target() == null) {
			return null;
		}
		Entity target = lr.findEntity(intent.target().id());
		LivingEntity living = target instanceof LivingEntity candidate ? candidate : null;
		if (!isPackHuntTargetDestinationValid(living != null,
				living != null && RangedCombatSafety.isLiveTarget(living),
				living != null && living.level() == mob.level())) {
			return null;
		}
		return living;
	}

	private void invalidateDestinationCache() {
		destinationCacheValid = false;
		cachedDestination = null;
		cachedDestinationKind = null;
		cachedDestinationTarget = null;
		cachedIntentDestination = null;
		cachedDestinationRevision = -1;
		cachedDestinationTick = Long.MIN_VALUE / 4;
	}

	/**
	 * S6 leader-commanded creeper demolition: finds a bounded blocking obstacle and returns
	 * a safe approach point. Returns null when gamerule/leader/target/obstacle prerequisites
	 * fail so the goal yields and never swells at nothing.
	 */
	private Vec3 demolishDestination(MobBrain brain, Intent intent, LevelRuntime lr, long now) {
		if (!(mob instanceof Creeper creeper) || !(mob.level() instanceof ServerLevel level)) {
			return null;
		}
		if (creeper.isIgnited()) {
			brain.clearDemolitionEpisode(false);
			return null;
		}
		ResolvedProfile profile = brain.profile();
		RuleSnapshot rules = lr.rules();
		if (profile == null || !rules.mobGriefing() || !profile.has(MobCapability.CREEPER_DEMOLITION)
				|| profile.tamed() || profile.neutral()) {
			return null;
		}
		if (intent.target() == null || !isDemolitionLeaderAlive(lr, brain)) {
			return null;
		}
		LivingEntity liveTarget = CreeperDemolitionDriver.resolveLiveTarget(brain, lr, level, now);
		if (liveTarget == null) {
			if (brain.isDemolitionPriming()) {
				CreeperDemolitionDriver.defusePriming(creeper, brain, now, false, "demolition target lost");
			} else {
				brain.clearDemolitionEpisode(false);
			}
			return null;
		}
		Vec3 targetPos = EntityAdapter.toVec3(liveTarget);
		// Compare against the decision-time target snapshot so a target-position-filled
		// destination from CreeperDemolishBehavior stays stable as the target moves.
		Vec3 directiveDestination = CreeperDemolitionPolicy.directiveDestination(intent.destination(),
				brain.demolitionDecisionTargetPos(), targetPos);
		Vec3 storedObstacle = brain.demolitionObstacle();
		Vec3 storedApproach = brain.demolitionApproach();
		boolean keyChanged = storedObstacle == null || storedApproach == null
				|| !sameTarget(brain.demolitionIntentTarget(), intent.target())
				|| !sameVec(brain.demolitionDirectiveDestination(), directiveDestination);
		if (keyChanged) {
			boolean hadObstacle = storedObstacle != null;
			boolean hadLock = hadObstacle || storedApproach != null || brain.isDemolitionPriming();
			if (brain.isDemolitionPriming()) {
				CreeperDemolitionDriver.defusePriming(creeper, brain, now, false,
						"target or directive changed during demolition");
			}
			Optional<Vec3> obstacle = CreeperDemolitionDriver.findObstacle(level, creeper, targetPos,
					(int) CreeperDemolitionPolicy.DEFAULT_MAX_SEARCH_DISTANCE);
			if (obstacle.isEmpty()) {
				CreeperDemolitionDriver.logObstacleLost(brain, now, hadLock, "obstacle no longer found");
				if (brain.isDemolitionPriming()) {
					CreeperDemolitionDriver.defusePriming(creeper, brain, now, false,
							"obstacle lost while relocking");
				} else {
					brain.clearDemolitionEpisode(false);
				}
				return null;
			}
			Vec3 approach = CreeperDemolitionDriver.approachPoint(level, EntityAdapter.toVec3(creeper),
					obstacle.get(), creeper.getBbHeight(), creeper.getBbWidth());
			if (approach == null) {
				if (brain.isDemolitionPriming()) {
					CreeperDemolitionDriver.defusePriming(creeper, brain, now, false,
							"no safe approach for demolition obstacle");
				} else {
					brain.clearDemolitionEpisode(false);
				}
				return null;
			}
			brain.setDemolitionObstacle(obstacle.get());
			brain.setDemolitionApproach(approach);
			brain.setDemolitionIntentTarget(intent.target());
			brain.setDemolitionDirectiveDestination(directiveDestination);
			brain.markDemolitionVerified(now);
			CreeperDemolitionDriver.logObstacleLocked(brain, now, obstacle.get(),
					hadObstacle ? "obstacle re-locked after target/directive change"
							: "obstacle locked for demolition episode");
		} else if (!CreeperDemolitionDriver.verifyObstacleIfDue(level, creeper, brain, targetPos, now)) {
			CreeperDemolitionDriver.logObstacleLost(brain, now, "obstacle re-ray validation failed");
			if (brain.isDemolitionPriming()) {
				CreeperDemolitionDriver.defusePriming(creeper, brain, now, false,
						"obstacle lost during verification");
				return null;
			}
			Optional<Vec3> replacement = CreeperDemolitionDriver.findObstacle(level, creeper, targetPos,
					(int) CreeperDemolitionPolicy.DEFAULT_MAX_SEARCH_DISTANCE);
			if (replacement.isEmpty()) {
				brain.clearDemolitionEpisode(false);
				return null;
			}
			Vec3 approach = CreeperDemolitionDriver.approachPoint(level, EntityAdapter.toVec3(creeper),
					replacement.get(), creeper.getBbHeight(), creeper.getBbWidth());
			if (approach == null) {
				brain.clearDemolitionEpisode(false);
				return null;
			}
			brain.setDemolitionObstacle(replacement.get());
			brain.setDemolitionApproach(approach);
			brain.markDemolitionVerified(now);
			CreeperDemolitionDriver.logObstacleLocked(brain, now, replacement.get(),
					"replaced invalid obstacle lock");
		}
		boolean allowed = CreeperDemolitionDriver.isExecutionAllowed(brain, profile, rules, lr.config(),
				true, true);
		brain.setDemolitionSafe(allowed);
		if (!allowed) {
			return null;
		}
		return brain.demolitionApproach();
	}

	private void tickDemolition(LevelRuntime lr, MobBrain brain, Intent intent, ResolvedProfile profile,
			Creeper creeper, Vec3 approach, long now) {
		if (creeper.isIgnited()) {
			clearCreeperDemolitionState(lr, false);
			abort = true;
			return;
		}
		RuleSnapshot rules = lr.rules();
		demolitionPriming = brain.isDemolitionPriming();
		if (profile == null || !rules.mobGriefing()
				|| !CreeperDemolitionDriver.isExecutionAllowed(brain, profile, rules, lr.config(),
						true, true)
				|| !isDemolitionLeaderAlive(lr, brain)
				|| isProtectedState(profile, now)) {
			clearCreeperDemolitionState(lr, true);
			abort = true;
			return;
		}
		if (!(creeper.level() instanceof ServerLevel level)) {
			clearCreeperDemolitionState(lr, true);
			abort = true;
			return;
		}
		LivingEntity liveTarget = CreeperDemolitionDriver.resolveLiveTarget(brain, lr, level, now);
		Vec3 obstacle = brain.demolitionObstacle();
		Vec3 storedApproach = brain.demolitionApproach();
		Vec3 creeperPos = EntityAdapter.toVec3(creeper);
		if (liveTarget == null) {
			CreeperDemolitionDriver.defusePriming(creeper, brain, now, false, "demolition target lost");
			demolitionPriming = false;
			abort = true;
			return;
		}
		if (obstacle == null || storedApproach == null
				|| !CreeperDemolitionDriver.isStillSolidObstacle(level, obstacle)
				|| !CreeperDemolitionDriver.isApproachStillSafe(level, creeper, brain, creeperPos)) {
			CreeperDemolitionDriver.logObstacleLost(brain, now, "obstacle or approach became invalid");
			CreeperDemolitionDriver.defusePriming(creeper, brain, now, false,
					"obstacle or approach invalid");
			demolitionPriming = false;
			abort = true;
			return;
		}
		Vec3 targetPos = EntityAdapter.toVec3(liveTarget);
		if (!CreeperDemolitionDriver.verifyObstacleIfDue(level, creeper, brain, targetPos, now)) {
			CreeperDemolitionDriver.logObstacleLost(brain, now, "obstacle re-ray validation failed");
			CreeperDemolitionDriver.defusePriming(creeper, brain, now, false,
					"obstacle lost during verification");
			demolitionPriming = false;
			abort = true;
			return;
		}
		if (brain.isDemolitionPriming()) {
			if (requestedPath) {
				lr.pathing().cancelPath(EntityAdapter.refOf(creeper));
				requestedPath = false;
			}
			PathNavigation nav = creeper.getNavigation();
			if (nav != null) {
				nav.stop();
			}
			lr.markSmartDemolitionSwell(creeper.getUUID());
			creeper.setSwellDir(1);
			demolitionPriming = true;
			brain.setDemolitionSafe(true);
			return;
		}
		boolean withinPrime = CreeperDemolitionPolicy.withinPrimeRange(creeperPos, obstacle,
				CreeperDemolitionPolicy.PRIME_RANGE);
		long priorStart = brain.demolitionPrimeDwellStartTick();
		long dwellStart = brain.updateDemolitionPrimeDwell(withinPrime, now);
		if (priorStart == CreeperDemolitionState.NO_TICK && dwellStart != CreeperDemolitionState.NO_TICK) {
			CreeperDemolitionDriver.logPrimeDwell(brain, now,
					"prime dwell started within " + CreeperDemolitionPolicy.PRIME_RANGE);
		}
		if (withinPrime) {
			if (requestedPath) {
				lr.pathing().cancelPath(EntityAdapter.refOf(creeper));
				requestedPath = false;
			}
			PathNavigation nav = creeper.getNavigation();
			if (nav != null) {
				nav.stop();
			}
			if (CreeperDemolitionState.dwellElapsed(dwellStart, now,
					CreeperDemolitionPolicy.CREEPER_PRIME_DWELL_TICKS)) {
				lr.markSmartDemolitionSwell(creeper.getUUID());
				creeper.setSwellDir(1);
				demolitionPriming = true;
				brain.setDemolitionPriming(true);
				brain.setDemolitionSafe(true);
				brain.setDemolitionObstacle(obstacle);
				brain.setDemolitionApproach(storedApproach);
				brain.setDemolitionReleaseDwellStartTick(CreeperDemolitionState.NO_TICK);
				CreeperDemolitionDriver.logPrimingStarted(brain, now,
						"prime dwell complete; swell started");
			} else {
				demolitionPriming = false;
				brain.setDemolitionPriming(false);
				brain.setDemolitionSafe(false);
				brain.setDemolitionObstacle(obstacle);
				brain.setDemolitionApproach(storedApproach);
			}
			return;
		}
		// Left the pre-prime range: reset dwell and continue approaching the locked obstacle.
		if (demolitionPriming) {
			creeper.setSwellDir(-1);
			lr.clearSmartDemolitionSwell(creeper.getUUID());
			demolitionPriming = false;
		}
		brain.setDemolitionPriming(false);
		brain.setDemolitionSafe(false);
		brain.setDemolitionObstacle(obstacle);
		brain.setDemolitionApproach(storedApproach);
		moveToward(lr, brain, intent, storedApproach, profile, now);
	}

	private boolean isDemolitionLeaderAlive(LevelRuntime lr, MobBrain brain) {
		if (lr == null || brain == null) {
			return false;
		}
		boolean hasLeader = brain.lastLeader().isPresent();
		EntityRef selfRef = brain.selfRef();
		boolean selfIsLeader = hasLeader && selfRef != null
				&& brain.lastLeader().get().id().equals(selfRef.id());
		Entity leader = hasLeader && !selfIsLeader
				? lr.findEntity(brain.lastLeader().get().id())
				: null;
		return CreeperDemolitionPolicy.isLeaderAliveForDemolition(hasLeader, selfIsLeader,
				leader != null, leader != null && leader.isAlive(),
				leader != null && leader.isRemoved());
	}

	private void clearCreeperDemolitionState(LevelRuntime lr, boolean defuse) {
		MobBrain brain = lr == null ? null : lr.brain(mob.getUUID());
		long now = lr != null ? lr.gameTime() : 0L;
		Creeper creeper = mob instanceof Creeper c ? c : null;
		boolean markerOwned = creeper != null && lr != null
				&& lr.isSmartDemolitionSwellOwned(creeper.getUUID());
		boolean brainPriming = brain != null && brain.isDemolitionPriming();
		if (creeper != null && defuse && !creeper.isIgnited()
				&& (demolitionPriming || brainPriming || markerOwned)) {
			if (brain != null) {
				CreeperDemolitionDriver.defusePriming(creeper, brain, now, false,
						"demolition state cleared");
			} else {
				creeper.setSwellDir(-1);
				if (lr != null) {
					lr.clearSmartDemolitionSwell(creeper.getUUID());
				}
			}
		} else if (brain != null) {
			brain.clearDemolitionEpisode(false);
		}
		if (creeper != null && lr != null && (defuse || creeper.isIgnited())) {
			lr.clearSmartDemolitionSwell(creeper.getUUID());
		}
		demolitionPriming = false;
		cachedObstacle = null;
		cachedApproach = null;
		nextObstacleCheckTick = Long.MIN_VALUE / 4;
	}

	private static boolean requiresDestination(IntentKind kind) {
		return switch (kind) {
			case FLEE, HIDE, RETREAT, SEEK_SHADE, INVESTIGATE, SEEK_GOLEM, PROTECT_YOUNG,
					KITE, SEEK_COVER, FLANK, PACK_HUNT, DEMOLISH -> true;
			case WAIT_FOR_BACKUP, DODGE, IDLE, ENGAGE -> false;
		};
	}

	private PathPriority priorityFor(IntentKind kind) {
		return switch (kind) {
			case FLEE, HIDE, RETREAT, SEEK_SHADE, PROTECT_YOUNG -> PathPriority.CRITICAL;
			case DODGE, KITE, SEEK_COVER -> PathPriority.HIGH;
			default -> PathPriority.NORMAL;
		};
	}

	private boolean isProtectedState(ResolvedProfile profile, long now) {
		if (profile == null) {
			return true;
		}
		if (protectionCached && now >= protectionCheckedTick
				&& now - protectionCheckedTick < VanillaGoalGuard.CACHE_TICKS) {
			return protectedCached;
		}
		LevelRuntime lr = levelRuntime();
		MobBrain brain = lr == null ? null : lr.brain(mob.getUUID());
		protectedCached = lr != null && brain != null
				? lr.computeProtectedShared(mob, brain, profile, now)
				: VanillaGoalGuard.computeProtected(mob, profile);
		protectionCached = true;
		protectionCheckedTick = now;
		return protectedCached;
	}

	private static boolean categoryEnabled(ResolvedProfile profile, SmartMobsConfig config) {
		if (!config.masterEnabled()) {
			return false;
		}
		return profile.base().category() == MobCategory.ANIMAL ? config.animalsEnabled() : config.monstersEnabled();
	}

	private static boolean near(Vec3 a, Vec3 b, double tolerance) {
		return a.distanceSquared(b) <= tolerance * tolerance;
	}

	private LevelRuntime levelRuntime() {
		if (!(mob.level() instanceof ServerLevel level)) {
			return null;
		}
		SmartMobsRuntime runtime = SmartMobsRuntime.getInstanceIfInitialized();
		if (runtime == null || !runtime.isActive()) {
			return null;
		}
		return runtime.levelRuntimeIfPresent(level);
	}
}
