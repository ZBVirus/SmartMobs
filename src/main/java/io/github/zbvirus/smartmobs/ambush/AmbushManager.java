package io.github.zbvirus.smartmobs.ambush;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.cover.CoverManager;
import io.github.zbvirus.smartmobs.flank.FlankManager;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.flee.HidePoint;
import io.github.zbvirus.smartmobs.flee.HideSight;
import io.github.zbvirus.smartmobs.flee.SafePathCheck;
import io.github.zbvirus.smartmobs.flee.SafePathingTuning;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;
import io.github.zbvirus.smartmobs.patrol.PatrolManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.sun.SunShelterManager;
import io.github.zbvirus.smartmobs.threat.ThreatManager;

/**
 * Runs the "hide and ambush" mechanic on the server without adding goals to mobs.
 *
 * <p>Work happens on an interval from the players: every {@code ambushCheckTicks}, each
 * player has the creepers targeting it within {@code ambushMaxDistance} queried in one
 * bounded box, and at most the {@code maxAffectedCreepers} nearest per player are evaluated.
 * Active stalkers are re-checked from a small per-server active set on the same pass. A
 * creeper with a player target in the trigger distance rolls once per creeper and target
 * against the chance for its pressure level; when the roll passes it becomes a stalker.
 *
 * <p>While a player looks at the stalker within the fixed watch cone and with line of sight,
 * the stalker stops advancing, tries once per watch episode to move to a safe hidden point
 * around itself within {@code ambushRepositionRadius}, and otherwise holds still. Watched
 * time is bounded by {@code ambushWaitTicks}, after which the episode ends and vanilla takes
 * over for {@code ambushCooldownTicks}. While the player does not look at it, the stalker
 * moves through its own navigation toward the point about two blocks behind the player, or
 * a safe hidden candidate near the player when the behind point is dangerous, holding still
 * when none is usable. Within three blocks of the target the episode ends and vanilla
 * creeper behaviour takes over completely. The mod never sets or clears a target and never
 * touches the creeper's fuse. Nothing runs per tick and no scan of loaded mobs is made.
 */
