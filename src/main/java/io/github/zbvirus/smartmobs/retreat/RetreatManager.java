package io.github.zbvirus.smartmobs.retreat;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.Projectile;

import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;
import io.github.zbvirus.smartmobs.debug.ModDebug;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.flee.HidePoint;
import io.github.zbvirus.smartmobs.flee.HideSight;
import io.github.zbvirus.smartmobs.flee.SafePathCheck;
import io.github.zbvirus.smartmobs.flee.SafePathingTuning;
import io.github.zbvirus.smartmobs.place.PlaceMemoryManager;
import io.github.zbvirus.smartmobs.state.DecisionRolls;

/**
 * Runs the retreat mechanic and its recovery extension (MECHANICS.md 3.3 and 4.5) on the
 * server without adding goals to mobs. A retreat starts from the damage event: a monster
 * that takes damage from a living attacker while below the health fraction, at the base
 * pressure level or higher and past its cooldown is added to a per-server set of retreating
 * monsters. On every {@code general.tickIntervalTicks} that set is checked: the target is
 * cleared, the monster is moved away from the threat through its own navigation, and the
 * retreat ends on its duration, when the threat is too far away, when the monster dies or
 * leaves the level, or when the mechanic is off.
 *
 * <p>When a retreat ends by its duration, the monster is still below
 * {@code recoverHealthFraction} and the pressure level kept from the retreat start is at
 * the recover base level or higher, the monster enters recovery instead of returning at
 * once. The target stays cleared. If the threat can see the monster at that moment, it
 * moves once through its own navigation to the best safe hiding candidate around the
 * threat at {@code retreatDistance}; otherwise it holds position. The recovery runs for at
 * most {@code recoverMaxTicks} and ends early when the threat is farther than
 * {@code recoverSafeDistance} or gone, when a new hit from a living attacker lands (which
 * restarts the normal reaction), when the monster dies or leaves the level, or when the
 * mechanic is off. The retreat cooldown starts when the recovery ends. While recovering the
 * monster is treated as retreating by revenge's re-acquire pass and the other movement
 * mechanics, and a new hit still reacts at once.
 *
 * <p>Cost: no entity query is made. The damage event does one map lookup and at most one
 * pressure-level read per monster hit, and the periodic check touches only the monsters
 * that are actually retreating or recovering. Recovery costs one map lookup, at most one
 * line-of-sight check and a few destination block reads once at the start, then one map
 * lookup and one entity lookup per recovering monster per interval, with no per-tick work.
 */
