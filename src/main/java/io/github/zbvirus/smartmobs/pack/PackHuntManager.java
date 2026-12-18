package io.github.zbvirus.smartmobs.pack;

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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.phys.AABB;

import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.cover.CoverManager;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.flee.HidePoint;
import io.github.zbvirus.smartmobs.flee.SafePathCheck;
import io.github.zbvirus.smartmobs.flee.SafePathingTuning;
import io.github.zbvirus.smartmobs.kiting.KitingManager;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;
import io.github.zbvirus.smartmobs.patrol.PatrolManager;
import io.github.zbvirus.smartmobs.place.PlaceMemoryManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.state.DecisionRolls;
import io.github.zbvirus.smartmobs.sun.SunShelterManager;
import io.github.zbvirus.smartmobs.threat.ThreatManager;

/**
 * Runs the "pack hunting" mechanic on the server without adding goals to mobs.
 *
 * <p>Work happens on an interval from the players: every {@code packHuntCheckTicks}, each
 * player has the wild wolves, foxes and hoglins within {@code packHuntQueryRadius} queried
 * in one bounded box, capped at the {@code maxAffectedHunters} nearest per player. Each
 * hunter's target is then read from the entity without another query. A hunter whose
 * target is an {@code Animal} of an allowed prey type makes one bounded query around the
 * prey for same-type wild hunters sharing that target within the pack radius for its
 * level, capped at the pack hunter cap. A pack of at least two hunters forms, and the one
 * nearest the prey takes the cut-off role: it moves through its own navigation at
 * {@code packHuntSpeed} to a point {@code packHuntInterceptDistance} blocks from the prey
 * on the far side from its nearest pack-mate, or the next safe candidate around the prey
 * when that point is dangerous. Within melee distance steering stops and vanilla attack
 * takes over. Tamed wolves never join. The mechanic yields to other behaviours and to
 * running vanilla attack or panic goals, never sets or clears a target, and changes no
 * attribute. No scan of loaded mobs and no per-tick work is made.
 */
