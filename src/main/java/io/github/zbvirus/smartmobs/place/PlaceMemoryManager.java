package io.github.zbvirus.smartmobs.place;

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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.flee.HidePoint;
import io.github.zbvirus.smartmobs.flee.SafePathCheck;
import io.github.zbvirus.smartmobs.flee.SafePathingTuning;
import io.github.zbvirus.smartmobs.formation.BattleLinesManager;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;
import io.github.zbvirus.smartmobs.patrol.PatrolManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.state.DecisionRolls;
import io.github.zbvirus.smartmobs.sun.SunShelterManager;
import io.github.zbvirus.smartmobs.threat.ThreatManager;

/**
 * Runs the place memory mechanic (MECHANICS.md 4.14) on the server without adding goals to
 * mobs.
 *
 * <p>Deaths of mobs are recorded in a session-only {@link PlaceMemory} map on the death event.
 * A spot of an entity type becomes active once enough of that type died close together and
 * close in time, and stays active until its newest death decays. Nothing is saved to disk
 * and the map is cleared when the server stops.
 *
 * <p>Work happens on an interval from the players: every {@code placeMemoryCheckTicks}, each
 * player has the monsters within {@code placeMemoryCheckRadius} queried in one bounded box,
 * capped at the {@code maxAffectedMonsters} nearest per player, and only for types that have
 * an active spot within the check radius of the player. A monster with a target beyond melee
 * range whose straight line to the target crosses an active spot of its type gets one of two
 * tangent detour waypoints, checked with the shared danger-aware check, and moves there
 * through its own navigation. Active detours are re-checked from a small per-server set on
 * the same pass. No goal is added, no attribute, sound or ability is changed, and nothing runs
 * per tick.
 */