public final class AmbushManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private AmbushManager() {
	}

	/** Registers the tick, damage, death, entity unload and server stop hooks. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(AmbushManager::onServerTick);
			ServerLivingEntityEvents.AFTER_DAMAGE.register(AmbushManager::afterDamage);
			ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
				MinecraftServer server = entity.level().getServer();
				if (server != null) {
					BINDING.remove(server, entity);
				}
			});
			ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
				MinecraftServer server = level.getServer();
				if (server != null) {
					BINDING.remove(server, entity);
				}
			});
			ServerLifecycleEvents.SERVER_STOPPED.register(BINDING::drop);
		}
	}

	/** Whether the creeper is stalking its target right now. Cheap: one map lookup, no config read. */
	public static boolean isStalking(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(mob.getUUID());
	}

	/** The pressure level the creeper's current ambush episode started with, or 0 when it is not stalking. */
	public static int stalkerLevel(LivingEntity mob) {
		if (mob == null) {
			return 0;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return 0;
		}
		Active active = BINDING.state(server).active.get(mob.getUUID());
		return active == null ? 0 : active.level;
	}

	/** Whether the stalker was watching its player on its last pass, or false when it is not stalking. */
	public static boolean isWatched(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		Active active = BINDING.state(server).active.get(mob.getUUID());
		return active != null && active.watch.isWatching();
	}

	/** Why the creeper's last ambush episode ended, or null when none has ended. */
	public static AmbushEnd lastEnd(LivingEntity mob) {
		if (mob == null) {
			return null;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return null;
		}
		return BINDING.state(server).lastEnd.get(mob.getUUID());
	}

	/** The hiding destination chosen in the current watch episode, or null when none was chosen. */
	public static AmbushRules.Point repositionTarget(LivingEntity mob) {
		if (mob == null) {
			return null;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return null;
		}
		Active active = BINDING.state(server).active.get(mob.getUUID());
		if (active == null || !active.hiddenChosen) {
			return null;
		}
		return active.hiddenPoint;
	}

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		AmbushTuning tuning = AmbushTuning.from(ConfigManager.config());
		state.nextCheckTime = now + tuning.checkTicks();
		if (!tuning.enabled()) {
			stopAll(state);
			return;
		}
		SafePathingTuning safeTuning = SafePathingTuning.from(ConfigManager.config());

		state.cooldownUntil.entrySet().removeIf(entry -> entry.getValue() <= now);
		Set<UUID> evaluated = new HashSet<>();
		updateActive(server, state, tuning, safeTuning, now, evaluated);
		queryPlayers(server, state, tuning, safeTuning, now, evaluated);
	}

	/** Re-checks every active stalker: end conditions, watch state and its next move. */
	private static void updateActive(MinecraftServer server, ServerState state, AmbushTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Creeper creeper = active.creeper;

			boolean inLevel = creeper.level().getServer() == server && creeper.level() instanceof ServerLevel;
			boolean alive = creeper.isAlive() && !creeper.isRemoved();
			LivingEntity rawTarget = alive && inLevel ? creeper.getTarget() : null;
			boolean hasTarget = rawTarget instanceof Player player && validTarget(creeper, player)
					&& player.getUUID().equals(active.targetId);
			Player player = hasTarget ? (Player) rawTarget : null;
			double distance = hasTarget ? creeper.distanceTo(player) : Double.POSITIVE_INFINITY;
			boolean watched = hasTarget && playerWatches(creeper, player);

			int elapsed = (int) Math.max(0L, Math.min(Integer.MAX_VALUE, now - active.lastCheckTime));
			active.lastCheckTime = now;
			AmbushWatchState.Step step = active.watch.update(watched, elapsed, tuning);

			boolean retreating = alive && inLevel && RetreatManager.isRetreating(creeper)
					&& !RetreatManager.isRecovering(creeper);
			boolean recovering = alive && inLevel && RetreatManager.isRecovering(creeper);
			boolean searching = alive && inLevel && SearchManager.isSearching(creeper);
			boolean patrolling = alive && inLevel && PatrolManager.isPatrolling(creeper);
			boolean backingOff = alive && inLevel
					&& (NumbersManager.isBackingOff(creeper) || ThreatManager.isBackingOff(creeper));
			boolean hesitating = alive && inLevel && ThreatManager.isHesitating(creeper);
			boolean underCover = alive && inLevel && isUnderCover(creeper);
			boolean sheltering = alive && inLevel && SunShelterManager.isSheltering(creeper);
			boolean vanillaBusy = alive && inLevel && hasBlockingVanillaGoal(creeper);

			AmbushEnd end = AmbushRules.endReason(tuning, alive, inLevel, false, hasTarget, distance, retreating,
					recovering, searching, patrolling, backingOff, hesitating, underCover, sheltering, vanillaBusy,
					step.mode() == AmbushWatchState.Mode.WAIT_EXPIRED);
			if (end != null) {
				endActive(state, active, tuning, now, end);
				evaluated.add(id);
				continue;
			}

			evaluated.add(id);
			if (!hasTarget || player == null || !(creeper.level() instanceof ServerLevel level)) {
				continue;
			}
			if (vanillaBusy) {
				// A vanilla goal is moving the creeper: leave its navigation alone.
				continue;
			}
			if (step.mode() == AmbushWatchState.Mode.APPROACH) {
				active.hiddenChosen = false;
				active.hiddenPoint = null;
				approach(level, creeper, player, active, tuning, safeTuning);
			} else if (step.mode() == AmbushWatchState.Mode.REPOSITION
					|| step.mode() == AmbushWatchState.Mode.HOLD_STILL) {
				watchBehaviour(level, creeper, player, active, step, tuning, safeTuning);
			}
		}
	}

	/** Finds creepers targeting each player within the maximum distance, one bounded query per player. */
	private static void queryPlayers(MinecraftServer server, ServerState state, AmbushTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		int radius = tuning.maxDistance();
		double radiusSquared = (double) radius * radius;
		int cap = tuning.maxAffectedCreepers();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<Creeper> creepers = new ArrayList<>(level.getEntitiesOfClass(Creeper.class, box,
					creeper -> creeper.isAlive() && !creeper.isRemoved() && creeper.getTarget() == player
							&& creeper.distanceToSqr(player) <= radiusSquared));
			creepers.sort(Comparator.comparingDouble(creeper -> creeper.distanceToSqr(player)));

			int considered = 0;
			for (Creeper creeper : creepers) {
				if (considered >= cap) {
					break;
				}
				UUID id = creeper.getUUID();
				if (evaluated.contains(id)) {
					continue;
				}
				considered++;
				evaluated.add(id);
				evaluate(level, creeper, player, state, tuning, safeTuning, now);
			}
		}
	}

	/** Decides whether one creeper starts an ambush episode for its target now. */
	private static void evaluate(ServerLevel level, Creeper creeper, Player player, ServerState state,
			AmbushTuning tuning, SafePathingTuning safeTuning, long now) {
		UUID id = creeper.getUUID();
		if (state.active.containsKey(id) || BreachManager.isBreaching(creeper)) {
			return;
		}
		String typeId = EntityType.getKey(creeper.getType()).toString();
		if (tuning.isSkipped(typeId)) {
			return;
		}
		int levelValue = MobDifficulty.level(creeper);
		if (levelValue < AmbushRules.MIN_LEVEL) {
			return;
		}
		if (!validTarget(creeper, player) || creeper.getTarget() != player) {
			return;
		}
		double distance = creeper.distanceTo(player);
		RollRecord record = state.rolls.get(id);
		boolean sameTarget = record != null && record.targetId.equals(player.getUUID());
		boolean failedForTarget = sameTarget && !record.passed;
		if (failedForTarget) {
			return;
		}

		boolean retreating = RetreatManager.isRetreating(creeper) && !RetreatManager.isRecovering(creeper);
		boolean recovering = RetreatManager.isRecovering(creeper);
		boolean searching = SearchManager.isSearching(creeper);
		boolean patrolling = PatrolManager.isPatrolling(creeper);
		boolean backingOff = NumbersManager.isBackingOff(creeper) || ThreatManager.isBackingOff(creeper);
		boolean hesitating = ThreatManager.isHesitating(creeper);
		boolean underCover = isUnderCover(creeper);
		boolean sheltering = SunShelterManager.isSheltering(creeper);
		boolean vanillaBusy = hasBlockingVanillaGoal(creeper);
		long cooldownUntil = state.cooldownUntil.getOrDefault(id, 0L);

		if (!AmbushRules.canStart(tuning, levelValue, typeId, false, true, distance, failedForTarget, retreating,
				recovering, searching, patrolling, backingOff, hesitating, underCover, sheltering, vanillaBusy, now,
				cooldownUntil)) {
			return;
		}

		boolean passed;
		if (sameTarget) {
			passed = record.passed;
		} else {
			double roll = creeper.getRandom().nextDouble();
			passed = AmbushRules.rollPasses(roll, levelValue, tuning);
			state.rolls.put(id, new RollRecord(player.getUUID(), passed));
		}
		if (!passed) {
			return;
		}
		startEpisode(level, creeper, player, id, levelValue, state, tuning, safeTuning, now);
	}

	/** Starts one ambush episode and applies the first watch or approach decision at once. */
	private static void startEpisode(ServerLevel level, Creeper creeper, Player player, UUID id, int levelValue,
			ServerState state, AmbushTuning tuning, SafePathingTuning safeTuning, long now) {
		Active active = new Active(creeper, player.getUUID(), levelValue, now);
		state.active.put(id, active);
		state.cooldownUntil.remove(id);
		// Suspend vanilla movement goals while the stalker drives the creeper's navigation.
		creeper.getGoalSelector().setControlFlag(Goal.Flag.MOVE, false);
		active.suspendedMove = true;

		boolean watched = playerWatches(creeper, player);
		AmbushWatchState.Step step = active.watch.update(watched, 0, tuning);
		if (step.mode() == AmbushWatchState.Mode.APPROACH) {
			approach(level, creeper, player, active, tuning, safeTuning);
		} else if (step.mode() == AmbushWatchState.Mode.REPOSITION
				|| step.mode() == AmbushWatchState.Mode.HOLD_STILL) {
			watchBehaviour(level, creeper, player, active, step, tuning, safeTuning);
		}
	}

	/**
	 * Handles a watched pass: stops advancing, and on the first watched pass of a watch
	 * episode tries once to move to the nearest safe hidden candidate around the stalker.
	 * When no candidate can hide it, it holds still.
	 */
	private static void watchBehaviour(ServerLevel level, Creeper creeper, Player player, Active active,
			AmbushWatchState.Step step, AmbushTuning tuning, SafePathingTuning safeTuning) {
		if (step.newWatchEpisode()) {
			creeper.getNavigation().stop();
			active.hiddenChosen = false;
			active.hiddenPoint = null;
		}
		if (step.mode() == AmbushWatchState.Mode.REPOSITION && !active.hiddenChosen) {
			active.hiddenChosen = true;
			List<AmbushRules.Point> candidates = AmbushRules.repositionCandidates(creeper.getX(), creeper.getZ(),
					player.getX(), player.getZ(), tuning.repositionRadiusFor(active.level));
			boolean safePathing = safeTuning.enabled();
			boolean[] dangerous = new boolean[AmbushRules.HIDING_CANDIDATES];
			if (safePathing) {
				for (int i = 0; i < dangerous.length; i++) {
					dangerous[i] = SafePathCheck.isDangerous(level, toHidePoint(candidates.get(i)), creeper.getY(),
							safeTuning.maxDrop());
				}
			}
			boolean[] hidden = new boolean[AmbushRules.HIDING_CANDIDATES];
			for (int i = 0; i < hidden.length; i++) {
				if (safePathing && dangerous[i]) {
					continue;
				}
				if (HideSight.cannotSee(level, player.getEyePosition(), creeper, toHidePoint(candidates.get(i)))) {
					hidden[i] = true;
					break;
				}
			}
			active.hiddenPoint = AmbushRules.chooseHidden(candidates, hidden, safePathing, dangerous);
		}
		if (active.hiddenPoint != null) {
			creeper.getNavigation().moveTo(active.hiddenPoint.x(), creeper.getY(), active.hiddenPoint.z(),
					tuning.speed());
		} else {
			creeper.getNavigation().stop();
		}
	}

	/**
	 * Handles an unwatched pass: moves to the point two blocks behind the player, or to a
	 * safe hidden candidate near the player when the behind point is dangerous. Holds still
	 * when neither is usable.
	 */
	private static void approach(ServerLevel level, Creeper creeper, Player player, Active active, AmbushTuning tuning,
			SafePathingTuning safeTuning) {
		Vec3 view = player.getViewVector(1.0f);
		List<AmbushRules.Point> candidates = AmbushRules.approachCandidates(player.getX(), player.getZ(), view.x,
				view.z, AmbushRules.BEHIND_DISTANCE);
		boolean safePathing = safeTuning.enabled();
		boolean[] dangerous = new boolean[AmbushRules.HIDING_CANDIDATES];
		if (safePathing) {
			for (int i = 0; i < dangerous.length; i++) {
				dangerous[i] = SafePathCheck.isDangerous(level, toHidePoint(candidates.get(i)), creeper.getY(),
						safeTuning.maxDrop());
			}
		}
		AmbushRules.Point destination;
		if (!safePathing || !dangerous[0]) {
			destination = AmbushRules.choosePlayerDestination(candidates, null, safePathing, dangerous);
		} else {
			boolean[] hidden = new boolean[AmbushRules.HIDING_CANDIDATES];
			for (int i = 0; i < hidden.length; i++) {
				if (dangerous[i]) {
					continue;
				}
				if (HideSight.cannotSee(level, player.getEyePosition(), creeper, toHidePoint(candidates.get(i)))) {
					hidden[i] = true;
					break;
				}
			}
			destination = AmbushRules.choosePlayerDestination(candidates, hidden, true, dangerous);
		}
		if (destination != null) {
			creeper.getNavigation().moveTo(destination.x(), creeper.getY(), destination.z(), tuning.speed());
		} else {
			creeper.getNavigation().stop();
		}
	}

	private static void endActive(ServerState state, Active active, AmbushTuning tuning, long now, AmbushEnd end) {
		UUID id = active.creeper.getUUID();
		state.active.remove(id);
		state.lastEnd.put(id, end);
		restoreMovement(active);
		if (active.creeper.isAlive() && !active.creeper.isRemoved() && AmbushRules.stopsNavigation(end)) {
			active.creeper.getNavigation().stop();
		}
		if (AmbushRules.startsCooldown(end)) {
			state.cooldownUntil.put(id, AmbushRules.cooldownEnd(now, tuning));
		}
		if (AmbushRules.consumesRoll(end)) {
			consumeRoll(state, id, active.targetId);
		}
	}

	private static void restoreMovement(Active active) {
		if (active.suspendedMove) {
			active.creeper.getGoalSelector().setControlFlag(Goal.Flag.MOVE, true);
			active.suspendedMove = false;
		}
	}

	private static void consumeRoll(ServerState state, UUID creeperId, UUID targetId) {
		RollRecord record = state.rolls.get(creeperId);
		if (record != null && record.targetId.equals(targetId)) {
			state.rolls.put(creeperId, new RollRecord(targetId, false));
		}
	}

	/** Whether the damage ends an ambush episode and returns the creeper to vanilla reactions. */
	private static void afterDamage(LivingEntity entity, DamageSource source, float baseDamage, float damageTaken,
			boolean blocked) {
		if (!(entity instanceof Creeper creeper)) {
			return;
		}
		MinecraftServer server = creeper.level().getServer();
		if (server == null) {
			return;
		}
		ServerState state = BINDING.state(server);
		UUID id = creeper.getUUID();
		Active active = state.active.remove(id);
		if (active == null) {
			return;
		}
		state.lastEnd.put(id, AmbushEnd.HIT);
		restoreMovement(active);
		if (creeper.isAlive() && !creeper.isRemoved() && !otherBehaviourOwnsNavigation(creeper)) {
			creeper.getNavigation().stop();
		}
		consumeRoll(state, id, active.targetId);
	}

	private static boolean otherBehaviourOwnsNavigation(Creeper creeper) {
		return RetreatManager.isRetreating(creeper) || SearchManager.isSearching(creeper)
				|| PatrolManager.isPatrolling(creeper) || NumbersManager.isBackingOff(creeper)
				|| ThreatManager.isBackingOff(creeper) || ThreatManager.isHesitating(creeper)
				|| SunShelterManager.isSheltering(creeper) || isUnderCover(creeper);
	}

	/** Whether the target is a valid living player in the creeper's level. */
	private static boolean validTarget(Mob mob, Player player) {
		return player != null && player.isAlive() && !player.isRemoved() && player.level() == mob.level();
	}

	/**
	 * Whether a player is looking at the creeper within the fixed watch cone and can see it:
	 * the game's own look check from the player's eyes to the creeper's eyes with the
	 * configured cone tolerance and a block-collider line-of-sight raycast.
	 */
	private static boolean playerWatches(Creeper creeper, Player player) {
		if (!player.isAlive() || player.isRemoved() || player.level() != creeper.level()) {
			return false;
		}
		return creeper.isLookingAtMe(player, AmbushRules.WATCH_TOLERANCE, false, false,
				new double[] {creeper.getEyeY()});
	}

	/**
	 * Whether a vanilla goal other than the creeper's own melee chase is moving it. Such a
	 * goal (panic, avoid, swell or any other moving goal) is not fought: the creeper is
	 * skipped for the pass or the episode ends.
	 */
	private static boolean hasBlockingVanillaGoal(Mob mob) {
		for (WrappedGoal wrapped : mob.getGoalSelector().getAvailableGoals()) {
			if (!wrapped.isRunning()) {
				continue;
			}
			Goal goal = wrapped.getGoal();
			if (goal instanceof MeleeAttackGoal) {
				continue;
			}
			if (goal.getFlags().contains(Goal.Flag.MOVE)) {
				return true;
			}
		}
		return false;
	}

	/** Whether the creeper is being steered under cover or by a flanking group. */
	private static boolean isUnderCover(LivingEntity mob) {
		return CoverManager.isCoverSteering(mob) || FlankManager.isFlanking(mob);
	}

	private static HidePoint.Point toHidePoint(AmbushRules.Point point) {
		return new HidePoint.Point(point.x(), point.z());
	}

	private static void stopAll(ServerState state) {
		for (Active active : state.active.values()) {
			restoreMovement(active);
			if (!active.creeper.isRemoved() && active.creeper.isAlive()) {
				active.creeper.getNavigation().stop();
			}
		}
		state.active.clear();
		state.cooldownUntil.clear();
		state.rolls.clear();
		state.lastEnd.clear();
	}

	/** One creeper and target roll outcome remembered for the 1 creeper. */
	private record RollRecord(UUID targetId, boolean passed) {
	}

	/** One ambush episode that is currently running. */
	private static final class Active {
		private final Creeper creeper;
		private final UUID targetId;
		private final int level;
		private final AmbushWatchState watch = new AmbushWatchState();
		private long lastCheckTime;
		private boolean hiddenChosen;
		private AmbushRules.Point hiddenPoint;
		private boolean suspendedMove;

		private Active(Creeper creeper, UUID targetId, int level, long now) {
			this.creeper = creeper;
			this.targetId = targetId;
			this.level = level;
			this.lastCheckTime = now;
		}
	}

	private static final class ServerState {
		private final Map<UUID, Active> active = new HashMap<>();
		private final Map<UUID, Long> cooldownUntil = new HashMap<>();
		private final Map<UUID, RollRecord> rolls = new HashMap<>();
		private final Map<UUID, AmbushEnd> lastEnd = new HashMap<>();
		private long nextCheckTime = Long.MIN_VALUE;
	}

	private static final class Binding {
		private MinecraftServer server;
		private ServerState state = new ServerState();

		ServerState state(MinecraftServer server) {
			if (server != this.server) {
				this.server = server;
				this.state = new ServerState();
			}
			return state;
		}

		void remove(MinecraftServer server, Entity entity) {
			if (server != this.server) {
				return;
			}
			UUID id = entity.getUUID();
			Active active = state.active.remove(id);
			if (active != null) {
				restoreMovement(active);
			}
			state.cooldownUntil.remove(id);
			state.rolls.remove(id);
			state.lastEnd.remove(id);
		}

		void drop(MinecraftServer server) {
			if (server == this.server) {
				this.server = null;
				this.state = new ServerState();
			}
		}
	}
}
