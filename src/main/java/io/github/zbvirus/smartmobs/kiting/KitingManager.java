package io.github.zbvirus.smartmobs.kiting;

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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedCrossbowAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.phys.AABB;

import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.flee.SafePathCheck;
import io.github.zbvirus.smartmobs.flee.SafePathingTuning;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;
import io.github.zbvirus.smartmobs.place.PlaceMemoryManager;
import io.github.zbvirus.smartmobs.patrol.PatrolManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.state.DecisionRolls;
import io.github.zbvirus.smartmobs.sun.SunShelterManager;

/**
 * Runs the "keeping distance" mechanic on the server without adding goals to mobs.
 *
 * <p>Work happens on an interval from the players: every {@code kitingCheckTicks}, each
 * player has the ranged monsters with a target within {@code rangedMaxDistanceHigh} queried
 * in one bounded box, at most the {@code maxAffectedArchers} nearest per player are
 * evaluated, and active kiting moves are re-checked from a small per-server active set on
 * the same pass. A ranged monster whose target is closer than {@code rangedMinDistance}
 * moves through its own navigation at {@code rangedKiteSpeed} toward the point
 * {@code rangedMaxDistance} from the target on the ray from the target through the monster,
 * or the next safe candidate among the seven angles used by fleeing when that point is
 * dangerous; when every candidate is dangerous it does not move. The move ends when the
 * target is at least the maximum distance away, when the target is lost, when another
 * behaviour takes over, when the monster dies or leaves the level, or when the mechanic is
 * off. It never sets or clears a target and changes no attribute. While a vanilla ranged
 * attack goal is drawing or charging a shot, navigation is not called. Nothing runs per
 * tick and no scan of loaded mobs is made.
 */
