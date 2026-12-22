package io.github.zbvirus.smartmobs.patrol;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;
import io.github.zbvirus.smartmobs.debug.ModDebug;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.memory.MobMemory;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.revenge.RevengeManager;
import io.github.zbvirus.smartmobs.search.SearchEnd;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.search.SearchPoint;
import io.github.zbvirus.smartmobs.search.SearchRules;
import io.github.zbvirus.smartmobs.search.SearchState;
import io.github.zbvirus.smartmobs.search.SearchTuning;
import io.github.zbvirus.smartmobs.state.DecisionRolls;

/**
 * Runs the "patrolling the last-seen area" mechanic on the server without adding goals to
 * mobs.
 *
 * <p>A search that ended cleanly without finding its target ({@link SearchEnd#FINISHED_NOT_FOUND})
 * notifies this manager through {@link SearchManager}'s end listener. At the first patrol
 * level or higher, with the mechanic on, the type not skipped and no target, retreat,
 * backoff, giving-up cooldown or patrol cooldown in the way, the mob starts patrolling with
 * the search's level, last-seen position and lost target. On every
 * {@code general.tickIntervalTicks} the active patrol is checked for its end conditions and
 * advanced through its waypoints: walk to each waypoint through the mob's own navigation,
 * pause and turn the look control around on arrival, and skip a waypoint whose navigation
 * finished early or made no progress. A full run of unreachable waypoints ends the patrol.
 *
 * <p>Cost: no entity query and no per-tick work. Active patrols are only the mobs actually
 * patrolling. Each interval does one map lookup per patrolling mob, one entity lookup and
 * sight check for its lost target, and at most one navigation, look or pause call per
 * patrolling mob. A patrol start does no query and no raycast: it builds at most four
 * waypoints from the search state and issues one navigation move.
 */
