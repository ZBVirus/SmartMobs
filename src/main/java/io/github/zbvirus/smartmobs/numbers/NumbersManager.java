package io.github.zbvirus.smartmobs.numbers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import io.github.zbvirus.smartmobs.ambush.AmbushManager;
import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;
import io.github.zbvirus.smartmobs.debug.ModDebug;
import io.github.zbvirus.smartmobs.cover.CoverManager;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.flee.SafePathCheck;
import io.github.zbvirus.smartmobs.flee.SafePathingTuning;
import io.github.zbvirus.smartmobs.kiting.KitingManager;
import io.github.zbvirus.smartmobs.pack.PackHuntManager;
import io.github.zbvirus.smartmobs.patrol.PatrolManager;
import io.github.zbvirus.smartmobs.place.PlaceMemoryManager;
import io.github.zbvirus.smartmobs.reinforcements.LeaderManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.revenge.RevengeManager;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.state.DecisionRolls;
import io.github.zbvirus.smartmobs.sun.SunShelterManager;
import io.github.zbvirus.smartmobs.threat.ThreatManager;

/**
 * Runs the "strength in numbers" mechanic on the server without adding goals to mobs.
 *
 * <p>Work happens on an interval from the players: every {@code numbersCheckTicks}, each
 * player has the monsters within {@code numbersRadius} queried in one bounded box, and at
 * most the {@code maxAffectedMobs} nearest per player are evaluated. Active backoffs are
 * re-checked from a small per-server active set on the same pass. Each evaluated monster
 * compares the visible players within the radius with the visible allies within it, using
 * line of sight from its eyes to the other entity's eyes. A monster that is outnumbered
 * clears its target, stops its current navigation and moves through its own navigation away
 * from the nearest counted player for {@code numbersBackoffTicks}. Nothing runs per tick
 * and no scan of loaded mobs is made.
 *
 * <p>The same pass also runs the gathering behaviour in the {@code numbers} group: melee
 * monsters and creepers near a player wait at a hold distance for nearby allies before
 * attacking together, while ranged monsters never wait. A per-server waiting set holds the
 * mobs that are waiting, so every skip check is one map lookup.
 */