public final class KitingManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private KitingManager() {
	}

	/** Registers the tick, death, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(KitingManager::onServerTick);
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

	/** Whether the monster is kiting right now. Cheap: one map lookup, no entity query and no config read. */
	public static boolean isKiting(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(mob.getUUID());
	}

	/** The destination of the monster's current kiting move, or null when it is not kiting. */
	public static KitingRules.Destination kitingTarget(LivingEntity mob) {
		if (mob == null) {
			return null;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return null;
		}
		Active active = BINDING.state(server).active.get(mob.getUUID());
		return active == null ? null : new KitingRules.Destination(active.targetX, active.targetZ);
	}

	/** The pressure level the monster's current kiting move started with, or 0 when it is not kiting. */
	public static int kitingLevel(LivingEntity mob) {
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

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		KitingTuning tuning = KitingTuning.from(ConfigManager.config());
		state.nextCheckTime = now + tuning.checkTicks();
		if (!tuning.enabled()) {
			stopAll(state);
			return;
		}
		SafePathingTuning safeTuning = SafePathingTuning.from(ConfigManager.config());

		Set<UUID> evaluated = new HashSet<>();
		updateActive(server, state, tuning, safeTuning, now, evaluated);
		queryPlayers(server, state, tuning, safeTuning, now, evaluated);
	}

	/** Re-checks every active kiting move and re-issues its destination on the same interval. */
	private static void updateActive(MinecraftServer server, ServerState state, KitingTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Mob mob = active.mob;

			boolean inLevel = mob.level().getServer() == server && mob.level() instanceof ServerLevel;
			boolean alive = mob.isAlive() && !mob.isRemoved();
			LivingEntity target = alive && inLevel ? mob.getTarget() : null;
			boolean hasTarget = target != null && target.isAlive() && !target.isRemoved()
					&& target.level() == mob.level();
			boolean retreating = alive && RetreatManager.isRetreating(mob);
			boolean backingOff = alive && NumbersManager.isBackingOff(mob);
			boolean searching = alive && SearchManager.isSearching(mob);
			boolean patrolling = alive && PatrolManager.isPatrolling(mob);
			boolean sheltering = alive && SunShelterManager.isSheltering(mob);
			boolean givingUp = alive && ChaseManager.isGivingUp(mob, now);
			double distance = hasTarget ? horizontalDistance(mob, target) : Double.POSITIVE_INFINITY;

			KitingEnd end = KitingRules.endReason(tuning, active.level, alive, inLevel, hasTarget, retreating,
					backingOff, searching, patrolling, sheltering, givingUp, distance);
			if (end != null) {
				state.active.remove(id);
				evaluated.add(id);
				if (KitingRules.stopsNavigation(end) && alive && inLevel) {
					mob.getNavigation().stop();
				}
				continue;
			}

			evaluated.add(id);
			if (isRangedAttackInProgress(mob)) {
				continue;
			}
			ServerLevel level = (ServerLevel) mob.level();
			int maxDistance = tuning.maxDistanceFor(active.level);
			boolean[] dangerous = SafePathCheck.dangerousAngles(level, mob, target.getX(), target.getZ(), maxDistance,
					safeTuning);
			PlaceMemoryManager.markBlockedAngles(mob, active.level, target.getX(), target.getZ(), maxDistance, now,
					dangerous);
			KitingRules.Destination destination = KitingRules.destination(mob.getX(), mob.getZ(), target.getX(),
					target.getZ(), maxDistance, safeTuning.enabled() || PlaceMemoryManager.isEnabled(), dangerous);
			if (destination == null) {
				state.active.remove(id);
				if (alive && inLevel) {
					mob.getNavigation().stop();
				}
				continue;
			}
			active.targetX = destination.x();
			active.targetZ = destination.z();
			mob.getNavigation().moveTo(destination.x(), mob.getY(), destination.z(), 0, tuning.speed());
		}
	}

	/** Finds ranged monsters with a target near each player, one bounded query per player, capped per player. */
	private static void queryPlayers(MinecraftServer server, ServerState state, KitingTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		int radius = tuning.maxDistanceHigh();
		int cap = tuning.maxAffectedArchers();
		double radiusSquared = (double) radius * radius;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<Mob> monsters = new ArrayList<>(level.getEntitiesOfClass(Mob.class, box,
					monster -> monster.isAlive() && !monster.isRemoved() && monster instanceof RangedAttackMob
							&& monster.getTarget() != null && monster.distanceToSqr(player) <= radiusSquared));
			monsters.sort(Comparator.comparingDouble(monster -> monster.distanceToSqr(player)));

			int considered = 0;
			for (Mob monster : monsters) {
				if (considered >= cap) {
					break;
				}
				considered++;
				UUID id = monster.getUUID();
				if (evaluated.contains(id)) {
					continue;
				}
				evaluated.add(id);
				evaluate(monster, state, tuning, safeTuning, now);
			}
		}
	}

	/** Decides whether one ranged monster starts kiting now and sends it away from its target. */
	private static void evaluate(Mob monster, ServerState state, KitingTuning tuning, SafePathingTuning safeTuning,
			long now) {
		if (!(monster.level() instanceof ServerLevel level)) {
			return;
		}
		UUID id = monster.getUUID();
		if (state.active.containsKey(id) || BreachManager.isBreaching(monster)) {
			return;
		}
		LivingEntity target = monster.getTarget();
		if (target == null || !target.isAlive() || target.isRemoved() || target.level() != monster.level()) {
			return;
		}

		boolean retreating = RetreatManager.isRetreating(monster);
		boolean backingOff = NumbersManager.isBackingOff(monster);
		boolean searching = SearchManager.isSearching(monster);
		boolean patrolling = PatrolManager.isPatrolling(monster);
		boolean sheltering = SunShelterManager.isSheltering(monster);
		boolean givingUp = ChaseManager.isGivingUp(monster, now);
		boolean attackInProgress = isRangedAttackInProgress(monster);
		double distance = horizontalDistance(monster, target);

		int levelValue = MobDifficulty.level(monster);
		if (!KitingRules.canStart(tuning, levelValue, distance, false, retreating, backingOff, searching, patrolling,
				sheltering, givingUp, attackInProgress)) {
			return;
		}
		if (!DecisionRolls.roll(monster, DecisionRolls.KITING_START,
				ConfigManager.config().get(ConfigOptions.KITING_START_CHANCE), now)) {
			return;
		}

		int maxDistance = tuning.maxDistanceFor(levelValue);
		boolean[] dangerous = SafePathCheck.dangerousAngles(level, monster, target.getX(), target.getZ(), maxDistance,
				safeTuning);
		PlaceMemoryManager.markBlockedAngles(monster, levelValue, target.getX(), target.getZ(), maxDistance, now,
				dangerous);
		KitingRules.Destination destination = KitingRules.destination(monster.getX(), monster.getZ(), target.getX(),
				target.getZ(), maxDistance, safeTuning.enabled() || PlaceMemoryManager.isEnabled(), dangerous);
		if (destination == null) {
			return;
		}
		state.active.put(id, new Active(monster, levelValue, destination.x(), destination.z()));
		monster.getNavigation().moveTo(destination.x(), monster.getY(), destination.z(), 0, tuning.speed());
	}

	/** Whether a running vanilla ranged attack goal is drawing or charging a shot right now. */
	private static boolean isRangedAttackInProgress(Mob mob) {
		if (!mob.isUsingItem()) {
			return false;
		}
		for (WrappedGoal wrapped : mob.getGoalSelector().getAvailableGoals()) {
			if (!wrapped.isRunning()) {
				continue;
			}
			Goal goal = wrapped.getGoal();
			if (goal instanceof RangedAttackGoal || goal instanceof RangedBowAttackGoal<?>
					|| goal instanceof RangedCrossbowAttackGoal<?>) {
				return true;
			}
		}
		return false;
	}

	private static double horizontalDistance(LivingEntity a, LivingEntity b) {
		double dx = a.getX() - b.getX();
		double dz = a.getZ() - b.getZ();
		return Math.sqrt(dx * dx + dz * dz);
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

	/** One kiting move that is currently running. */
	private static final class Active {
		private final Mob mob;
		private final int level;
		private double targetX;
		private double targetZ;

		private Active(Mob mob, int level, double targetX, double targetZ) {
			this.mob = mob;
			this.level = level;
			this.targetX = targetX;
			this.targetZ = targetZ;
		}
	}

	private static final class ServerState {
		private final Map<UUID, Active> active = new HashMap<>();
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
