package io.github.zbvirus.smartmobs.dodge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedCrossbowAttackGoal;
import net.minecraft.world.entity.ai.goal.SpearUseGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.flee.HidePoint;
import io.github.zbvirus.smartmobs.flee.SafePathCheck;
import io.github.zbvirus.smartmobs.flee.SafePathingTuning;
import io.github.zbvirus.smartmobs.kiting.KitingManager;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;
import io.github.zbvirus.smartmobs.patrol.PatrolManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.sun.SunShelterManager;
import io.github.zbvirus.smartmobs.threat.ThreatManager;

/**
 * Runs the "dodging projectiles" mechanic (MECHANICS.md 4.12) on the server without adding
 * goals to mobs or altering projectiles.
 *
 * <p>Work happens on an interval from the players: every {@code dodgeCheckTicks}, each
 * player has the moving projectiles within {@code dodgeQueryRadius} queried in one bounded
 * box, and at most the nearest {@code maxProjectiles} per player are considered. For each
 * projectile the straight path over the next {@code dodgeLookaheadTicks} is predicted from
 * its current velocity, and one bounded query around that path finds at most the
 * {@code maxDodgingMobs} nearest monsters. A monster that is targeted is rolled once for
 * this projectile: when the level allows it, it is off cooldown and the roll succeeds, it
 * sidesteps {@code dodgeDistance} blocks perpendicular to the projectile's horizontal
 * direction, through its own navigation at the {@code dodgeSpeed} multiplier, toward the
 * side whose destination passes the shared danger-aware check. When both sides are unsafe it
 * does not dodge. Each monster has a per-server cooldown of {@code dodgeCooldownTicks}. It
 * never sets or clears a target, never changes an attribute, sound or projectile, and does
 * not fight vanilla attack or panic goals. No goal is added and nothing runs per tick.
 */
