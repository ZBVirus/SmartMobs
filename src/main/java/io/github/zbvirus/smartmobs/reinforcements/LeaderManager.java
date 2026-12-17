package io.github.zbvirus.smartmobs.reinforcements;

import java.util.concurrent.atomic.AtomicBoolean;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;

import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;
import io.github.zbvirus.smartmobs.difficulty.MobDifficulty;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.memory.MobMemory;

/**
 * Makes and recognises leaders: ordinary monsters identified by a name tag showing their
 * own vanilla display name.
 *
 * <p>Fabric's entity load event tells a fresh spawn from an entity loaded from disk:
 * {@code loadedFromDisk} is false when an entity is added to a level and true when its
 * chunk is loaded back. A fresh monster is rolled for leadership once, at an active
 * pressure level; a loaded monster is only recognised by its saved name and is never
 * rolled again. The decision is therefore stable across chunk unloads and loads.
 *
 * <p>A leader is given only a custom name, never {@code setPersistenceRequired()}. Vanilla
 * keeps a named mob from despawning because the name tag item sets that flag; a custom name
 * alone does not, so a leader despawns like the others of its kind.
 */
public final class LeaderManager {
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
		if (!(entity instanceof Monster mob) || mob.isRemoved() || !mob.isAlive()) {
			return;
		}

		SmartMobsConfig config;
		try {
			config = ConfigManager.config();
		} catch (IllegalStateException e) {
			// The config loads when the server has started; entities added before then are
			// recognised lazily by their name when a leader is actually asked about.
			return;
		}

		ReinforcementsTuning tuning = ReinforcementsTuning.from(config);
		String typeId = EntityType.getKey(mob.getType()).toString();
		if (tuning.isSkipped(typeId)) {
			return;
		}

		String displayName = displayName(mob);
		String customName = customName(mob);
		if (LeaderRules.leaderOnLoad(true, displayName, customName)) {
			rememberLeader(mob, true);
			return;
		}

		if (loadedFromDisk) {
			// A loaded mob is never rolled again; a name that is not a leader name means it
			// was not made a leader when it spawned.
			MinecraftServer server = mob.level().getServer();
			if (server != null) {
				MobMemory existing = MemoryStore.of(server).get(mob.getUUID());
				if (existing != null) {
					existing.setLeader(false);
				}
			}
			return;
		}

		// A mob with another custom name is somebody's named mob; leave it alone.
		if (customName != null) {
			return;
		}

		if (!tuning.enabled() || tuning.leaderChance() <= 0.0) {
			return;
		}

		double roll = mob.getRandom().nextDouble();
		if (!(roll < tuning.leaderChance())) {
			return;
		}

		int level = MobDifficulty.level(mob);
		if (LeaderRules.rollsLeader(level, true, false, false, roll, tuning.leaderChance(), tuning.baseLevel())) {
			mob.setCustomName(mob.getType().getDescription());
			mob.setCustomNameVisible(true);
			rememberLeader(mob, true);
		}
	}

	/**
	 * Whether the mob counts as a leader now: a living monster whose saved custom name is
	 * its own type's display name, or whose memory record says it was made a leader.
	 */
	public static boolean isLeader(Mob mob) {
		if (!(mob instanceof Monster) || mob.isRemoved() || !mob.isAlive()) {
			return false;
		}

		MinecraftServer server = mob.level().getServer();
		if (server != null) {
			MobMemory memory = MemoryStore.of(server).get(mob.getUUID());
			if (memory != null && memory.leader()) {
				return true;
			}
		}

		return LeaderRules.leaderOnLoad(true, displayName(mob), customName(mob));
	}

	private static void rememberLeader(Mob mob, boolean leader) {
		MobMemory memory = MemoryStore.memory(mob);
		memory.setLeader(leader);
	}

	private static String displayName(Mob mob) {
		return mob.getType().getDescription().getString();
	}

	private static String customName(Mob mob) {
		return mob.getCustomName() == null ? null : mob.getCustomName().getString();
	}
}
