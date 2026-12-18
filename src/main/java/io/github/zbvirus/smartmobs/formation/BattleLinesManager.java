package io.github.zbvirus.smartmobs.formation;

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
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.phys.AABB;

import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.formation.BattleLinesRules.Member;
import io.github.zbvirus.smartmobs.formation.BattleLinesRules.Point;
import io.github.zbvirus.smartmobs.formation.BattleLinesRules.Selection;
import io.github.zbvirus.smartmobs.place.PlaceMemoryManager;
import io.github.zbvirus.smartmobs.reinforcements.LeaderManager;
import io.github.zbvirus.smartmobs.state.DecisionRolls;

/**
 * Runs the "front and back line" formation on the server without adding goals to mobs.
 *
 * <p>A formation belongs to a living leader zombie within the leader radius for the
 * monster's pressure level. Work happens on an interval from the players: every
 * {@code battleLinesCheckTicks}, each player has the monsters within
 * {@code battleLinesRadius} queried in one bounded box, and at most
 * {@code maxAffectedMonsters} nearest per player are evaluated. A small per-server active
 * set holds the monsters currently being steered and is re-checked on the same pass. For
 * each ranged or melee monster considered, one bounded query finds the monsters sharing its
 * target within {@code rangedStandoffDistance} (ranged) or {@code cohesionRadius} (melee),
 * and one bounded query checks for a living leader within {@code leaderRadius}.
 *
 * <p>Ranged monsters with at least one melee ally sharing the target move through their own
 * navigation to a point about two blocks behind the nearest melee ally on the line from the
 * target through the ally, at most the standoff distance from the target. Melee monsters with
 * at least one other melee ally sharing the target within the cohesion radius move toward
 * the group's centre, nudged toward the target and shifted by a small lateral offset per
 * member. In both cases the destination is recomputed and re-issued on each pass. The
 * formation yields to vanilla: it never calls navigation while a ranged monster is using
 * its item (drawing or charging) and never steers a melee monster that is within its vanilla
 * attack range. Nothing runs per tick and no scan of loaded mobs is made.
 */
