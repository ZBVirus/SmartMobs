package io.github.zbvirus.smartmobs.breach;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import io.github.zbvirus.smartmobs.ambush.AmbushManager;
import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.debug.ModDebug;
import io.github.zbvirus.smartmobs.cover.CoverManager;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.kiting.KitingManager;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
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
 * Runs the "mobbing: breaching obstacles" mechanic on the server without adding goals to
 * mobs or creating an explosion itself.
 *
 * <p>Work happens on an interval from the players: every {@code breachCheckTicks}, each
 * player has the monsters targeting it within {@code breachQueryRadius} queried in one
 * bounded box, used both to find the creepers to consider (capped at the nearest
 * {@code maxAffectedCreepers} per player per pass) and to test whether any of them can see
 * the player. The target position is the player's current eye position when seen, or the
 * freshest last-seen position stored in the mob memory of any record for that player when
 * not seen and still within {@code breachLastSeenSeconds}. Active breachers are re-checked
 * from a small per-server active set on the same pass.
 *
 * <p>A creeper starts an order only with a living leader zombie within
 * {@code breachLeaderRadius}, at least {@code breachMinGroup} non-skipped monsters
 * (counting the creeper) sharing its player target within {@code breachGroupRadius}, and a
 * breakable first collidable block between its eye and the target position within
 * {@code breachRadius}. It moves through its own navigation at {@code breachSpeed} toward
 * the obstacle face until within {@link BreachRules#IGNITE_DISTANCE} blocks, then starts
 * the creeper's own vanilla fuse and waits for it. The mod never creates an explosion,
 * changes the fuse or explosion power, or stops a fuse already running. While breaching the
 * creeper is marked so the other steering mechanics leave it alone.
 *
 * <p>Cost, worst case per pass: one bounded box query per player (radius
 * {@code breachQueryRadius}, up to the monsters targeting that player inside it), then for
 * each considered or active creeper one bounded group query (radius {@code breachGroupRadius}),
 * one bounded leader query (radius {@code breachLeaderRadiusHigh}) and one block-collider
 * raycast of at most {@code breachRadiusHigh} blocks. Nothing runs per tick and no scan of
 * loaded mobs is made.
 */
public final class BreachManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();
	private static final double EPSILON = 1.0e-6;

	private BreachManager() {
	}

	/** Registers the tick, death, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(BreachManager::onServerTick);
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

	/** Whether the entity is moving to breach or waiting on its fuse under a leader's order right now. */
	public static boolean isBreaching(Entity entity) {
		if (entity == null) {
			return false;
		}
		MinecraftServer server = entity.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(entity.getUUID());
	}

	/** The pressure level the entity's current breaching order started with, or 0 when it is not breaching. */
	public static int breachingLevel(Entity entity) {
		if (entity == null) {
			return 0;
		}
		MinecraftServer server = entity.level().getServer();
		if (server == null) {
			return 0;
		}
		Active active = BINDING.state(server).active.get(entity.getUUID());
		return active == null ? 0 : active.level;
	}

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		BreachTuning tuning = BreachTuning.from(ConfigManager.config());
		state.nextCheckTime = now + tuning.checkTicks();
		if (!tuning.enabled()) {
			stopAll(state);
			return;
		}

		Map<UUID, PlayerTarget> targets = new HashMap<>();
		List<Candidate> candidates = new ArrayList<>();
		queryPlayers(server, state, tuning, now, targets, candidates);
		updateActive(server, state, tuning, now, targets);
		evaluateCandidates(server, state, tuning, now, targets, candidates);
	}

	/**
	 * One bounded query per player: the monsters targeting that player within the query
	 * radius. The same result decides whether any of them sees the player, the target
	 * position, and the nearest creepers up to the cap.
	 */
	private static void queryPlayers(MinecraftServer server, ServerState state, BreachTuning tuning, long now,
			Map<UUID, PlayerTarget> targets, List<Candidate> candidates) {
		int radius = tuning.queryRadius();
		double radiusSquared = (double) radius * radius;
		int cap = tuning.maxAffectedCreepers();
		MemoryStore memory = MemoryStore.of(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<Monster> monsters = new ArrayList<>(level.getEntitiesOfClass(Monster.class, box,
					monster -> monster.isAlive() && !monster.isRemoved() && monster.level() == level
							&& monster.getTarget() == player && monster.distanceToSqr(player) <= radiusSquared));
			boolean seen = false;
			for (Monster monster : monsters) {
				if (monster.hasLineOfSight(player)) {
					seen = true;
					break;
				}
			}

			BreachRules.Point current = new BreachRules.Point(player.getX(), player.getEyeY(), player.getZ());
			MemoryStore.LastSeen lastSeen = seen ? null : memory.lastSeen(player.getUUID());
			BreachRules.Point lastSeenPoint = lastSeen == null ? null
					: new BreachRules.Point(lastSeen.position().getX() + 0.5,
							lastSeen.position().getY() + BreachRules.PLAYER_EYE_HEIGHT,
							lastSeen.position().getZ() + 0.5);
			Optional<BreachRules.Point> target = BreachRules.chooseTarget(seen, current, lastSeen != null,
					lastSeenPoint, lastSeen == null ? 0L : lastSeen.time(), now, tuning.lastSeenSeconds());
			BlockPos feet = target.isEmpty() ? null
					: seen ? player.blockPosition()
							: (lastSeen == null ? null : lastSeen.position());
			PlayerTarget playerTarget = new PlayerTarget(target, feet);
			targets.put(player.getUUID(), playerTarget);
			if (target.isEmpty()) {
				continue;
			}

			List<Creeper> creepers = new ArrayList<>();
			for (Monster monster : monsters) {
				if (monster instanceof Creeper creeper && !state.active.containsKey(creeper.getUUID())) {
					creepers.add(creeper);
				}
			}
			creepers.sort(Comparator.comparingDouble(creeper -> creeper.distanceToSqr(player)));
			int considered = 0;
			for (Creeper creeper : creepers) {
				if (considered >= cap) {
					break;
				}
				considered++;
				candidates.add(new Candidate(creeper, player));
			}
		}
	}

	/** Re-checks every active breaching creeper and advances its order. */
	private static void updateActive(MinecraftServer server, ServerState state, BreachTuning tuning, long now,
			Map<UUID, PlayerTarget> targets) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Creeper creeper = active.creeper;

			boolean inLevel = creeper.level().getServer() == server && creeper.level() instanceof ServerLevel;
			boolean alive = creeper.isAlive() && !creeper.isRemoved();
			if (!inLevel || !alive || !tuning.enabled()) {
				endOrder(state, id, active, false);
				continue;
			}

			if (active.phase == BreachRules.OrderPhase.FUSE) {
				BreachRules.OrderStep step = BreachRules.nextStep(active.phase, tuning.enabled(), alive, inLevel, true,
						true, true, 0.0);
				if (step == BreachRules.OrderStep.STOP) {
					endOrder(state, id, active, true);
				}
				continue;
			}

			ServerLevel level = (ServerLevel) creeper.level();
			boolean mobGriefing = level.getGameRules().get(GameRules.MOB_GRIEFING);
			LivingEntity rawTarget = creeper.getTarget();
			boolean hasTarget = rawTarget instanceof Player player && validTarget(creeper, player)
					&& player.getUUID().equals(active.targetId);
			PlayerTarget playerTarget = hasTarget ? targets.get(active.targetId) : null;
			boolean targetResolved = playerTarget != null && playerTarget.point().isPresent();
			boolean leaderNearby = hasTarget && hasLeader(level, creeper, active.level, tuning);
			int groupSize = hasTarget && rawTarget != null
					? countGroup(level, creeper, rawTarget, active.level, tuning)
					: 0;
			Optional<Obstacle> obstacle = targetResolved
					? findObstacle(level, creeper, playerTarget.point().get(), playerTarget.feet(), active.level,
							tuning)
					: Optional.empty();
			boolean conditions = hasTarget && targetResolved && leaderNearby && groupSize >= tuning.minGroup()
					&& !otherSteering(creeper, now);
			if (obstacle.isPresent()) {
				active.obstaclePos = obstacle.get().pos();
			}
			BreachRules.OrderStep step = BreachRules.nextStep(active.phase, tuning.enabled(), alive, inLevel,
					mobGriefing, conditions, obstacle.isPresent(),
					obstacle.isPresent() ? obstacle.get().distance() : Double.POSITIVE_INFINITY);
			switch (step) {
				case STOP -> endOrder(state, id, active, active.phase == BreachRules.OrderPhase.APPROACH);
				case APPROACH -> {
					Obstacle next = obstacle.get();
					creeper.getNavigation().moveTo(next.moveX(), creeper.getY(), next.moveZ(), tuning.speed());
				}
				case IGNITE -> ignite(creeper, active, now);
				case WAIT_FUSE -> {
				}
			}
		}
	}

	/** Evaluates the creepers found near the players and starts new orders. */
	private static void evaluateCandidates(MinecraftServer server, ServerState state, BreachTuning tuning, long now,
			Map<UUID, PlayerTarget> targets, List<Candidate> candidates) {
		for (Candidate candidate : candidates) {
			Creeper creeper = candidate.creeper;
			UUID id = creeper.getUUID();
			if (state.active.containsKey(id)) {
				continue;
			}
			if (!(creeper.level() instanceof ServerLevel level)) {
				continue;
			}
			String typeId = EntityType.getKey(creeper.getType()).toString();
			if (tuning.isSkipped(typeId)) {
				continue;
			}
			int levelValue = MobDifficulty.level(creeper);
			if (!tuning.activeAt(levelValue)) {
				continue;
			}
			Player player = candidate.player();
			if (!validTarget(creeper, player) || creeper.getTarget() != player) {
				continue;
			}
			PlayerTarget playerTarget = targets.get(player.getUUID());
			if (playerTarget == null || playerTarget.point().isEmpty()) {
				continue;
			}
			boolean otherSteering = otherSteering(creeper, now);
			if (otherSteering) {
				continue;
			}
			boolean leaderNearby = hasLeader(level, creeper, levelValue, tuning);
			int groupSize = countGroup(level, creeper, player, levelValue, tuning);
			Optional<Obstacle> obstacle = findObstacle(level, creeper, playerTarget.point().get(), playerTarget.feet(),
					levelValue, tuning);
			boolean mobGriefing = level.getGameRules().get(GameRules.MOB_GRIEFING);
			if (!BreachRules.canStart(tuning, levelValue, typeId, false, leaderNearby, groupSize, true, true,
					obstacle.isPresent(), otherSteering, mobGriefing)) {
				continue;
			}
			if (!DecisionRolls.roll(creeper, DecisionRolls.BREACH_ORDER,
					ConfigManager.config().get(ConfigOptions.BREACH_ORDER_CHANCE), now)) {
				continue;
			}
			Active active = new Active(creeper, player.getUUID(), levelValue, obstacle.get().pos());
			state.active.put(id, active);
			suspendMove(active);
			BlockPos obstaclePos = obstacle.get().pos();
			ModDebug.decision(creeper, "breach", "breach order: obstacle (" + obstaclePos.getX() + ", " + obstaclePos.getY()
					+ ", " + obstaclePos.getZ() + ")", now);
			if (obstacle.get().distance() <= BreachRules.IGNITE_DISTANCE) {
				ignite(creeper, active, now);
			} else {
				Obstacle next = obstacle.get();
				creeper.getNavigation().moveTo(next.moveX(), creeper.getY(), next.moveZ(), tuning.speed());
			}
		}
	}

	/** Starts the creeper's own vanilla fuse and moves the order to its waiting phase. */
	private static void ignite(Creeper creeper, Active active, long now) {
		creeper.getNavigation().stop();
		creeper.ignite();
		active.phase = BreachRules.OrderPhase.FUSE;
		BlockPos pos = active.obstaclePos != null ? active.obstaclePos : creeper.blockPosition();
		ModDebug.decision(creeper, "breach", "breach fuse started at (" + pos.getX() + ", " + pos.getY() + ", "
				+ pos.getZ() + ")", now);
	}

	/** Stops one breaching order and returns the creeper to its vanilla behaviour. */
	private static void endOrder(ServerState state, UUID id, Active active, boolean stopNavigation) {
		state.active.remove(id);
		restoreMove(active);
		Creeper creeper = active.creeper;
		if (stopNavigation && creeper.isAlive() && !creeper.isRemoved()) {
			creeper.getNavigation().stop();
		}
	}

	private static void suspendMove(Active active) {
		if (!active.suspendedMove) {
			active.creeper.getGoalSelector().setControlFlag(Goal.Flag.MOVE, false);
			active.suspendedMove = true;
		}
	}

	private static void restoreMove(Active active) {
		if (active.suspendedMove) {
			active.creeper.getGoalSelector().setControlFlag(Goal.Flag.MOVE, true);
			active.suspendedMove = false;
		}
	}

	private static boolean validTarget(Mob mob, Player player) {
		return player.isAlive() && !player.isRemoved() && player.level() == mob.level();
	}

	private static boolean sharesTarget(Monster other, LivingEntity target) {
		LivingEntity otherTarget = other.getTarget();
		return otherTarget != null && otherTarget.getUUID().equals(target.getUUID());
	}

	/** Counts the non-skipped monsters sharing the target within the group radius, including the creeper. */
	private static int countGroup(ServerLevel level, Creeper creeper, LivingEntity target, int levelValue,
			BreachTuning tuning) {
		int radius = tuning.groupRadius();
		double radiusSquared = (double) radius * radius;
		AABB box = creeper.getBoundingBox().inflate(radius);
		String creeperType = EntityType.getKey(creeper.getType()).toString();
		List<Monster> found = level.getEntitiesOfClass(Monster.class, box,
				other -> other.isAlive() && !other.isRemoved() && other.level() == level
						&& other.distanceToSqr(creeper) <= radiusSquared && sharesTarget(other, target)
						&& !tuning.isSkipped(EntityType.getKey(other.getType()).toString()));
		int count = 0;
		boolean selfSeen = false;
		for (Monster other : found) {
			count++;
			if (other == creeper) {
				selfSeen = true;
			}
		}
		if (!selfSeen && !tuning.isSkipped(creeperType)) {
			count++;
		}
		return count;
	}

	/** One bounded query for a living, non-skipped leader within the radius for the level. */
	private static boolean hasLeader(ServerLevel level, Mob mob, int levelValue, BreachTuning tuning) {
		int radius = tuning.leaderRadiusFor(levelValue);
		double radiusSquared = (double) radius * radius;
		AABB box = mob.getBoundingBox().inflate(radius);
		List<Zombie> leaders = level.getEntitiesOfClass(Zombie.class, box,
				zombie -> zombie.isAlive() && !zombie.isRemoved() && zombie.distanceToSqr(mob) <= radiusSquared
						&& !tuning.isSkipped(EntityType.getKey(zombie.getType()).toString())
						&& LeaderManager.isLeader(zombie));
		return !leaders.isEmpty();
	}

	/**
	 * The first collidable block on the line from the creeper's eyes toward the target
	 * position, within the breach radius, when that block is breakable at the level. Returns
	 * the distance to its face and a nearby point in front of it for the creeper to walk to.
	 */
	private static Optional<Obstacle> findObstacle(ServerLevel level, Creeper creeper, BreachRules.Point target,
			BlockPos targetFeet, int levelValue, BreachTuning tuning) {
		Vec3 from = creeper.getEyePosition();
		Vec3 to = new Vec3(target.x(), target.y(), target.z());
		double fullDistance = from.distanceTo(to);
		if (fullDistance < EPSILON) {
			return Optional.empty();
		}
		int radius = tuning.radiusFor(levelValue);
		if (fullDistance > radius) {
			Vec3 direction = to.subtract(from).scale(radius / fullDistance);
			to = from.add(direction);
		}
		BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
				creeper));
		if (hit.getType() != HitResult.Type.BLOCK) {
			return Optional.empty();
		}
		BlockPos pos = hit.getBlockPos();
		if (!level.isLoaded(pos)) {
			return Optional.empty();
		}
		BlockState state = level.getBlockState(pos);
		BlockPos underTarget = targetFeet == null ? null : targetFeet.below();
		BreachRules.BlockFacts facts = new BreachRules.BlockFacts(state.getBlock().getExplosionResistance(),
				state.isAir(), state.liquid(), state.is(Blocks.BEDROCK), state.is(Blocks.BARRIER),
				state.hasBlockEntity(), pos.equals(creeper.blockPosition()),
				underTarget != null && pos.equals(underTarget));
		if (!BreachRules.blockBreakable(tuning, levelValue, facts)) {
			return Optional.empty();
		}

		Vec3 face = hit.getLocation();
		double distance = from.distanceTo(face);
		Vec3 toward = from.subtract(face);
		double horizontal = Math.hypot(toward.x, toward.z);
		double moveX = face.x;
		double moveZ = face.z;
		if (horizontal > EPSILON) {
			moveX += toward.x / horizontal * 0.75;
			moveZ += toward.z / horizontal * 0.75;
		}
		return Optional.of(new Obstacle(distance, moveX, moveZ, pos));
	}

	/** Whether another steering mechanic currently owns the creeper. */
	private static boolean otherSteering(Mob mob, long now) {
		return RetreatManager.isRetreating(mob) || SearchManager.isSearching(mob) || PatrolManager.isPatrolling(mob)
				|| NumbersManager.isBackingOff(mob) || NumbersManager.isWaiting(mob) || ThreatManager.isHesitating(mob)
				|| ThreatManager.isBackingOff(mob) || KitingManager.isKiting(mob) || CoverManager.isCoverSteering(mob)
				|| SunShelterManager.isSheltering(mob) || PlaceMemoryManager.isDetouring(mob)
				|| AmbushManager.isStalking(mob) || ChaseManager.isGivingUp(mob, now);
	}

	private static void stopAll(ServerState state) {
		for (Active active : state.active.values()) {
			restoreMove(active);
			if (active.creeper.isAlive() && !active.creeper.isRemoved()
					&& active.phase == BreachRules.OrderPhase.APPROACH) {
				active.creeper.getNavigation().stop();
			}
		}
		state.active.clear();
	}

	/** One player's target position for this pass, with the feet block it came from. */
	private record PlayerTarget(Optional<BreachRules.Point> point, BlockPos feet) {
	}

	/** One creeper to consider this pass, with the player target that found it. */
	private record Candidate(Creeper creeper, Player player) {
	}

	/** The breakable block in the way: distance to its face, a point in front and the block position. */
	private record Obstacle(double distance, double moveX, double moveZ, BlockPos pos) {
	}

	/** One breaching order that is currently running. */
	private static final class Active {
		private final Creeper creeper;
		private final UUID targetId;
		private final int level;
		private BlockPos obstaclePos;
		private BreachRules.OrderPhase phase = BreachRules.OrderPhase.APPROACH;
		private boolean suspendedMove;

		private Active(Creeper creeper, UUID targetId, int level, BlockPos obstaclePos) {
			this.creeper = creeper;
			this.targetId = targetId;
			this.level = level;
			this.obstaclePos = obstaclePos;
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

		void remove(MinecraftServer server, UUID id) {
			if (server != this.server) {
				return;
			}
			Active active = state.active.remove(id);
			if (active != null) {
				restoreMove(active);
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