public final class NumbersManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();
	private static final double HOLD_TOLERANCE = 0.5;

	private NumbersManager() {
	}

	/** Registers the tick, damage, death, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerLivingEntityEvents.AFTER_DAMAGE.register(NumbersManager::onAfterDamage);
			ServerTickEvents.END_SERVER_TICK.register(NumbersManager::onServerTick);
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
	 * Whether the monster is backing off right now. Cheap: one map lookup, no entity query
	 * and no config read. Revenge's re-acquire pass calls this before re-targeting.
	 */
	public static boolean isBackingOff(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).active.containsKey(mob.getUUID());
	}

	/** The pressure level the monster's current backoff started with, or 0 when it is not backing off. */
	public static int backoffLevel(LivingEntity mob) {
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

	/** The game time at which the monster's current backoff ends, or 0 when it is not backing off. */
	public static long backoffEndTime(LivingEntity mob) {
		if (mob == null) {
			return 0;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return 0;
		}
		Active active = BINDING.state(server).active.get(mob.getUUID());
		return active == null ? 0 : active.endTime;
	}

	/**
	 * Whether the monster is waiting for its allies right now. Cheap: one map lookup, no
	 * entity query and no config read. Revenge, search, threat assessment and the backoff
	 * check this before re-targeting or moving a monster.
	 */
	public static boolean isWaiting(LivingEntity mob) {
		if (mob == null) {
			return false;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return false;
		}
		return BINDING.state(server).waiting.containsKey(mob.getUUID());
	}

	/** The pressure level the monster's current gather wait started with, or 0 when it is not waiting. */
	public static int waitingLevel(LivingEntity mob) {
		if (mob == null) {
			return 0;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return 0;
		}
		Waiting waiting = BINDING.state(server).waiting.get(mob.getUUID());
		return waiting == null ? 0 : waiting.level;
	}

	/** The game time at which the monster's current gather wait ends, or 0 when it is not waiting. */
	public static long waitingEndTime(LivingEntity mob) {
		if (mob == null) {
			return 0;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return 0;
		}
		Waiting waiting = BINDING.state(server).waiting.get(mob.getUUID());
		return waiting == null ? 0 : waiting.endTime;
	}

	/** Why the monster's last gather wait ended, or null when none has ended. Used by the game tests. */
	public static GatherEnd lastGatherEnd(LivingEntity mob) {
		if (mob == null) {
			return null;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return null;
		}
		return BINDING.state(server).lastGatherEnd.get(mob.getUUID());
	}

	/** A new hit from a living attacker ends a gather wait at once so the monster reacts as usual. */
	private static void onAfterDamage(LivingEntity victim, DamageSource source, float damageTaken, float baseDamage,
			boolean blocked) {
		if (!(victim instanceof Mob mob) || victim.isRemoved() || !victim.isAlive()) {
			return;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return;
		}
		ServerState state = BINDING.state(server);
		UUID id = mob.getUUID();
		if (!state.waiting.containsKey(id)) {
			return;
		}
		Entity attackerEntity = source.getEntity();
		if (!(attackerEntity instanceof LivingEntity)) {
			attackerEntity = source.getDirectEntity();
		}
		if (!(attackerEntity instanceof LivingEntity attacker) || attacker == mob || attacker.isRemoved()
				|| !attacker.isAlive()) {
			return;
		}
		state.waiting.remove(id);
		state.lastGatherEnd.put(id, GatherEnd.HIT);
		mob.getNavigation().stop();
		ModDebug.decision(mob, "gather", "gather wait end: hit", server.overworld().getGameTime());
	}

	/** The game time at which the monster's backoff cooldown ends, or 0 when it has none. */
	public static long cooldownUntil(LivingEntity mob) {
		if (mob == null) {
			return 0;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return 0;
		}
		return BINDING.state(server).cooldownUntil.getOrDefault(mob.getUUID(), 0L);
	}

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		SmartMobsConfig config = ConfigManager.config();
		NumbersTuning tuning = NumbersTuning.from(config);
		GatherTuning gatherTuning = GatherTuning.from(config);
		state.nextCheckTime = now + tuning.checkTicks();
		if (!tuning.enabled()) {
			stopBackoffs(state);
		}
		if (!gatherTuning.enabled()) {
			releaseAllWaiting(server, state, GatherEnd.DISABLED);
		}
		if (!tuning.enabled() && !gatherTuning.enabled()) {
			return;
		}
		SafePathingTuning safeTuning = SafePathingTuning.from(config);

		state.cooldownUntil.entrySet().removeIf(entry -> !state.active.containsKey(entry.getKey()) && entry.getValue() <= now);
		Set<UUID> evaluated = new HashSet<>();
		Set<UUID> gatherEvaluated = new HashSet<>();
		if (tuning.enabled()) {
			updateActive(server, state, tuning, safeTuning, now, evaluated);
		}
		queryPlayers(server, state, tuning, gatherTuning, safeTuning, config, now, evaluated, gatherEvaluated);
	}

	/** Re-checks every monster that is backing off: end conditions and the destination on the same interval. */
	private static void updateActive(MinecraftServer server, ServerState state, NumbersTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Mob mob = active.mob;

			boolean inLevel = mob.level().getServer() == server && mob.level() instanceof ServerLevel;
			boolean alive = mob.isAlive() && !mob.isRemoved();
			boolean retreating = alive && RetreatManager.isRetreating(mob);
			boolean searching = alive && SearchManager.isSearching(mob);
			boolean givingUp = alive && ChaseManager.isGivingUp(mob, now);
			boolean vanillaEscape = alive && hasVanillaEscapeGoal(mob);
			boolean hasTarget = alive && mob.getTarget() != null;
			Counts counts = alive && inLevel ? countAround((ServerLevel) mob.level(), mob, active.level, tuning)
					: Counts.empty();
			boolean outnumbered = alive && inLevel && counts.hasPlayer()
					&& NumbersRules.isOutnumbered(counts.visiblePlayers, counts.visibleAllies, active.level, tuning);

			NumbersEnd end = NumbersRules.endReason(tuning, active.endTime, now, alive, inLevel, retreating, searching,
					givingUp, vanillaEscape, hasTarget, outnumbered);
			if (end != null) {
				state.active.remove(id);
				evaluated.add(id);
				if (NumbersRules.startsCooldown(end)) {
					state.cooldownUntil.put(id, NumbersRules.cooldownEnd(now, tuning));
				}
				if (alive && inLevel && NumbersRules.stopsNavigation(end)) {
					mob.getNavigation().stop();
				}
				continue;
			}

			evaluated.add(id);
			mob.setTarget(null);
			if (counts.hasPlayer()) {
				ServerLevel level = (ServerLevel) mob.level();
				boolean[] dangerous = SafePathCheck.dangerousAngles(level, mob, counts.nearestX, counts.nearestZ,
						tuning.backoffDistance(), safeTuning);
				PlaceMemoryManager.markBlockedAngles(mob, active.level, counts.nearestX, counts.nearestZ,
						tuning.backoffDistance(), now, dangerous);
				NumbersRules.Destination destination = NumbersRules.destination(mob.getX(), mob.getZ(), counts.nearestX,
						counts.nearestZ, tuning.backoffDistance(),
						safeTuning.enabled() || PlaceMemoryManager.isEnabled(), dangerous);
				active.targetX = destination.x();
				active.targetZ = destination.z();
				mob.getNavigation().moveTo(destination.x(), mob.getY(), destination.z(), tuning.backoffSpeed());
			}
		}
	}

	/**
	 * Finds monsters near each player, one bounded query per player, and evaluates the
	 * backoff and the gathering behaviour on the same pass. The query covers the largest of
	 * the backoff radius, the gather radius and the leader radius so one query serves both
	 * behaviours and the leader check.
	 */
	private static void queryPlayers(MinecraftServer server, ServerState state, NumbersTuning tuning,
			GatherTuning gather, SafePathingTuning safeTuning, SmartMobsConfig config, long now,
			Set<UUID> evaluated, Set<UUID> gatherEvaluated) {
		int numberRadius = tuning.enabled() ? tuning.radius() : 0;
		int gatherRadius = gather.enabled() ? gather.radius() : 0;
		int leaderRadius = gather.enabled() ? config.get(ConfigOptions.REINFORCEMENT_RADIUS) : 0;
		int queryRadius = Math.max(numberRadius, Math.max(gatherRadius, leaderRadius));
		if (queryRadius <= 0) {
			return;
		}
		if (gather.enabled()) {
			releaseOrphans(server, state, gatherEvaluated);
		}
		double queryRadiusSquared = (double) queryRadius * queryRadius;
		double numberRadiusSquared = (double) numberRadius * numberRadius;
		int cap = tuning.maxAffectedMobs();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(queryRadius);
			List<Monster> monsters = new ArrayList<>(level.getEntitiesOfClass(Monster.class, box,
					monster -> monster.isAlive() && !monster.isRemoved()
							&& monster.distanceToSqr(player) <= queryRadiusSquared));
			monsters.sort(Comparator.comparingDouble(monster -> monster.distanceToSqr(player)));

			if (tuning.enabled()) {
				int considered = 0;
				for (Monster monster : monsters) {
					if (monster.distanceToSqr(player) > numberRadiusSquared) {
						break;
					}
					if (considered >= cap) {
						break;
					}
					UUID id = monster.getUUID();
					if (evaluated.contains(id)) {
						continue;
					}
					considered++;
					evaluated.add(id);
					evaluate(monster, state, tuning, safeTuning, now);
				}
			}

			if (gather.enabled()) {
				processGather(level, player, monsters, state, gather, config, cap, now, gatherEvaluated);
			}
		}
	}

	/** Releases waiting mobs whose target is gone before the per-player pass, without restoring it. */
	private static void releaseOrphans(MinecraftServer server, ServerState state, Set<UUID> gatherEvaluated) {
		for (Waiting waiting : new ArrayList<>(state.waiting.values())) {
			Mob mob = waiting.mob;
			UUID id = mob.getUUID();
			boolean inLevel = mob.level().getServer() == server && mob.level() instanceof ServerLevel;
			boolean alive = mob.isAlive() && !mob.isRemoved();
			ServerPlayer player = server.getPlayerList().getPlayer(waiting.targetId);
			boolean valid = alive && inLevel && player != null && !player.isRemoved() && player.isAlive()
					&& player.level() == mob.level() && RevengeManager.attackerValid(mob, player);
			if (valid) {
				continue;
			}
			state.waiting.remove(id);
			state.lastGatherEnd.put(id, GatherEnd.TARGET_GONE);
			gatherEvaluated.add(id);
			if (alive && inLevel) {
				mob.getNavigation().stop();
			}
			ModDebug.decision(mob, "gather", "gather wait end: target gone", server.overworld().getGameTime());
		}
	}

	/**
	 * Runs the gathering behaviour for one player: re-checks the waiting monsters for that
	 * player, then lets the monsters that arrived and can see the player start waiting.
	 */
	private static void processGather(ServerLevel level, ServerPlayer player, List<Monster> monsters,
			ServerState state, GatherTuning gather, SmartMobsConfig config, int cap, long now,
			Set<UUID> gatherEvaluated) {
		UUID playerId = player.getUUID();
		double gatherRadiusSquared = (double) gather.radius() * gather.radius();
		Map<UUID, Member> members = new java.util.LinkedHashMap<>();
		for (Monster monster : monsters) {
			if (monster.distanceToSqr(player) > gatherRadiusSquared) {
				break;
			}
			String typeId = EntityType.getKey(monster.getType()).toString();
			if (gather.isSkipped(typeId)) {
				continue;
			}
			UUID id = monster.getUUID();
			Waiting waiting = state.waiting.get(id);
			boolean waitingForPlayer = waiting != null && waiting.targetId.equals(playerId);
			boolean targeting = monster.getTarget() == player;
			if (!waitingForPlayer && !targeting) {
				continue;
			}
			boolean arrived = waitingForPlayer || GatherRules.withinHoldDistance(monster.getX(), monster.getZ(),
					player.getX(), player.getZ(), gather.holdDistance());
			members.put(id, new Member(monster, targeting, waitingForPlayer, arrived));
		}

		double leaderRadiusSquared = (double) config.get(ConfigOptions.REINFORCEMENT_RADIUS)
				* config.get(ConfigOptions.REINFORCEMENT_RADIUS);
		boolean leaderNearby = false;
		for (Monster monster : monsters) {
			if (monster.distanceToSqr(player) > leaderRadiusSquared) {
				break;
			}
			if (monster instanceof Zombie && LeaderManager.isLeader(monster)) {
				leaderNearby = true;
				break;
			}
		}

		for (Waiting waiting : new ArrayList<>(state.waiting.values())) {
			if (!waiting.targetId.equals(playerId) || waiting.mob.level() != level) {
				continue;
			}
			Mob mob = waiting.mob;
			UUID id = mob.getUUID();
			boolean inLevel = mob.level().getServer() == level.getServer() && mob.level() instanceof ServerLevel;
			boolean alive = mob.isAlive() && !mob.isRemoved();
			boolean targetValid = alive && inLevel && RevengeManager.attackerValid(mob, player);
			double horizontalDistance = Math.hypot(mob.getX() - player.getX(), mob.getZ() - player.getZ());
			double settleDistance = Math.max(0.0, gather.holdDistance() - HOLD_TOLERANCE);
			if (horizontalDistance >= settleDistance) {
				waiting.atHold = true;
			}
			boolean playerTooClose = waiting.atHold && horizontalDistance < settleDistance;
			boolean blockedNow = alive && inLevel && blockedForGather(mob, state, now);
			GroupCounts counts = groupCounts(members, id);
			int otherWaiting = otherWaitingCount(members, id);
			if (otherWaiting > 0) {
				waiting.waitedWithOther = true;
			}
			int targetSize = GatherRules.groupTargetSize(waiting.level, leaderNearby, gather);
			GatherEnd end = GatherRules.endReason(gather, waiting.endTime, now, alive, inLevel, false, targetValid,
					playerTooClose, blockedNow, counts.otherGroupMembers, counts.arrivedCount, targetSize,
					counts.othersComing, waiting.waitedWithOther);
			if (end != null) {
				state.waiting.remove(id);
				state.lastGatherEnd.put(id, end);
				gatherEvaluated.add(id);
				if (alive && inLevel && GatherRules.stopsNavigation(end)) {
					mob.getNavigation().stop();
				}
				if (targetValid && GatherRules.restoresTarget(end) && mob.hasLineOfSight(player)) {
					mob.setTarget(player);
				}
				ModDebug.decision(mob, "gather", "gather wait end: " + end.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '), now);
				continue;
			}
			gatherEvaluated.add(id);
			mob.setTarget(null);
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
			GatherRules.Point point = GatherRules.holdPoint(mob.getX(), mob.getZ(), player.getX(), player.getZ(),
					gather.holdDistance());
			if (point != null) {
				mob.getNavigation().moveTo(point.x(), mob.getY(), point.z(), 0, GatherRules.HOLD_SPEED);
			} else {
				mob.getNavigation().stop();
			}
		}

		int considered = 0;
		for (Member member : members.values()) {
			Monster mob = member.mob;
			UUID id = mob.getUUID();
			if (!member.targeting || gatherEvaluated.contains(id) || state.waiting.containsKey(id)) {
				continue;
			}
			if (considered >= cap) {
				break;
			}
			considered++;
			gatherEvaluated.add(id);
			String typeId = EntityType.getKey(mob.getType()).toString();
			boolean ranged = mob instanceof RangedAttackMob;
			boolean validVisibleTarget = RevengeManager.attackerValid(mob, player) && mob.hasLineOfSight(player);
			GroupCounts counts = groupCounts(members, id);
			int levelValue = MobDifficulty.level(mob);
			int targetSize = GatherRules.groupTargetSize(levelValue, leaderNearby, gather);
			boolean blocked = blockedForGather(mob, state, now);
			if (!GatherRules.canStart(gather, levelValue, typeId, ranged, blocked, validVisibleTarget, member.arrived,
					counts.otherGroupMembers, counts.arrivedCount, targetSize, counts.othersComing)) {
				continue;
			}
			if (!DecisionRolls.roll(mob, DecisionRolls.NUMBERS_GATHER,
					ConfigManager.config().get(ConfigOptions.NUMBERS_GATHER_CHANCE), now)) {
				continue;
			}
			startWaiting(state, mob, player, levelValue, now, gather);
		}
	}

	/** Group counts around one player, excluding the monster itself from the others. */
	private static GroupCounts groupCounts(Map<UUID, Member> members, UUID selfId) {
		int otherGroupMembers = 0;
		int arrivedCount = 1;
		boolean othersComing = false;
		for (Map.Entry<UUID, Member> entry : members.entrySet()) {
			if (entry.getKey().equals(selfId)) {
				continue;
			}
			Member member = entry.getValue();
			otherGroupMembers++;
			if (member.arrived || member.waiting) {
				arrivedCount++;
			} else if (member.targeting) {
				othersComing = true;
			}
		}
		return new GroupCounts(otherGroupMembers, arrivedCount, othersComing);
	}

	private static int otherWaitingCount(Map<UUID, Member> members, UUID selfId) {
		int count = 0;
		for (Map.Entry<UUID, Member> entry : members.entrySet()) {
			if (!entry.getKey().equals(selfId) && entry.getValue().waiting) {
				count++;
			}
		}
		return count;
	}

	private static void startWaiting(ServerState state, Mob mob, ServerPlayer player, int levelValue, long now,
			GatherTuning gather) {
		UUID id = mob.getUUID();
		long endTime = GatherRules.waitEnd(now, levelValue, gather);
		Waiting waiting = new Waiting(mob, player.getUUID(), levelValue, endTime);
		double horizontalDistance = Math.hypot(mob.getX() - player.getX(), mob.getZ() - player.getZ());
		waiting.atHold = horizontalDistance >= Math.max(0.0, gather.holdDistance() - HOLD_TOLERANCE);
		state.waiting.put(id, waiting);
		mob.setTarget(null);
		mob.getNavigation().stop();
		GatherRules.Point point = GatherRules.holdPoint(mob.getX(), mob.getZ(), player.getX(), player.getZ(),
				gather.holdDistance());
		if (point != null) {
			mob.getNavigation().moveTo(point.x(), mob.getY(), point.z(), 0, GatherRules.HOLD_SPEED);
		}
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		ModDebug.decision(mob, "gather", "gather wait start", now);
	}

	/** Whether another behaviour owns the monster and the gather wait must yield. */
	private static boolean blockedForGather(Mob mob, ServerState state, long now) {
		return state.active.containsKey(mob.getUUID()) || RetreatManager.isRetreating(mob)
				|| SearchManager.isSearching(mob) || PatrolManager.isPatrolling(mob)
				|| ChaseManager.isGivingUp(mob, now) || ThreatManager.isHesitating(mob)
				|| ThreatManager.isBackingOff(mob) || KitingManager.isKiting(mob)
				|| CoverManager.isCoverSteering(mob) || SunShelterManager.isSheltering(mob)
				|| AmbushManager.isStalking(mob) || PackHuntManager.isCuttingOff(mob)
				|| BreachManager.isBreaching(mob) || hasVanillaEscapeGoal(mob);
	}

	private static void restoreTarget(MinecraftServer server, Mob mob, UUID targetId) {
		ServerPlayer player = server.getPlayerList().getPlayer(targetId);
		if (player == null || !RevengeManager.attackerValid(mob, player) || !mob.hasLineOfSight(player)) {
			return;
		}
		mob.setTarget(player);
	}

	private static void releaseAllWaiting(MinecraftServer server, ServerState state, GatherEnd end) {
		if (state.waiting.isEmpty()) {
			return;
		}
		for (Waiting waiting : new ArrayList<>(state.waiting.values())) {
			Mob mob = waiting.mob;
			state.waiting.remove(mob.getUUID());
			state.lastGatherEnd.put(mob.getUUID(), end);
			ModDebug.decision(mob, "gather", "gather wait end: " + end.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '),
					server.overworld().getGameTime());
			if (mob.isRemoved() || !mob.isAlive()) {
				continue;
			}
			mob.getNavigation().stop();
			if (GatherRules.restoresTarget(end)) {
				restoreTarget(server, mob, waiting.targetId);
			}
		}
	}

	/** Decides whether one monster starts a backoff now and moves it away from the nearest counted player. */
	private static void evaluate(Mob monster, ServerState state, NumbersTuning tuning, SafePathingTuning safeTuning,
			long now) {
		if (!(monster.level() instanceof ServerLevel level)) {
			return;
		}
		UUID id = monster.getUUID();
		if (state.active.containsKey(id) || BreachManager.isBreaching(monster)) {
			return;
		}

		String typeId = EntityType.getKey(monster.getType()).toString();
		if (tuning.isSkipped(typeId)) {
			return;
		}
		boolean retreating = RetreatManager.isRetreating(monster);
		boolean searching = SearchManager.isSearching(monster);
		boolean givingUp = ChaseManager.isGivingUp(monster, now);
		boolean vanillaEscape = hasVanillaEscapeGoal(monster);
		boolean waiting = isWaiting(monster);
		long nextAllowed = state.cooldownUntil.getOrDefault(id, 0L);
		if (retreating || searching || givingUp || vanillaEscape || waiting || now < nextAllowed) {
			return;
		}

		int levelValue = MobDifficulty.level(monster);
		if (levelValue < tuning.baseLevel()) {
			return;
		}

		Counts counts = countAround(level, monster, levelValue, tuning);
		if (!NumbersRules.canStart(tuning, levelValue, typeId, false, retreating, searching, givingUp, vanillaEscape, now,
				nextAllowed, counts.visiblePlayers, counts.visibleAllies)) {
			return;
		}
		if (!counts.hasPlayer()) {
			return;
		}
		if (!DecisionRolls.roll(monster, DecisionRolls.NUMBERS_BACK_OFF,
				ConfigManager.config().get(ConfigOptions.NUMBERS_BACK_OFF_CHANCE), now)) {
			return;
		}

		boolean[] dangerous = SafePathCheck.dangerousAngles(level, monster, counts.nearestX, counts.nearestZ,
				tuning.backoffDistance(), safeTuning);
		PlaceMemoryManager.markBlockedAngles(monster, levelValue, counts.nearestX, counts.nearestZ,
				tuning.backoffDistance(), now, dangerous);
		NumbersRules.Destination destination = NumbersRules.destination(monster.getX(), monster.getZ(), counts.nearestX,
				counts.nearestZ, tuning.backoffDistance(),
				safeTuning.enabled() || PlaceMemoryManager.isEnabled(), dangerous);
		long endTime = now + tuning.backoffTicks();
		state.active.put(id, new Active(monster, levelValue, endTime, destination.x(), destination.z()));
		state.cooldownUntil.remove(id);
		monster.setTarget(null);
		monster.getNavigation().stop();
		monster.getNavigation().moveTo(destination.x(), monster.getY(), destination.z(), tuning.backoffSpeed());
	}

	/**
	 * Counts the visible players and visible allies within the radius of the monster, and
	 * keeps the nearest counted player's position for the backoff point. The ally count
	 * stops once it is high enough that the monster cannot be outnumbered, so the number of
	 * line-of-sight checks is bounded by the visible players.
	 */
	private static Counts countAround(ServerLevel level, Mob mob, int levelValue, NumbersTuning tuning) {
		double radiusSquared = (double) tuning.radius() * tuning.radius();
		AABB box = mob.getBoundingBox().inflate(tuning.radius());
		List<Player> players = new ArrayList<>(level.getEntitiesOfClass(Player.class, box,
				player -> countedPlayer(mob, player)));
		int visiblePlayers = 0;
		double nearestSquared = Double.POSITIVE_INFINITY;
		double nearestX = 0.0;
		double nearestZ = 0.0;
		for (Player player : players) {
			double distanceSquared = mob.distanceToSqr(player);
			if (distanceSquared > radiusSquared) {
				continue;
			}
			if (!mob.hasLineOfSight(player)) {
				continue;
			}
			visiblePlayers++;
			if (distanceSquared < nearestSquared) {
				nearestSquared = distanceSquared;
				nearestX = player.getX();
				nearestZ = player.getZ();
			}
		}
		if (visiblePlayers == 0) {
			return Counts.empty();
		}

		int needed = visiblePlayers - tuning.advantageFor(levelValue);
		if (needed <= 0) {
			return new Counts(visiblePlayers, 0, nearestX, nearestZ, true);
		}

		String typeId = EntityType.getKey(mob.getType()).toString();
		List<Monster> monsters = level.getEntitiesOfClass(Monster.class, box,
				other -> other != mob && other.isAlive() && !other.isRemoved());
		int allies = 0;
		for (Monster other : monsters) {
			if (allies >= needed) {
				break;
			}
			if (mob.distanceToSqr(other) > radiusSquared) {
				continue;
			}
			String otherTypeId = EntityType.getKey(other.getType()).toString();
			if (!NumbersRules.countsAsAlly(typeId, otherTypeId, levelValue, tuning)) {
				continue;
			}
			if (mob.hasLineOfSight(other)) {
				allies++;
			}
		}
		return new Counts(visiblePlayers, allies, nearestX, nearestZ, true);
	}

	/** Whether a player counts toward the nearby players: alive, present and not creative or spectator. */
	private static boolean countedPlayer(Mob mob, Player player) {
		if (!player.isAlive() || player.isRemoved() || player.level() != mob.level()) {
			return false;
		}
		return !player.isCreative() && !player.isSpectator();
	}

	/** Whether a vanilla panic or avoid goal is moving the mob; such a mob is left alone. */
	private static boolean hasVanillaEscapeGoal(Mob mob) {
		for (WrappedGoal wrapped : mob.getGoalSelector().getAvailableGoals()) {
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

	private static void stopBackoffs(ServerState state) {
		for (Active active : state.active.values()) {
			Mob mob = active.mob;
			if (!mob.isRemoved() && mob.isAlive()) {
				mob.getNavigation().stop();
			}
		}
		state.active.clear();
		state.cooldownUntil.clear();
	}

	private record Counts(int visiblePlayers, int visibleAllies, double nearestX, double nearestZ, boolean hasPlayer) {
		static Counts empty() {
			return new Counts(0, 0, 0.0, 0.0, false);
		}
	}

	/** One monster in the group around a player during one gather pass. */
	private record Member(Monster mob, boolean targeting, boolean waiting, boolean arrived) {
	}

	/** The group counts around one player, excluding the monster itself from the others. */
	private record GroupCounts(int otherGroupMembers, int arrivedCount, boolean othersComing) {
	}

	/** A backoff that is currently running. */
	private static final class Active {
		private final Mob mob;
		private final int level;
		private final long endTime;
		private double targetX;
		private double targetZ;

		private Active(Mob mob, int level, long endTime, double targetX, double targetZ) {
			this.mob = mob;
			this.level = level;
			this.endTime = endTime;
			this.targetX = targetX;
			this.targetZ = targetZ;
		}
	}

	/** A gather wait that is currently running. */
	private static final class Waiting {
		private final Mob mob;
		private final UUID targetId;
		private final int level;
		private final long endTime;
		private boolean atHold;
		private boolean waitedWithOther;

		private Waiting(Mob mob, UUID targetId, int level, long endTime) {
			this.mob = mob;
			this.targetId = targetId;
			this.level = level;
			this.endTime = endTime;
		}
	}

	private static final class ServerState {
		private final Map<UUID, Active> active = new HashMap<>();
		private final Map<UUID, Long> cooldownUntil = new HashMap<>();
		private final Map<UUID, Waiting> waiting = new HashMap<>();
		private final Map<UUID, GatherEnd> lastGatherEnd = new HashMap<>();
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
				state.waiting.remove(id);
				state.lastGatherEnd.remove(id);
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
