package io.github.zbvirus.smartmobs.search;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.debug.ModDebug;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.memory.MobMemory;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.revenge.RevengeManager;
import io.github.zbvirus.smartmobs.reinforcements.LeaderManager;
import io.github.zbvirus.smartmobs.state.BehaviourStates;
import io.github.zbvirus.smartmobs.state.DecisionRolls;
import io.github.zbvirus.smartmobs.threat.ThreatManager;

/**
 * Runs the "searching the last-seen position" mechanic on the server without adding goals
 * to mobs.
 *
 * <p>The last-seen position is kept up to date on the existing bounded passes: the damage
 * event records it for a visible attacker (or through walls when line of sight is not
 * required), and the giving-up chase tracker calls {@link #onTargetSeen(Mob, Entity, long)}
 * for each monster with a target near a player. The monsters seen with a target are kept
 * in a per-server watch set. On every {@code general.tickIntervalTicks}, the watch set is
 * checked for a monster that lost its target, and the active searches are checked for
 * arrival, early sight of the lost target, a new target, a retreat, death, leaving the
 * level or the duration running out.
 *
 * <p>Cost: no entity query and no per-tick work. The watch set is bounded by the chase
 * tracker's capped per-player queries, and the active set only holds the mobs that are
 * actually searching. Each interval pass does one map lookup per watched monster, one
 * entity lookup and sight check per searching monster for the lost target, and at most one
 * look-control call per arrived searching monster. A search start evaluates at most sixteen
 * candidate standing points, each with a bounded block ray, once.
 *
 * <p>The clean end state {@link SearchEnd#FINISHED_NOT_FOUND} is recorded in
 * {@link #lastEnd(LivingEntity)} and the last {@link SearchState} in
 * {@link #searchState(LivingEntity)}, so a later patrol feature can start from it.
 */
