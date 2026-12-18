package io.github.zbvirus.smartmobs.threat;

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
import net.minecraft.tags.ItemTags;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import io.github.zbvirus.smartmobs.breach.BreachManager;
import io.github.zbvirus.smartmobs.chase.ChaseManager;
import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.flee.SafePathCheck;
import io.github.zbvirus.smartmobs.flee.SafePathingTuning;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.numbers.NumbersManager;
import io.github.zbvirus.smartmobs.place.PlaceMemoryManager;
import io.github.zbvirus.smartmobs.patrol.PatrolManager;
import io.github.zbvirus.smartmobs.retreat.RetreatManager;
import io.github.zbvirus.smartmobs.search.SearchManager;
import io.github.zbvirus.smartmobs.state.DecisionRolls;

/**
 * Runs the threat-assessment mechanic on the server without adding goals to mobs.
 *
 * <p>Work happens on an interval from the players: every {@code threatCheckTicks}, each
 * player has the monsters with a target within {@code threatAssessRadiusHigh} queried in
 * one bounded box, and at most the {@code maxAssessedMonsters} nearest per player are
 * evaluated. Each evaluated monster makes one bounded ally query within
 * {@code threatAllyRadius}, scores the opponent and itself, and either attacks as normal,
 * hesitates with no target, or backs off. Active hesitations and backoffs are re-checked
 * from a small per-server set on the same pass with no entity query: the opponent is
 * resolved by UUID, the level taken at the start is kept, and the hesitation looks at the
 * opponent while the backoff re-issues the destination through the monster's own
 * navigation.
 */
public final class ThreatManager {
	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Binding BINDING = new Binding();

	private ThreatManager() {
	}

	/** Registers the damage, tick, death, entity unload and server stop hooks. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerLivingEntityEvents.AFTER_DAMAGE.register(ThreatManager::onAfterDamage);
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
			ServerTickEvents.END_SERVER_TICK.register(ThreatManager::onServerTick);
			ServerLifecycleEvents.SERVER_STOPPED.register(BINDING::drop);
		}
	}

	/** Whether the monster is hesitating right now. Cheap: one map lookup, no config read. */
	public static boolean isHesitating(LivingEntity mob) {
		Active active = active(mob);
		return active != null && active.mode == ThreatMode.HESITATE;
	}

	/** Whether the monster is backing off right now. Cheap: one map lookup, no config read. */
	public static boolean isBackingOff(LivingEntity mob) {
		Active active = active(mob);
		return active != null && active.mode == ThreatMode.BACK_OFF;
	}

	/** The pressure level the monster's current hesitation or backoff started with, or 0. */
	public static int activeLevel(LivingEntity mob) {
		Active active = active(mob);
		return active == null ? 0 : active.level;
	}

	/** The game time at which the monster's threat cooldown ends, or 0 when it has none. */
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

	private static Active active(LivingEntity mob) {
		if (mob == null) {
			return null;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return null;
		}
		return BINDING.state(server).active.get(mob.getUUID());
	}

	/**
	 * A new hit from a living attacker ends a hesitation or backoff at once. Revenge handles
	 * the hit before this listener and may have set the attacker as the target already, so
	 * the target is not cleared here; stopping the navigation lets an attack start at once.
	 */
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
		if (!state.active.containsKey(id)) {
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
		Active removed = state.active.remove(id);
		if (removed != null) {
			mob.getNavigation().stop();
		}
	}

	private static void onServerTick(MinecraftServer server) {
		ServerState state = BINDING.state(server);
		long now = server.overworld().getGameTime();
		if (now < state.nextCheckTime) {
			return;
		}

		ThreatTuning tuning = ThreatTuning.from(ConfigManager.config());
		state.nextCheckTime = now + tuning.checkTicks();
		if (!tuning.enabled()) {
			stopAll(state);
			return;
		}
		SafePathingTuning safeTuning = SafePathingTuning.from(ConfigManager.config());

		state.cooldownUntil.entrySet().removeIf(entry -> !state.active.containsKey(entry.getKey()) && entry.getValue() <= now);
		Set<UUID> evaluated = new HashSet<>();
		updateActive(server, state, tuning, safeTuning, now, evaluated);
		queryPlayers(server, state, tuning, safeTuning, now, evaluated);
	}

