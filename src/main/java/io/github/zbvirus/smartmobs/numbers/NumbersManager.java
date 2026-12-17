package io.github.zbvirus.smartmobs.numbers;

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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.flee.SafePathCheck;
import io.github.zbvirus.smartmobs.flee.SafePathingTuning;
import io.github.zbvirus.smartmobs.place.PlaceMemoryManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.search.SearchManager;

/**
 * Runs the "strength in numbers" mechanic on the server without adding goals to mobs.
 *
 * <p>Work happens on an interval from the players: every {@code numbersCheckTicks}, each
 * player has the monsters within {@code numbersRadius} queried in one bounded box, and at
 * most the {@code maxAffectedMobs} nearest per player are evaluated. Active backoffs are
 * re-checked from a small per-server active set on the same pass. Each evaluated monster
 * compares the visible players within the radius with the visible allies within it, using
 * line of sight from its eyes to the other entity's eyes. A monster that is outnumbered
 * clears its target, stops its current navigation and moves through its own navigation away
 * from the nearest counted player for {@code numbersBackoffTicks}. Nothing runs per tick
 * and no scan of loaded mobs is made.
 */
public final class NumbersManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private NumbersManager() {
	}

	/** Registers the tick, death, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(NumbersManager::onServerTick);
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

	/**
	 * Whether the monster is backing off right now. Cheap: one map lookup, no entity query
	 * and no config read. Revenge's re-acquire pass calls this before re-targeting.
	 */
	public static boolean isBackingOff(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(mob.getUUID());
	}

	/** The pressure level the monster's current backoff started with, or 0 when it is not backing off. */
	public static int backoffLevel(LivingEntity mob) {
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

	/** The game time at which the monster's current backoff ends, or 0 when it is not backing off. */
	public static long backoffEndTime(LivingEntity mob) {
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

	/** The game time at which the monster's backoff cooldown ends, or 0 when it has none. */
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

		NumbersTuning tuning = NumbersTuning.from(ConfigManager.config());
		state.nextCheckTime = now + tuning.checkTicks();
		if (!tuning.enabled()) {
			stopAll(state);
			return;
		}
		SafePathingTuning safeTuning = SafePathingTuning.from(ConfigManager.config());

		state.cooldownUntil.entrySet().removeIf(entry -> !state.active.containsKey(entry.getKey()) && entry.getValue() <= now);
		Set<UUID> evaluated = new HashSet<>();
		updateActive(server, state, tuning, safeTuning, now, evaluated);
		queryPlayers(server, state, tuning, safeTuning, now, evaluated);
	}

	/** Re-checks every monster that is backing off: end conditions and the destination on the same interval. */
	private static void updateActive(MinecraftServer server, ServerState state, NumbersTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Mob mob = active.mob;

			boolean inLevel = mob.level().getServer() == server && mob.level() instanceof ServerLevel;
			boolean alive = mob.isAlive() && !mob.isRemoved();
			boolean retreating = alive && RetreatManager.isRetreating(mob);
			boolean searching = alive && SearchManager.isSearching(mob);
			boolean givingUp = alive && ChaseManager.isGivingUp(mob, now);
			boolean vanillaEscape = alive && hasVanillaEscapeGoal(mob);
			boolean hasTarget = alive && mob.getTarget() != null;
			Counts counts = alive && inLevel ? countAround((ServerLevel) mob.level(), mob, active.level, tuning)
					: Counts.empty();
			boolean outnumbered = alive && inLevel && counts.hasPlayer()
					&& NumbersRules.isOutnumbered(counts.visiblePlayers, counts.visibleAllies, active.level, tuning);

			NumbersEnd end = NumbersRules.endReason(tuning, active.endTime, now, alive, inLevel, retreating, searching,
					givingUp, vanillaEscape, hasTarget, outnumbered);
			if (end != null) {
				state.active.remove(id);
				evaluated.add(id);
				if (NumbersRules.startsCooldown(end)) {
					state.cooldownUntil.put(id, NumbersRules.cooldownEnd(now, tuning));
				}
				if (alive && inLevel && NumbersRules.stopsNavigation(end)) {
					mob.getNavigation().stop();
				}
				continue;
			}

			evaluated.add(id);
			mob.setTarget(null);
			if (counts.hasPlayer()) {
				ServerLevel level = (ServerLevel) mob.level();
				boolean[] dangerous = SafePathCheck.dangerousAngles(level, mob, counts.nearestX, counts.nearestZ,
						tuning.backoffDistance(), safeTuning);
				PlaceMemoryManager.markBlockedAngles(mob, active.level, counts.nearestX, counts.nearestZ,
						tuning.backoffDistance(), now, dangerous);
				NumbersRules.Destination destination = NumbersRules.destination(mob.getX(), mob.getZ(), counts.nearestX,
						counts.nearestZ, tuning.backoffDistance(),
						safeTuning.enabled() || PlaceMemoryManager.isEnabled(), dangerous);
				active.targetX = destination.x();
				active.targetZ = destination.z();
				mob.getNavigation().moveTo(destination.x(), mob.getY(), destination.z(), tuning.backoffSpeed());
			}
		}
	}

	/** Finds monsters near each player, one bounded query per player, capped per player. */
	private static void queryPlayers(MinecraftServer server, ServerState state, NumbersTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		int radius = tuning.radius();
		int cap = tuning.maxAffectedMobs();
		double radiusSquared = (double) radius * radius;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<Monster> monsters = new ArrayList<>(level.getEntitiesOfClass(Monster.class, box,
					monster -> monster.isAlive() && !monster.isRemoved()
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

	/** Decides whether one monster starts a backoff now and moves it away from the nearest counted player. */
	private static void evaluate(Mob monster, ServerState state, NumbersTuning tuning, SafePathingTuning safeTuning,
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
		boolean retreating = RetreatManager.isRetreating(monster);
		boolean searching = SearchManager.isSearching(monster);
		boolean givingUp = ChaseManager.isGivingUp(monster, now);
		boolean vanillaEscape = hasVanillaEscapeGoal(monster);
		long nextAllowed = state.cooldownUntil.getOrDefault(id, 0L);
		if (retreating || searching || givingUp || vanillaEscape || now < nextAllowed) {
			return;
		}

		int levelValue = MobDifficulty.level(monster);
		if (levelValue < tuning.baseLevel()) {
			return;
		}

		Counts counts = countAround(level, monster, levelValue, tuning);
		if (!NumbersRules.canStart(tuning, levelValue, typeId, false, retreating, searching, givingUp, vanillaEscape, now,
				nextAllowed, counts.visiblePlayers, counts.visibleAllies)) {
			return;
		}
		if (!counts.hasPlayer()) {
			return;
		}

		boolean[] dangerous = SafePathCheck.dangerousAngles(level, monster, counts.nearestX, counts.nearestZ,
				tuning.backoffDistance(), safeTuning);
		PlaceMemoryManager.markBlockedAngles(monster, levelValue, counts.nearestX, counts.nearestZ,
				tuning.backoffDistance(), now, dangerous);
		NumbersRules.Destination destination = NumbersRules.destination(monster.getX(), monster.getZ(), counts.nearestX,
				counts.nearestZ, tuning.backoffDistance(),
				safeTuning.enabled() || PlaceMemoryManager.isEnabled(), dangerous);
		long endTime = now + tuning.backoffTicks();
		state.active.put(id, new Active(monster, levelValue, endTime, destination.x(), destination.z()));
		state.cooldownUntil.remove(id);
		monster.setTarget(null);
		monster.getNavigation().stop();
		monster.getNavigation().moveTo(destination.x(), monster.getY(), destination.z(), tuning.backoffSpeed());
	}

	/**
	 * Counts the visible players and visible allies within the radius of the monster, and
	 * keeps the nearest counted player's position for the backoff point. The ally count
	 * stops once it is high enough that the monster cannot be outnumbered, so the number of
	 * line-of-sight checks is bounded by the visible players.
	 */
	private static Counts countAround(ServerLevel level, Mob mob, int levelValue, NumbersTuning tuning) {
		double radiusSquared = (double) tuning.radius() * tuning.radius();
		AABB box = mob.getBoundingBox().inflate(tuning.radius());
		List<Player> players = new ArrayList<>(level.getEntitiesOfClass(Player.class, box,
				player -> countedPlayer(mob, player)));
		int visiblePlayers = 0;
		double nearestSquared = Double.POSITIVE_INFINITY;
		double nearestX = 0.0;
		double nearestZ = 0.0;
		for (Player player : players) {
			double distanceSquared = mob.distanceToSqr(player);
			if (distanceSquared > radiusSquared) {
				continue;
			}
			if (!mob.hasLineOfSight(player)) {
				continue;
			}
			visiblePlayers++;
			if (distanceSquared < nearestSquared) {
				nearestSquared = distanceSquared;
				nearestX = player.getX();
				nearestZ = player.getZ();
			}
		}
		if (visiblePlayers == 0) {
			return Counts.empty();
		}

		int needed = visiblePlayers - tuning.advantageFor(levelValue);
		if (needed <= 0) {
			return new Counts(visiblePlayers, 0, nearestX, nearestZ, true);
		}

		String typeId = EntityType.getKey(mob.getType()).toString();
		List<Monster> monsters = level.getEntitiesOfClass(Monster.class, box,
				other -> other != mob && other.isAlive() && !other.isRemoved());
		int allies = 0;
		for (Monster other : monsters) {
			if (allies >= needed) {
				break;
			}
			if (mob.distanceToSqr(other) > radiusSquared) {
				continue;
			}
			String otherTypeId = EntityType.getKey(other.getType()).toString();
			if (!NumbersRules.countsAsAlly(typeId, otherTypeId, levelValue, tuning)) {
				continue;
			}
			if (mob.hasLineOfSight(other)) {
				allies++;
			}
		}
		return new Counts(visiblePlayers, allies, nearestX, nearestZ, true);
	}

	/** Whether a player counts toward the nearby players: alive, present and not creative or spectator. */
	private static boolean countedPlayer(Mob mob, Player player) {
		if (!player.isAlive() || player.isRemoved() || player.level() != mob.level()) {
			return false;
		}
		return !player.isCreative() && !player.isSpectator();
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

	private record Counts(int visiblePlayers, int visibleAllies, double nearestX, double nearestZ, boolean hasPlayer) {
		static Counts empty() {
			return new Counts(0, 0, 0.0, 0.0, false);
		}
	}

	/** A backoff that is currently running. */
	private static final class Active {
		private final Mob mob;
		private final int level;
		private final long endTime;
		private double targetX;
		private double targetZ;

		private Active(Mob mob, int level, long endTime, double targetX, double targetZ) {
			this.mob = mob;
			this.level = level;
			this.endTime = endTime;
			this.targetX = targetX;
			this.targetZ = targetZ;
		}
	}

	private static final class ServerState {
		private final Map<UUID, Active> active = new HashMap<>();
		private final Map<UUID, Long> cooldownUntil = new HashMap<>();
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
