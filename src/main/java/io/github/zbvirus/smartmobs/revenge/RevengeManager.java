package io.github.zbvirus.smartmobs.revenge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;

import io.github.zbvirus.smartmobs.ambush.AmbushManager;
import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;
import io.github.zbvirus.smartmobs.cover.CoverManager;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.memory.MobMemory;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;
import io.github.zbvirus.smartmobs.patrol.PatrolManager;
import io.github.zbvirus.smartmobs.place.PlaceMemoryManager;
import io.github.zbvirus.smartmobs.reinforcements.LeaderManager;
import io.github.zbvirus.smartmobs.reinforcements.ReinforcementsManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.threat.ThreatManager;

/**
 * Runs the revenge mechanic on the server: records the attacker in each damaged mob's
 * memory, sets a monster's target at once when it qualifies, and re-acquires the attacker
 * on an interval for the monsters that hold a grudge.
 *
 * <p>The interval pass does not scan the loaded mobs. A per-server set holds the monsters
 * that have a grudge, and only those are checked every {@code general.tickIntervalTicks}.
 * A mob leaves the set when its grudge expires, when it is hit without a qualifying grudge,
 * when it leaves the level, or when the server stops.
 */
public final class RevengeManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private RevengeManager() {
	}

	/** Registers the damage, tick, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerLivingEntityEvents.AFTER_DAMAGE.register(RevengeManager::onAfterDamage);
			ServerTickEvents.END_SERVER_TICK.register(RevengeManager::onServerTick);
			ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
				MinecraftServer server = level.getServer();
				if (server != null) {
					BINDING.remove(server, entity.getUUID());
				}
			});
			ServerLifecycleEvents.SERVER_STOPPED.register(BINDING::drop);
		}
	}

	private static void onAfterDamage(LivingEntity victim, DamageSource source, float damageTaken, float baseDamage,
			boolean blocked) {
		if (!(victim instanceof Mob mob) || victim.isRemoved() || !victim.isAlive()) {
			return;
		}

		Entity attackerEntity = source.getEntity();
		if (!(attackerEntity instanceof LivingEntity)) {
			attackerEntity = source.getDirectEntity();
		}

		if (!(attackerEntity instanceof LivingEntity attacker) || attacker == mob || attacker.isRemoved() || !attacker.isAlive()) {
			return;
		}

		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return;
		}

		SmartMobsConfig config = ConfigManager.config();
		long now = victim.level().getGameTime();
		MobMemory memory = MemoryStore.memory(victim);
		boolean visible = victim.hasLineOfSight(attacker);
		boolean remembersThroughWalls = !config.get(ConfigOptions.SEARCH_REQUIRES_LINE_OF_SIGHT);

		// A new hit from a living attacker clears a giving-up cooldown and restarts the chase.
		ChaseManager.clearGiveUpOnHit(mob);

		// Every living mob remembers its attacker, animals included, for flee, reinforcements and revenge.
		memory.rememberAttacker(attacker.getUUID(), now);
		if (visible || remembersThroughWalls) {
			BlockPos seen = attacker.blockPosition();
			memory.rememberLastSeen(seen, attacker.getUUID(), now);
		} else {
			memory.forgetLastSeen();
		}

		ServerState state = BINDING.state(server);
		UUID id = mob.getUUID();
		int grudgeLevel = 0;
		long ageStep = 0;
		RevengeTuning tuning = RevengeTuning.from(config, 0);
		if (mob instanceof Monster) {
			String typeId = EntityType.getKey(mob.getType()).toString();
			int mobLevel = MobDifficulty.level(mob);
			ageStep = MobDifficulty.ageStep(mob.level());
			tuning = RevengeTuning.from(config, ageStep);
			grudgeLevel = RevengeRules.grudgeLevelForHit(mobLevel, typeId, tuning);
		}

		memory.setGrudgeLevel(grudgeLevel);
		memory.setGrudgeAgeStep(ageStep);
		boolean leader = LeaderManager.isLeader(mob);
		if (leader) {
			// A leader commands from a distance and never fights like an ordinary zombie.
			mob.setTarget(null);
		}
		if (grudgeLevel <= 0) {
			state.grudges.remove(id);
		} else {
			state.grudges.put(id, mob);
			boolean attackerValid = attackerValid(mob, attacker);
			boolean hasTarget = mob.getTarget() != null;
			// A retreat keeps the target cleared, but a new hit during recovery restarts the normal
			// reaction at once, including setting the attacker as a target when no new retreat starts.
			boolean heldByRetreat = RetreatManager.isRetreating(mob) && !RetreatManager.isRecovering(mob);
			if (!leader && !heldByRetreat && !ChaseManager.isGivingUp(mob, now)
					&& RevengeRules.targetsOnHit(grudgeLevel, hasTarget, attackerValid, visible, tuning)) {
				mob.setTarget(attacker);
			}
		}

		// The same hit drives reinforcements; the event is registered only once.
		ReinforcementsManager.onHit(mob, attacker, now);
		ChaseManager.onHit(mob, now);
	}

	/**
	 * Registers a monster that reinforcements alerted for its grudge, so revenge can
	 * re-acquire the remembered attacker when it next sees it. The level is the alert level
	 * taken from the mob that was hit.
	 */
	public static void registerAlertedGrudge(Mob mob, int level, long ageStep) {
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return;
		}

		RevengeTuning tuning = RevengeTuning.from(ConfigManager.config(), ageStep);
		String typeId = EntityType.getKey(mob.getType()).toString();
		int grudgeLevel = RevengeRules.grudgeLevelForHit(level, typeId, tuning);
		MobMemory memory = MemoryStore.memory(mob);
		memory.setGrudgeLevel(grudgeLevel);
		memory.setGrudgeAgeStep(ageStep);

		ServerState state = BINDING.state(server);
		UUID id = mob.getUUID();
		if (grudgeLevel <= 0) {
			state.grudges.remove(id);
			return;
		}

		state.grudges.put(id, mob);
	}

	/** Whether the vanilla can-attack check and the explicit player-mode check allow this attacker. */
	public static boolean attackerValid(Mob mob, LivingEntity attacker) {
		boolean creativeOrSpectator = attacker.isSpectator()
				|| attacker instanceof Player player && (player.isCreative() || player.isSpectator());
		return RevengeRules.attackerValid(attacker.isAlive(), attacker.isRemoved(), attacker.level() == mob.level(),
				creativeOrSpectator, mob.canAttack(attacker), attacker != mob);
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
		RevengeTuning tuning = RevengeTuning.from(config, 0);

		if (!tuning.enabled()) {
			clearAll(server, state);
			return;
		}

		if (state.grudges.isEmpty()) {
			return;
		}

		MemoryStore store = MemoryStore.of(server);
		for (Map.Entry<UUID, Mob> entry : new ArrayList<>(state.grudges.entrySet())) {
			UUID id = entry.getKey();
			Mob mob = entry.getValue();
			MobMemory memory = store.get(id);

			if (mob.isRemoved() || !mob.isAlive() || mob.level().getServer() != server || memory == null) {
				state.grudges.remove(id);
				continue;
			}

			int grudgeLevel = memory.grudgeLevel();
			String typeId = EntityType.getKey(mob.getType()).toString();
			if (!(mob instanceof Monster) || grudgeLevel <= 0 || !tuning.activeAt(grudgeLevel) || tuning.isSkipped(typeId)) {
				expel(state, id, memory);
				continue;
			}

			RevengeTuning grudgeTuning = RevengeTuning.from(config, memory.grudgeAgeStep());
			UUID attackerId = memory.attacker(now, grudgeTuning.memoryTicksFor(grudgeLevel));
			if (attackerId == null) {
				expel(state, id, memory);
				continue;
			}

			// A mob that already has a target, is retreating or recovering, is patrolling, is backing off, is
			// detouring around a remembered danger spot, is hesitating, is moving under cover or is still in the
			// cooldown of a chase it gave up is left alone; revenge only re-acquires when there is no target.
			// isRetreating covers the recovery state too.
			if (mob.getTarget() != null || LeaderManager.isLeader(mob) || RetreatManager.isRetreating(mob)
					|| PatrolManager.isPatrolling(mob) || ChaseManager.isGivingUp(mob, now)
					|| NumbersManager.isBackingOff(mob) || PlaceMemoryManager.isDetouring(mob)
					|| ThreatManager.isHesitating(mob) || ThreatManager.isBackingOff(mob)
					|| AmbushManager.isStalking(mob) || CoverManager.isCoverSteering(mob)
					|| NumbersManager.isWaiting(mob)) {
				continue;
			}

			if (!(mob.level() instanceof ServerLevel level)) {
				continue;
			}

			Entity entity = level.getEntityInAnyDimension(attackerId);
			if (!(entity instanceof LivingEntity attacker)) {
				continue;
			}

			boolean attackerValid = attackerValid(mob, attacker);
			boolean visible = attackerValid && mob.hasLineOfSight(attacker);
			double distanceSquared = mob.distanceToSqr(attacker);
			if (RevengeRules.canReacquire(grudgeLevel, memory.attackerTime(), now, false, attackerValid, visible, distanceSquared,
					grudgeTuning)) {
				mob.setTarget(attacker);
			}
		}
	}

	private static void expel(ServerState state, UUID id, MobMemory memory) {
		state.grudges.remove(id);
		memory.setGrudgeLevel(0);
		memory.setGrudgeAgeStep(0);
	}

	private static void clearAll(MinecraftServer server, ServerState state) {
		if (state.grudges.isEmpty()) {
			return;
		}

		MemoryStore store = MemoryStore.of(server);
		for (UUID id : new ArrayList<>(state.grudges.keySet())) {
			MobMemory memory = store.get(id);
			if (memory != null) {
				memory.setGrudgeLevel(0);
				memory.setGrudgeAgeStep(0);
			}
		}
		state.grudges.clear();
	}

	private static final class ServerState {
		private final Map<UUID, Mob> grudges = new HashMap<>();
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
				state.grudges.remove(id);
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