public final class PatrolManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private PatrolManager() {
	}

	/** Registers the search-end listener, tick, entity unload and server stop hooks. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			SearchManager.addEndListener(PatrolManager::onSearchEnded);
			ServerTickEvents.END_SERVER_TICK.register(PatrolManager::onServerTick);
			ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
				MinecraftServer server = level.getServer();
				if (server != null) {
					BINDING.remove(server, entity.getUUID());
				}
			});
			ServerLifecycleEvents.SERVER_STOPPED.register(BINDING::drop);
		}
	}

	/** Whether the monster is in the middle of a patrol. Cheap: one map lookup, no config read. */
	public static boolean isPatrolling(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(mob.getUUID());
	}

	/** The monster's active patrol state, or null when it is not patrolling. */
	public static PatrolState patrolState(LivingEntity mob) {
		if (mob == null) {
			return null;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return null;
		}
		Active active = BINDING.state(server).active.get(mob.getUUID());
		return active == null ? null : active.state;
	}

	/** Why the monster's most recent patrol ended, or null if it has not patrolled since the record was created. */
	public static PatrolEnd lastEnd(LivingEntity mob) {
		if (mob == null) {
			return null;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return null;
		}
		return BINDING.state(server).lastEnd.get(mob.getUUID());
	}

	/** The game time at which the monster's patrol cooldown ends, or 0 if it has none. */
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

	private static void onSearchEnded(Mob mob, SearchState search, SearchEnd end, long now) {
		if (mob == null || search == null || end != SearchEnd.FINISHED_NOT_FOUND) {
			return;
		}
		if (mob.isRemoved() || !mob.isAlive() || !(mob.level() instanceof ServerLevel)) {
			return;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return;
		}

		SmartMobsConfig config = ConfigManager.config();
		PatrolTuning tuning = PatrolTuning.from(config);
		String typeId = EntityType.getKey(mob.getType()).toString();
		ServerState state = BINDING.state(server);
		UUID id = mob.getUUID();
		if (state.active.containsKey(id) || BreachManager.isBreaching(mob)) {
			return;
		}

		boolean hasTarget = mob.getTarget() != null;
		boolean retreating = RetreatManager.isRetreating(mob);
		boolean backingOff = NumbersManager.isBackingOff(mob);
		boolean givingUp = ChaseManager.isGivingUp(mob, now);
		long cooldownUntil = state.cooldownUntil.getOrDefault(id, 0L);
		if (!PatrolRules.canStart(tuning, end, search.level(), typeId, hasTarget, retreating, backingOff, givingUp, now,
				cooldownUntil)) {
			return;
		}
		if (!DecisionRolls.roll(mob, DecisionRolls.PATROL_START,
				config.get(ConfigOptions.PATROL_START_CHANCE), now)) {
			return;
		}

		MobMemory memory = MemoryStore.memory(mob);
		PatrolState patrol = PatrolRules.startState(search, memory.lastSeenTime(), now, mob.getX(), mob.getZ(), tuning);
		Active active = new Active(mob, patrol);
		state.active.put(id, active);
		moveToWaypoint(mob, patrol.currentWaypoint(), tuning.speed());
		ModDebug.decision(mob, "patrol", "patrol start", now);
	}

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		SmartMobsConfig config = ConfigManager.config();
		int interval = config.get(ConfigOptions.TICK_INTERVAL_TICKS);
		state.nextCheckTime = now + interval;
		state.cooldownUntil.entrySet().removeIf(entry -> !state.active.containsKey(entry.getKey())
				&& entry.getValue() <= now);
		if (state.active.isEmpty()) {
			return;
		}

		PatrolTuning tuning = PatrolTuning.from(config);
		SearchTuning searchTuning = SearchTuning.from(config);
		updateActive(server, state, tuning, searchTuning, now);
	}

	private static void updateActive(MinecraftServer server, ServerState state, PatrolTuning tuning,
			SearchTuning searchTuning, long now) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Mob mob = active.mob;

			boolean alive = mob.isAlive() && !mob.isRemoved();
			boolean inLevel = mob.level().getServer() == server && mob.level() instanceof ServerLevel;
			boolean hasTarget = alive && mob.getTarget() != null;
			boolean retreating = alive && RetreatManager.isRetreating(mob);
			boolean backingOff = alive && NumbersManager.isBackingOff(mob);
			String typeId = EntityType.getKey(mob.getType()).toString();
			boolean skipped = tuning.isSkipped(typeId);

			boolean targetValid = false;
			boolean targetVisible = false;
			if (alive && inLevel && tuning.enabled() && !skipped && active.state.lostTargetId() != null) {
				ServerLevel level = (ServerLevel) mob.level();
				Entity entity = level.getEntity(active.state.lostTargetId());
				if (entity instanceof LivingEntity target && RevengeManager.attackerValid(mob, target)) {
					targetValid = true;
					targetVisible = SearchRules.visible(searchTuning, mob.hasLineOfSight(target));
				}
			}

			PatrolEnd end = PatrolRules.endReason(tuning, active.state, now, alive, inLevel, hasTarget, retreating,
					backingOff, skipped, targetValid, targetVisible);
			if (end != null) {
				finish(state, id, active, end, now, tuning);
				continue;
			}

			PatrolRules.Step step = PatrolRules.progress(tuning, active.state, now, mob.getX(), mob.getY(), mob.getZ(),
					mob.getNavigation().isDone());
			active.state = step.state();
			if (step.end() != null) {
				finish(state, id, active, step.end(), now, tuning);
				continue;
			}

			if (step.action() == PatrolAction.PAUSE_AND_LOOK) {
				mob.getNavigation().stop();
				SearchPoint look = SearchRules.lookTarget(active.state.lastSeen(), active.lookStep++);
				mob.getLookControl().setLookAt(look.x() + 0.5, look.y(), look.z() + 0.5);
			} else if (step.forceMove() || mob.getNavigation().isDone()) {
				moveToWaypoint(mob, active.state.currentWaypoint(), tuning.speed());
			}
		}
	}

	private static void moveToWaypoint(Mob mob, SearchPoint waypoint, double speed) {
		mob.getNavigation().moveTo(waypoint.x() + 0.5, waypoint.y(), waypoint.z() + 0.5, speed);
	}

	private static void finish(ServerState state, UUID id, Active active, PatrolEnd end, long now,
			PatrolTuning tuning) {
		state.active.remove(id);
		state.lastEnd.put(id, end);
		state.cooldownUntil.put(id, PatrolRules.cooldownEnd(now, tuning));
		Mob mob = active.mob;
		if (PatrolRules.stopsNavigation(end) && mob.isAlive() && !mob.isRemoved()) {
			mob.getNavigation().stop();
		}
	}

	private static final class Active {
		private final Mob mob;
		private PatrolState state;
		private int lookStep;

		private Active(Mob mob, PatrolState state) {
			this.mob = mob;
			this.state = state;
		}
	}

	private static final class ServerState {
		private final Map<UUID, Active> active = new HashMap<>();
		private final Map<UUID, Long> cooldownUntil = new HashMap<>();
		private final Map<UUID, PatrolEnd> lastEnd = new HashMap<>();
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