public final class BattleLinesManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private BattleLinesManager() {
	}

	/** Registers the tick, death, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(BattleLinesManager::onServerTick);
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

	/** Whether the monster is being steered by a formation right now. Cheap: one map lookup. */
	public static boolean isInFormation(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(mob.getUUID());
	}

	/** The pressure level the monster's current formation membership started with, or 0 when it is not steered. */
	public static int formationLevel(LivingEntity mob) {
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

		BattleLinesTuning tuning = BattleLinesTuning.from(ConfigManager.config());
		state.nextCheckTime = now + tuning.checkTicks();
		if (!tuning.enabled()) {
			stopAll(state);
			return;
		}

		Set<UUID> handled = new HashSet<>();
		updateActive(server, state, tuning, now, handled);
		queryPlayers(server, state, tuning, now, handled);
	}

	/** Re-checks every monster being steered: end conditions and the destination on the same interval. */
	private static void updateActive(MinecraftServer server, ServerState state, BattleLinesTuning tuning, long now,
			Set<UUID> handled) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Mob mob = active.mob;

			boolean inLevel = mob.level().getServer() == server && mob.level() instanceof ServerLevel;
			boolean alive = mob.isAlive() && !mob.isRemoved();
			if (alive && inLevel && BreachManager.isBreaching(mob)) {
				state.active.remove(id);
				handled.add(id);
				continue;
			}
			boolean hasTarget = alive && inLevel && hasValidTarget(mob);
			boolean hasLeader = false;
			Point point = null;
			boolean hasAlly = false;
			boolean selected = false;
			boolean inAttackRange = false;
			boolean vanillaBusy = false;
			boolean outOfStandoff = false;

			if (inLevel && alive && hasTarget) {
				ServerLevel level = (ServerLevel) mob.level();
				hasLeader = hasLeader(level, mob, active.level, tuning);
				boolean cohesionOff = !active.ranged && !tuning.meleeCohesionEnabled();
				if (hasLeader && !cohesionOff) {
					LivingEntity target = mob.getTarget();
					if (active.ranged) {
						vanillaBusy = mob.isUsingItem();
					} else {
						inAttackRange = mob.distanceTo(target) <= BattleLinesRules.MELEE_STEER_MIN_DISTANCE;
					}
					if (!vanillaBusy && !inAttackRange) {
						Selection selection = selectAround(level, mob, target, active.level, tuning, active.ranged);
						selected = selection.contains(mob.getId(), active.ranged);
						List<Member> allies = selection.others(mob.getId(), active.ranged);
						if (active.ranged) {
							List<Member> meleeAllies = selection.others(mob.getId(), false);
							hasAlly = !meleeAllies.isEmpty();
							if (hasAlly) {
								Member nearest = meleeAllies.getFirst();
								Optional<Point> standing = BattleLinesRules.rangedStandingPoint(target.getX(), target.getZ(),
										nearest.x(), nearest.z(), tuning.rangedStandoffDistanceFor(active.level));
								if (standing.isPresent()) {
									point = standing.get();
								} else {
									outOfStandoff = true;
								}
							}
						} else {
							hasAlly = !allies.isEmpty();
							if (hasAlly && selected) {
								point = BattleLinesRules.meleeCentrePoint(target.getX(), target.getZ(), selection.melee(),
										mob.getId());
							}
						}
					} else {
						// Keep the vanilla busy or attack-range end ahead of the ally checks.
						hasAlly = true;
						selected = true;
					}
				} else if (cohesionOff || !hasLeader) {
					hasAlly = true;
					selected = true;
				}
			}

			BattleLinesEnd end = BattleLinesRules.endReason(tuning, active.ranged, alive, inLevel, hasTarget, hasLeader,
					hasAlly, selected, inAttackRange, vanillaBusy, outOfStandoff);
			if (end != null) {
				state.active.remove(id);
				handled.add(id);
				if (alive && inLevel && BattleLinesRules.stopsNavigation(end)) {
					mob.getNavigation().stop();
				}
				continue;
			}

			handled.add(id);
			if (point != null && PlaceMemoryManager.isBlockedFor(mob, active.level, point.x(), point.z(), now)) {
				// Skip a destination inside an active danger spot of the monster's type.
				state.active.remove(id);
				if (alive && inLevel) {
					mob.getNavigation().stop();
				}
				continue;
			}
			if (point != null) {
				mob.getNavigation().moveTo(point.x(), mob.getY(), point.z(), tuning.battleLinesSpeed());
			}
		}
	}

	/** Finds monsters near each player, one bounded query per player, capped per player. */
	private static void queryPlayers(MinecraftServer server, ServerState state, BattleLinesTuning tuning, long now,
			Set<UUID> handled) {
		int radius = tuning.battleLinesRadius();
		double radiusSquared = (double) radius * radius;
		int cap = tuning.maxAffectedMonsters();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<Monster> monsters = new ArrayList<>(level.getEntitiesOfClass(Monster.class, box,
					monster -> monster.isAlive() && !monster.isRemoved()
							&& monster.distanceToSqr(player) <= radiusSquared));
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
				evaluate(level, monster, state, tuning, now);
			}
		}
	}

	/** Decides whether one monster joins a formation now and moves it to its point. */
	private static void evaluate(ServerLevel level, Monster monster, ServerState state, BattleLinesTuning tuning,
			long now) {
		UUID id = monster.getUUID();
		int entityId = monster.getId();
		if (state.active.containsKey(id) || BreachManager.isBreaching(monster)) {
			return;
		}
		String typeId = EntityType.getKey(monster.getType()).toString();
		if (tuning.isSkipped(typeId)) {
			return;
		}
		if (!hasValidTarget(monster)) {
			return;
		}
		boolean ranged = monster instanceof RangedAttackMob;
		if (!ranged && !tuning.meleeCohesionEnabled()) {
			return;
		}

		int levelValue = MobDifficulty.level(monster);
		if (levelValue < tuning.baseLevel()) {
			return;
		}
		if (!hasLeader(level, monster, levelValue, tuning)) {
			return;
		}

		LivingEntity target = monster.getTarget();
		Point point;
		if (ranged) {
			if (monster.isUsingItem()) {
				return;
			}
			Selection selection = selectAround(level, monster, target, levelValue, tuning, true);
			if (!selection.contains(entityId, true)) {
				return;
			}
			List<Member> meleeAllies = selection.others(entityId, false);
			if (meleeAllies.isEmpty()) {
				return;
			}
			if (!BattleLinesRules.canRangedFormation(tuning, levelValue, typeId, true, true, true)) {
				return;
			}
			Member nearest = meleeAllies.getFirst();
			Optional<Point> standing = BattleLinesRules.rangedStandingPoint(target.getX(), target.getZ(), nearest.x(),
					nearest.z(), tuning.rangedStandoffDistanceFor(levelValue));
			if (standing.isEmpty()) {
				return;
			}
			point = standing.get();
		} else {
			double distance = monster.distanceTo(target);
			if (!(distance > BattleLinesRules.MELEE_STEER_MIN_DISTANCE)) {
				return;
			}
			Selection selection = selectAround(level, monster, target, levelValue, tuning, false);
			if (!selection.contains(entityId, false)) {
				return;
			}
			if (selection.others(entityId, false).isEmpty()) {
				return;
			}
			if (!BattleLinesRules.canMeleeFormation(tuning, levelValue, typeId, true, true, true, distance)) {
				return;
			}
			point = BattleLinesRules.meleeCentrePoint(target.getX(), target.getZ(), selection.melee(), entityId);
		}

		if (PlaceMemoryManager.isBlockedFor(monster, levelValue, point.x(), point.z(), now)) {
			return;
		}
		if (!DecisionRolls.roll(monster, DecisionRolls.BATTLE_LINES_START,
				ConfigManager.config().get(ConfigOptions.BATTLE_LINES_START_CHANCE), now)) {
			return;
		}
		state.active.put(id, new Active(monster, levelValue, ranged));
		monster.getNavigation().moveTo(point.x(), monster.getY(), point.z(), tuning.battleLinesSpeed());
	}

	/**
	 * One bounded query around the monster for other living non-skipped monsters sharing its
	 * target, inside the radius for its kind and pressure level, plus the monster itself.
	 */
	private static Selection selectAround(ServerLevel level, Mob mob, LivingEntity target, int levelValue,
			BattleLinesTuning tuning, boolean rangedMob) {
		int radius = rangedMob ? tuning.rangedStandoffDistanceFor(levelValue) : tuning.cohesionRadius();
		double radiusSquared = (double) radius * radius;
		AABB box = mob.getBoundingBox().inflate(radius);
		List<Monster> found = level.getEntitiesOfClass(Monster.class, box,
				other -> other.isAlive() && !other.isRemoved() && other.distanceToSqr(mob) <= radiusSquared
						&& (other == mob || sharesTarget(other, target)));
		List<Member> candidates = new ArrayList<>(found.size() + 1);
		boolean selfSeen = false;
		for (Monster other : found) {
			String typeId = EntityType.getKey(other.getType()).toString();
			if (tuning.isSkipped(typeId)) {
				continue;
			}
			if (other == mob) {
				selfSeen = true;
			}
			candidates.add(new Member(other.getId(), other.getX(), other.getZ(), other instanceof RangedAttackMob));
		}
		if (!selfSeen) {
			candidates.add(new Member(mob.getId(), mob.getX(), mob.getZ(), mob instanceof RangedAttackMob));
		}
		return BattleLinesRules.selectFormation(candidates, target.getX(), target.getZ(), tuning.maxLineAllies());
	}

	private static boolean hasValidTarget(Mob mob) {
		LivingEntity target = mob.getTarget();
		return target != null && target.isAlive() && !target.isRemoved() && target.level() == mob.level();
	}

	private static boolean sharesTarget(Monster other, LivingEntity target) {
		LivingEntity otherTarget = other.getTarget();
		return otherTarget != null && otherTarget.getUUID().equals(target.getUUID());
	}

	/** One bounded query for a living, non-skipped leader within the radius for the level. */
	private static boolean hasLeader(ServerLevel level, Mob mob, int levelValue, BattleLinesTuning tuning) {
		int radius = tuning.leaderRadiusFor(levelValue);
		double radiusSquared = (double) radius * radius;
		AABB box = mob.getBoundingBox().inflate(radius);
		List<Zombie> leaders = level.getEntitiesOfClass(Zombie.class, box,
				zombie -> zombie.isAlive() && !zombie.isRemoved() && zombie.distanceToSqr(mob) <= radiusSquared
						&& !tuning.isSkipped(EntityType.getKey(zombie.getType()).toString())
						&& LeaderManager.isLeader(zombie));
		return !leaders.isEmpty();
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

	/** A formation membership currently being steered. */
	private static final class Active {
		private final Mob mob;
		private final int level;
		private final boolean ranged;

		private Active(Mob mob, int level, boolean ranged) {
			this.mob = mob;
			this.level = level;
			this.ranged = ranged;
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
