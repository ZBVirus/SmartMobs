package io.github.zbvirus.smartmobs.leader;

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
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.phys.AABB;

import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.debug.ModDebug;
import io.github.zbvirus.smartmobs.flee.HidePoint;
import io.github.zbvirus.smartmobs.flee.SafePathCheck;
import io.github.zbvirus.smartmobs.flee.SafePathingTuning;
import io.github.zbvirus.smartmobs.reinforcements.LeaderManager;
import io.github.zbvirus.smartmobs.state.BehaviourStates;

/**
 * Keeps a leader zombie commanding from a distance instead of brawling: every
 * {@code leaderCheckTicks}, each player has the leader zombies within
 * {@code leaderQueryRadius} queried in one bounded box and the nearest
 * {@code maxAffectedLeaders} per player are evaluated, with the active leaders re-checked
 * from a small per-server set on the same pass.
 *
 * <p>For each evaluated leader the target is cleared and the nearest living, non-creative,
 * non-spectator player it can see within the query radius is found. The leader retreats when
 * closer than {@code leaderKeepDistance}, follows when farther than
 * {@code leaderKeepDistance + leaderFollowBand}, and otherwise holds still and looks at the
 * player. Moves go through its own navigation at the {@code leaderSpeed} multiplier (no
 * attribute change) to the keep-distance point around the player, using the seven-angle
 * candidate order and the shared danger-aware check; when no candidate is safe it holds.
 * The pass yields while another behaviour steers the leader. It never sets a target, never
 * attacks, and changes no stats or abilities. Cost, worst case per pass: one bounded box
 * query per player (radius {@code leaderQueryRadius}) plus the active set; each evaluated
 * leader makes at most one per-pass player scan (the already loaded player list), one
 * line-of-sight check and at most seven destination-column checks. A per-server set of
 * tracked leader UUIDs, filled by {@link LeaderManager} on recognition or creation and
 * cleaned on unload and stop, is walked after each level tick (cost: one entity lookup per
 * tracked leader per level tick while the set is non-empty) to clear any target a vanilla
 * target goal gave a leader between passes; damage from a tracked leader is also cancelled
 * so it can never hurt a player. No scan of loaded mobs is made beyond the set and the
 * bounded box per player.
 */
