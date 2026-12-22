package io.github.zbvirus.smartmobs.chase;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.AABB;

import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;
import io.github.zbvirus.smartmobs.debug.ModDebug;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.state.DecisionRolls;

/**
 * Runs the giving-up mechanic on the server.
 *
 * <p>Work happens on an interval from the players: every {@code giveUpCheckTicks}, each
 * player has the monsters with a target inside {@code giveUpTrackingRadius} queried (one
 * bounded box), and at most the {@code maxTrackedMobs} nearest per player are evaluated.
 * A per-server map keeps the chase state of each tracked mob by UUID. A new hit to the mob
 * and a target change restart the chase; a chase that reaches its time or distance limit
 * for the level it started at is ended by clearing the target and stopping navigation, and
 * the mob is then kept out of revenge's re-acquisition until the cooldown ends. Nothing runs
 * per tick and no scan of loaded mobs is made.
 */
public final class ChaseManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private ChaseManager() {
	}

	/** Registers the tick, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(ChaseManager::onServerTick);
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
	 * Clears a monster's giving-up cooldown for a new hit from a living attacker, before
	 * revenge decides whether to target the attacker on that hit.
	 */
	public static void clearGiveUpOnHit(LivingEntity mob) {
		if (!(mob instanceof Monster)) {
			return;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return;
		}
		Tracked tracked = BINDING.state(server).tracked.get(mob.getUUID());
		if (tracked != null && tracked.state.giveUpUntil() > 0) {
			tracked.state = tracked.state.withGiveUpUntil(0);
		}
	}

	/**
	 * Restarts the chase of a monster after a hit: the timer, the start position and the
	 * level are taken again from now and the current target, and the cooldown is cleared.
	 * A hit with no target drops the record instead.
	 */
	public static void onHit(Mob mob, long now) {
		if (!(mob instanceof Monster)) {
			return;
		}
		if (BreachManager.isBreaching(mob)) {
			return;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return;
		}
		ServerState state = BINDING.state(server);
		UUID id = mob.getUUID();
		String typeId = EntityType.getKey(mob.getType()).toString();
		ChaseTuning tuning = ChaseTuning.from(ConfigManager.config());
		if (!ChaseRules.trackable(typeId, tuning)) {
			state.tracked.remove(id);
			return;
		}
		Entity target = mob.getTarget();
		if (target == null) {
			state.tracked.remove(id);
			return;
		}

		Tracked tracked = state.tracked.get(id);
		if (tracked == null || tracked.mob != mob) {
			tracked = new Tracked(mob);
			state.tracked.put(id, tracked);
		}
		tracked.state = ChaseRules.startChase(target.getUUID(), mob.getX(), mob.getY(), mob.getZ(),
				MobDifficulty.level(mob), now);
	}

	/**
	 * Whether the monster is still inside the cooldown of a chase it gave up, so revenge
	 * must not re-acquire its attacker yet. Cheap: one map lookup and no config read.
	 */
	public static boolean isGivingUp(LivingEntity mob, long now) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		Tracked tracked = BINDING.state(server).tracked.get(mob.getUUID());
		return tracked != null && ChaseRules.inCooldown(tracked.state.giveUpUntil(), now);
	}

	/**
	 * The game time at which the monster's current chase started, or 0 when it has no
	 * recorded chase. Used by the game tests to wait for the tracker to see a chase.
	 */
	public static long chaseStartTime(LivingEntity mob) {
		if (mob == null) {
			return 0;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return 0;
		}
		Tracked tracked = BINDING.state(server).tracked.get(mob.getUUID());
		return tracked == null ? 0 : tracked.state.startTime();
	}

	/**
	 * The game time at which the monster's giving-up cooldown ends, or 0 when it has none.
	 * Used by the game tests to check the cooldown boundary.
	 */
	public static long giveUpUntil(LivingEntity mob) {
		if (mob == null) {
			return 0;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return 0;
		}
		Tracked tracked = BINDING.state(server).tracked.get(mob.getUUID());
		return tracked == null ? 0 : tracked.state.giveUpUntil();
	}

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		SmartMobsConfig config = ConfigManager.config();
		ChaseTuning tuning = ChaseTuning.from(config);
		state.nextCheckTime = now + tuning.checkTicks();
		if (!tuning.enabled()) {
			state.tracked.clear();
			return;
		}

		Set<UUID> seen = new HashSet<>();
		updateExisting(state, tuning, now, seen);
		queryPlayers(server, state, tuning, now, seen);
	}

	/** Re-evaluates every tracked record: target loss, target change, limits and cooldown expiry. */
	private static void updateExisting(ServerState state, ChaseTuning tuning, long now, Set<UUID> seen) {
		for (Map.Entry<UUID, Tracked> entry : new ArrayList<>(state.tracked.entrySet())) {
			UUID id = entry.getKey();
			Tracked tracked = entry.getValue();
			Mob mob = tracked.mob;

			if (mob.isRemoved() || !mob.isAlive() || mob.level().getServer() == null || !(mob.level() instanceof ServerLevel)) {
				state.tracked.remove(id);
				continue;
			}

			String typeId = EntityType.getKey(mob.getType()).toString();
			if (!ChaseRules.trackable(typeId, tuning)) {
				state.tracked.remove(id);
				continue;
			}
			if (BreachManager.isBreaching(mob)) {
				continue;
			}

			Entity target = NumbersManager.isWaiting(mob) ? null : mob.getTarget();
			if (target == null) {
				if (ChaseRules.shouldDrop(false, tracked.state.giveUpUntil(), now)) {
					state.tracked.remove(id);
				} else {
					seen.add(id);
				}
				continue;
			}

			observe(state, mob, tracked, target, tuning, now);
			if (state.tracked.containsKey(id)) {
				seen.add(id);
			}
		}
	}

	/** Finds monsters with a target near each player, one bounded query per player, capped per player. */
	private static void queryPlayers(MinecraftServer server, ServerState state, ChaseTuning tuning, long now,
			Set<UUID> seen) {
		int radius = tuning.trackingRadius();
		int cap = tuning.maxTrackedMobs();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<Monster> monsters = new ArrayList<>(level.getEntitiesOfClass(Monster.class, box,
					monster -> monster.isAlive() && !monster.isRemoved() && monster.getTarget() != null
							&& !NumbersManager.isWaiting(monster) && !BreachManager.isBreaching(monster)));
			monsters.sort(Comparator.comparingDouble(monster -> monster.distanceToSqr(player)));

			int considered = 0;
			for (Monster monster : monsters) {
				if (considered >= cap) {
					break;
				}
				UUID id = monster.getUUID();
				if (seen.contains(id)) {
					continue;
				}
				considered++;
				seen.add(id);

				String typeId = EntityType.getKey(monster.getType()).toString();
				if (!ChaseRules.trackable(typeId, tuning)) {
					continue;
				}
				Entity target = monster.getTarget();
				if (target == null) {
					continue;
				}
				Tracked tracked = state.tracked.get(id);
				if (tracked == null || tracked.mob != monster) {
					tracked = new Tracked(monster);
					state.tracked.put(id, tracked);
				}
				observe(state, monster, tracked, target, tuning, now);
			}
		}
	}

	/** Starts, restarts, continues or ends one tracked chase. */
	private static void observe(ServerState state, Mob mob, Tracked tracked, Entity target, ChaseTuning tuning, long now) {
		// The same bounded pass keeps the last-seen position of the target up to date.
		SearchManager.onTargetSeen(mob, target, now);
		UUID id = mob.getUUID();
		UUID targetId = target.getUUID();
		if (ChaseRules.startsNewChase(tracked.state, targetId, false)) {
			tracked.state = ChaseRules.startChase(targetId, mob.getX(), mob.getY(), mob.getZ(), MobDifficulty.level(mob),
					now);
		}

		if (ChaseRules.givesUp(tracked.state, target.getX(), target.getY(), target.getZ(), now, tuning)) {
			if (DecisionRolls.roll(mob, DecisionRolls.GIVE_UP_LIMIT,
					ConfigManager.config().get(ConfigOptions.GIVE_UP_CHANCE), now)) {
				long giveUpUntil = ChaseRules.cooldownEnd(now, tuning);
				mob.setTarget(null);
				mob.getNavigation().stop();
				tracked.state = tracked.state.givenUp(giveUpUntil);
				long cooldown = Math.max(0, giveUpUntil - now);
				ModDebug.decision(mob, "giveUp", "give up: target cleared (cooldown " + cooldown + "t)", now);
				if (ChaseRules.shouldDrop(false, giveUpUntil, now)) {
					state.tracked.remove(id);
				}
			} else {
				// A failed roll leaves the chase running and restarts its timers from now.
				tracked.state = ChaseRules.startChase(targetId, mob.getX(), mob.getY(), mob.getZ(),
						tracked.state.level(), now);
			}
		}
	}

	/** One tracked monster and its chase state. */
	private static final class Tracked {
		private final Mob mob;
		private ChaseState state;

		private Tracked(Mob mob) {
			this.mob = mob;
		}
	}

	private static final class ServerState {
		private final Map<UUID, Tracked> tracked = new HashMap<>();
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
				state.tracked.remove(id);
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
