package io.github.zbvirus.smartmobs.flee;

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
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import io.github.zbvirus.smartmobs.alarm.AlarmSoundRules;
import io.github.zbvirus.smartmobs.alarm.AlarmSounds;
import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.memory.MobMemory;
import io.github.zbvirus.smartmobs.place.PlaceMemoryManager;
import io.github.zbvirus.smartmobs.state.DecisionRolls;

/**
 * Runs the flee mechanic on the server without adding goals to mobs. On an interval it
 * works from the players: each player has the animals in a bounded box around it queried,
 * and animals that are already fleeing are re-evaluated. The cost grows with the number of
 * players and animals near them, not with the number of loaded animals.
 */
public final class FleeManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private FleeManager() {
	}

	/** Registers the tick, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(FleeManager::onServerTick);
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
	 * The target point of the animal's current flee, or null when it is not fleeing. Reads
	 * the escape point chosen at the start of the flee, for game tests and diagnostics.
	 */
	public static HidePoint.Point fleeTarget(LivingEntity animal) {
		if (animal == null) {
			return null;
		}
		MinecraftServer server = animal.level().getServer();
		if (server == null) {
			return null;
		}
		Active active = BINDING.state(server).active.get(animal.getUUID());
		return active == null ? null : new HidePoint.Point(active.state().targetX(), active.state().targetZ());
	}

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		FleeTuning tuning = FleeTuning.from(ConfigManager.config());
		state.nextCheckTime = now + tuning.checkTicks();
		if (!tuning.enabled()) {
			stopAll(state);
			return;
		}

		HerdAlarmTuning herdTuning = HerdAlarmTuning.from(ConfigManager.config());
		SafePathingTuning safeTuning = SafePathingTuning.from(ConfigManager.config());
		runPass(server, state, tuning, herdTuning, safeTuning, now);
	}

	private static void stopAll(ServerState state) {
		for (Active active : state.active.values()) {
			Animal animal = active.animal();
			if (!animal.isRemoved() && animal.isAlive()) {
				animal.getNavigation().stop();
			}
		}
		state.active.clear();
		state.pending.clear();
	}

	private static void runPass(MinecraftServer server, ServerState state, FleeTuning tuning, HerdAlarmTuning herdTuning,
			SafePathingTuning safeTuning, long now) {
		Set<UUID> evaluated = new HashSet<>();
		processPending(state, tuning, herdTuning, safeTuning, now, evaluated);

		// Animals that are already fleeing are re-evaluated even if no player is close.
		List<Active> snapshot = new ArrayList<>(state.active.values());
		for (Active active : snapshot) {
			Animal animal = active.animal();
			if (animal.isRemoved() || !animal.isAlive()) {
				state.active.remove(animal.getUUID());
				continue;
			}
			evaluate(animal, state, tuning, herdTuning, safeTuning, now, evaluated);
		}

		int radius = tuning.queryRadius();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive()) {
				continue;
			}
			if (!(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<Animal> animals = new ArrayList<>(
					level.getEntitiesOfClass(Animal.class, box, animal -> animal.isAlive() && !animal.isRemoved()));
			animals.sort(Comparator.comparingDouble(animal -> animal.distanceToSqr(player)));

			int considered = 0;
			for (Animal animal : animals) {
				if (considered >= tuning.maxAffectedAnimals()) {
					break;
				}
				if (evaluated.contains(animal.getUUID())) {
					continue;
				}
				considered++;
				evaluate(animal, state, tuning, herdTuning, safeTuning, now, evaluated);
			}
		}
	}

	/**
	 * Lets every animal that was alarmed in the previous pass pass the alarm on, once, along
	 * line of sight within the hop distance. Animals alarmed here are queued for the next
	 * pass, never for this one, so the alarm advances one step per flee check pass.
	 */
	private static void processPending(ServerState state, FleeTuning tuning, HerdAlarmTuning herdTuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		Map<UUID, Pending> pending = state.pending;
		state.pending = new HashMap<>();
		if (pending.isEmpty()) {
			return;
		}
		if (!herdTuning.enabled() || !tuning.enabled()) {
			return;
		}

		List<Animal> newlyAlarmed = new ArrayList<>();
		List<Double> newlyAlarmedDistances = new ArrayList<>();
		for (Map.Entry<UUID, Pending> entry : pending.entrySet()) {
			Active active = state.active.get(entry.getKey());
			if (active == null) {
				continue;
			}
			Animal animal = active.animal();
			if (animal.isRemoved() || !animal.isAlive()) {
				continue;
			}
			Pending alarm = entry.getValue();
			List<HerdAlarm.Alarmed> alarmed = HerdAlarm.spreadChain(animal, active.state(), alarm.threatEye(),
					herdTuning, tuning, safeTuning, now, state.active.keySet());
			for (HerdAlarm.Alarmed next : alarmed) {
				Animal mate = next.animal();
				UUID mateId = mate.getUUID();
				state.active.put(mateId, new Active(mate, next.state()));
				mate.getNavigation().moveTo(next.state().targetX(), mate.getY(), next.state().targetZ(), tuning.fleeSpeed());
				evaluated.add(mateId);
				state.pending.put(mateId, new Pending(alarm.threatEye()));
				newlyAlarmed.add(mate);
				newlyAlarmedDistances.add(mate.position().distanceToSqr(alarm.threatEye()));
			}
		}

		// At most one chain sound per pass, from the newly alarmed animal nearest the threat.
		if (!newlyAlarmed.isEmpty()) {
			double[] distances = newlyAlarmedDistances.stream().mapToDouble(Double::doubleValue).toArray();
			int nearest = AlarmSoundRules.nearestToThreat(distances);
			AlarmSounds.play(newlyAlarmed.get(nearest), now);
		}
	}

	private static void evaluate(Animal animal, ServerState state, FleeTuning tuning, HerdAlarmTuning herdTuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		UUID id = animal.getUUID();
		evaluated.add(id);
		Active active = state.active.get(id);

		if (BreachManager.isBreaching(animal)) {
			state.active.remove(id);
			return;
		}

		if (!animal.isAlive() || animal.isRemoved()) {
			if (active != null) {
				state.active.remove(id);
			}
			return;
		}

		// Yield to vanilla panic and avoid goals without stopping the path they set.
		if (hasVanillaEscapeGoal(animal)) {
			state.active.remove(id);
			return;
		}

		if (FleeRules.skipped(animal.isLeashed(), animal.isPassenger(), animal.isVehicle(), animal.isInLove(), false)) {
			if (state.active.remove(id) != null) {
				animal.getNavigation().stop();
			}
			return;
		}

		int level;
		if (active != null) {
			level = active.state().level();
		} else {
			level = MobDifficulty.level(animal);
			if (level < tuning.baseLevel()) {
				return;
			}
		}

		boolean continuation = active != null;
		List<ThreatCandidate> candidates = candidates(animal, tuning, level, continuation, now);
		boolean skipDangerous = safeTuning.enabled() || PlaceMemoryManager.isEnabled();
		boolean hide = tuning.tryToHide();
		if (!continuation && hide && level >= tuning.baseLevel()
				&& FleeRules.chooseThreat(candidates, level, tuning, false).isPresent()) {
			hide = DecisionRolls.roll(animal, DecisionRolls.FLEE_HIDE,
					ConfigManager.config().get(ConfigOptions.FLEE_HIDE_CHANCE), now);
		}
		boolean hideThisStart = hide;
		FleeAction action = FleeRules.decide(active == null ? null : active.state(), now, level, candidates, animal.getX(),
				animal.getZ(), tuning, threat -> {
					if (!hideThisStart || !(animal.level() instanceof ServerLevel serverLevel)) {
						return new boolean[HidePoint.CANDIDATE_COUNT];
					}
					return HideSight.hiddenAngles(serverLevel, threatEye(serverLevel, threat), animal, threat.x(),
							threat.z(), tuning.fleeDistance());
				}, skipDangerous, threat -> {
					if (!(animal.level() instanceof ServerLevel serverLevel)) {
						return new boolean[HidePoint.CANDIDATE_COUNT];
					}
					boolean[] dangerous = SafePathCheck.dangerousAngles(serverLevel, animal, threat.x(), threat.z(),
							tuning.fleeDistance(), safeTuning);
					PlaceMemoryManager.markBlockedAngles(animal, level, threat.x(), threat.z(), tuning.fleeDistance(), now,
							dangerous);
					return dangerous;
				});

		switch (action.kind()) {
			case NONE -> {
			}
			case START -> {
				state.active.put(id, new Active(animal, action.state()));
				animal.getNavigation().moveTo(action.state().targetX(), animal.getY(), action.state().targetZ(),
						tuning.fleeSpeed());
				spreadAlarm(animal, action, state, tuning, herdTuning, safeTuning, now, evaluated);
			}
			case CONTINUE -> {
				state.active.put(id, new Active(animal, action.state()));
				animal.getNavigation().moveTo(action.state().targetX(), animal.getY(), action.state().targetZ(),
						tuning.fleeSpeed());
			}
			case STOP -> {
				state.active.remove(id);
				animal.getNavigation().stop();
			}
		}
	}

	private static void spreadAlarm(Animal animal, FleeAction action, ServerState state, FleeTuning tuning,
			HerdAlarmTuning herdTuning, SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		boolean startsAlarm = HerdAlarmRules.startsAlarm(action, herdTuning.baseLevel());
		if (!AlarmSoundRules.sourceSpeaks(herdTuning.enabled(), startsAlarm)) {
			return;
		}

		if (!(animal.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 threatEye = threatEye(level, action.threat());
		// The animal that saw the threat plays its own vanilla ambient sound as the herd alarm starts.
		AlarmSounds.play(animal, now);
		List<HerdAlarm.Alarmed> alarmed = HerdAlarm.spread(animal, action.state(), action.threat(), threatEye,
				herdTuning, tuning, safeTuning, now, state.active.keySet());
		for (HerdAlarm.Alarmed next : alarmed) {
			Animal mate = next.animal();
			UUID mateId = mate.getUUID();
			state.active.put(mateId, new Active(mate, next.state()));
			mate.getNavigation().moveTo(next.state().targetX(), mate.getY(), next.state().targetZ(), tuning.fleeSpeed());
			evaluated.add(mateId);
			state.pending.put(mateId, new Pending(threatEye));
		}
	}

	private static List<ThreatCandidate> candidates(Animal animal, FleeTuning tuning, int level, boolean continuation,
			long now) {
		List<ThreatCandidate> candidates = new ArrayList<>();
		MinecraftServer server = animal.level().getServer();
		if (server == null || !(animal.level() instanceof ServerLevel levelObject)) {
			return candidates;
		}

		// The remembered attacker, looked up by UUID so no entity is held by the memory.
		MobMemory memory = MemoryStore.memory(animal);
		UUID attackerId = memory.attacker(now, tuning.fleeMemoryTicks());
		if (attackerId != null) {
			Entity attacker = levelObject.getEntityInAnyDimension(attackerId);
			if (attacker instanceof LivingEntity living && living.isAlive() && !living.isRemoved()
					&& living.level() == animal.level()) {
				candidates.add(ThreatCandidate.ofEntity(attacker.getUUID(), ThreatKind.REMEMBERED_ATTACKER,
						animal.distanceToSqr(attacker), attacker.getX(), attacker.getY(), attacker.getZ(),
						animal.hasLineOfSight(attacker), isOwner(animal, attacker)));
			}
		}

		int monsterRadius = continuation ? tuning.fleeStopDistance() : tuning.passiveFleeRadius();
		double monsterRadiusSq = (double) monsterRadius * monsterRadius;
		AABB monsterBox = animal.getBoundingBox().inflate(monsterRadius);
		List<Monster> monsters = new ArrayList<>(
				levelObject.getEntitiesOfClass(Monster.class, monsterBox, monster -> monster.isAlive() && !monster.isRemoved()));
		monsters.sort(Comparator.comparingDouble(monster -> animal.distanceToSqr(monster)));
		int threats = 0;
		for (Monster monster : monsters) {
			if (threats >= tuning.maxAffectedAnimals()) {
				break;
			}
			double distanceSq = animal.distanceToSqr(monster);
			if (distanceSq > monsterRadiusSq) {
				continue;
			}
			threats++;
			candidates.add(ThreatCandidate.ofEntity(monster.getUUID(), ThreatKind.MONSTER, distanceSq, monster.getX(),
					monster.getY(), monster.getZ(), animal.hasLineOfSight(monster), false));
		}

		int playerRadius = continuation ? tuning.fleeStopDistance() : tuning.waryPlayerRadiusFor(level);
		double playerRadiusSq = (double) playerRadius * playerRadius;
		AABB playerBox = animal.getBoundingBox().inflate(playerRadius);
		List<Player> players = new ArrayList<>(
				levelObject.getEntitiesOfClass(Player.class, playerBox, player -> player.isAlive() && !player.isRemoved()));
		players.sort(Comparator.comparingDouble(player -> animal.distanceToSqr(player)));
		threats = 0;
		for (Player player : players) {
			if (threats >= tuning.maxAffectedAnimals()) {
				break;
			}
			double distanceSq = animal.distanceToSqr(player);
			if (distanceSq > playerRadiusSq) {
				continue;
			}
			threats++;
			candidates.add(ThreatCandidate.ofPlayer(player.getUUID(), distanceSq, player.getX(), player.getY(),
					player.getZ(), animal.hasLineOfSight(player), isOwner(animal, player), player.isSprinting(),
					holdsWeapon(player)));
		}

		return candidates;
	}

	static boolean hasVanillaEscapeGoal(Animal animal) {
		for (WrappedGoal wrapped : animal.getGoalSelector().getAvailableGoals()) {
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

	private static boolean holdsWeapon(Player player) {
		ItemStack stack = player.getMainHandItem();
		if (stack.isEmpty()) {
			return false;
		}
		return stack.typeHolder().is(ItemTags.SWORDS) || stack.typeHolder().is(ItemTags.AXES);
	}

	/** Whether the entity is the owner of a tamed animal, covering pets and tamed horses. */
	private static boolean isOwner(Animal animal, Entity entity) {
		if (animal instanceof TamableAnimal tamable) {
			if (!tamable.isTame()) {
				return false;
			}
		} else if (animal instanceof AbstractHorse horse) {
			if (!horse.isTamed()) {
				return false;
			}
		} else if (!(animal instanceof OwnableEntity)) {
			return false;
		}

		EntityReference<LivingEntity> reference = ((OwnableEntity) animal).getOwnerReference();
		return reference != null && reference.getUUID().equals(entity.getUUID());
	}

	private record Active(Animal animal, FleeState state) {
	}

	/** The threat eye position an alarmed animal carries into the next pass for its chain and its hiding check. */
	private record Pending(Vec3 threatEye) {
	}

	/** The eye position of the threat, or a sensible fallback when it is no longer in the level. */
	private static Vec3 threatEye(ServerLevel level, ThreatCandidate threat) {
		Entity entity = level.getEntity(threat.id());
		if (entity instanceof LivingEntity living) {
			return living.getEyePosition();
		}
		return new Vec3(threat.x(), threat.y() + 1.62, threat.z());
	}

	private static final class ServerState {
		private final Map<UUID, Active> active = new HashMap<>();
		private Map<UUID, Pending> pending = new HashMap<>();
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
