package io.github.zbvirus.smartmobs.flank;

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
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedCrossbowAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Monster;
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
import io.github.zbvirus.smartmobs.reinforcements.LeaderManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.state.DecisionRolls;
import io.github.zbvirus.smartmobs.sun.SunShelterManager;
import io.github.zbvirus.smartmobs.threat.ThreatManager;

/**
 * Runs the "flanking and encircling" mechanic on the server without adding goals to mobs.
 *
 * <p>Work happens on an interval from the players: every {@code flankCheckTicks}, each
 * player has the monsters with a target within {@code flankQueryRadius} queried in one
 * bounded box, and at most the {@code maxAffectedMonsters} nearest per player are
 * evaluated. A small per-server active set holds the flankers currently being steered and
 * re-checks them on the same pass. Each candidate or active monster makes one bounded
 * query around its target, covering both the monsters sharing that target within
 * {@code flankRadius} and a living leader within the leader radius for its level. Monsters
 * sharing the target are ordered nearest the target first and capped at
 * {@code maxFlankers} ({@code maxFlankersHigh} from the second level step); the first slot
 * aims along the straight line, the next at +90/-90 degrees, then +45/-45, then
 * +135/-135 and so on, drawn from {@code flankAngleSpread}. Each flanker moves through its
 * own navigation at {@code flankSpeed} toward its approach point at melee distance around
 * the target; when that point is dangerous by the shared danger-aware check the next flank
 * angle is tried, and when none is safe the monster is not steered that pass. The
 * mechanic yields to other behaviours and to vanilla attack and panic goals, never sets or
 * clears a target, and changes no attribute. Nothing runs per tick and no scan of loaded
 * mobs is made.
 */