public final class RetreatManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private RetreatManager() {
	}

	/** Registers the damage, death, tick, entity unload and server stop hooks. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerLivingEntityEvents.AFTER_DAMAGE.register(RetreatManager::afterDamage);
			ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
				MinecraftServer server = entity.level().getServer();
				if (server != null) {
					BINDING.remove(server, entity.getUUID());
				}
			});
			ServerTickEvents.END_SERVER_TICK.register(RetreatManager::onServerTick);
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
	 * Whether the monster is in the middle of a retreat or its recovery. Cheap: one map
	 * lookup, no entity query and no config read. Revenge, search, patrol and numbers call
	 * this before re-targeting or moving a monster.
	 */
	public static boolean isRetreating(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		ServerState state = BINDING.state(server);
		UUID id = mob.getUUID();
		return state.active.containsKey(id) || state.recovering.containsKey(id);
	}

	/** Whether the monster is recovering after a retreat. Cheap: one map lookup. */
	public static boolean isRecovering(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).recovering.containsKey(mob.getUUID());
	}

	/** The game time at which the active recovery ends, or 0 when the monster is not recovering. */
	public static long recoveryEndTime(LivingEntity mob) {
		if (mob == null) {
			return 0;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return 0;
		}
		Recovering recovering = BINDING.state(server).recovering.get(mob.getUUID());
		return recovering == null ? 0 : recovering.endTime();
	}

	/**
	 * The game time at which the monster's retreat cooldown ends, or 0 when it has no
	 * recorded cooldown. Reads the same record the retreat writes when a retreat ends, so a
	 * test does not have to guess at the interval tick timing.
	 */
	public static long nextRetreatStart(LivingEntity mob) {
		if (mob == null) {
			return 0;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return 0;
		}
		Record record = BINDING.state(server).records.get(mob.getUUID());
		return record == null ? 0 : record.nextRetreatStart;
	}

	private static void afterDamage(LivingEntity entity, DamageSource source, float baseDamage, float damage, boolean blocked) {
		if (!(entity instanceof Monster mob) || mob.isRemoved() || !mob.isAlive() || mob.getHealth() <= 0.0F) {
			return;
		}
		if (!(mob.level() instanceof ServerLevel level)) {
			return;
		}
		MinecraftServer server = level.getServer();
		if (server == null) {
			return;
		}

		long now = server.overworld().getGameTime();
		ServerState state = BINDING.state(server);
		UUID id = mob.getUUID();
		LivingEntity attacker = attackerOf(mob, source);
		Record record = state.records.computeIfAbsent(id, key -> new Record());
		record.lastHurtTime = now;
		record.lastAttacker = attacker == null ? null : attacker.getUUID();

		SmartMobsConfig config = ConfigManager.config();
		RetreatTuning tuning = RetreatTuning.from(config);
		RecoverTuning recoverTuning = RecoverTuning.from(config);
		String typeId = EntityType.getKey(mob.getType()).toString();
		if (state.active.containsKey(id) || BreachManager.isBreaching(mob)) {
			return;
		}

		Recovering recovering = state.recovering.get(id);
		boolean endedRecovery = false;
		if (recovering != null) {
			RecoverEnd hitEnd = RecoverRules.hitEnd(recoverTuning, attacker != null);
			if (hitEnd == RecoverEnd.NONE) {
				// Environmental damage does not disturb the recovery and does not start a retreat.
				return;
			}
			state.recovering.remove(id);
			endedRecovery = true;
			mob.getNavigation().stop();
			ModDebug.decision(mob, "recover", "recover end: hit", now);
		}

		int levelValue = MobDifficulty.level(mob);
		double healthFraction = mob.getHealth() / mob.getMaxHealth();
		boolean retreatStarts = RetreatRules.canStart(tuning, false, attacker != null, typeId, healthFraction, levelValue,
				now, record.nextRetreatStart)
				&& DecisionRolls.roll(mob, DecisionRolls.RETREAT_START,
						config.get(ConfigOptions.RETREAT_CHANCE), now);
		if (!retreatStarts) {
			if (endedRecovery) {
				// The recovery ended and no new retreat starts, so the retreat cooldown starts now.
				record.nextRetreatStart = RecoverRules.nextRetreatStart(
						new RecoverState(recovering.threatId(), recovering.level(), recovering.endTime()), now, tuning);
			}
			return;
		}

		boolean tryToHide = tuning.tryToHide();
		boolean[] hidden = tryToHide
				? HideSight.hiddenAngles(level, attacker.getEyePosition(), mob, attacker.getX(), attacker.getZ(),
						tuning.distance())
				: new boolean[HidePoint.CANDIDATE_COUNT];
		SafePathingTuning safeTuning = SafePathingTuning.from(config);
		boolean[] dangerous = SafePathCheck.dangerousAngles(level, mob, attacker.getX(), attacker.getZ(),
				tuning.distance(), safeTuning);
		PlaceMemoryManager.markBlockedAngles(mob, levelValue, attacker.getX(), attacker.getZ(), tuning.distance(), now,
				dangerous);
		boolean skipDangerous = safeTuning.enabled() || PlaceMemoryManager.isEnabled();
		RetreatRules.Destination destination = RetreatRules.destination(mob.getX(), mob.getZ(), attacker.getX(),
				attacker.getZ(), tuning.distance(), tryToHide, hidden, skipDangerous, dangerous);
		long endTime = now + tuning.durationTicks();
		Active active = new Active(mob, attacker.getUUID(), levelValue, endTime, destination.x(), destination.z());
		state.active.put(id, active);
		record.retreatEndTime = endTime;
		record.retreatLevel = levelValue;
		mob.setTarget(null);
		mob.getNavigation().moveTo(destination.x(), mob.getY(), destination.z(), tuning.speed());
		ModDebug.decision(mob, "retreat", "retreat start", now);
	}

	/** The living attacker of a hit: the direct attacker, or the shooter of a projectile. */
	private static LivingEntity attackerOf(Mob mob, DamageSource source) {
		if (source == null) {
			return null;
		}

		Entity causing = source.getEntity();
		if (causing instanceof LivingEntity living && isLivingAttacker(mob, living)) {
			return living;
		}
		Entity direct = source.getDirectEntity();
		if (direct instanceof Projectile projectile && projectile.getOwner() instanceof LivingEntity owner
				&& isLivingAttacker(mob, owner)) {
			return owner;
		}
		return null;
	}

	private static boolean isLivingAttacker(Mob mob, LivingEntity attacker) {
		return attacker != mob && attacker.isAlive() && !attacker.isRemoved() && attacker.level() == mob.level();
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
		if (state.active.isEmpty() && state.recovering.isEmpty()) {
			return;
		}

		RetreatTuning tuning = RetreatTuning.from(config);
		RecoverTuning recoverTuning = RecoverTuning.from(config);
		updateRetreats(server, state, config, tuning, recoverTuning, now);
		updateRecoveries(server, state, tuning, recoverTuning, now);
	}

	private static void updateRetreats(MinecraftServer server, ServerState state, SmartMobsConfig config,
			RetreatTuning tuning, RecoverTuning recoverTuning, long now) {
		if (state.active.isEmpty()) {
			return;
		}

		Iterator<Map.Entry<UUID, Active>> iterator = state.active.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<UUID, Active> entry = iterator.next();
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Mob mob = active.mob();

			Entity threat = null;
			if (!mob.isRemoved() && mob.isAlive() && mob.level() instanceof ServerLevel level) {
				threat = level.getEntity(active.threatId());
			}
			boolean threatAlive = threat instanceof LivingEntity living && living.isAlive() && !living.isRemoved();
			double threatDistance = threatAlive ? mob.distanceTo(threat) : Double.POSITIVE_INFINITY;
			boolean mobAlive = mob.isAlive() && !mob.isRemoved();

			RetreatEnd end = RetreatRules.endReason(tuning, active.endTime(), now, mobAlive, threatAlive, threatDistance);
			if (end != RetreatEnd.NONE) {
				iterator.remove();
				if (mobAlive) {
					mob.getNavigation().stop();
				}
				ModDebug.decision(mob, "retreat", "retreat end: "
						+ end.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '), now);
				Record record = state.records.get(id);
				if (record != null) {
					record.retreatEndTime = 0;
				}

				boolean startedRecovery = false;
				if (end == RetreatEnd.DURATION && mobAlive && threat instanceof LivingEntity livingThreat
						&& mob.level() instanceof ServerLevel level) {
					String typeId = EntityType.getKey(mob.getType()).toString();
					double healthFraction = mob.getHealth() / mob.getMaxHealth();
					if (RecoverRules.canStart(recoverTuning, tuning, end, typeId, healthFraction, active.level())
							&& DecisionRolls.roll(mob, DecisionRolls.RECOVER_START,
									config.get(ConfigOptions.RECOVER_START_CHANCE), now)) {
						startRecovery(state, config, tuning, recoverTuning, active, mob, livingThreat, level, now);
						startedRecovery = true;
					}
				}

				if (!startedRecovery && record != null && tuning.enabled() && mobAlive) {
					record.nextRetreatStart = RetreatRules.nextRetreatStart(
							new RetreatState(active.threatId(), active.level(), active.endTime()), now, tuning);
				}
				continue;
			}

			// Another behaviour may set a target while the retreat runs; clear it again. The
			// escape point chosen when the retreat started is kept, with no new raycasts.
			mob.setTarget(null);
			mob.getNavigation().moveTo(active.targetX(), mob.getY(), active.targetZ(), tuning.speed());
		}
	}

	private static void startRecovery(ServerState state, SmartMobsConfig config, RetreatTuning tuning,
			RecoverTuning recoverTuning, Active retreat, Mob mob, LivingEntity threat, ServerLevel level, long now) {
		Recovering recovering = new Recovering(mob, retreat.threatId(), retreat.level(), now + recoverTuning.maxTicks());
		state.recovering.put(mob.getUUID(), recovering);
		mob.setTarget(null);
		mob.getNavigation().stop();
		ModDebug.decision(mob, "recover", "recover start", now);
		if (!threat.hasLineOfSight(mob)) {
			return;
		}

		boolean[] hidden = HideSight.hiddenAngles(level, threat.getEyePosition(), mob, threat.getX(), threat.getZ(),
				tuning.distance());
		SafePathingTuning safeTuning = SafePathingTuning.from(config);
		boolean[] dangerous = SafePathCheck.dangerousAngles(level, mob, threat.getX(), threat.getZ(), tuning.distance(),
				safeTuning);
		PlaceMemoryManager.markBlockedAngles(mob, retreat.level(), threat.getX(), threat.getZ(), tuning.distance(), now,
				dangerous);
		RetreatRules.Destination destination = RetreatRules.destination(mob.getX(), mob.getZ(), threat.getX(),
				threat.getZ(), tuning.distance(), true, hidden,
				safeTuning.enabled() || PlaceMemoryManager.isEnabled(), dangerous);
		mob.getNavigation().moveTo(destination.x(), mob.getY(), destination.z(), recoverTuning.speed());
	}

	private static void updateRecoveries(MinecraftServer server, ServerState state, RetreatTuning tuning,
			RecoverTuning recoverTuning, long now) {
		if (state.recovering.isEmpty()) {
			return;
		}

		Iterator<Map.Entry<UUID, Recovering>> iterator = state.recovering.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<UUID, Recovering> entry = iterator.next();
			UUID id = entry.getKey();
			Recovering recovering = entry.getValue();
			Mob mob = recovering.mob();

			Entity threat = null;
			if (!mob.isRemoved() && mob.isAlive() && mob.level() instanceof ServerLevel level) {
				threat = level.getEntity(recovering.threatId());
			}
			boolean threatAlive = threat instanceof LivingEntity living && living.isAlive() && !living.isRemoved();
			double threatDistance = threatAlive ? mob.distanceTo(threat) : Double.POSITIVE_INFINITY;
			boolean mobAlive = mob.isAlive() && !mob.isRemoved();

			RecoverEnd end = RecoverRules.endReason(recoverTuning, tuning, recovering.endTime(), now, mobAlive,
					threatAlive, threatDistance);
			if (end != RecoverEnd.NONE) {
				iterator.remove();
				if (mobAlive) {
					mob.getNavigation().stop();
				}
				ModDebug.decision(mob, "recover", "recover end: "
						+ end.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '), now);
				Record record = state.records.get(id);
				if (record != null && mobAlive) {
					record.nextRetreatStart = RecoverRules.nextRetreatStart(
							new RecoverState(recovering.threatId(), recovering.level(), recovering.endTime()), now, tuning);
				}
				continue;
			}

			// Another behaviour may set a target while the recovery runs; clear it again. The
			// hiding move was issued once at the start, so no navigation call is made here.
			mob.setTarget(null);
		}
	}

	/** A retreat that is currently running. */
	private static final class Active {
		private final Mob mob;
		private final UUID threatId;
		private final int level;
		private final long endTime;
		private final double targetX;
		private final double targetZ;

		private Active(Mob mob, UUID threatId, int level, long endTime, double targetX, double targetZ) {
			this.mob = Objects.requireNonNull(mob, "mob");
			this.threatId = Objects.requireNonNull(threatId, "threatId");
			this.level = level;
			this.endTime = endTime;
			this.targetX = targetX;
			this.targetZ = targetZ;
		}

		Mob mob() {
			return mob;
		}

		UUID threatId() {
			return threatId;
		}

		int level() {
			return level;
		}

		long endTime() {
			return endTime;
		}

		double targetX() {
			return targetX;
		}

		double targetZ() {
			return targetZ;
		}
	}

	/** A recovery that is currently running. */
	private static final class Recovering {
		private final Mob mob;
		private final UUID threatId;
		private final int level;
		private final long endTime;

		private Recovering(Mob mob, UUID threatId, int level, long endTime) {
			this.mob = Objects.requireNonNull(mob, "mob");
			this.threatId = Objects.requireNonNull(threatId, "threatId");
			this.level = level;
			this.endTime = endTime;
		}

		Mob mob() {
			return mob;
		}

		UUID threatId() {
			return threatId;
		}

		int level() {
			return level;
		}

		long endTime() {
			return endTime;
		}
	}

	/** What the retreat package remembers about one mob for the server. */
	private static final class Record {
		private long lastHurtTime;
		private UUID lastAttacker;
		private long retreatEndTime;
		private int retreatLevel;
		private long nextRetreatStart;
	}

	private static final class ServerState {
		private final Map<UUID, Active> active = new HashMap<>();
		private final Map<UUID, Recovering> recovering = new HashMap<>();
		private final Map<UUID, Record> records = new HashMap<>();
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
				state.recovering.remove(id);
				state.records.remove(id);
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
