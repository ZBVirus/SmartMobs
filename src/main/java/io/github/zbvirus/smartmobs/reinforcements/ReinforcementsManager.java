package io.github.zbvirus.smartmobs.reinforcements;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.AABB;

import io.github.zbvirus.smartmobs.alarm.AlarmSoundRules;
import io.github.zbvirus.smartmobs.alarm.AlarmSounds;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;
import io.github.zbvirus.smartmobs.debug.ModDebug;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.memory.MobMemory;
import io.github.zbvirus.smartmobs.revenge.RevengeManager;

/**
 * Runs reinforcements on the server from the damage event that revenge already handles.
 * One bounded query around the mob that was hit supplies the candidates and any zombie
 * leader; the pure {@link ReinforcementsRules} decide with and without a leader, mixed
 * groups and whether an alerted monster sets the attacker as its target at once. An
 * alerted mob never alerts others itself, so there is no chain reaction.
 */
public final class ReinforcementsManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private ReinforcementsManager() {
	}

	/** Registers the entity unload, death and server stop hooks for the per-leader alert cooldown. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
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
	 * Handles a damaging hit from a living attacker. Called from the revenge damage handler
	 * so the event is registered only once.
	 */
	public static void onHit(Mob victim, LivingEntity attacker, long now) {
		SmartMobsConfig config = ConfigManager.config();
		if (!config.get(ConfigOptions.REINFORCEMENTS_ENABLED)) {
			return;
		}

		boolean monster = victim instanceof Monster;
		boolean animal = victim instanceof Animal;
		if (!monster && !animal) {
			return;
		}

		String typeId = EntityType.getKey(victim.getType()).toString();
		int level = MobDifficulty.level(victim);
		int worldStage = MobDifficulty.worldStage(victim.level());
		long ageStep = MobDifficulty.ageStep(victim.level());
		ReinforcementsTuning tuning = ReinforcementsTuning.from(config, worldStage, ageStep);
		int alertLevel = ReinforcementsRules.alertLevelForHit(level, typeId, monster, animal, tuning);
		if (alertLevel <= 0) {
			return;
		}

		if (!(victim.level() instanceof ServerLevel levelObject)) {
			return;
		}

		double radius = tuning.radius();
		AABB box = victim.getBoundingBox().inflate(radius);
		List<Mob> nearby = new ArrayList<>(levelObject.getEntitiesOfClass(Mob.class, box,
				mob -> mob.isAlive() && !mob.isRemoved()));

		List<LeaderCandidate> leaderCandidates = new ArrayList<>();
		List<AlertCandidate> responderCandidates = new ArrayList<>();
		Map<UUID, Mob> byId = new HashMap<>();
		for (Mob mob : nearby) {
			if (mob == victim) {
				continue;
			}

			String mobTypeId = EntityType.getKey(mob.getType()).toString();
			boolean skipped = tuning.isSkipped(mobTypeId);
			UUID id = mob.getUUID();
			double distanceSq = victim.distanceToSqr(mob);
			boolean sameType = mob.getType() == victim.getType();
			leaderCandidates.add(new LeaderCandidate(id, !skipped && LeaderManager.isLeader(mob),
					mob.isAlive() && !mob.isRemoved(), distanceSq));
			byId.put(id, mob);
			if (mob != attacker) {
				responderCandidates.add(new AlertCandidate(id, sameType, skipped, distanceSq, mob instanceof Monster));
			}
		}

		boolean victimIsLeader = LeaderManager.isLeader(victim);
		boolean leaderPresent = ReinforcementsRules.hasLeader(victimIsLeader, leaderCandidates, tuning);
		if (!ReinforcementsRules.mayAlert(alertLevel, tuning)) {
			return;
		}

		Mob leader = monster ? findLeader(victim, victimIsLeader, leaderCandidates, byId, tuning) : null;
		ServerState state = BINDING.state(levelObject.getServer());
		if (leader != null && !ReinforcementsRules.leaderMayAlert(now,
				state.leaderAlertAllowedAt.getOrDefault(leader.getUUID(), 0L))) {
			return;
		}

		UUID attackerId = attacker.getUUID();
		List<AlertCandidate> chosen = ReinforcementsRules.chooseResponders(responderCandidates, alertLevel, monster,
				leaderPresent, tuning.mixedGroupsActive(), tuning,
				new Random(levelObject.getRandom().nextLong()));
		if (chosen.isEmpty()) {
			return;
		}

		int alertedMonsters = 0;
		int alertedTotal = 0;
		boolean mixed = false;
		for (AlertCandidate candidate : chosen) {
			Mob mate = byId.get(candidate.id());
			if (mate == null || !mate.isAlive() || mate.isRemoved()) {
				continue;
			}

			alertedTotal++;
			if (mate.getType() != victim.getType()) {
				mixed = true;
			}
			MobMemory memory = MemoryStore.memory(mate);
			memory.rememberAttacker(attackerId, now);

			if (mate instanceof Monster) {
				alertedMonsters++;
				memory.rememberLastSeen(attacker.blockPosition(), now);
				RevengeManager.registerAlertedGrudge(mate, alertLevel, ageStep);
				if (LeaderManager.isLeader(mate)) {
					mate.setTarget(null);
				} else {
					boolean valid = RevengeManager.attackerValid(mate, attacker);
					boolean visible = mate.hasLineOfSight(attacker);
					if (ReinforcementsRules.targetsOnAlert(mate.getTarget() != null, valid, visible)) {
						mate.setTarget(attacker);
					}
				}
			}
		}

		if (alertedTotal > 0) {
			String detail = (leader != null ? "leader ordered alert: " : "reinforcement alert: ") + alertedTotal
					+ " alerted (" + (leader != null ? "leader" : "no leader") + ", "
					+ (mixed ? "mixed" : "same type") + ")";
			ModDebug.decision(victim, "reinforcements", detail, now);
		}

		if (alertedMonsters > 0) {
			if (leader != null) {
				state.leaderAlertAllowedAt.put(leader.getUUID(),
						ReinforcementsRules.nextLeaderAlertTime(now, tuning.leaderAlertCooldownTicks()));
			}
			if (AlarmSoundRules.leaderSpeaks(alertedMonsters > 0, leader != null)) {
				AlarmSounds.play(leader, now);
			}
		}
	}

	private static final class ServerState {
		private final Map<UUID, Long> leaderAlertAllowedAt = new HashMap<>();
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
				state.leaderAlertAllowedAt.remove(id);
			}
		}

		void drop(MinecraftServer server) {
			if (server == this.server) {
				this.server = null;
				this.state = new ServerState();
			}
		}
	}

	private static Mob findLeader(Mob victim, boolean victimIsLeader, List<LeaderCandidate> leaderCandidates,
			Map<UUID, Mob> byId, ReinforcementsTuning tuning) {
		if (victimIsLeader) {
			return victim;
		}

		LeaderCandidate nearest = ReinforcementsRules.nearestLeader(leaderCandidates, tuning);
		return nearest == null ? null : byId.get(nearest.id());
	}
}