public final class PlaceMemoryManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private PlaceMemoryManager() {
	}

	/** Registers the death, damage, tick, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(PlaceMemoryManager::onServerTick);
			ServerLivingEntityEvents.AFTER_DEATH.register(PlaceMemoryManager::afterDeath);
			ServerLivingEntityEvents.AFTER_DAMAGE.register(PlaceMemoryManager::afterDamage);
			ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
				MinecraftServer server = level.getServer();
				if (server != null) {
					BINDING.remove(server, entity.getUUID());
				}
			});
			ServerLifecycleEvents.SERVER_STOPPED.register(BINDING::drop);
		}
	}

	/** Whether the place memory mechanic is switched on in the loaded config. */
	public static boolean isEnabled() {
		return ConfigManager.config().get(ConfigOptions.PLACE_MEMORY_ENABLED);
	}

	/** Whether the monster is in the middle of a detour right now. Cheap: one map lookup, no config read. */
	public static boolean isDetouring(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(mob.getUUID());
	}

	/** The pressure level the monster's current detour started with, or 0 when it is not detouring. */
	public static int detourLevel(LivingEntity mob) {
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

	/** The game time at which the monster's current detour ends, or 0 when it is not detouring. */
	public static long detourEndTime(LivingEntity mob) {
		if (mob == null) {
			return 0;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return 0;
		}
		Active active = BINDING.state(server).active.get(mob.getUUID());
		return active == null ? 0 : active.endTime;
	}

	/** The horizontal detour waypoint last issued for the monster, or null when it is not detouring. */
	public static HidePoint.Point detourTarget(LivingEntity mob) {
		if (mob == null) {
			return null;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return null;
		}
		Active active = BINDING.state(server).active.get(mob.getUUID());
		return active == null ? null : new HidePoint.Point(active.targetX, active.targetZ);
	}

	/** Why the monster's most recent detour ended, or null if it has not detoured since the state was created. */
	public static PlaceMemoryEnd lastEnd(LivingEntity mob) {
		if (mob == null) {
			return null;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return null;
		}
		return BINDING.state(server).lastEnd.get(mob.getUUID());
	}

	/** How many active danger spots are remembered on the monster's server right now. */
	public static int activeSpotCount(LivingEntity context) {
		if (context == null) {
			return 0;
		}
		MinecraftServer server = context.level().getServer();
		if (server == null) {
			return 0;
		}
		long now = server.overworld().getGameTime();
		return BINDING.state(server).memory.activeSpotCount(now);
	}

	/**
	 * Whether an active danger spot of the given type is closer than the radius for the level
	 * to the point. Used by the game tests and diagnostics; the server pass uses its own
	 * bounded lookups.
	 */
	public static boolean hasActiveSpotNear(LivingEntity context, int level, String typeId, double x, double z) {
		if (context == null) {
			return false;
		}
		MinecraftServer server = context.level().getServer();
		if (server == null) {
			return false;
		}
		PlaceMemoryTuning tuning = PlaceMemoryTuning.from(ConfigManager.config());
		if (!tuning.activeAt(level)) {
			return false;
		}
		long now = server.overworld().getGameTime();
		return BINDING.state(server).memory
				.activeSpotNear(dimensionKey(context.level()), typeId, x, z, now, tuning.radiusFor(level)).isPresent();
	}

	/**
	 * Whether the point is inside an active danger spot of the monster's type at its level.
	 * Used by the other mechanics when they choose a destination candidate.
	 */
	public static boolean isBlockedFor(LivingEntity mob, int level, double x, double z, long now) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		PlaceMemoryTuning tuning = PlaceMemoryTuning.from(ConfigManager.config());
		if (!tuning.activeAt(level)) {
			return false;
		}
		String typeId = EntityType.getKey(mob.getType()).toString();
		if (tuning.isSkipped(typeId)) {
			return false;
		}
		ServerState state = BINDING.state(server);
		if (state.memory.size() == 0) {
			return false;
		}
		return state.memory.activeSpotNear(dimensionKey(mob.level()), typeId, x, z, now, tuning.radiusFor(level))
				.isPresent();
	}

	/**
	 * Marks in {@code dangerous} the seven {@link HidePoint} candidate points around a threat
	 * that lie inside an active danger spot of the mob's type. Used by flee, retreat, herd
	 * alarm and numbers so their shared destination choice skips those candidates when place
	 * memory is on.
	 */
	public static void markBlockedAngles(LivingEntity mob, int level, double threatX, double threatZ, double distance,
			long now, boolean[] dangerous) {
		if (mob == null || dangerous == null) {
			return;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return;
		}
		PlaceMemoryTuning tuning = PlaceMemoryTuning.from(ConfigManager.config());
		if (!tuning.activeAt(level)) {
			return;
		}
		String typeId = EntityType.getKey(mob.getType()).toString();
		if (tuning.isSkipped(typeId)) {
			return;
		}
		ServerState state = BINDING.state(server);
		if (state.memory.size() == 0) {
			return;
		}
		String dimension = dimensionKey(mob.level());
		double radius = tuning.radiusFor(level);
		List<HidePoint.Point> candidates = HidePoint.candidates(mob.getX(), mob.getZ(), threatX, threatZ, distance);
		for (int i = 0; i < candidates.size() && i < dangerous.length; i++) {
			HidePoint.Point point = candidates.get(i);
			if (state.memory.activeSpotNear(dimension, typeId, point.x(), point.z(), now, radius).isPresent()) {
				dangerous[i] = true;
			}
		}
	}

	private static void afterDeath(LivingEntity entity, DamageSource source) {
		if (!(entity instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) {
			return;
		}
		MinecraftServer server = level.getServer();
		if (server == null) {
			return;
		}
		ServerState state = BINDING.state(server);
		state.active.remove(mob.getUUID());

		SmartMobsConfig config = ConfigManager.config();
		PlaceMemoryTuning tuning = PlaceMemoryTuning.from(config);
		if (!tuning.enabled()) {
			return;
		}
		String typeId = EntityType.getKey(mob.getType()).toString();
		if (tuning.isSkipped(typeId)) {
			return;
		}
		int levelValue = MobDifficulty.level(mob);
		if (!tuning.activeAt(levelValue)) {
			return;
		}
		long now = server.overworld().getGameTime();
		state.memory.recordDeath(dimensionKey(level), typeId, mob.getX(), mob.getY(), mob.getZ(), now, levelValue,
				tuning);
	}

	/**
	 * A new hit clears the monster's own detour at once so it reacts as usual. It never stops
	 * the navigation of a behaviour that started on the same hit (such as a retreat, search,
	 * backoff, sun shelter or formation).
	 */
	private static void afterDamage(LivingEntity entity, DamageSource source, float damageTaken, float baseDamage,
			boolean blocked) {
		if (!(entity instanceof Mob mob)) {
			return;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return;
		}
		ServerState state = BINDING.state(server);
		UUID id = mob.getUUID();
		Active active = state.active.remove(id);
		if (active == null) {
			return;
		}
		state.lastEnd.put(id, PlaceMemoryEnd.NEW_HIT);
		if (mob.isAlive() && !mob.isRemoved() && !otherBehaviourOwnsNavigation(mob)) {
			mob.getNavigation().stop();
		}
	}

	private static boolean otherBehaviourOwnsNavigation(Mob mob) {
		return RetreatManager.isRetreating(mob) || SearchManager.isSearching(mob) || PatrolManager.isPatrolling(mob)
				|| NumbersManager.isBackingOff(mob) || ThreatManager.isHesitating(mob) || ThreatManager.isBackingOff(mob)
				|| SunShelterManager.isSheltering(mob) || BattleLinesManager.isInFormation(mob);
	}

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		PlaceMemoryTuning tuning = PlaceMemoryTuning.from(ConfigManager.config());
		state.nextCheckTime = now + tuning.checkTicks();
		if (!tuning.enabled()) {
			stopAll(state);
			return;
		}

		state.memory.purge(now);
		SafePathingTuning safeTuning = SafePathingTuning.from(ConfigManager.config());
		Set<UUID> evaluated = new HashSet<>();
		updateActive(server, state, tuning, safeTuning, now, evaluated);
		queryPlayers(server, state, tuning, safeTuning, now, evaluated);
	}

	/** Re-checks every monster that is detouring: end conditions and the waypoint on the same interval. */
	private static void updateActive(MinecraftServer server, ServerState state, PlaceMemoryTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Mob mob = active.mob;

			boolean inLevel = mob.level().getServer() == server && mob.level() instanceof ServerLevel;
			boolean alive = mob.isAlive() && !mob.isRemoved();
			boolean hasValidTarget = false;
			boolean inMeleeRange = false;
			boolean attacking = false;
			boolean vanillaEscape = false;
			boolean retreating = false;
			boolean searching = false;
			boolean patrolling = false;
			boolean backingOff = false;
			boolean hesitating = false;
			boolean sheltering = false;
			boolean spotActive = false;
			boolean pastSpot = false;
			boolean linePassesThrough = false;

			if (alive && inLevel) {
				LivingEntity target = mob.getTarget();
				hasValidTarget = validTarget(mob, target);
				if (hasValidTarget) {
					inMeleeRange = mob.isWithinMeleeAttackRange(target);
					linePassesThrough = PlaceMemoryRules.linePassesThroughSpot(mob.getX(), mob.getZ(), target.getX(),
							target.getZ(), active.spotX, active.spotZ, active.radius);
					pastSpot = PlaceMemoryRules.pastSpot(mob.getX(), mob.getZ(), target.getX(), target.getZ(),
							active.spotX, active.spotZ);
				}
				attacking = mob.isAggressive() || mob.isUsingItem() || hasVanillaAttackGoal(mob);
				vanillaEscape = hasVanillaEscapeGoal(mob);
				retreating = RetreatManager.isRetreating(mob);
				searching = SearchManager.isSearching(mob);
				patrolling = PatrolManager.isPatrolling(mob);
				backingOff = NumbersManager.isBackingOff(mob) || ThreatManager.isBackingOff(mob);
				hesitating = ThreatManager.isHesitating(mob);
				sheltering = SunShelterManager.isSheltering(mob);
				spotActive = state.memory.activeSpot(active.spotId, now).isPresent();
			}

			PlaceMemoryEnd end = PlaceMemoryRules.endReason(tuning, active.endTime, now, alive, inLevel,
					hasValidTarget, inMeleeRange, attacking, vanillaEscape, retreating, searching, patrolling, backingOff,
					hesitating, sheltering, spotActive, pastSpot, linePassesThrough);
			if (end != null) {
				state.active.remove(id);
				state.lastEnd.put(id, end);
				evaluated.add(id);
				if (alive && inLevel && PlaceMemoryRules.stopsNavigation(end)) {
					mob.getNavigation().stop();
				}
				continue;
			}

			evaluated.add(id);
			LivingEntity target = mob.getTarget();
			ServerLevel level = (ServerLevel) mob.level();
			List<HidePoint.Point> candidates = PlaceMemoryRules.detourCandidates(mob.getX(), mob.getZ(), target.getX(),
					target.getZ(), active.spotX, active.spotZ, active.radius);
			boolean[] dangerous = dangerousFor(level, mob, candidates, safeTuning);
			HidePoint.Point waypoint = PlaceMemoryRules.chooseDetour(candidates, safeTuning.enabled(), dangerous);
			active.targetX = waypoint.x();
			active.targetZ = waypoint.z();
			mob.getNavigation().moveTo(waypoint.x(), mob.getY(), waypoint.z(), tuning.speed());
		}
	}

	/** Finds monsters near each player, one bounded query per player, capped per player. */
	private static void queryPlayers(MinecraftServer server, ServerState state, PlaceMemoryTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		int radius = tuning.checkRadius();
		double radiusSquared = (double) radius * radius;
		int cap = tuning.maxAffectedMonsters();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			String dimension = dimensionKey(level);
			Set<String> typesNear = state.memory.activeTypesNear(dimension, player.getX(), player.getZ(), now, radius);
			if (typesNear.isEmpty()) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<Monster> monsters = new ArrayList<>(level.getEntitiesOfClass(Monster.class, box,
					monster -> monster.isAlive() && !monster.isRemoved()
							&& monster.distanceToSqr(player) <= radiusSquared
							&& typesNear.contains(EntityType.getKey(monster.getType()).toString())));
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
				evaluate(level, monster, state, tuning, safeTuning, now);
			}
		}
	}

	/** Decides whether one monster starts a detour now and moves it to its tangent waypoint. */
	private static void evaluate(ServerLevel level, Monster monster, ServerState state, PlaceMemoryTuning tuning,
			SafePathingTuning safeTuning, long now) {
		UUID id = monster.getUUID();
		if (state.active.containsKey(id) || BreachManager.isBreaching(monster)) {
			return;
		}
		String typeId = EntityType.getKey(monster.getType()).toString();
		if (tuning.isSkipped(typeId)) {
			return;
		}
		LivingEntity target = monster.getTarget();
		boolean hasValidTarget = validTarget(monster, target);
		if (!hasValidTarget) {
			return;
		}
		boolean inMeleeRange = monster.isWithinMeleeAttackRange(target);
		boolean attacking = monster.isAggressive() || monster.isUsingItem() || hasVanillaAttackGoal(monster);
		boolean vanillaEscape = hasVanillaEscapeGoal(monster);
		boolean retreating = RetreatManager.isRetreating(monster);
		boolean searching = SearchManager.isSearching(monster);
		boolean patrolling = PatrolManager.isPatrolling(monster);
		boolean backingOff = NumbersManager.isBackingOff(monster) || ThreatManager.isBackingOff(monster);
		boolean hesitating = ThreatManager.isHesitating(monster);
		boolean sheltering = SunShelterManager.isSheltering(monster);

		int levelValue = MobDifficulty.level(monster);
		if (!tuning.activeAt(levelValue)) {
			return;
		}
		String dimension = dimensionKey(level);
		double radius = tuning.radiusFor(levelValue);
		Optional<PlaceMemory.Spot> spot = state.memory.activeSpotOnSegment(dimension, typeId, monster.getX(),
				monster.getZ(), target.getX(), target.getZ(), now, radius);
		if (spot.isEmpty()) {
			return;
		}
		PlaceMemory.Spot found = spot.get();
		boolean linePassesThrough = PlaceMemoryRules.linePassesThroughSpot(monster.getX(), monster.getZ(),
				target.getX(), target.getZ(), found.x(), found.z(), radius);
		boolean pastSpot = PlaceMemoryRules.pastSpot(monster.getX(), monster.getZ(), target.getX(), target.getZ(),
				found.x(), found.z());
		if (!PlaceMemoryRules.canStart(tuning, levelValue, typeId, false, hasValidTarget, inMeleeRange, attacking,
				vanillaEscape, retreating, searching, patrolling, backingOff, hesitating, sheltering,
				linePassesThrough && !pastSpot)) {
			return;
		}
		if (!DecisionRolls.roll(monster, DecisionRolls.PLACE_MEMORY_DETOUR,
				ConfigManager.config().get(ConfigOptions.PLACE_MEMORY_DETOUR_CHANCE), now)) {
			return;
		}

		List<HidePoint.Point> candidates = PlaceMemoryRules.detourCandidates(monster.getX(), monster.getZ(),
				target.getX(), target.getZ(), found.x(), found.z(), radius);
		boolean[] dangerous = dangerousFor(level, monster, candidates, safeTuning);
		HidePoint.Point waypoint = PlaceMemoryRules.chooseDetour(candidates, safeTuning.enabled(), dangerous);
		long endTime = now + tuning.detourTicks();
		state.active.put(id, new Active(monster, levelValue, endTime, found.id(), found.x(), found.z(), radius,
				waypoint.x(), waypoint.z()));
		state.lastEnd.remove(id);
		monster.getNavigation().moveTo(waypoint.x(), monster.getY(), waypoint.z(), tuning.speed());
	}

	private static boolean[] dangerousFor(ServerLevel level, Mob mob, List<HidePoint.Point> candidates,
			SafePathingTuning safeTuning) {
		boolean[] dangerous = new boolean[candidates.size()];
		if (!safeTuning.enabled()) {
			return dangerous;
		}
		for (int i = 0; i < candidates.size(); i++) {
			dangerous[i] = SafePathCheck.isDangerous(level, candidates.get(i), mob.getY(), safeTuning.maxDrop());
		}
		return dangerous;
	}

	private static boolean validTarget(Mob mob, LivingEntity target) {
		return target != null && target.isAlive() && !target.isRemoved() && target.level() == mob.level();
	}

	/** Whether a vanilla panic or avoid goal is moving the mob; such a mob is left alone. */
	private static boolean hasVanillaEscapeGoal(Mob mob) {
		for (WrappedGoal wrapped : mob.getGoalSelector().getAvailableGoals()) {
			if (!wrapped.isRunning()) {
				continue;
			}
			Goal goal = wrapped.getGoal();
			if (goal instanceof PanicGoal || goal instanceof AvoidEntityGoal) {
				return true;
			}
		}
		return false;
	}

	/** Whether a vanilla melee or ranged attack goal is running; its navigation is left alone. */
	private static boolean hasVanillaAttackGoal(Mob mob) {
		for (WrappedGoal wrapped : mob.getGoalSelector().getAvailableGoals()) {
			if (!wrapped.isRunning()) {
				continue;
			}
			Goal goal = wrapped.getGoal();
			if (goal instanceof MeleeAttackGoal || goal instanceof RangedAttackGoal) {
				return true;
			}
		}
		return false;
	}

	private static void stopAll(ServerState state) {
		for (Active active : state.active.values()) {
			Mob mob = active.mob;
			if (!mob.isRemoved() && mob.isAlive()) {
				mob.getNavigation().stop();
			}
		}
		state.active.clear();
	}

	private static String dimensionKey(Level level) {
		return level.dimension().identifier().toString();
	}

	/** A detour that is currently running. */
	private static final class Active {
		private final Mob mob;
		private final int level;
		private final long endTime;
		private final long spotId;
		private final double spotX;
		private final double spotZ;
		private final double radius;
		private double targetX;
		private double targetZ;

		private Active(Mob mob, int level, long endTime, long spotId, double spotX, double spotZ, double radius,
				double targetX, double targetZ) {
			this.mob = mob;
			this.level = level;
			this.endTime = endTime;
			this.spotId = spotId;
			this.spotX = spotX;
			this.spotZ = spotZ;
			this.radius = radius;
			this.targetX = targetX;
			this.targetZ = targetZ;
		}
	}

	private static final class ServerState {
		private final PlaceMemory memory = new PlaceMemory();
		private final Map<UUID, Active> active = new HashMap<>();
		private final Map<UUID, PlaceMemoryEnd> lastEnd = new HashMap<>();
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
