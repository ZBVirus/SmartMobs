package io.github.zbvirus.smartmobs.villagers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.VillagerPanicTrigger;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.state.DecisionRolls;
import io.github.zbvirus.smartmobs.villagers.VillageShelterRules.GolemCandidate;
import io.github.zbvirus.smartmobs.villagers.VillageShelterRules.StandingPoint;

/**
 * Runs the "villagers run to the nearest iron golem" mechanic on the server without adding
 * goals to mobs.
 *
 * <p>Work happens on an interval from the players: every {@code villageShelterCheckTicks},
 * each player has the villagers within {@code golemSearchRadiusHigh} queried in one bounded
 * box, and at most {@code maxAffectedVillagers} nearest per player are evaluated. For each
 * panicking villager one bounded query looks for the nearest iron golem within the radius
 * for its pressure level. Active shelter runs are re-checked from a small per-server active
 * set on the same pass.
 *
 * <p>Villagers are brain-based mobs. The vanilla panic activity sets {@code WALK_TARGET} and
 * the brain's {@code MoveToTargetSink} drives the villager's navigation from it, so a direct
 * navigation call would be replaced. The mechanic instead sets the brain's {@code WALK_TARGET}
 * to the standing point about two blocks from the golem at the {@code villagerRunSpeed}
 * multiplier, and re-issues it on each interval pass. The vanilla panic activity only sets a
 * walk target when none is present, so it is not fought between passes. No attribute is
 * changed, no goal is added and nothing runs per tick.
 */
