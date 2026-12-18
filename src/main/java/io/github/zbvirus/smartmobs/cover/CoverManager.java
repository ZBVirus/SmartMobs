package io.github.zbvirus.smartmobs.cover;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedCrossbowAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.cover.CoverRules.Candidate;
import io.github.zbvirus.smartmobs.cover.CoverRules.Point;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.flee.HidePoint;
import io.github.zbvirus.smartmobs.flee.HideSight;
import io.github.zbvirus.smartmobs.flee.SafePathCheck;
import io.github.zbvirus.smartmobs.flee.SafePathingTuning;
import io.github.zbvirus.smartmobs.kiting.KitingManager;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;
import io.github.zbvirus.smartmobs.patrol.PatrolManager;
import io.github.zbvirus.smartmobs.place.PlaceMemoryManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.state.DecisionRolls;
import io.github.zbvirus.smartmobs.sun.SunShelterManager;
import io.github.zbvirus.smartmobs.threat.ThreatManager;

/**
 * Runs the "advancing under cover" mechanic on the server without adding goals to mobs.
 *
 * <p>Work happens on an interval from the players: every {@code coverCheckTicks}, each
 * player has the monsters with a target within {@code coverQueryRadius} queried in one
 * bounded box, and at most the {@code maxAffectedMonsters} nearest per player are
 * evaluated. Monsters already being steered are re-checked from a small per-server active
 * set on the same pass. A monster with a target farther than {@code coverMinDistance} picks
 * the nearest safe, hidden candidate standing point among at most sixteen on a short ring
 * around itself, preferring a fully hidden candidate over one hidden at eye height, and
 * walks there through its own navigation at the {@code coverSpeed} multiplier. The waypoint
 * is re-evaluated from the new position on each pass. If the monster makes no one-block
 * progress toward its waypoint within {@code coverStallTicks}, or cannot reach two
 * waypoints in a row, or no candidate exists, steering stops and the monster waits out
 * {@code coverCooldownTicks} before trying again. It never sets or clears a target and
 * changes no attribute.
 */
