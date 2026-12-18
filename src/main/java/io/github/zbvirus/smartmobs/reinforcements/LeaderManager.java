package io.github.zbvirus.smartmobs.reinforcements;

import java.util.concurrent.atomic.AtomicBoolean;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;

import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;
import io.github.zbvirus.smartmobs.difficulty.Difficulty;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.leader.LeaderCommandManager;

/**
 * Recognises vanilla leader zombies and rolls the mod's extra leader chance on fresh
 * zombie spawns in older worlds.
 *
 * <p>A leader is a {@link Zombie} that is not a {@link ZombifiedPiglin} and whose
 * {@code SPAWN_REINFORCEMENTS_CHANCE} attribute has the permanent modifier
 * {@code minecraft:leader_zombie_bonus}. Vanilla adds that modifier, together with a max
 * health modifier of the same id, when its own roll makes a leader; the modifier is saved
 * with the mob. The mod recognises a leader by that modifier alone and never names a mob.
 *
 * <p>Rule 1's documented exception: when a zombie (including a husk, drowned or zombie
 * villager) spawns fresh at pressure level 2 or higher, on Normal or Hard difficulty, and
 * the game did not already make it a leader, the mod rolls an extra chance
 * {@code min(leaderChanceMax, leaderChance * ageStep)} at the world's age step. On success
 * it applies the same effects the game applies to a leader zombie. A mob loaded from disk
 * is never rolled again.
 */
public final class LeaderManager {
	/** The modifier id vanilla uses for a leader zombie's two attribute modifiers. */
	public static final Identifier LEADER_ZOMBIE_BONUS_ID = Identifier.withDefaultNamespace("leader_zombie_bonus");

	private static final AtomicBoolean INITIALISED = new AtomicBoolean();

	private LeaderManager() {
	}

	/** Registers the entity load hook. Called once from the server entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerEntityEvents.ALLOW_LOAD.register((entity, level, reason, loadedFromDisk) -> {
				onEntityLoad(entity, loadedFromDisk);
				return true;
			});
		}
	}

	private static void onEntityLoad(Entity entity, boolean loadedFromDisk) {
		if (!(entity instanceof Zombie zombie) || zombie instanceof ZombifiedPiglin || zombie.isRemoved()
				|| !zombie.isAlive()) {
			return;
		}

		boolean alreadyLeader = isLeader(zombie);
		if (alreadyLeader) {
			// A leader loaded from disk keeps its saved modifier and is still a leader.
			LeaderCommandManager.trackLeader(zombie);
		}
		if (loadedFromDisk) {
			return;
		}

		SmartMobsConfig config;
		try {
			config = ConfigManager.config();
		} catch (IllegalStateException e) {
			// The config loads when the server has started; entities added before then are
			// left as they are.
			return;
		}

		ReinforcementsTuning tuning = ReinforcementsTuning.from(config, MobDifficulty.worldStage(zombie.level()),
				MobDifficulty.ageStep(zombie.level()));
		if (!tuning.enabled()) {
			return;
		}

		String typeId = EntityType.getKey(zombie.getType()).toString();
		if (tuning.isSkipped(typeId)) {
			return;
		}

		int level = MobDifficulty.level(zombie);
		net.minecraft.world.Difficulty difficulty = zombie.level().getDifficulty();
		boolean normalOrHard = difficulty == net.minecraft.world.Difficulty.NORMAL || difficulty == net.minecraft.world.Difficulty.HARD;
		double extraChance = Difficulty.extraLeaderChance(tuning.ageStep(), tuning.leaderChance(), tuning.leaderChanceMax());
		double roll = zombie.getRandom().nextDouble();
		if (LeaderRules.rollsExtraLeader(level, true, false, false, alreadyLeader, normalOrHard, roll, extraChance,
				tuning.baseLevel())) {
			applyLeader(zombie);
		}
	}

	/**
	 * Whether the mob is a leader now: a living zombie that is not a zombified piglin and
	 * whose {@code SPAWN_REINFORCEMENTS_CHANCE} attribute has the
	 * {@code leader_zombie_bonus} modifier.
	 */
	public static boolean isLeader(Mob mob) {
		if (!(mob instanceof Zombie zombie) || zombie instanceof ZombifiedPiglin || zombie.isRemoved() || !zombie.isAlive()) {
			return false;
		}

		AttributeInstance attribute = zombie.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE);
		return attribute != null && attribute.hasModifier(LEADER_ZOMBIE_BONUS_ID);
	}

	/**
	 * Applies the same effects vanilla applies to a leader zombie: the two permanent
	 * modifiers with the id {@code leader_zombie_bonus} and vanilla's random ranges, door
	 * breaking, and health set to the new maximum.
	 */
	private static void applyLeader(Zombie zombie) {
		AttributeInstance reinforcements = zombie.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE);
		AttributeInstance health = zombie.getAttribute(Attributes.MAX_HEALTH);
		if (reinforcements == null || health == null) {
			return;
		}

		RandomSource random = zombie.getRandom();
		reinforcements.addOrReplacePermanentModifier(new AttributeModifier(LEADER_ZOMBIE_BONUS_ID,
				random.nextDouble() * 0.25 + 0.5, AttributeModifier.Operation.ADD_VALUE));
		health.addOrReplacePermanentModifier(new AttributeModifier(LEADER_ZOMBIE_BONUS_ID, random.nextDouble() * 3.0 + 1.0,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		zombie.setCanBreakDoors(true);
		zombie.setHealth(zombie.getMaxHealth());
		LeaderCommandManager.trackLeader(zombie);
	}
}