	/** Re-checks every active hesitation or backoff from the per-server set with no entity query. */
	private static void updateActive(MinecraftServer server, ServerState state, ThreatTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		for (Map.Entry<UUID, Active> entry : new ArrayList<>(state.active.entrySet())) {
			UUID id = entry.getKey();
			Active active = entry.getValue();
			Mob mob = active.mob;

			boolean inLevel = mob.level().getServer() == server && mob.level() instanceof ServerLevel;
			boolean alive = mob.isAlive() && !mob.isRemoved();
			String typeId = EntityType.getKey(mob.getType()).toString();
			boolean skipped = tuning.isSkipped(typeId);
			LivingEntity opponent = null;
			if (alive && inLevel && mob.level() instanceof ServerLevel level) {
				Entity entity = level.getEntity(active.opponentId);
				if (entity instanceof LivingEntity living && living.isAlive() && !living.isRemoved()
						&& living.level() == level) {
					opponent = living;
				}
			}
			boolean hasTarget = alive && mob.getTarget() != null;

			boolean retreating = alive && RetreatManager.isRetreating(mob);
			boolean searching = alive && SearchManager.isSearching(mob);
			boolean patrolling = alive && PatrolManager.isPatrolling(mob);
			boolean numbersBackoff = alive && NumbersManager.isBackingOff(mob);
			boolean givingUp = alive && ChaseManager.isGivingUp(mob, now);
			boolean vanillaEscape = alive && hasVanillaEscapeGoal(mob);

			ThreatEnd end;
			if (active.mode == ThreatMode.HESITATE) {
				double opponentDistance = opponent == null ? Double.POSITIVE_INFINITY : mob.distanceTo(opponent);
				ThreatDecision redecision = ThreatDecision.ATTACK;
				if (alive && inLevel && !skipped && !retreating && !searching && !patrolling && !numbersBackoff
						&& !givingUp && !vanillaEscape && !hasTarget && opponent != null) {
					double opponentStrength = opponentStrength(opponent, tuning);
					double ownStrength = ThreatRules.ownStrength(active.allies, healthFraction(mob), tuning);
					redecision = ThreatRules.decide(opponentStrength, ownStrength, active.level, tuning);
				}
				end = ThreatRules.hesitationEndReason(tuning, active.endTime, now, alive, inLevel, skipped,
						opponent != null, hasTarget, opponentDistance, redecision, retreating, searching, patrolling,
						numbersBackoff, givingUp, vanillaEscape);
			} else {
				end = ThreatRules.backoffEndReason(tuning, active.endTime, now, alive, inLevel, skipped,
						opponent != null, hasTarget, retreating, searching, patrolling, numbersBackoff, givingUp,
						vanillaEscape);
			}

			if (end != null) {
				state.active.remove(id);
				evaluated.add(id);
				if (ThreatRules.startsCooldown(active.mode, end)) {
					state.cooldownUntil.put(id, ThreatRules.cooldownEnd(now, tuning));
				}
				if (alive && inLevel && ThreatRules.stopsNavigation(end)) {
					mob.getNavigation().stop();
				}
				continue;
			}

			evaluated.add(id);
			mob.setTarget(null);
			if (active.mode == ThreatMode.HESITATE) {
				mob.getNavigation().stop();
				if (opponent != null) {
					mob.getLookControl().setLookAt(opponent, 30.0F, 30.0F);
				}
			} else if (opponent != null && mob.level() instanceof ServerLevel level) {
				double[] point = destination(level, mob, opponent, tuning, safeTuning, active.level, now);
				active.targetX = point[0];
				active.targetZ = point[1];
				mob.getNavigation().moveTo(point[0], mob.getY(), point[1], ThreatRules.BACK_OFF_SPEED);
			}
		}
	}