public final class LeaderCommandManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private LeaderCommandManager() {
	}

	/** Registers the tick, death, entity unload and server stop hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerTickEvents.END_SERVER_TICK.register(LeaderCommandManager::onServerTick);
			ServerTickEvents.END_LEVEL_TICK.register(LeaderCommandManager::onLevelTick);
			ServerLivingEntityEvents.ALLOW_DAMAGE.register(LeaderCommandManager::allowDamage);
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
	 * Registers a leader for the per-tick target suppression. Called by
	 * {@link LeaderManager} when a leader is recognised or created, and by the periodic
	 * leader query when it finds one.
	 */
	public static void trackLeader(Mob leader) {
		if (leader == null || leader.isRemoved() || !leader.isAlive() || !LeaderManager.isLeader(leader)) {
			return;
		}
		MinecraftServer server = leader.level().getServer();
		if (server == null) {
			return;
		}
		BINDING.state(server).leaders.add(leader.getUUID());
	}

	private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
		Entity attacker = source.getEntity();
		if (attacker == null) {
			attacker = source.getDirectEntity();
		}
		if (!(attacker instanceof Mob leader) || !LeaderManager.isLeader(leader)) {
			return true;
		}
		MinecraftServer server = victim.level().getServer();
		if (server == null) {
			return true;
		}
		return !BINDING.state(server).leaders.contains(leader.getUUID());
	}

	/** Clears a target acquired during the level tick before the next tick or any test callback sees it. */
	private static void onLevelTick(ServerLevel level) {
		MinecraftServer server = level.getServer();
		if (server == null) {
			return;
		}
		ServerState state = BINDING.state(server);
		if (!state.leaders.isEmpty() && ConfigManager.config().get(ConfigOptions.LEADER_ENABLED)) {
			clearTrackedLeaderTargets(server, state);
		}
	}

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		LeaderCommandTuning tuning = LeaderCommandTuning.from(ConfigManager.config());
		state.nextCheckTime = now + tuning.checkTicks();
		if (!tuning.enabled()) {
			stopAll(state);
			return;
		}
		SafePathingTuning safeTuning = SafePathingTuning.from(ConfigManager.config());
		Set<UUID> evaluated = new HashSet<>();
		updateActive(server, state, tuning, safeTuning, now, evaluated);
		queryPlayers(server, state, tuning, safeTuning, now, evaluated);
	}

	/**
	 * Clears the target of any tracked leader that has one, with one entity lookup per
	 * tracked leader and no scan of loaded mobs. Only the tracked leader set is walked.
	 */
	private static void clearTrackedLeaderTargets(MinecraftServer server, ServerState state) {
		ServerLevel overworld = server.overworld();
		for (UUID id : new ArrayList<>(state.leaders)) {
			Entity entity = overworld.getEntityInAnyDimension(id);
			if (!(entity instanceof Mob leader) || leader.isRemoved() || !leader.isAlive()
					|| !LeaderManager.isLeader(leader)) {
				state.leaders.remove(id);
				state.active.remove(id);
				continue;
			}
			if (leader.getTarget() != null) {
				leader.setTarget(null);
				if (state.clearedTargetReported.add(id)) {
					ModDebug.decision(leader, "leader", "leader cleared target", server.overworld().getGameTime());
				}
				if (!state.active.containsKey(id)) {
					// Stop a vanilla attack chase; an active leader's band navigation is left alone.
					leader.getNavigation().stop();
				}
			} else {
				state.clearedTargetReported.remove(id);
			}
		}
	}

	/** Re-checks every active leader on the same interval, without any entity query. */
	private static void updateActive(MinecraftServer server, ServerState state, LeaderCommandTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		for (Map.Entry<UUID, Mob> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Mob leader = entry.getValue();
			boolean valid = leader != null && leader.level().getServer() == server
					&& leader.level() instanceof ServerLevel && leader.isAlive() && !leader.isRemoved();
			if (!valid) {
				state.active.remove(id);
				continue;
			}
			evaluated.add(id);
			evaluate(leader, state, tuning, safeTuning, now);
		}
	}

	/** Finds leaders near each player, one bounded query per player, capped per player. */
	private static void queryPlayers(MinecraftServer server, ServerState state, LeaderCommandTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		int radius = tuning.queryRadius();
		double radiusSquared = (double) radius * radius;
		int cap = tuning.maxAffectedLeaders();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<Zombie> leaders = new ArrayList<>(level.getEntitiesOfClass(Zombie.class, box,
					zombie -> zombie.isAlive() && !zombie.isRemoved() && zombie.level() == level
							&& zombie.distanceToSqr(player) <= radiusSquared && LeaderManager.isLeader(zombie)
							&& !tuning.isSkipped(EntityType.getKey(zombie.getType()).toString())));
			leaders.sort(Comparator.comparingDouble(leader -> leader.distanceToSqr(player)));

			int considered = 0;
			for (Zombie leader : leaders) {
				if (considered >= cap) {
					break;
				}
				UUID id = leader.getUUID();
				if (evaluated.contains(id)) {
					continue;
				}
				considered++;
				evaluated.add(id);
				state.leaders.add(id);
				evaluate(leader, state, tuning, safeTuning, now);
			}
		}
	}

	/** Clears the target and steers one leader into or inside the distance band. */
	private static void evaluate(Mob leader, ServerState state, LeaderCommandTuning tuning,
			SafePathingTuning safeTuning, long now) {
		UUID id = leader.getUUID();
		leader.setTarget(null);
		if (!leader.isAlive() || leader.isRemoved() || !(leader.level() instanceof ServerLevel level)
				|| !LeaderManager.isLeader(leader)
				|| tuning.isSkipped(EntityType.getKey(leader.getType()).toString())) {
			state.active.remove(id);
			state.leaders.remove(id);
			return;
		}
		state.leaders.add(id);
		if (BehaviourStates.busy(leader, now)) {
			// Another behaviour owns the leader; do not steer it or stop its navigation.
			state.active.remove(id);
			return;
		}

		MinecraftServer server = level.getServer();
		ServerPlayer player = nearestVisiblePlayer(server, leader, level, tuning.queryRadius());
		if (player == null) {
			if (state.active.remove(id) != null && leader.isAlive() && !leader.isRemoved()) {
				leader.getNavigation().stop();
			}
			return;
		}

		if (state.active.put(id, leader) == null) {
			ModDebug.decision(leader, "leader", "leader took command", now);
		}
		double distance = horizontalDistance(leader, player);
		LeaderCommandRules.BandMove move = LeaderCommandRules.bandMove(distance, tuning.keepDistance(),
				tuning.followBand());
		if (move == LeaderCommandRules.BandMove.HOLD) {
			leader.getNavigation().stop();
			leader.getLookControl().setLookAt(player, 30.0F, 30.0F);
			return;
		}

		double keepDistance = tuning.keepDistance();
		boolean safePathing = safeTuning.enabled();
		boolean[] dangerous = null;
		if (safePathing) {
			List<LeaderCommandRules.Point> candidates = LeaderCommandRules.candidates(leader.getX(), leader.getZ(),
					player.getX(), player.getZ(), keepDistance);
			dangerous = new boolean[candidates.size()];
			for (int i = 0; i < candidates.size(); i++) {
				LeaderCommandRules.Point point = candidates.get(i);
				dangerous[i] = SafePathCheck.isDangerous(level,
						new HidePoint.Point(point.x(), point.z()), leader.getY(), safeTuning.maxDrop());
			}
		}
		LeaderCommandRules.Point destination = LeaderCommandRules.destination(leader.getX(), leader.getZ(),
				player.getX(), player.getZ(), keepDistance, safePathing, dangerous);
		if (destination == null) {
			leader.getNavigation().stop();
			leader.getLookControl().setLookAt(player, 30.0F, 30.0F);
			return;
		}
		leader.getNavigation().moveTo(destination.x(), leader.getY(), destination.z(), 0, tuning.speed());
	}

	/** The nearest living, non-creative, non-spectator player in the same level that the leader can see. */
	private static ServerPlayer nearestVisiblePlayer(MinecraftServer server, Mob leader, ServerLevel level,
			int radius) {
		if (server == null) {
			return null;
		}
		double radiusSquared = (double) radius * radius;
		ServerPlayer nearest = null;
		double nearestSquared = Double.POSITIVE_INFINITY;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || player.level() != level || player.isCreative()
					|| player.isSpectator()) {
				continue;
			}
			double distanceSquared = leader.distanceToSqr(player);
			if (distanceSquared > radiusSquared || distanceSquared >= nearestSquared) {
				continue;
			}
			if (!leader.hasLineOfSight(player)) {
				continue;
			}
			nearest = player;
			nearestSquared = distanceSquared;
		}
		return nearest;
	}

	private static double horizontalDistance(Mob leader, ServerPlayer player) {
		double dx = leader.getX() - player.getX();
		double dz = leader.getZ() - player.getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}

	private static void stopAll(ServerState state) {
		for (Mob leader : state.active.values()) {
			if (leader != null && leader.isAlive() && !leader.isRemoved()) {
				leader.getNavigation().stop();
			}
		}
		state.active.clear();
	}

	private static final class ServerState {
		private final Map<UUID, Mob> active = new HashMap<>();
		private final Set<UUID> leaders = new HashSet<>();
		private final Set<UUID> clearedTargetReported = new HashSet<>();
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
				state.leaders.remove(id);
				state.clearedTargetReported.remove(id);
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