public final class CoverManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private CoverManager() {
	}

	/** Registers the tick, death, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(CoverManager::onServerTick);
			ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
				MinecraftServer server = level.getServer();
				if (server != null) {
					BINDING.remove(server, entity.getUUID());
				}
			});
			ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
				MinecraftServer server = entity.level().getServer();
				if (server != null) {
					BINDING.remove(server, entity.getUUID());
				}
			});
			ServerLifecycleEvents.SERVER_STOPPED.register(BINDING::drop);
		}
	}

	/** Whether the monster is being steered under cover right now. Cheap: one map lookup, no query or config read. */
	public static boolean isCoverSteering(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(mob.getUUID());
	}

	/** The pressure level the monster's current cover steering started with, or 0 when it is not steering. */
	public static int steeringLevel(LivingEntity mob) {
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

	/** The waypoint the monster is walking to under cover, or null when it is not steering. */
	public static Point currentWaypoint(LivingEntity mob) {
		if (mob == null) {
			return null;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return null;
		}
		Active active = BINDING.state(server).active.get(mob.getUUID());
		return active == null ? null : active.waypoint;
	}

	/** Why the monster's most recent cover steering ended, or null if it has not ended one yet. */
	public static CoverEnd lastEnd(LivingEntity mob) {
		if (mob == null) {
			return null;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return null;
		}
		return BINDING.state(server).lastEnd.get(mob.getUUID());
	}

	/** The game time at which the monster's cover cooldown ends, or 0 if it has none. */
	public static long cooldownUntil(LivingEntity mob) {
		if (mob == null) {
			return 0;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return 0;
		}
		return BINDING.state(server).cooldownUntil.getOrDefault(mob.getUUID(), 0L);
	}

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		CoverTuning tuning = CoverTuning.from(ConfigManager.config());
		state.nextCheckTime = now + tuning.checkTicks();
		if (!tuning.enabled()) {
			stopAll(state);
			return;
		}
		SafePathingTuning safeTuning = SafePathingTuning.from(ConfigManager.config());

		state.cooldownUntil.entrySet()
				.removeIf(entry -> !state.active.containsKey(entry.getKey()) && entry.getValue() <= now);
		Set<UUID> evaluated = new HashSet<>();
		updateActive(server, state, tuning, safeTuning, now, evaluated);
		queryPlayers(server, state, tuning, safeTuning, now, evaluated);
	}

	/** Re-checks every steered monster and re-evaluates its waypoint on the same interval. */
	private static void updateActive(MinecraftServer server, ServerState state, CoverTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Mob mob = active.mob;

			boolean inLevel = mob.level().getServer() == server && mob.level() instanceof ServerLevel;
			boolean alive = mob.isAlive() && !mob.isRemoved();
			LivingEntity target = alive && inLevel ? mob.getTarget() : null;
			boolean hasTarget = target != null && validTarget(mob, target);
			boolean retreating = alive && RetreatManager.isRetreating(mob);
			boolean recovering = alive && RetreatManager.isRecovering(mob);
			boolean searching = alive && SearchManager.isSearching(mob);
			boolean patrolling = alive && PatrolManager.isPatrolling(mob);
			boolean backingOff = alive && NumbersManager.isBackingOff(mob);
			boolean hesitating = alive && ThreatManager.isHesitating(mob);
			boolean sheltering = alive && SunShelterManager.isSheltering(mob);
			boolean kiting = alive && KitingManager.isKiting(mob);
			boolean givingUp = alive && ChaseManager.isGivingUp(mob, now);
			boolean vanillaBusy = alive && inLevel && hasVanillaAttackOrPanicGoal(mob);
			double targetDistance = hasTarget ? horizontalDistance(mob.getX(), mob.getZ(), target.getX(), target.getZ())
					: Double.POSITIVE_INFINITY;
			boolean inMeleeRange = hasTarget && mob.isWithinMeleeAttackRange(target);

			CoverEnd end = CoverRules.endReason(tuning, alive, inLevel, hasTarget, retreating, recovering, searching,
					patrolling, backingOff, hesitating, sheltering, kiting, givingUp, vanillaBusy, targetDistance,
					inMeleeRange);
			if (end != null) {
				finish(state, id, active, end, now, tuning);
				evaluated.add(id);
				continue;
			}

			evaluated.add(id);
			if (!(mob instanceof Monster monster)) {
				finish(state, id, active, CoverEnd.NO_TARGET, now, tuning);
				continue;
			}

			if (active.waypoint != null) {
				double distance = distanceToWaypoint(mob, active.waypoint);
				if (CoverRules.hasReached(distance)) {
					active.waypoint = null;
					active.strikes = 0;
					active.lastFailedWaypoint = null;
				} else {
					CoverRules.Progress progress = CoverRules.advanceProgress(active.progress, distance, now,
							tuning.stallTicks());
					if (progress.stalled()) {
						finish(state, id, active, CoverEnd.STALLED, now, tuning);
						continue;
					}
					active.progress = progress;
					if (mob.getNavigation().isDone() && !active.waypoint.equals(active.lastFailedWaypoint)) {
						active.lastFailedWaypoint = active.waypoint;
						active.strikes = CoverRules.strikesAfter(active.strikes, false, true);
						if (CoverRules.cooldownAfterUnreachable(active.strikes)) {
							finish(state, id, active, CoverEnd.UNREACHABLE, now, tuning);
							continue;
						}
					}
				}
			}

			Optional<Point> chosen = chooseWaypoint((ServerLevel) mob.level(), monster, target, active.level, tuning,
					safeTuning, now);
			if (chosen.isEmpty()) {
				finish(state, id, active, CoverEnd.NO_CANDIDATE, now, tuning);
				continue;
			}
			Point waypoint = chosen.get();
			if (active.waypoint == null || !active.waypoint.equals(waypoint)) {
				active.waypoint = waypoint;
				active.progress = CoverRules.startProgress(distanceToWaypoint(mob, waypoint), now);
			}
			mob.getNavigation().moveTo(waypoint.x() + 0.5, waypoint.y(), waypoint.z() + 0.5, tuning.speed());
		}
	}

	/** Finds monsters with a target near each player, one bounded query per player, capped per player. */
	private static void queryPlayers(MinecraftServer server, ServerState state, CoverTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		int radius = tuning.queryRadius();
		int cap = tuning.maxAffectedMonsters();
		double radiusSquared = (double) radius * radius;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<Monster> monsters = new ArrayList<>(level.getEntitiesOfClass(Monster.class, box,
					monster -> monster.isAlive() && !monster.isRemoved() && monster.getTarget() != null
							&& monster.distanceToSqr(player) <= radiusSquared));
			monsters.sort(Comparator.comparingDouble(monster -> monster.distanceToSqr(player)));

			int considered = 0;
			for (Monster monster : monsters) {
				if (considered >= cap) {
					break;
				}
				UUID id = monster.getUUID();
				if (evaluated.contains(id)) {
					continue;
				}
				considered++;
				evaluated.add(id);
				evaluate(monster, state, tuning, safeTuning, now);
			}
		}
	}

	/** Decides whether one monster starts cover steering now and moves it to the chosen hidden waypoint. */
	private static void evaluate(Monster monster, ServerState state, CoverTuning tuning, SafePathingTuning safeTuning,
			long now) {
		if (!(monster.level() instanceof ServerLevel level)) {
			return;
		}
		UUID id = monster.getUUID();
		if (state.active.containsKey(id) || BreachManager.isBreaching(monster)) {
			return;
		}
		String typeId = EntityType.getKey(monster.getType()).toString();
		if (tuning.isSkipped(typeId)) {
			return;
		}
		LivingEntity target = monster.getTarget();
		boolean hasTarget = validTarget(monster, target);
		boolean retreating = RetreatManager.isRetreating(monster);
		boolean recovering = RetreatManager.isRecovering(monster);
		boolean searching = SearchManager.isSearching(monster);
		boolean patrolling = PatrolManager.isPatrolling(monster);
		boolean backingOff = NumbersManager.isBackingOff(monster);
		boolean hesitating = ThreatManager.isHesitating(monster);
		boolean sheltering = SunShelterManager.isSheltering(monster);
		boolean kiting = KitingManager.isKiting(monster);
		boolean givingUp = ChaseManager.isGivingUp(monster, now);
		boolean vanillaBusy = hasVanillaAttackOrPanicGoal(monster);
		double targetDistance = hasTarget ? horizontalDistance(monster.getX(), monster.getZ(), target.getX(),
				target.getZ()) : Double.POSITIVE_INFINITY;
		boolean inMeleeRange = hasTarget && monster.isWithinMeleeAttackRange(target);
		long nextAllowed = state.cooldownUntil.getOrDefault(id, 0L);

		int levelValue = MobDifficulty.level(monster);
		if (!CoverRules.canStart(tuning, levelValue, typeId, false, hasTarget, targetDistance, inMeleeRange, retreating,
				recovering, searching, patrolling, backingOff, hesitating, sheltering, kiting, givingUp, vanillaBusy,
				now, nextAllowed)) {
			return;
		}
		if (!DecisionRolls.roll(monster, DecisionRolls.COVER_START,
				ConfigManager.config().get(ConfigOptions.COVER_START_CHANCE), now)) {
			return;
		}

		Optional<Point> chosen = chooseWaypoint(level, monster, target, levelValue, tuning, safeTuning, now);
		if (chosen.isEmpty()) {
			state.cooldownUntil.put(id, now + tuning.cooldownTicks());
			state.lastEnd.put(id, CoverEnd.NO_CANDIDATE);
			return;
		}
		Point waypoint = chosen.get();
		Active active = new Active(monster, levelValue, waypoint,
				CoverRules.startProgress(distanceToWaypoint(monster, waypoint), now));
		state.active.put(id, active);
		state.cooldownUntil.remove(id);
		monster.getNavigation().moveTo(waypoint.x() + 0.5, waypoint.y(), waypoint.z() + 0.5, tuning.speed());
	}

	/**
	 * Builds the candidate facts around the monster's block and chooses the waypoint. At most
	 * {@link CoverRules#MAX_CANDIDATES} candidates are checked; each costs the shared
	 * destination-column safety check, the optional danger-spot lookup, the detour test and,
	 * only for candidates that pass those, at most two block-collider raycasts (eye height and
	 * feet height).
	 */
	private static Optional<Point> chooseWaypoint(ServerLevel level, Mob mob, LivingEntity target, int levelValue,
			CoverTuning tuning, SafePathingTuning safeTuning, long now) {
		BlockPos origin = mob.blockPosition();
		List<Point> points = CoverRules.candidatePoints(origin.getX(), origin.getY(), origin.getZ(),
				tuning.radiusFor(levelValue));
		double currentDistance = horizontalDistance(mob.getX(), mob.getZ(), target.getX(), target.getZ());
		Vec3 targetEye = target.getEyePosition();
		List<Candidate> facts = new ArrayList<>(points.size());
		for (Point point : points) {
			double cx = point.x() + 0.5;
			double cz = point.z() + 0.5;
			boolean safe = !safeTuning.enabled() || !SafePathCheck.isDangerous(level, new HidePoint.Point(cx, cz),
					mob.getY(), safeTuning.maxDrop());
			boolean dangerSpot = PlaceMemoryManager.isBlockedFor(mob, levelValue, cx, cz, now);
			double targetDistance = horizontalDistance(cx, cz, target.getX(), target.getZ());
			boolean hiddenAtEye = false;
			boolean hiddenFully = false;
			if (safe && !dangerSpot && targetDistance <= currentDistance + tuning.maxDetour()) {
				hiddenAtEye = HideSight.cannotSee(level, targetEye, mob, new HidePoint.Point(cx, cz));
				if (hiddenAtEye) {
					hiddenFully = CoverSight.cannotSeeAt(level, targetEye, mob, cx,
							point.y() + CoverSight.FEET_RAY_HEIGHT, cz);
				}
			}
			facts.add(new Candidate(point, safe, dangerSpot, targetDistance, hiddenFully, hiddenAtEye));
		}
		return CoverRules.choose(facts, currentDistance, tuning.maxDetour());
	}

	private static boolean validTarget(Mob mob, LivingEntity target) {
		return target != null && target.isAlive() && !target.isRemoved() && target.level() == mob.level();
	}

	/** Whether a running vanilla attack or panic goal is moving the mob; navigation must not be called then. */
	private static boolean hasVanillaAttackOrPanicGoal(Mob mob) {
		for (WrappedGoal wrapped : mob.getGoalSelector().getAvailableGoals()) {
			if (!wrapped.isRunning()) {
				continue;
			}
			Goal goal = wrapped.getGoal();
			if (goal instanceof PanicGoal || goal instanceof MeleeAttackGoal || goal instanceof RangedAttackGoal
					|| goal instanceof RangedBowAttackGoal<?> || goal instanceof RangedCrossbowAttackGoal<?>) {
				return true;
			}
		}
		return false;
	}

	private static double horizontalDistance(double x1, double z1, double x2, double z2) {
		double dx = x1 - x2;
		double dz = z1 - z2;
		return Math.sqrt(dx * dx + dz * dz);
	}

	private static double distanceToWaypoint(Mob mob, Point waypoint) {
		return horizontalDistance(mob.getX(), mob.getZ(), waypoint.x() + 0.5, waypoint.z() + 0.5);
	}

	private static void finish(ServerState state, UUID id, Active active, CoverEnd end, long now, CoverTuning tuning) {
		state.active.remove(id);
		state.lastEnd.put(id, end);
		if (CoverRules.startsCooldown(end)) {
			state.cooldownUntil.put(id, now + tuning.cooldownTicks());
		}
		Mob mob = active.mob;
		if (CoverRules.stopsNavigation(end) && mob.isAlive() && !mob.isRemoved()) {
			mob.getNavigation().stop();
		}
	}

	private static void stopAll(ServerState state) {
		for (Active active : state.active.values()) {
			Mob mob = active.mob;
			if (!mob.isRemoved() && mob.isAlive()) {
				mob.getNavigation().stop();
			}
		}
		state.active.clear();
		state.cooldownUntil.clear();
	}

	/** A cover-steering run that is currently active. */
	private static final class Active {
		private final Mob mob;
		private final int level;
		private Point waypoint;
		private CoverRules.Progress progress;
		private int strikes;
		private Point lastFailedWaypoint;

		private Active(Mob mob, int level, Point waypoint, CoverRules.Progress progress) {
			this.mob = mob;
			this.level = level;
			this.waypoint = waypoint;
			this.progress = progress;
		}
	}

	private static final class ServerState {
		private final Map<UUID, Active> active = new HashMap<>();
		private final Map<UUID, Long> cooldownUntil = new HashMap<>();
		private final Map<UUID, CoverEnd> lastEnd = new HashMap<>();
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

		void remove(MinecraftServer server, UUID id) {
			if (server == this.server) {
				state.active.remove(id);
				state.cooldownUntil.remove(id);
				state.lastEnd.remove(id);
			}
		}

		void drop(MinecraftServer server) {
			if (server == this.server) {
				this.server = null;
				this.state = new ServerState();
			}
		}
	}
}