	/** Finds monsters with a target near each player, one bounded query per player, capped per player. */
	private static void queryPlayers(MinecraftServer server, ServerState state, ThreatTuning tuning,
			SafePathingTuning safeTuning, long now, Set<UUID> evaluated) {
		int radius = tuning.assessRadiusHigh();
		int cap = tuning.maxAssessedMonsters();
		double radiusSquared = (double) radius * radius;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isRemoved() || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}

			AABB box = player.getBoundingBox().inflate(radius);
			List<Monster> monsters = new ArrayList<>(level.getEntitiesOfClass(Monster.class, box,
					monster -> monster.isAlive() && !monster.isRemoved() && monster.getTarget() != null
							&& monster.distanceToSqr(player) <= radiusSquared));
			monsters.sort(Comparator.comparingDouble(monster -> monster.distanceToSqr(player)));

			int considered = 0;
			for (Monster monster : monsters) {
				if (considered >= cap) {
					break;
				}
				UUID id = monster.getUUID();
				if (evaluated.contains(id)) {
					continue;
				}
				considered++;
				evaluated.add(id);
				evaluate(level, monster, state, tuning, safeTuning, now);
			}
		}
	}

	/** Assesses one monster against its current target and starts a hesitation or backoff if needed. */
	private static void evaluate(ServerLevel level, Mob monster, ServerState state, ThreatTuning tuning,
			SafePathingTuning safeTuning, long now) {
		UUID id = monster.getUUID();
		if (state.active.containsKey(id) || BreachManager.isBreaching(monster)
				|| NumbersManager.isWaiting(monster)) {
			return;
		}

		String typeId = EntityType.getKey(monster.getType()).toString();
		LivingEntity target = monster.getTarget();
		boolean targetValid = target != null && target.isAlive() && !target.isRemoved() && target.level() == level;
		boolean visible = targetValid && monster.hasLineOfSight(target);
		double targetDistance = targetValid ? monster.distanceTo(target) : Double.POSITIVE_INFINITY;

		boolean retreating = RetreatManager.isRetreating(monster);
		boolean searching = SearchManager.isSearching(monster);
		boolean patrolling = PatrolManager.isPatrolling(monster);
		boolean numbersBackoff = NumbersManager.isBackingOff(monster);
		boolean givingUp = ChaseManager.isGivingUp(monster, now);
		boolean vanillaEscape = hasVanillaEscapeGoal(monster);
		long nextAllowed = state.cooldownUntil.getOrDefault(id, 0L);

		int levelValue = MobDifficulty.level(monster);
		if (!ThreatRules.canStart(tuning, levelValue, typeId, false, retreating, searching, patrolling, numbersBackoff,
				givingUp, vanillaEscape, targetValid, visible, targetDistance, now, nextAllowed)) {
			return;
		}

		int allies = countAllies(level, monster, target, levelValue, tuning);
		double ownStrength = ThreatRules.ownStrength(allies, healthFraction(monster), tuning);
		double opponentStrength = opponentStrength(target, tuning);
		ThreatDecision decision = ThreatRules.decide(opponentStrength, ownStrength, levelValue, tuning);
		if (decision == ThreatDecision.ATTACK) {
			return;
		}

		if (decision == ThreatDecision.WAIT) {
			if (!DecisionRolls.roll(monster, DecisionRolls.THREAT_HESITATE,
					ConfigManager.config().get(ConfigOptions.THREAT_HESITATE_CHANCE), now)) {
				return;
			}
			long endTime = now + tuning.hesitationTicks();
			state.active.put(id, new Active(monster, ThreatMode.HESITATE, levelValue, endTime, target.getUUID(), allies));
			// The monster has cleared its target on purpose; forget the last-seen position so the
			// last-seen search does not start walking toward the opponent while it hesitates.
			MemoryStore.memory(monster).forgetLastSeen();
			monster.setTarget(null);
			monster.getNavigation().stop();
			monster.getLookControl().setLookAt(target, 30.0F, 30.0F);
			return;
		}

		if (!DecisionRolls.roll(monster, DecisionRolls.THREAT_BACK_OFF,
				ConfigManager.config().get(ConfigOptions.THREAT_BACK_OFF_CHANCE), now)) {
			return;
		}
		double[] point = destination(level, monster, target, tuning, safeTuning, levelValue, now);
		long endTime = now + tuning.backOffTicks();
		state.active.put(id, new Active(monster, ThreatMode.BACK_OFF, levelValue, endTime, target.getUUID(), 0));
		monster.setTarget(null);
		monster.getNavigation().stop();
		monster.getNavigation().moveTo(point[0], monster.getY(), point[1], ThreatRules.BACK_OFF_SPEED);
	}

	/** Handles the destination point with the shared danger-aware pathing check when it is on. */
	private static double[] destination(ServerLevel level, Mob mob, LivingEntity opponent, ThreatTuning tuning,
			SafePathingTuning safeTuning, int levelValue, long now) {
		boolean[] dangerous = SafePathCheck.dangerousAngles(level, mob, opponent.getX(), opponent.getZ(),
				tuning.backOffDistance(), safeTuning);
		PlaceMemoryManager.markBlockedAngles(mob, levelValue, opponent.getX(), opponent.getZ(), tuning.backOffDistance(),
				now, dangerous);
		ThreatRules.Destination destination = ThreatRules.destination(mob.getX(), mob.getZ(), opponent.getX(),
				opponent.getZ(), tuning.backOffDistance(),
				safeTuning.enabled() || PlaceMemoryManager.isEnabled(), dangerous);
		return new double[] {destination.x(), destination.z()};
	}

	/**
	 * Counts the living allies within {@code threatAllyRadius} of the monster, stopping once
	 * the score cap of {@link ThreatRules#MAX_COUNTED_ALLIES} is reached. No line of sight is
	 * required; the opponent itself never counts as an ally.
	 */
	private static int countAllies(ServerLevel level, Mob mob, LivingEntity target, int levelValue,
			ThreatTuning tuning) {
		double radiusSquared = (double) tuning.allyRadius() * tuning.allyRadius();
		AABB box = mob.getBoundingBox().inflate(tuning.allyRadius());
		String typeId = EntityType.getKey(mob.getType()).toString();
		List<Monster> monsters = new ArrayList<>(level.getEntitiesOfClass(Monster.class, box,
				other -> other != mob && other != target && other.isAlive() && !other.isRemoved()));
		int allies = 0;
		for (Monster other : monsters) {
			if (allies >= ThreatRules.MAX_COUNTED_ALLIES) {
				break;
			}
			if (mob.distanceToSqr(other) > radiusSquared) {
				continue;
			}
			String otherTypeId = EntityType.getKey(other.getType()).toString();
			if (ThreatRules.countsAsAlly(typeId, otherTypeId, levelValue, tuning)) {
				allies++;
			}
		}
		return allies;
	}

	private static double opponentStrength(LivingEntity opponent, ThreatTuning tuning) {
		ItemStack mainHand = opponent.getMainHandItem();
		return ThreatRules.opponentStrength(opponent.getArmorValue(), weaponKind(mainHand), healthFraction(opponent),
				tuning);
	}

	private static ThreatWeaponKind weaponKind(ItemStack stack) {
		if (stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES)) {
			return ThreatWeaponKind.MELEE;
		}
		if (stack.is(Items.BOW) || stack.is(Items.CROSSBOW) || stack.is(Items.TRIDENT)) {
			return ThreatWeaponKind.RANGED;
		}
		return ThreatWeaponKind.OTHER;
	}

	private static double healthFraction(LivingEntity entity) {
		float max = entity.getMaxHealth();
		return max <= 0.0F ? 1.0 : entity.getHealth() / max;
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

	/** A hesitation or backoff that is currently running. */
	private static final class Active {
		private final Mob mob;
		private final ThreatMode mode;
		private final int level;
		private final long endTime;
		private final UUID opponentId;
		private final int allies;
		private double targetX;
		private double targetZ;

		private Active(Mob mob, ThreatMode mode, int level, long endTime, UUID opponentId, int allies) {
			this.mob = mob;
			this.mode = mode;
			this.level = level;
			this.endTime = endTime;
			this.opponentId = opponentId;
			this.allies = allies;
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
