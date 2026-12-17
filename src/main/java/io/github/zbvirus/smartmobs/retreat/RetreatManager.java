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

import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.flee.HidePoint;
import io.github.zbvirus.smartmobs.flee.HideSight;
import io.github.zbvirus.smartmobs.flee.SafePathCheck;
import io.github.zbvirus.smartmobs.flee.SafePathingTuning;

/**
 * Runs the retreat mechanic on the server without adding goals to mobs. A retreat starts
 * from the damage event: a monster that takes damage from a living attacker while below
 * the health fraction, at the base pressure level or higher and past its cooldown is added
 * to a per-server set of retreating monsters. On every {@code general.tickIntervalTicks}
 * that set is checked: the target is cleared, the monster is moved away from the threat
 * through its own navigation, and the retreat ends on its duration, when the threat is too
 * far away, when the monster dies or leaves the level, or when the mechanic is off.
 *
 * <p>Cost: no entity query is made. The damage event does one map lookup and at most one
 * pressure-level read per monster hit, and the periodic check touches only the monsters
 * that are actually retreating.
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
	 * Whether the monster is in the middle of a retreat. Cheap: one map lookup, no entity
	 * query and no config read. Revenge calls this before re-targeting a monster.
	 */
	public static boolean isRetreating(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(mob.getUUID());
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

		RetreatTuning tuning = RetreatTuning.from(ConfigManager.config());
		String typeId = EntityType.getKey(mob.getType()).toString();
		if (state.active.containsKey(id)) {
			return;
		}

		int levelValue = MobDifficulty.level(mob);
		double healthFraction = mob.getHealth() / mob.getMaxHealth();
		if (!RetreatRules.canStart(tuning, false, attacker != null, typeId, healthFraction, levelValue, now,
				record.nextRetreatStart)) {
			return;
		}

		boolean tryToHide = tuning.tryToHide();
		boolean[] hidden = tryToHide
				? HideSight.hiddenAngles(level, attacker.getEyePosition(), mob, attacker.getX(), attacker.getZ(),
						tuning.distance())
				: new boolean[HidePoint.CANDIDATE_COUNT];
		SafePathingTuning safeTuning = SafePathingTuning.from(ConfigManager.config());
		boolean[] dangerous = SafePathCheck.dangerousAngles(level, mob, attacker.getX(), attacker.getZ(),
				tuning.distance(), safeTuning);
		RetreatRules.Destination destination = RetreatRules.destination(mob.getX(), mob.getZ(), attacker.getX(),
				attacker.getZ(), tuning.distance(), tryToHide, hidden, safeTuning.enabled(), dangerous);
		long endTime = now + tuning.durationTicks();
		Active active = new Active(mob, attacker.getUUID(), levelValue, endTime, destination.x(), destination.z());
		state.active.put(id, active);
		record.retreatEndTime = endTime;
		record.retreatLevel = levelValue;
		mob.setTarget(null);
		mob.getNavigation().moveTo(destination.x(), mob.getY(), destination.z(), tuning.speed());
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

		int interval = ConfigManager.config().get(ConfigOptions.TICK_INTERVAL_TICKS);
		state.nextCheckTime = now + interval;
		if (state.active.isEmpty()) {
			return;
		}

		RetreatTuning tuning = RetreatTuning.from(ConfigManager.config());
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

			if (RetreatRules.ends(tuning, active.endTime(), now, mobAlive, threatAlive, threatDistance)) {
				iterator.remove();
				if (mobAlive) {
					mob.getNavigation().stop();
				}
				Record record = state.records.get(id);
				if (record != null) {
					record.retreatEndTime = 0;
					if (tuning.enabled() && mobAlive) {
						record.nextRetreatStart = RetreatRules.nextRetreatStart(
								new RetreatState(active.threatId(), active.level(), active.endTime()), now, tuning);
					}
				}
				continue;
			}

			// Another behaviour may set a target while the retreat runs; clear it again. The
			// escape point chosen when the retreat started is kept, with no new raycasts.
			mob.setTarget(null);
			mob.getNavigation().moveTo(active.targetX(), mob.getY(), active.targetZ(), tuning.speed());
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