public final class DodgeManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();
	private static final double ARRIVAL_DISTANCE = 0.35;

	private DodgeManager() {
	}

	/** Registers the tick, death, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(DodgeManager::onServerTick);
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

	/** Whether the monster is dodging right now. Cheap: one map lookup, no entity query and no config read. */
	public static boolean isDodging(Mob mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(mob.getUUID());
	}

	/** The pressure level the monster's current dodge started with, or 0 when it is not dodging. */
	public static int dodgeLevel(Mob mob) {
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

	/** The sidestep destination of the monster's current dodge, or null when it is not dodging. */
	public static DodgeRules.Destination dodgeDestination(Mob mob) {
		if (mob == null) {
			return null;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return null;
		}
		Active active = BINDING.state(server).active.get(mob.getUUID());
		return active == null ? null : new DodgeRules.Destination(active.targetX, active.targetZ, active.side);
	}

	/** The game time at which the monster's dodge cooldown ends, or 0 when it has none. */
	public static long cooldownUntil(Mob mob) {
		if (mob == null) {
			return 0;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return 0;
		}
		Record record = BINDING.state(server).records.get(mob.getUUID());
		return record == null ? 0 : record.cooldownUntil;
	}

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		DodgeTuning tuning = DodgeTuning.from(ConfigManager.config());
		state.nextCheckTime = now + tuning.checkTicks();
		if (!tuning.enabled()) {
			stopAll(state);
			return;
		}
		SafePathingTuning safeTuning = SafePathingTuning.from(ConfigManager.config());

		updateActive(server, state, tuning, now);
		queryPlayers(server, state, tuning, safeTuning, now);
	}

	/** Re-checks every active dodge and ends it when another behaviour takes over or it arrives. */
	private static void updateActive(MinecraftServer server, ServerState state, DodgeTuning tuning, long now) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Mob mob = active.mob;

			boolean inLevel = mob.level().getServer() == server && mob.level() instanceof ServerLevel;
			boolean alive = mob.isAlive() && !mob.isRemoved();
			boolean retreating = alive && RetreatManager.isRetreating(mob);
			boolean recovering = alive && RetreatManager.isRecovering(mob);
			boolean searching = alive && SearchManager.isSearching(mob);
			boolean patrolling = alive && PatrolManager.isPatrolling(mob);
			boolean backingOff = alive && (NumbersManager.isBackingOff(mob) || ThreatManager.isBackingOff(mob));
			boolean hesitating = alive && ThreatManager.isHesitating(mob);
			boolean kiting = alive && KitingManager.isKiting(mob);
			boolean sheltering = alive && SunShelterManager.isSheltering(mob);
			boolean givingUp = alive && ChaseManager.isGivingUp(mob, now);
			boolean vanillaBusy = alive && inLevel && hasVanillaAttackOrPanicGoal(mob);
			boolean reached = !inLevel || mob.getNavigation().isDone()
					|| horizontalDistance(mob.getX(), mob.getZ(), active.targetX, active.targetZ) <= ARRIVAL_DISTANCE;

			DodgeEnd end = DodgeRules.endReason(tuning, alive, inLevel, retreating, recovering, searching, patrolling,
					backingOff, hesitating, kiting, sheltering, givingUp, vanillaBusy, reached);
			if (end != null) {
				state.active.remove(id);
				if (DodgeRules.stopsNavigation(end) && alive && inLevel) {
					mob.getNavigation().stop();
				}
			}
		}
	}

	/** Queries moving projectiles near each player, one bounded query per player and a capped list nearest first. */
	private static void queryPlayers(MinecraftServer server, ServerState state, DodgeTuning tuning,
			SafePathingTuning safeTuning, long now) {
		int radius = tuning.queryRadius();
		int cap = tuning.maxProjectiles();
		double radiusSquared = (double) radius * radius;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<AbstractArrow> projectiles = new ArrayList<>(level.getEntitiesOfClass(AbstractArrow.class, box,
					projectile -> projectile.isAlive() && !projectile.isRemoved()
							&& isMoving(projectile) && projectile.distanceToSqr(player) <= radiusSquared));
			projectiles.sort(Comparator.comparingDouble(projectile -> projectile.distanceToSqr(player)));

			int considered = 0;
			for (AbstractArrow projectile : projectiles) {
				if (considered >= cap) {
					break;
				}
				considered++;
				handleProjectile(state, tuning, safeTuning, now, projectile);
			}
		}
	}

	/** A projectile counts as in flight when it is still moving; stuck arrows have no delta movement. */
	private static boolean isMoving(AbstractArrow projectile) {
		return projectile.getDeltaMovement().lengthSqr() > 1.0e-6;
	}

	/** Predicts one projectile's path, finds the nearest monsters around it and rolls for each targeted one. */
	private static void handleProjectile(ServerState state, DodgeTuning tuning, SafePathingTuning safeTuning,
			long now, AbstractArrow projectile) {
		if (!(projectile.level() instanceof ServerLevel level)) {
			return;
		}
		DodgeGeometry.Vec3 origin = vector(projectile.position());
		DodgeGeometry.Vec3 velocity = vector(projectile.getDeltaMovement());
		int lookahead = tuning.lookaheadTicks();
		DodgeGeometry.Vec3 end = DodgeGeometry.endpoint(origin, velocity, lookahead);
		int queryRadius = Math.max(tuning.radius(), tuning.radiusHigh());
		AABB queryBox = new AABB(Math.min(origin.x(), end.x()) - queryRadius,
				Math.min(origin.y(), end.y()) - queryRadius, Math.min(origin.z(), end.z()) - queryRadius,
				Math.max(origin.x(), end.x()) + queryRadius, Math.max(origin.y(), end.y()) + queryRadius,
				Math.max(origin.z(), end.z()) + queryRadius);

		List<Monster> monsters = new ArrayList<>(level.getEntitiesOfClass(Monster.class, queryBox,
				monster -> monster.isAlive() && !monster.isRemoved()));
		monsters.sort(Comparator.comparingDouble(monster -> monster.distanceToSqr(end.x(), end.y(), end.z())));

		int considered = 0;
		for (Monster monster : monsters) {
			if (considered >= tuning.maxDodgingMobs()) {
				break;
			}
			considered++;
			evaluate(monster, projectile, origin, velocity, tuning, safeTuning, now, state);
		}
	}

	/** Decides whether one monster dodges one projectile now and sends it sideways when it does. */
	private static void evaluate(Monster monster, AbstractArrow projectile, DodgeGeometry.Vec3 origin,
			DodgeGeometry.Vec3 velocity, DodgeTuning tuning, SafePathingTuning safeTuning, long now,
			ServerState state) {
		if (!(monster.level() instanceof ServerLevel level)) {
			return;
		}
		UUID id = monster.getUUID();
		if (state.active.containsKey(id)) {
			return;
		}
		String typeId = EntityType.getKey(monster.getType()).toString();
		if (tuning.isSkipped(typeId)) {
			return;
		}

		Record record = state.records.get(id);
		UUID projectileId = projectile.getUUID();
		if (record != null && projectileId.equals(record.lastProjectile)) {
			return;
		}
		long cooldownUntil = record == null ? 0L : record.cooldownUntil;
		boolean retreating = RetreatManager.isRetreating(monster);
		boolean recovering = RetreatManager.isRecovering(monster);
		boolean searching = SearchManager.isSearching(monster);
		boolean patrolling = PatrolManager.isPatrolling(monster);
		boolean backingOff = NumbersManager.isBackingOff(monster) || ThreatManager.isBackingOff(monster);
		boolean hesitating = ThreatManager.isHesitating(monster);
		boolean kiting = KitingManager.isKiting(monster);
		boolean sheltering = SunShelterManager.isSheltering(monster);
		boolean givingUp = ChaseManager.isGivingUp(monster, now);
		boolean vanillaBusy = hasVanillaAttackOrPanicGoal(monster);

		int levelValue = MobDifficulty.level(monster);
		if (!DodgeRules.canAttempt(tuning, levelValue, typeId, now, cooldownUntil, retreating, recovering, searching,
				patrolling, backingOff, hesitating, kiting, sheltering, givingUp, vanillaBusy)) {
			return;
		}

		DodgeGeometry.Box monsterBox = box(monster.getBoundingBox());
		if (!DodgeGeometry.isHeadingAt(origin, velocity, tuning.lookaheadTicks(), monsterBox,
				tuning.radiusFor(levelValue))) {
			return;
		}

		Record updated = record == null ? new Record() : record;
		if (record == null) {
			state.records.put(id, updated);
		}
		updated.lastProjectile = projectileId;

		double roll = monster.getRandom().nextDouble();
		if (!DodgeRules.rollSucceeds(roll, tuning.chanceFor(levelValue))) {
			return;
		}

		double distance = tuning.distance();
		DodgeRules.Point left = DodgeRules.sidePoint(monster.getX(), monster.getZ(), velocity.x(), velocity.z(),
				distance, 1);
		DodgeRules.Point right = DodgeRules.sidePoint(monster.getX(), monster.getZ(), velocity.x(), velocity.z(),
				distance, -1);
		boolean leftDangerous = false;
		boolean rightDangerous = false;
		if (safeTuning.enabled()) {
			leftDangerous = SafePathCheck.isDangerous(level, new HidePoint.Point(left.x(), left.z()), monster.getY(),
					safeTuning.maxDrop());
			rightDangerous = SafePathCheck.isDangerous(level, new HidePoint.Point(right.x(), right.z()), monster.getY(),
					safeTuning.maxDrop());
		}
		DodgeRules.Destination destination = DodgeRules.sideDestination(monster.getX(), monster.getZ(), velocity.x(),
				velocity.z(), distance, safeTuning.enabled(), leftDangerous, rightDangerous);
		if (destination == null) {
			return;
		}

		state.active.put(id, new Active(monster, levelValue, destination.x(), destination.z(), destination.side()));
		updated.cooldownUntil = DodgeRules.cooldownAfter(tuning, now);
		monster.getNavigation().moveTo(destination.x(), monster.getY(), destination.z(), 0, tuning.speed());
	}

	private static boolean hasVanillaAttackOrPanicGoal(Mob mob) {
		for (WrappedGoal wrapped : mob.getGoalSelector().getAvailableGoals()) {
			if (!wrapped.isRunning()) {
				continue;
			}
			Goal goal = wrapped.getGoal();
			if (goal instanceof PanicGoal || goal instanceof AvoidEntityGoal<?> || goal instanceof MeleeAttackGoal
					|| goal instanceof RangedAttackGoal || goal instanceof RangedBowAttackGoal<?>
					|| goal instanceof RangedCrossbowAttackGoal<?> || goal instanceof SpearUseGoal<?>) {
				return true;
			}
		}
		return false;
	}

	private static DodgeGeometry.Vec3 vector(Vec3 vector) {
		return new DodgeGeometry.Vec3(vector.x, vector.y, vector.z);
	}

	private static DodgeGeometry.Box box(AABB box) {
		return new DodgeGeometry.Box(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
	}

	private static double horizontalDistance(double x1, double z1, double x2, double z2) {
		double dx = x1 - x2;
		double dz = z1 - z2;
		return Math.sqrt(dx * dx + dz * dz);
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

	/** One dodge that is currently running. */
	private static final class Active {
		private final Mob mob;
		private final int level;
		private final double targetX;
		private final double targetZ;
		private final int side;

		private Active(Mob mob, int level, double targetX, double targetZ, int side) {
			this.mob = mob;
			this.level = level;
			this.targetX = targetX;
			this.targetZ = targetZ;
			this.side = side;
		}
	}

	/** Per-monster dodge cooldown and the last projectile rolled for it. */
	private static final class Record {
		private long cooldownUntil = Long.MIN_VALUE;
		private UUID lastProjectile;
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
