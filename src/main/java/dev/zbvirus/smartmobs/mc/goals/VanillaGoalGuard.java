package dev.zbvirus.smartmobs.mc.goals;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.mc.entity.SpawnReasonAccess;
import dev.zbvirus.smartmobs.runtime.FarmProtection;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.entity.schedule.Activity;

/**
 * Guarded vanilla-state checks shared by SmartMobGoal and RangedPositionGoal. Callers cache
 * the result for a short interval; scans are bounded to the mob's own goal selector and
 * (for villagers) its currently running brain behaviors.
 */
public final class VanillaGoalGuard {
	public static final int CACHE_TICKS = 10;

	private VanillaGoalGuard() {
	}

	public static boolean computeProtected(Mob mob, ResolvedProfile profile) {
		return computeProtected(mob, profile, true);
	}

	/**
	 * Runtime-decision gate variant. Same cheap protected states as {@link #computeProtected}
	 * except no-AI: test/command scenarios use no-AI as an inert movement freeze while still
	 * expecting the runtime to track and decide for the mob, while vanilla AI goals cannot
	 * run anyway. Spawner, raid, leashed, passenger, in-love, tamed, sitting, sleeping,
	 * trading, and running protected goals still skip runtime decisions entirely.
	 */
	public static boolean computeRuntimeProtected(Mob mob, ResolvedProfile profile) {
		return computeProtected(mob, profile, false);
	}

	private static boolean computeProtected(Mob mob, ResolvedProfile profile, boolean includeNoAi) {
		if (mob == null || profile == null) {
			return true;
		}
		boolean tamed = profile.tamed() || (mob instanceof TamableAnimal ta && ta.isTame());
		boolean inLove = mob instanceof Animal animal && animal.isInLove();
		boolean sitting = mob instanceof TamableAnimal ta && ta.isInSittingPose();
		boolean orderedToSit = mob instanceof TamableAnimal ta && ta.isOrderedToSit();
		boolean leashed = mob.isLeashed();
		boolean passenger = mob.isPassenger();
		boolean sleeping = mob.isSleeping();
		boolean trading = mob instanceof AbstractVillager villager && villager.isTrading();
		boolean noAi = includeNoAi && mob.isNoAi();
		FarmProtection.MobState state = new FarmProtection.MobState(inLove, tamed, sitting, orderedToSit,
				leashed, passenger, sleeping, trading, noAi);
		// Short-circuit all cheap protected states before touching raid/level or goal state.
		if (FarmProtection.isProtectedVanillaState(state)) {
			return true;
		}
		if (mob instanceof SpawnReasonAccess access && access.smartmobs$isSpawnerSpawned()) {
			return true;
		}
		boolean raidActive = isRaidActive(mob);
		if (raidActive) {
			return true;
		}
		boolean protectedVanillaGoal = hasProtectedVanillaGoal(mob) || hasProtectedVillagerWork(mob);
		return protectedVanillaGoal;
	}

	/** Whether the mob is in an active raid or raider raid state. */
	public static boolean isRaidActive(Mob mob) {
		if (mob == null) {
			return false;
		}
		if (mob instanceof Raider raider && (raider.hasRaid() || raider.hasActiveRaid())) {
			return true;
		}
		if (mob.level() instanceof ServerLevel level) {
			return level.isRaided(mob.blockPosition());
		}
		return false;
	}

	/** Whether a protected vanilla goal is running or can start right now. */
	public static boolean hasProtectedVanillaGoal(Mob mob) {
		GoalSelector selector = mob.getGoalSelector();
		if (selector == null) {
			return false;
		}
		for (WrappedGoal wrapped : selector.getAvailableGoals()) {
			if (wrapped == null || wrapped.getGoal() == null) {
				continue;
			}
			Goal goal = wrapped.getGoal();
			if (!isProtectedGoalType(goal.getClass())) {
				continue;
			}
			// Never invoke protected Goal#canUse(): it may have POI/path/RNG side effects.
			// Only already-running vanilla goals are treated as active protected state;
			// explicit cheap mob state predicates above cover the startable cases.
			if (wrapped.isRunning()) {
				return true;
			}
		}
		return false;
	}

	private static boolean isProtectedGoalType(Class<?> type) {
		Class<?> current = type;
		while (current != null && current != Object.class) {
			if (FarmProtection.isProtectedGoalClass(current.getSimpleName())) {
				return true;
			}
			current = current.getSuperclass();
		}
		return false;
	}

	/** Villagers use brain behaviors for work/trade/raid; yield while one is running. */
	public static boolean hasProtectedVillagerWork(Mob mob) {
		if (!(mob instanceof Villager villager)) {
			return false;
		}
		Brain<Villager> brain = villager.getBrain();
		if (brain == null) {
			return false;
		}
		for (BehaviorControl<? super Villager> behavior : brain.getRunningBehaviors()) {
			if (behavior != null && FarmProtection.isProtectedVillagerBehavior(behavior.getClass().getSimpleName())) {
				return true;
			}
		}
		Optional<Activity> activity = brain.getActiveNonCoreActivity();
		if (activity.isPresent()) {
			Activity active = activity.get();
			return active == Activity.RAID || active == Activity.PRE_RAID || active == Activity.CELEBRATE;
		}
		return false;
	}
}