public final class FlankManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private FlankManager() {
	}

	/** Registers the tick, death, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(FlankManager::onServerTick);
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

	/** Whether the monster is being steered by flanking right now. Cheap: one map lookup. */
	public static boolean isFlanking(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(mob.getUUID());
	}

	/** The pressure level the monster's current flanking started with, or 0 when it is not steered. */
	public static int flankingLevel(LivingEntity mob) {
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

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		FlankTuning tuning = FlankTuning.from(ConfigManager.config());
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

	/** Re-checks every monster being steered: end conditions and the approach point on the same interval. */
	private static void updateActive(MinecraftServer server, ServerState state, FlankTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> handled) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Mob mob = active.mob;

			boolean inLevel = mob.level().getServer() == server && mob.level() instanceof ServerLevel;
			boolean alive = mob.isAlive() && !mob.isRemoved();
			boolean hasTarget = alive && inLevel && hasValidTarget(mob);
			boolean yielding = alive && inLevel && isYielding(mob, now);
			boolean hasLeader = false;
			boolean selected = false;
			SelectionInfo selectionInfo = null;
			double distance = Double.POSITIVE_INFINITY;
			boolean vanillaBusy = false;

			if (hasTarget && !yielding) {
				ServerLevel level = (ServerLevel) mob.level();
				LivingEntity target = mob.getTarget();
				distance = mob.distanceTo(target);
				Group group = selectGroup(level, target, active.level, tuning);
				hasLeader = group.leaderId() != null;
				selected = group.selection().contains(mob.getId());
				selectionInfo = new SelectionInfo(group.selection(), group.leaderId());
				vanillaBusy = mob.isUsingItem() || hasVanillaAttackOrPanicGoal(mob);
			}

			FlankEnd end = FlankRules.endReason(tuning, alive, inLevel, hasTarget, hasLeader, selected, yielding,
					distance, vanillaBusy);
			if (end != null) {
				state.active.remove(id);
				handled.add(id);
				if (alive && inLevel && FlankRules.stopsNavigation(end)) {
					mob.getNavigation().stop();
				}
				continue;
			}

			handled.add(id);
			active.leaderId = selectionInfo.leaderId();
			int slot = selectionInfo.selection().slotOf(mob.getId());
			Optional<FlankRules.Point> point = chooseApproachPoint((ServerLevel) mob.level(), mob, mob.getTarget(), slot,
					active.level, tuning, safeTuning);
			if (point.isEmpty()) {
				continue;
			}
			mob.getNavigation().moveTo(point.get().x(), mob.getY(), point.get().z(), tuning.speed());
		}
	}

	/** Finds monsters with a target near each player, one bounded query per player, capped per player. */
	private static void queryPlayers(MinecraftServer server, ServerState state, FlankTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> handled) {
		int radius = tuning.queryRadius();
		double radiusSquared = (double) radius * radius;
		int cap = tuning.maxAffectedMonsters();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<Monster> monsters = new ArrayList<>(level.getEntitiesOfClass(Monster.class, box,
					monster -> monster.isAlive() && !monster.isRemoved() && monster.level() == level
							&& hasValidTarget(monster) && monster.distanceToSqr(player) <= radiusSquared));
			monsters.sort(Comparator.comparingDouble(monster -> monster.distanceToSqr(player)));

			int considered = 0;
			for (Monster monster : monsters) {
				if (considered >= cap) {
					break;
				}
				UUID id = monster.getUUID();
				if (handled.contains(id)) {
					continue;
				}
				considered++;
				handled.add(id);
				evaluate(level, monster, state, tuning, safeTuning, now);
			}
		}
	}

	/** Decides whether one monster starts flanking now and moves it to its approach point. */
	private static void evaluate(ServerLevel level, Monster monster, ServerState state, FlankTuning tuning,
			SafePathingTuning safeTuning, long now) {
		UUID id = monster.getUUID();
		if (state.active.containsKey(id)) {
			return;
		}
		String typeId = EntityType.getKey(monster.getType()).toString();
		if (tuning.isSkipped(typeId)) {
			return;
		}
		if (!hasValidTarget(monster)) {
			return;
		}
		boolean yielding = isYielding(monster, now);
		boolean vanillaBusy = monster.isUsingItem() || hasVanillaAttackOrPanicGoal(monster);
		LivingEntity target = monster.getTarget();
		double distance = monster.distanceTo(target);
		if (yielding || vanillaBusy || !(distance > FlankRules.MELEE_DISTANCE)) {
			return;
		}

		int levelValue = MobDifficulty.level(monster);
		if (!tuning.activeAt(levelValue)) {
			return;
		}

		Group group = selectGroup(level, target, levelValue, tuning);
		boolean hasLeader = group.leaderId() != null;
		boolean selected = group.selection().contains(monster.getId());
		if (!FlankRules.canStart(tuning, levelValue, typeId, true, hasLeader, selected, distance, yielding,
				vanillaBusy)) {
			return;
		}
		if (!DecisionRolls.roll(monster, DecisionRolls.FLANK_START,
				ConfigManager.config().get(ConfigOptions.FLANK_START_CHANCE), now)) {
			return;
		}
		int slot = group.selection().slotOf(monster.getId());
		Optional<FlankRules.Point> point = chooseApproachPoint(level, monster, target, slot, levelValue, tuning,
				safeTuning);
		if (point.isEmpty()) {
			return;
		}

		state.active.put(id, new Active(monster, levelValue, group.leaderId()));
		monster.getNavigation().moveTo(point.get().x(), monster.getY(), point.get().z(), tuning.speed());
	}

	/**
	 * One bounded query around the target: the monsters sharing that target within
	 * {@code flankRadius} and the nearest living leader within the leader radius for the
	 * level. Skipped types are left out of both.
	 */
	private static Group selectGroup(ServerLevel level, LivingEntity target, int levelValue, FlankTuning tuning) {
		int leaderRadius = tuning.leaderRadiusFor(levelValue);
		int queryRadius = Math.max(tuning.flankRadius(), leaderRadius);
		double queryRadiusSquared = (double) queryRadius * queryRadius;
		double flankRadiusSquared = (double) tuning.flankRadius() * tuning.flankRadius();
		double leaderRadiusSquared = (double) leaderRadius * leaderRadius;
		AABB box = target.getBoundingBox().inflate(queryRadius);
		List<Monster> found = level.getEntitiesOfClass(Monster.class, box,
				other -> other.isAlive() && !other.isRemoved() && other.level() == level
						&& other.distanceToSqr(target) <= queryRadiusSquared);
		List<FlankRules.Member> candidates = new ArrayList<>(found.size());
		Monster nearestLeader = null;
		double nearestLeaderSquared = Double.POSITIVE_INFINITY;
		for (Monster other : found) {
			String typeId = EntityType.getKey(other.getType()).toString();
			if (tuning.isSkipped(typeId)) {
				continue;
			}
			double distanceSquared = other.distanceToSqr(target);
			if (distanceSquared <= flankRadiusSquared && sharesTarget(other, target)) {
				candidates.add(new FlankRules.Member(other.getId(), other.getX(), other.getZ()));
			}
			if (distanceSquared <= leaderRadiusSquared && LeaderManager.isLeader(other)
					&& distanceSquared < nearestLeaderSquared) {
				nearestLeaderSquared = distanceSquared;
				nearestLeader = other;
			}
		}
		FlankRules.Selection selection = FlankRules.selectGroup(candidates, target.getX(), target.getZ(),
				tuning.maxFlankersFor(levelValue));
		return new Group(selection, nearestLeader == null ? null : nearestLeader.getUUID());
	}

	/**
	 * Chooses the safe approach point for one flanker, checking the candidate flank angles
	 * through the shared danger-aware helper when safe pathing is on. At most
	 * {@code maxFlankersFor(level)} columns are read.
	 */
	private static Optional<FlankRules.Point> chooseApproachPoint(ServerLevel level, Mob mob, LivingEntity target,
			int slot, int levelValue, FlankTuning tuning, SafePathingTuning safeTuning) {
		int slotCount = tuning.maxFlankersFor(levelValue);
		boolean[] dangerous = null;
		if (safeTuning.enabled()) {
			dangerous = new boolean[slotCount];
			List<FlankRules.Point> candidates = FlankRules.candidatePoints(target.getX(), target.getZ(), mob.getX(),
					mob.getZ(), slotCount, tuning.angleSpread());
			for (int i = 0; i < slotCount; i++) {
				FlankRules.Point point = candidates.get(i);
				dangerous[i] = SafePathCheck.isDangerous(level, new HidePoint.Point(point.x(), point.z()), mob.getY(),
						safeTuning.maxDrop());
			}
		}
		return FlankRules.safeApproachPoint(target.getX(), target.getZ(), mob.getX(), mob.getZ(), slot, slotCount,
				tuning.angleSpread(), dangerous);
	}

	private static boolean hasValidTarget(Mob mob) {
		LivingEntity target = mob.getTarget();
		return target != null && target.isAlive() && !target.isRemoved() && target.level() == mob.level();
	}

	private static boolean sharesTarget(Monster other, LivingEntity target) {
		LivingEntity otherTarget = other.getTarget();
		return otherTarget != null && otherTarget.getUUID().equals(target.getUUID());
	}

	/**
	 * Whether another behaviour owns the monster now. Retreat and recovery are both
	 * covered by {@link RetreatManager#isRetreating}.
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

	/** Whether a running vanilla attack or panic goal is moving the monster. */
	private static boolean hasVanillaAttackOrPanicGoal(Mob mob) {
		for (WrappedGoal wrapped : mob.getGoalSelector().getAvailableGoals()) {
			if (!wrapped.isRunning()) {
				continue;
			}
			Goal goal = wrapped.getGoal();
			if (goal instanceof PanicGoal || goal instanceof MeleeAttackGoal || goal instanceof RangedAttackGoal
					|| goal instanceof RangedBowAttackGoal<?> || goal instanceof RangedCrossbowAttackGoal<?>) {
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

	/** The result of one query around the target: the selected flankers and the nearest leader, if any. */
	private record Group(FlankRules.Selection selection, UUID leaderId) {
	}

	/** The parts of a group query the active update needs after the end checks. */
	private record SelectionInfo(FlankRules.Selection selection, UUID leaderId) {
	}

	/** A flanker currently being steered. */
	private static final class Active {
		private final Mob mob;
		private final int level;
		private UUID leaderId;

		private Active(Mob mob, int level, UUID leaderId) {
			this.mob = mob;
			this.level = level;
			this.leaderId = leaderId;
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

		/**
		 * Handles a dead or unloaded entity: removes it when it was a flanker and stops the
		 * group at once when it was the leader of any active flankers.
		 */
		void onEntityGone(MinecraftServer server, UUID id) {
			if (server != this.server) {
				return;
			}
			state.active.remove(id);
			for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
				Active active = entry.getValue();
				if (id.equals(active.leaderId)) {
					state.active.remove(entry.getKey());
					Mob mob = active.mob;
					if (!mob.isRemoved() && mob.isAlive()) {
						mob.getNavigation().stop();
					}
				}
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