public final class SearchManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();
	private static final List<SearchEndListener> END_LISTENERS = new ArrayList<>();

	private SearchManager() {
	}

	/** Registers the tick, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(SearchManager::onServerTick);
			ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
				MinecraftServer server = level.getServer();
				if (server != null) {
					BINDING.remove(server, entity.getUUID());
				}
			});
			ServerLifecycleEvents.SERVER_STOPPED.register(BINDING::drop);
		}
	}

	/**
	 * Registers a listener that is told when a search ends. The patrol in package
	 * {@code patrol} registers through this hook on startup.
	 */
	public static void addEndListener(SearchEndListener listener) {
		if (listener != null) {
			END_LISTENERS.add(listener);
		}
	}

	/**
	 * Records the last-seen position of a monster that still has a target, on the chase
	 * tracker's interval pass, and keeps the monster in the watch set so losing its target
	 * can start a search. No entity query is made here.
	 */
	public static void onTargetSeen(Mob mob, Entity target, long now) {
		if (mob == null || target == null || mob.isRemoved() || !mob.isAlive()) {
			return;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return;
		}

		SearchTuning tuning = SearchTuning.from(ConfigManager.config());
		String typeId = EntityType.getKey(mob.getType()).toString();
		if (!tuning.enabled() || tuning.isSkipped(typeId)) {
			return;
		}

		MobMemory memory = MemoryStore.memory(mob);
		boolean seen = SearchRules.visible(tuning, mob.hasLineOfSight(target));
		if (seen) {
			memory.rememberLastSeen(target.blockPosition(), target.getUUID(), now);
		}

		ServerState state = BINDING.state(server);
		UUID id = mob.getUUID();
		Watch watch = state.watching.get(id);
		if (watch == null || watch.mob != mob) {
			state.watching.put(id, new Watch(mob, target.getUUID()));
		} else {
			watch.targetId = target.getUUID();
		}
	}

	/** Whether the monster is in the middle of a search. Cheap: one map lookup, no config read. */
	public static boolean isSearching(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(mob.getUUID());
	}

	/** The monster's active search state, or null when it is not searching. */
	public static SearchState searchState(LivingEntity mob) {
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

	/**
	 * Why the monster's most recent search ended, or null if it has not searched since the
	 * record was created. Used by the game tests and left as the hook for a later patrol.
	 */
	public static SearchEnd lastEnd(LivingEntity mob) {
		if (mob == null) {
			return null;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return null;
		}
		return BINDING.state(server).lastEnd.get(mob.getUUID());
	}

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		int interval = ConfigManager.config().get(ConfigOptions.TICK_INTERVAL_TICKS);
		state.nextCheckTime = now + interval;
		SearchTuning tuning = SearchTuning.from(ConfigManager.config());
		if (!tuning.enabled()) {
			endAll(state, SearchEnd.DISABLED, now);
			state.watching.clear();
			return;
		}

		updateActive(server, state, tuning, now);
		processWatching(server, state, tuning, now);
	}

	private static void updateActive(MinecraftServer server, ServerState state, SearchTuning tuning, long now) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Mob mob = active.mob;

			boolean inLevel = mob.level().getServer() == server && mob.level() instanceof ServerLevel;
			boolean alive = mob.isAlive() && !mob.isRemoved();
			boolean hasTarget = active.mob.getTarget() != null;
			boolean retreating = RetreatManager.isRetreating(mob);
			String typeId = EntityType.getKey(mob.getType()).toString();
			boolean activeLevel = tuning.activeAt(active.state.level()) && !tuning.isSkipped(typeId);

			boolean targetValid = false;
			boolean targetVisible = false;
			if (alive && inLevel && active.state.lostTargetId() != null) {
				Entity entity = ((ServerLevel) mob.level()).getEntity(active.state.lostTargetId());
				if (entity instanceof LivingEntity target && RevengeManager.attackerValid(mob, target)) {
					targetValid = true;
					targetVisible = SearchRules.visible(tuning, mob.hasLineOfSight(target));
				}
			}

			SearchEnd end = SearchRules.endReason(tuning, active.state, now, alive, inLevel, hasTarget, retreating,
					targetValid, targetVisible);
			if (end == null && !activeLevel) {
				end = SearchEnd.DISABLED;
			}
			if (end != null) {
				finish(state, id, active, end, now);
				continue;
			}

			if (!active.arrived) {
				if (SearchRules.arrived(mob.getX(), mob.getY(), mob.getZ(), active.state.moveTarget())) {
					active.arrived = true;
					mob.getNavigation().stop();
				} else {
					if (mob.getNavigation().isDone()) {
						moveTarget(mob, active.state.moveTarget(), tuning.speed());
					}
					continue;
				}
			}

			// Arrived: hold position and turn the head through the repeating look-around cycle.
			mob.getNavigation().stop();
			SearchPoint look = SearchRules.lookTarget(active.state.lastSeen(), active.lookStep);
			active.lookStep++;
			mob.getLookControl().setLookAt(look.x() + 0.5, look.y(), look.z() + 0.5);
		}
	}

	private static void processWatching(MinecraftServer server, ServerState state, SearchTuning tuning, long now) {
		for (Map.Entry<UUID, Watch> entry : new ArrayList<>(state.watching.entrySet())) {
			UUID id = entry.getKey();
			Watch watch = entry.getValue();
			Mob mob = watch.mob;

			if (mob.isRemoved() || !mob.isAlive() || mob.level().getServer() != server
					|| !(mob.level() instanceof ServerLevel serverLevel)) {
				state.watching.remove(id);
				continue;
			}
			ServerLevel level = serverLevel;

			String typeId = EntityType.getKey(mob.getType()).toString();
			if (!tuning.enabled() || tuning.isSkipped(typeId)) {
				state.watching.remove(id);
				continue;
			}

			if (mob.getTarget() != null || NumbersManager.isWaiting(mob)) {
				continue;
			}

			// Strength-in-numbers and threat-assessment backoffs block the start of a search
			// for their whole duration. Keep watching so a search can still start afterwards
			// only when the last-seen position is still fresh; nothing is remembered across
			// the backoff.
			boolean numbersBackoff = NumbersManager.isBackingOff(mob);
			boolean threatCautious = ThreatManager.isHesitating(mob) || ThreatManager.isBackingOff(mob);
			if (numbersBackoff || threatCautious) {
				continue;
			}

			if (state.active.containsKey(id)) {
				state.watching.remove(id);
				continue;
			}

			boolean retreating = RetreatManager.isRetreating(mob);
			boolean leader = LeaderManager.isLeader(mob);
			if (leader || BehaviourStates.busy(mob, now) || ChaseManager.isGivingUp(mob, now)) {
				continue;
			}

			MobMemory memory = MemoryStore.memory(mob);
			BlockPos lastSeen = memory.lastSeenPosition(now, tuning.memoryTicks());
			boolean fresh = lastSeen != null;
			if (!fresh) {
				state.watching.remove(id);
				continue;
			}
			int levelValue = MobDifficulty.level(mob);
			if (!SearchRules.canStart(tuning, levelValue, typeId, false, fresh, retreating, numbersBackoff,
					threatCautious)) {
				continue;
			}
			if (!DecisionRolls.roll(mob, DecisionRolls.SEARCH_START,
					ConfigManager.config().get(ConfigOptions.SEARCH_START_CHANCE), now)) {
				continue;
			}

			state.watching.remove(id);
			UUID lostTargetId = memory.lastSeenTarget() != null ? memory.lastSeenTarget() : watch.targetId;
			startSearch(state, tuning, level, levelValue, mob, lastSeen, lostTargetId, now);
		}
	}

	private static void startSearch(ServerState state, SearchTuning tuning, ServerLevel level, int levelValue,
			Mob mob, BlockPos lastSeen, UUID lostTargetId, long now) {
		SearchPoint lastSeenPoint = new SearchPoint(lastSeen.getX(), lastSeen.getY(), lastSeen.getZ());
		int radius = tuning.radiusFor(levelValue);
		SearchPoint moveTarget = SearchRules.chooseMoveTarget(lastSeenPoint, radius, tuning.attackPosition(),
				candidate -> {
					BlockPos pos = new BlockPos(candidate.x(), candidate.y(), candidate.z());
					return SearchSight.clearPath(level, pos, lastSeenPoint, mob)
							&& SearchSight.hasLineOfSight(level, pos, lastSeenPoint, mob);
				});

		SearchState searchState = SearchRules.startState(lastSeenPoint, moveTarget, lostTargetId, levelValue, now,
				tuning);
		state.active.put(mob.getUUID(), new Active(mob, searchState));
		moveTarget(mob, moveTarget, tuning.speed());
	}

	private static void moveTarget(Mob mob, SearchPoint target, double speed) {
		mob.getNavigation().moveTo(target.x() + 0.5, target.y(), target.z() + 0.5, speed);
	}

	private static void finish(ServerState state, UUID id, Active active, SearchEnd end, long now) {
		state.active.remove(id);
		state.lastEnd.put(id, end);
		Mob mob = active.mob;
		if (SearchRules.stopsNavigation(end) && mob.isAlive() && !mob.isRemoved()) {
			mob.getNavigation().stop();
		}
		if (end == SearchEnd.FINISHED_NOT_FOUND) {
			ModDebug.decision(mob, "search", "search ended: not found", now);
		}
		for (SearchEndListener listener : END_LISTENERS) {
			listener.onSearchEnded(mob, active.state, end, now);
		}
	}

	private static void endAll(ServerState state, SearchEnd end, long now) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			finish(state, entry.getKey(), entry.getValue(), end, now);
		}
	}

	private static final class Watch {
		private final Mob mob;
		private UUID targetId;

		private Watch(Mob mob, UUID targetId) {
			this.mob = mob;
			this.targetId = targetId;
		}
	}

	private static final class Active {
		private final Mob mob;
		private final SearchState state;
		private boolean arrived;
		private int lookStep;

		private Active(Mob mob, SearchState state) {
			this.mob = mob;
			this.state = state;
		}
	}

	private static final class ServerState {
		private final Map<UUID, Watch> watching = new HashMap<>();
		private final Map<UUID, Active> active = new HashMap<>();
		private final Map<UUID, SearchEnd> lastEnd = new HashMap<>();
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
				state.watching.remove(id);
				state.active.remove(id);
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