public final class PackHuntManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private PackHuntManager() {
	}

	/** Registers the tick, death, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(PackHuntManager::onServerTick);
			ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
				MinecraftServer server = level.getServer();
				if (server != null) {
					BINDING.onEntityGone(server, entity.getUUID());
				}
			});
			ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
				MinecraftServer server = entity.level().getServer();
				if (server != null) {
					BINDING.onEntityGone(server, entity.getUUID());
				}
			});
			ServerLifecycleEvents.SERVER_STOPPED.register(BINDING::drop);
		}
	}

	/** Whether the hunter is cutting off prey right now. Cheap: one map lookup. */
	public static boolean isCuttingOff(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(mob.getUUID());
	}

	/** The pressure level the hunter's current cut-off started with, or 0 when it is not cutting off. */
	public static int cuttingOffLevel(LivingEntity mob) {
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

	/** The cut-off point the hunter is moving to now, or null when it is not cutting off or no point was safe. */
	public static PackHuntRules.Point cutOffPoint(LivingEntity mob) {
		if (mob == null) {
			return null;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return null;
		}
		Active active = BINDING.state(server).active.get(mob.getUUID());
		return active == null ? null : active.target;
	}

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		PackHuntTuning tuning = PackHuntTuning.from(ConfigManager.config());
		state.nextCheckTime = now + tuning.checkTicks();
		if (!tuning.enabled()) {
			stopAll(state);
			return;
		}
		SafePathingTuning safeTuning = SafePathingTuning.from(ConfigManager.config());

		Set<UUID> handled = new HashSet<>();
		updateActive(server, state, tuning, safeTuning, now, handled);
		queryPlayers(server, state, tuning, safeTuning, now, handled);
	}

	/** Re-checks every cut-off hunter: end conditions and the cut-off point on the same interval. */
	private static void updateActive(MinecraftServer server, ServerState state, PackHuntTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> handled) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Mob mob = active.mob;

			boolean inLevel = mob.level().getServer() == server && mob.level() instanceof ServerLevel;
			boolean alive = mob.isAlive() && !mob.isRemoved();
			boolean hasTarget = alive && inLevel && hasValidTarget(mob);
			LivingEntity target = hasTarget ? mob.getTarget() : null;
			boolean validPrey = hasTarget && isPreyTarget(target, tuning);
			boolean tamed = alive && inLevel && isTamed(mob);
			boolean yielding = alive && inLevel && isYielding(mob, now);
			boolean vanillaBusy = false;
			boolean packFormed = false;
			boolean cutOff = false;
			double distance = Double.POSITIVE_INFINITY;
			PackHuntRules.Selection selection = null;

			if (hasTarget && validPrey && !tamed && !yielding) {
				ServerLevel level = (ServerLevel) mob.level();
				distance = mob.distanceTo(target);
				selection = selectPack(level, mob, target, active.level, tuning);
				packFormed = selection.formsPack();
				cutOff = selection.cutOffId() == mob.getId();
				vanillaBusy = mob.isUsingItem() || hasVanillaAttackOrPanicGoal(mob);
			}

			PackHuntEnd end = PackHuntRules.endReason(tuning, alive, inLevel, hasTarget, validPrey, tamed, yielding,
					packFormed, cutOff, distance, vanillaBusy);
			if (end != null) {
				state.active.remove(id);
				handled.add(id);
				if (alive && inLevel && PackHuntRules.stopsNavigation(end)) {
					mob.getNavigation().stop();
				}
				continue;
			}

			handled.add(id);
			List<PackHuntRules.Hunter> others = otherMembers(selection, mob.getId());
			Optional<PackHuntRules.Point> point = chooseInterceptPoint((ServerLevel) mob.level(), mob, target, others,
					tuning, safeTuning);
			if (point.isPresent()) {
				active.target = point.get();
				mob.getNavigation().moveTo(point.get().x(), mob.getY(), point.get().z(), tuning.speed());
			} else {
				active.target = null;
			}
		}
	}

	/** Finds predators near each player, one bounded query per player, capped per player. */
	private static void queryPlayers(MinecraftServer server, ServerState state, PackHuntTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> handled) {
		int radius = tuning.queryRadius();
		double radiusSquared = (double) radius * radius;
		int cap = tuning.maxAffectedHunters();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<Mob> hunters = new ArrayList<>(level.getEntitiesOfClass(Mob.class, box,
					mob -> mob.isAlive() && !mob.isRemoved() && mob.level() == level && isPredator(mob)
							&& !isTamed(mob) && mob.distanceToSqr(player) <= radiusSquared));
			hunters.sort(Comparator.comparingDouble(mob -> mob.distanceToSqr(player)));

			int considered = 0;
			for (Mob hunter : hunters) {
				if (considered >= cap) {
					break;
				}
				UUID id = hunter.getUUID();
				if (handled.contains(id)) {
					continue;
				}
				considered++;
				handled.add(id);
				evaluate(level, hunter, state, tuning, safeTuning, now);
			}
		}
	}

	/** Decides whether one hunter starts cutting off now and moves it to its cut-off point. */
	private static void evaluate(ServerLevel level, Mob hunter, ServerState state, PackHuntTuning tuning,
			SafePathingTuning safeTuning, long now) {
		UUID id = hunter.getUUID();
		if (state.active.containsKey(id)) {
			return;
		}
		String typeId = EntityType.getKey(hunter.getType()).toString();
		if (tuning.isSkipped(typeId) || isTamed(hunter) || !hasValidTarget(hunter)) {
			return;
		}
		LivingEntity target = hunter.getTarget();
		boolean validPrey = isPreyTarget(target, tuning);
		if (!validPrey) {
			return;
		}
		boolean yielding = isYielding(hunter, now);
		boolean vanillaBusy = hunter.isUsingItem() || hasVanillaAttackOrPanicGoal(hunter);
		if (yielding || vanillaBusy) {
			return;
		}
		double distance = hunter.distanceTo(target);
		if (!(distance > PackHuntRules.MELEE_DISTANCE)) {
			return;
		}

		int levelValue = MobDifficulty.level(hunter);
		if (!tuning.activeAt(levelValue)) {
			return;
		}

		PackHuntRules.Selection selection = selectPack(level, hunter, target, levelValue, tuning);
		boolean packFormed = selection.formsPack();
		boolean cutOff = selection.cutOffId() == hunter.getId();
		if (!PackHuntRules.canStart(tuning, levelValue, typeId, validPrey, false, true, packFormed, cutOff, distance,
				yielding, vanillaBusy)) {
			return;
		}

		List<PackHuntRules.Hunter> others = otherMembers(selection, hunter.getId());
		Optional<PackHuntRules.Point> point = chooseInterceptPoint(level, hunter, target, others, tuning, safeTuning);
		if (point.isEmpty()) {
			return;
		}
		if (!DecisionRolls.roll(hunter, DecisionRolls.PACK_HUNT_CUT_OFF,
				ConfigManager.config().get(ConfigOptions.PACK_HUNT_CUT_OFF_CHANCE), now)) {
			return;
		}

		state.active.put(id, new Active(hunter, levelValue, point.get()));
		hunter.getNavigation().moveTo(point.get().x(), hunter.getY(), point.get().z(), tuning.speed());
	}

	/**
	 * One bounded query around the prey for same-type wild hunters sharing that target
	 * within the pack radius for the level, capped at the pack hunter cap. The hunter
	 * itself is included when it qualifies.
	 */
	private static PackHuntRules.Selection selectPack(ServerLevel level, Mob hunter, LivingEntity prey, int levelValue,
			PackHuntTuning tuning) {
		int radius = tuning.radiusFor(levelValue);
		double radiusSquared = (double) radius * radius;
		String hunterTypeId = EntityType.getKey(hunter.getType()).toString();
		String preyTypeId = EntityType.getKey(prey.getType()).toString();
		AABB box = prey.getBoundingBox().inflate(radius);
		List<Mob> found = level.getEntitiesOfClass(Mob.class, box,
				other -> other.isAlive() && !other.isRemoved() && other.level() == level
						&& EntityType.getKey(other.getType()).toString().equals(hunterTypeId)
						&& !isTamed(other) && sharesTarget(other, prey)
						&& horizontalDistanceSq(other.getX(), other.getZ(), prey.getX(),
								prey.getZ()) <= radiusSquared);
		List<PackHuntRules.Hunter> candidates = new ArrayList<>(found.size());
		for (Mob other : found) {
			candidates.add(new PackHuntRules.Hunter(other.getId(), hunterTypeId, other.getX(), other.getZ(), false));
		}
		return PackHuntRules.selectPack(candidates, hunterTypeId, preyTypeId, tuning.preyTypes(), prey.getX(),
				prey.getZ(), radius, tuning.maxHuntersFor(levelValue));
	}

	/**
	 * Chooses the safe cut-off point for the cut-off hunter from the four candidates around
	 * the prey, checking each through the shared danger-aware helper when safe pathing is
	 * on. At most four candidate columns are read.
	 */
	private static Optional<PackHuntRules.Point> chooseInterceptPoint(ServerLevel level, Mob hunter, LivingEntity prey,
			List<PackHuntRules.Hunter> others, PackHuntTuning tuning, SafePathingTuning safeTuning) {
		List<PackHuntRules.Point> candidates = PackHuntRules.candidatePoints(prey.getX(), prey.getZ(), hunter.getX(),
				hunter.getZ(), others, tuning.interceptDistance());
		boolean[] dangerous = null;
		if (safeTuning.enabled()) {
			dangerous = new boolean[candidates.size()];
			for (int i = 0; i < candidates.size(); i++) {
				PackHuntRules.Point point = candidates.get(i);
				dangerous[i] = SafePathCheck.isDangerous(level, new HidePoint.Point(point.x(), point.z()), hunter.getY(),
						safeTuning.maxDrop());
			}
		}
		return PackHuntRules.safeInterceptPoint(candidates, dangerous);
	}

	private static List<PackHuntRules.Hunter> otherMembers(PackHuntRules.Selection selection, int hunterId) {
		if (selection == null) {
			return List.of();
		}
		List<PackHuntRules.Hunter> others = new ArrayList<>();
		for (PackHuntRules.Hunter member : selection.members()) {
			if (member.id() != hunterId) {
				others.add(member);
			}
		}
		return others;
	}

	private static boolean isPredator(Mob mob) {
		return mob instanceof Wolf || mob instanceof Fox || mob instanceof Hoglin;
	}

	/** A tamed wolf or other owned pet never joins a pack. */
	private static boolean isTamed(Mob mob) {
		if (mob instanceof TamableAnimal tamable && tamable.isTame()) {
			return true;
		}
		return mob instanceof OwnableEntity ownable && ownable.getOwner() != null;
	}

	private static boolean hasValidTarget(Mob mob) {
		LivingEntity target = mob.getTarget();
		return target != null && target.isAlive() && !target.isRemoved() && target.level() == mob.level();
	}

	private static boolean isPreyTarget(LivingEntity target, PackHuntTuning tuning) {
		return target instanceof Animal && tuning.isPrey(EntityType.getKey(target.getType()).toString());
	}

	private static boolean sharesTarget(Mob other, LivingEntity target) {
		LivingEntity otherTarget = other.getTarget();
		return otherTarget != null && otherTarget.getUUID().equals(target.getUUID());
	}

	private static double horizontalDistanceSq(double x, double z, double otherX, double otherZ) {
		double dx = x - otherX;
		double dz = z - otherZ;
		return dx * dx + dz * dz;
	}

	/**
	 * Whether another behaviour owns the hunter now. Retreat and recovery are both covered
	 * by {@link RetreatManager#isRetreating}.
	 */
	private static boolean isYielding(Mob mob, long now) {
		return RetreatManager.isRetreating(mob)
				|| CoverManager.isCoverSteering(mob)
				|| PlaceMemoryManager.isDetouring(mob)
				|| SearchManager.isSearching(mob)
				|| PatrolManager.isPatrolling(mob)
				|| NumbersManager.isBackingOff(mob)
				|| ThreatManager.isHesitating(mob)
				|| ThreatManager.isBackingOff(mob)
				|| KitingManager.isKiting(mob)
				|| SunShelterManager.isSheltering(mob)
				|| ChaseManager.isGivingUp(mob, now)
				|| BreachManager.isBreaching(mob);
	}

	/** Whether a running vanilla attack or panic goal is moving the hunter. */
	private static boolean hasVanillaAttackOrPanicGoal(Mob mob) {
		for (WrappedGoal wrapped : mob.getGoalSelector().getAvailableGoals()) {
			if (!wrapped.isRunning()) {
				continue;
			}
			Goal goal = wrapped.getGoal();
			if (goal instanceof PanicGoal || goal instanceof MeleeAttackGoal) {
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
	}

	/** A cut-off hunter currently being steered. */
	private static final class Active {
		private final Mob mob;
		private final int level;
		private PackHuntRules.Point target;

		private Active(Mob mob, int level, PackHuntRules.Point target) {
			this.mob = mob;
			this.level = level;
			this.target = target;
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

		/** Handles a dead or unloaded hunter: removes it when it was cutting off. */
		void onEntityGone(MinecraftServer server, UUID id) {
			if (server != this.server) {
				return;
			}
			state.active.remove(id);
		}

		void drop(MinecraftServer server) {
			if (server == this.server) {
				this.server = null;
				this.state = new ServerState();
			}
		}
	}
}
