package io.github.zbvirus.smartmobs.sun;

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
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;

import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.state.DecisionRolls;
import io.github.zbvirus.smartmobs.sun.SunShelterRules.Candidate;
import io.github.zbvirus.smartmobs.sun.SunShelterRules.Point;
import io.github.zbvirus.smartmobs.sun.SunShelterRules.ShelterFact;

/**
 * Runs the "shelter from sunlight" mechanic on the server without adding goals to mobs.
 *
 * <p>Work happens on an interval from the players: every {@code sunShelterSearchTicks},
 * each player has the undead mobs that burn in daylight within {@code sunShelterRadiusHigh}
 * queried in one bounded box, and at most {@code maxAffectedSunMobs} nearest per player are
 * evaluated. Active shelter runs are re-checked from a small per-server active set on the
 * same pass. A burning undead at its base pressure level or higher searches a fixed bounded
 * set of candidate standing points around itself for the nearest shaded or water point and
 * walks there through its own navigation. No goal is added, no block is changed and nothing
 * runs per tick.
 */
public final class SunShelterManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private SunShelterManager() {
	}

	/** Registers the damage, death, tick, entity unload and server stop hooks. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(SunShelterManager::onServerTick);
			ServerLivingEntityEvents.AFTER_DAMAGE.register(SunShelterManager::afterDamage);
			ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
				MinecraftServer server = entity.level().getServer();
				if (server != null) {
					BINDING.remove(server, entity.getUUID());
				}
			});
			ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
				MinecraftServer server = level.getServer();
				if (server != null) {
					BINDING.remove(server, entity.getUUID());
				}
			});
			ServerLifecycleEvents.SERVER_STOPPED.register(BINDING::drop);
		}
	}

	/** Whether the mob is in the middle of a shelter run. Cheap: one map lookup, no config read. */
	public static boolean isSheltering(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(mob.getUUID());
	}

	/** The mob's active shelter state, or null when it is not sheltering. */
	public static SunShelterState shelterState(LivingEntity mob) {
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
	 * Ends a run when the mob is attacked by a living attacker (directly or by a projectile
	 * they shot), so it reacts as usual. Burning damage, falling and other environmental
	 * damage do not count as being attacked and leave the run alone.
	 */
	private static void afterDamage(LivingEntity entity, DamageSource source, float baseDamage, float damage,
			boolean blocked) {
		if (!(entity instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) {
			return;
		}
		if (!hasLivingAttacker(mob, source)) {
			return;
		}
		MinecraftServer server = level.getServer();
		if (server == null) {
			return;
		}
		ServerState state = BINDING.state(server);
		Active active = state.active.remove(mob.getUUID());
		if (active == null) {
			return;
		}
		long now = server.overworld().getGameTime();
		SunShelterTuning tuning = SunShelterTuning.from(ConfigManager.config());
		state.cooldownUntil.put(mob.getUUID(), SunShelterRules.cooldownEnd(now, tuning));
		if (mob.isAlive() && !mob.isRemoved()) {
			mob.getNavigation().stop();
		}
	}

	/** Whether the damage came from a living attacker in the mob's level, directly or by projectile. */
	private static boolean hasLivingAttacker(Mob mob, DamageSource source) {
		if (source == null) {
			return false;
		}
		Entity causing = source.getEntity();
		if (causing instanceof LivingEntity living && isLivingAttacker(mob, living)) {
			return true;
		}
		Entity direct = source.getDirectEntity();
		return direct instanceof Projectile projectile && projectile.getOwner() instanceof LivingEntity owner
				&& isLivingAttacker(mob, owner);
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

		SunShelterTuning tuning = SunShelterTuning.from(ConfigManager.config());
		state.nextCheckTime = now + tuning.searchTicks();
		if (!tuning.enabled()) {
			stopAll(state);
			return;
		}

		state.cooldownUntil.entrySet()
				.removeIf(entry -> !state.active.containsKey(entry.getKey()) && entry.getValue() <= now);
		Set<UUID> evaluated = new HashSet<>();
		updateActive(server, state, tuning, now, evaluated);
		queryPlayers(server, state, tuning, now, evaluated);
	}

	/** Re-checks every active shelter run: end conditions and the destination on the same interval. */
	private static void updateActive(MinecraftServer server, ServerState state, SunShelterTuning tuning, long now,
			Set<UUID> evaluated) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Mob mob = active.mob;

			boolean inLevel = mob.level().getServer() == server && mob.level() instanceof ServerLevel;
			boolean alive = mob.isAlive() && !mob.isRemoved();
			boolean daylight = false;
			boolean skyReaches = false;
			boolean inWaterOrRain = false;
			if (alive && inLevel) {
				ServerLevel level = (ServerLevel) mob.level();
				daylight = level.isBrightOutside();
				skyReaches = level.canSeeSky(BlockPos.containing(mob.getEyePosition()));
				inWaterOrRain = mob.isInWaterOrRain();
			}

			SunShelterEnd end = SunShelterRules.endReason(tuning, alive, inLevel, daylight, skyReaches, inWaterOrRain,
					false);
			if (end != null) {
				state.active.remove(id);
				evaluated.add(id);
				if (SunShelterRules.startsCooldown(end)) {
					state.cooldownUntil.put(id, SunShelterRules.cooldownEnd(now, tuning));
				}
				if (alive && inLevel && SunShelterRules.stopsNavigation(end)) {
					mob.getNavigation().stop();
				}
				continue;
			}

			evaluated.add(id);
			if (hasVanillaMovementGoal(mob)) {
				continue;
			}
			Point target = active.state.target();
			mob.getNavigation().moveTo(target.x() + 0.5, target.y(), target.z() + 0.5, tuning.speed());
		}
	}

	/** Finds undead that burn in daylight near each player, one bounded query per player, capped per player. */
	private static void queryPlayers(MinecraftServer server, ServerState state, SunShelterTuning tuning, long now,
			Set<UUID> evaluated) {
		int radius = tuning.radiusHigh();
		double radiusSquared = (double) radius * radius;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<Mob> mobs = new ArrayList<>(level.getEntitiesOfClass(Mob.class, box,
					mob -> mob.isAlive() && !mob.isRemoved() && burnsInDaylight(mob)
							&& mob.distanceToSqr(player) <= radiusSquared));
			mobs.sort(Comparator.comparingDouble(mob -> mob.distanceToSqr(player)));
			int considered = 0;
			for (Mob mob : mobs) {
				if (considered >= tuning.maxAffectedSunMobs()) {
					break;
				}
				UUID id = mob.getUUID();
				if (evaluated.contains(id)) {
					continue;
				}
				considered++;
				evaluated.add(id);
				evaluate(mob, state, tuning, now);
			}
		}
	}

	/** Whether the mob's own entity type is one the game burns in daylight. */
	private static boolean burnsInDaylight(Mob mob) {
		return mob.getType().builtInRegistryHolder().is(EntityTypeTags.BURN_IN_DAYLIGHT);
	}

	/** Decides whether one sun-burning undead starts seeking shelter now. */
	private static void evaluate(Mob mob, ServerState state, SunShelterTuning tuning, long now) {
		if (!(mob.level() instanceof ServerLevel level)) {
			return;
		}
		UUID id = mob.getUUID();
		if (state.active.containsKey(id) || BreachManager.isBreaching(mob)) {
			return;
		}

		String typeId = EntityType.getKey(mob.getType()).toString();
		if (tuning.isSkipped(typeId)) {
			return;
		}
		if (hasVanillaMovementGoal(mob)) {
			return;
		}

		boolean daylight = level.isBrightOutside();
		boolean skyReaches = level.canSeeSky(BlockPos.containing(mob.getEyePosition()));
		boolean inWaterOrRain = mob.isInWaterOrRain();
		if (!daylight || !skyReaches || inWaterOrRain) {
			return;
		}

		int levelValue = MobDifficulty.level(mob);
		if (levelValue < tuning.baseLevel()) {
			return;
		}
		long nextAllowed = state.cooldownUntil.getOrDefault(id, 0L);
		if (now < nextAllowed) {
			return;
		}

		Optional<Point> shelter = findShelter(level, mob, tuning.radiusFor(levelValue));
		if (shelter.isEmpty()) {
			return;
		}
		if (!SunShelterRules.canStart(tuning, levelValue, typeId, false, daylight, skyReaches, inWaterOrRain, false,
				true, now, nextAllowed)) {
			return;
		}
		if (!DecisionRolls.roll(mob, DecisionRolls.SUN_SHELTER_START,
				ConfigManager.config().get(ConfigOptions.SUN_SHELTER_START_CHANCE), now)) {
			return;
		}

		Point target = shelter.get();
		SunShelterState shelterState = SunShelterRules.startState(levelValue, target, now);
		state.active.put(id, new Active(mob, shelterState));
		state.cooldownUntil.remove(id);
		mob.getNavigation().moveTo(target.x() + 0.5, target.y(), target.z() + 0.5, tuning.speed());
	}

	/**
	 * Checks at most {@link SunShelterRules#CANDIDATE_CHECKS} sampled positions around the
	 * mob for the nearest standing point where sky light misses the mob or that is water to
	 * stand in. Sky visibility uses the level's own sky-light query.
	 */
	private static Optional<Point> findShelter(ServerLevel level, Mob mob, int radius) {
		BlockPos origin = mob.blockPosition();
		List<Candidate> candidates = SunShelterRules.candidatePoints(origin.getX(), origin.getY(), origin.getZ(),
				radius);
		List<ShelterFact> facts = new ArrayList<>();
		int checks = 0;
		for (Candidate candidate : candidates) {
			if (checks >= SunShelterRules.CANDIDATE_CHECKS) {
				break;
			}
			checks++;
			Point point = candidate.pos();
			BlockPos pos = new BlockPos(point.x(), point.y(), point.z());
			if (!level.isInWorldBounds(pos) || level.isOutsideBuildHeight(pos)
					|| level.isOutsideBuildHeight(pos.above()) || !level.isLoaded(pos)) {
				continue;
			}
			boolean feetPassable = passable(level, pos);
			boolean headPassable = passable(level, pos.above());
			if (!feetPassable || !headPassable) {
				continue;
			}
			BlockPos below = pos.below();
			boolean waterAtFeet = isWater(level, pos);
			boolean waterBelow = level.isLoaded(below) && isWater(level, below);
			boolean floor = !collisionEmpty(level, below) || waterBelow;
			if (!floor) {
				continue;
			}
			boolean shaded = !level.canSeeSky(pos.above());
			if (shaded || waterAtFeet) {
				facts.add(new ShelterFact(point, candidate.distanceSq(), true, shaded, waterAtFeet));
				continue;
			}
			if (waterBelow) {
				Point waterPoint = new Point(point.x(), point.y() - 1, point.z());
				facts.add(new ShelterFact(waterPoint, candidate.distanceSq() + 1.0, true, false, true));
			}
		}
		return SunShelterRules.chooseShelter(facts);
	}

	private static boolean passable(ServerLevel level, BlockPos pos) {
		return collisionEmpty(level, pos);
	}

	private static boolean collisionEmpty(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getCollisionShape(level, pos).isEmpty();
	}

	private static boolean isWater(ServerLevel level, BlockPos pos) {
		FluidState fluid = level.getFluidState(pos);
		return fluid.typeHolder().is(FluidTags.WATER);
	}

	/**
	 * Whether a vanilla goal is already moving the mob: an attack (the mob has a target) or
	 * a running goal with the move flag other than idle wandering, such as a panic or a
	 * vanilla sun flee. Such a mob is left alone on this pass.
	 */
	private static boolean hasVanillaMovementGoal(Mob mob) {
		if (mob.getTarget() != null) {
			return true;
		}
		for (WrappedGoal wrapped : mob.getGoalSelector().getAvailableGoals()) {
			if (!wrapped.isRunning()) {
				continue;
			}
			Goal goal = wrapped.getGoal();
			if (!goal.getFlags().contains(Goal.Flag.MOVE) || goal instanceof RandomStrollGoal) {
				continue;
			}
			return true;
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

	/** A shelter run that is currently active. */
	private static final class Active {
		private final Mob mob;
		private final SunShelterState state;

		private Active(Mob mob, SunShelterState state) {
			this.mob = mob;
			this.state = state;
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