public final class VillageShelterManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();
	/** How close to the standing point's block counts as arrived by the brain's movement. */
	private static final int CLOSE_ENOUGH_DIST = 1;
	/** Squared tolerance for matching the brain's current walk target to the one we issued. */
	private static final double TARGET_MATCH_SQUARED = 0.01;

	private VillageShelterManager() {
	}

	/** Registers the tick, death, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(VillageShelterManager::onServerTick);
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

	/** Whether the villager is in the middle of a shelter run. Cheap: one map lookup, no config read. */
	public static boolean isSheltering(LivingEntity villager) {
		if (villager == null) {
			return false;
		}
		MinecraftServer server = villager.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(villager.getUUID());
	}

	/** The villager's active shelter state, or null when it is not sheltering. */
	public static VillageShelterState shelterState(LivingEntity villager) {
		if (villager == null) {
			return null;
		}
		MinecraftServer server = villager.level().getServer();
		if (server == null) {
			return null;
		}
		Active active = BINDING.state(server).active.get(villager.getUUID());
		return active == null ? null : active.state;
	}

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		VillageShelterTuning tuning = VillageShelterTuning.from(ConfigManager.config());
		state.nextCheckTime = now + tuning.checkTicks();
		if (!tuning.enabled()) {
			stopAll(state);
			return;
		}

		state.cooldownUntil.entrySet()
				.removeIf(entry -> entry.getValue() <= now && !state.active.containsKey(entry.getKey()));
		Set<UUID> evaluated = new HashSet<>();
		updateActive(server, state, tuning, now, evaluated);
		queryPlayers(server, state, tuning, now, evaluated);
	}

	/** Re-checks every active shelter run: end conditions and the re-issued destination on the same interval. */
	private static void updateActive(MinecraftServer server, ServerState state, VillageShelterTuning tuning, long now,
			Set<UUID> evaluated) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Villager villager = active.villager;

			boolean inLevel = villager.level().getServer() == server && villager.level() instanceof ServerLevel;
			boolean alive = villager.isAlive() && !villager.isRemoved();
			boolean panicking = alive && inLevel && isPanicking(villager);
			boolean panicActive = panicking && villager.getBrain().isActive(Activity.PANIC);

			boolean golemPresent = false;
			boolean golemAlive = false;
			IronGolem golem = null;
			if (inLevel) {
				Entity entity = ((ServerLevel) villager.level()).getEntity(active.golemId);
				if (entity instanceof IronGolem found && !found.isRemoved()) {
					golemPresent = true;
					golemAlive = found.isAlive();
					golem = found;
				}
			}

			VillageShelterEnd end = VillageShelterRules.endReason(tuning, active.state.endTime(), now, alive, inLevel,
					golemPresent, golemAlive, panicking, panicActive);
			if (end != null) {
				state.active.remove(id);
				evaluated.add(id);
				if (VillageShelterRules.startsCooldown(end)) {
					state.cooldownUntil.put(id, VillageShelterRules.cooldownEnd(now, tuning));
				}
				if (alive && inLevel && VillageShelterRules.stopsNavigation(end)) {
					clearOwnWalkTarget(villager, active);
				}
				continue;
			}

			evaluated.add(id);
			applyWalkTarget(villager, active, golem.getX(), golem.getY(), golem.getZ(), tuning);
		}
	}

	/** Finds villagers near each player, one bounded query per player, capped per player. */
	private static void queryPlayers(MinecraftServer server, ServerState state, VillageShelterTuning tuning, long now,
			Set<UUID> evaluated) {
		int radius = tuning.golemSearchRadiusHigh();
		double radiusSquared = (double) radius * radius;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<Villager> villagers = new ArrayList<>(level.getEntitiesOfClass(Villager.class, box,
					villager -> villager.isAlive() && !villager.isRemoved()
							&& villager.distanceToSqr(player) <= radiusSquared));
			villagers.sort(Comparator.comparingDouble(villager -> villager.distanceToSqr(player)));
			int considered = 0;
			for (Villager villager : villagers) {
				if (considered >= tuning.maxAffectedVillagers()) {
					break;
				}
				UUID id = villager.getUUID();
				if (evaluated.contains(id)) {
					continue;
				}
				considered++;
				evaluated.add(id);
				evaluate(villager, state, tuning, now);
			}
		}
	}

	/** Decides whether one panicking villager starts running to a golem now. */
	private static void evaluate(Villager villager, ServerState state, VillageShelterTuning tuning, long now) {
		if (!(villager.level() instanceof ServerLevel level)) {
			return;
		}
		UUID id = villager.getUUID();
		if (state.active.containsKey(id)) {
			return;
		}

		boolean panicking = isPanicking(villager);
		if (!panicking) {
			return;
		}
		int levelValue = MobDifficulty.level(villager);
		if (levelValue < tuning.baseLevel()) {
			return;
		}
		long nextAllowed = state.cooldownUntil.getOrDefault(id, 0L);
		if (now < nextAllowed) {
			return;
		}

		Optional<GolemCandidate> nearest = nearestGolem(level, villager, tuning.radiusFor(levelValue));
		if (nearest.isEmpty()) {
			return;
		}
		if (!VillageShelterRules.canStart(tuning, levelValue, true, false, now, nextAllowed, true)) {
			return;
		}
		if (!DecisionRolls.roll(villager, DecisionRolls.VILLAGE_SHELTER_START,
				ConfigManager.config().get(ConfigOptions.VILLAGE_SHELTER_START_CHANCE), now)) {
			return;
		}

		GolemCandidate golem = nearest.get();
		VillageShelterState shelterState = VillageShelterRules.startState(levelValue, now, tuning);
		Active active = new Active(villager, shelterState, golem.id());
		state.active.put(id, active);
		state.cooldownUntil.remove(id);
		applyWalkTarget(villager, active, golem.x(), golem.y(), golem.z(), tuning);
	}

	/** One bounded query for the nearest living iron golem within the radius around the villager. */
	private static Optional<GolemCandidate> nearestGolem(ServerLevel level, Villager villager, double radius) {
		AABB box = villager.getBoundingBox().inflate(radius);
		List<IronGolem> golems = level.getEntitiesOfClass(IronGolem.class, box, golem -> !golem.isRemoved());
		List<GolemCandidate> candidates = new ArrayList<>(golems.size());
		for (IronGolem golem : golems) {
			candidates.add(new GolemCandidate(golem.getUUID(), golem.getX(), golem.getY(), golem.getZ(),
					golem.distanceToSqr(villager), golem.isAlive() && !golem.isRemoved()));
		}
		return VillageShelterRules.nearestGolem(candidates, radius);
	}

	/**
	 * Steers the brain-based villager through its own brain movement: the walk target is the
	 * standing point near the golem at the run speed multiplier, and MoveToTargetSink turns
	 * it into a navigation path without changing any attribute.
	 */
	private static void applyWalkTarget(Villager villager, Active active, double golemX, double golemY,
			double golemZ, VillageShelterTuning tuning) {
		StandingPoint point = VillageShelterRules.standingPoint(villager.getX(), villager.getZ(), golemX, golemZ);
		active.targetX = point.x();
		active.targetY = golemY;
		active.targetZ = point.z();
		WalkTarget target = new WalkTarget(new Vec3(point.x(), golemY, point.z()), (float) tuning.runSpeed(),
				CLOSE_ENOUGH_DIST);
		villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET, target);
	}

	/** Clears the brain walk target only when it is still the one this shelter run issued. */
	private static void clearOwnWalkTarget(Villager villager, Active active) {
		Optional<WalkTarget> current = villager.getBrain().getMemory(MemoryModuleType.WALK_TARGET);
		if (current.isEmpty()) {
			return;
		}
		Vec3 position = current.get().getTarget().currentPosition();
		double dx = position.x - active.targetX;
		double dy = position.y - active.targetY;
		double dz = position.z - active.targetZ;
		if (dx * dx + dy * dy + dz * dz <= TARGET_MATCH_SQUARED) {
			villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			villager.getNavigation().stop();
		}
	}

	/** Whether the villager is panicking in the vanilla sense: recently hurt or a hostile mob is near. */
	private static boolean isPanicking(Villager villager) {
		return VillagerPanicTrigger.isHurt(villager) || VillagerPanicTrigger.hasHostile(villager);
	}

	private static void stopAll(ServerState state) {
		for (Active active : state.active.values()) {
			Villager villager = active.villager;
			if (!villager.isRemoved() && villager.isAlive()) {
				clearOwnWalkTarget(villager, active);
			}
		}
		state.active.clear();
		state.cooldownUntil.clear();
	}

	/** A shelter run that is currently active. */
	private static final class Active {
		private final Villager villager;
		private final VillageShelterState state;
		private final UUID golemId;
		private double targetX;
		private double targetY;
		private double targetZ;

		private Active(Villager villager, VillageShelterState state, UUID golemId) {
			this.villager = villager;
			this.state = state;
			this.golemId = golemId;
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
