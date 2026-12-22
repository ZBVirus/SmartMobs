package io.github.zbvirus.smartmobs.state;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.DoubleSupplier;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;

import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;
import io.github.zbvirus.smartmobs.debug.ModDebug;

/**
 * The shared decision roll of every mechanic that decides to start something.
 *
 * <p>A mechanic calls {@link #roll(LivingEntity, String, double, long)} when it is about
 * to start a new episode and has already passed its own start conditions. The call uses the
 * mob's own random source and one map lookup in a per-server map keyed by mob UUID and
 * mechanic key. A passing roll clears the mob's retry entry for that mechanic; a failing
 * roll stores the time at which that mechanic may roll for that mob again, {@code now +
 * general.decisionRetryTicks}, and returns false. While that time is in the future the
 * mechanic is skipped for the mob without rolling. The map holds at most
 * {@code general.maxDecisionMemory} entries per server and evicts the oldest entry first.
 * It is cleared for a mob when the entity unloads and for the server when it stops.
 */
public final class DecisionRolls {
	public static final String FLEE_HIDE = "flee";
	public static final String RETREAT_START = "retreat";
	public static final String RECOVER_START = "recover";
	public static final String SEARCH_START = "search";
	public static final String PATROL_START = "patrol";
	public static final String NUMBERS_BACK_OFF = "numbersBackOff";
	public static final String NUMBERS_GATHER = "gather";
	public static final String THREAT_HESITATE = "threatHesitate";
	public static final String THREAT_BACK_OFF = "threatBackOff";
	public static final String KITING_START = "kiting";
	public static final String COVER_START = "cover";
	public static final String FLANK_START = "flank";
	public static final String BATTLE_LINES_START = "battleLines";
	public static final String PACK_HUNT_CUT_OFF = "packHunt";
	public static final String SUN_SHELTER_START = "sunShelter";
	public static final String VILLAGE_SHELTER_START = "villageShelter";
	public static final String PLACE_MEMORY_DETOUR = "placeMemory";
	public static final String BREACH_ORDER = "breach";
	public static final String GIVE_UP_LIMIT = "giveUp";

	private static final AtomicBoolean INITIALISED = new AtomicBoolean();
	private static final Map<Object, Memory> SERVERS = new IdentityHashMap<>();

	private DecisionRolls() {
	}

	/** Registers the entity unload and server stop cleanup hooks. Called once from the entrypoint. */
	public static void init() {
		if (INITIALISED.compareAndSet(false, true)) {
			ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
				MinecraftServer server = level.getServer();
				if (server != null) {
					remove(server, entity.getUUID());
				}
			});
			ServerLifecycleEvents.SERVER_STOPPED.register(DecisionRolls::drop);
		}
	}

	/**
	 * Rolls a mechanic's start chance for a mob at {@code now}. Returns true when the
	 * mechanic may start; false means it must not start this time and, when the roll
	 * actually happened, it will not roll again for that mob until the retry time passes.
	 */
	public static boolean roll(LivingEntity mob, String mechanic, double chance, long now) {
		if (mob == null || mob.level() == null) {
			return true;
		}
		MinecraftServer server = mob.level().getServer();
		if (server == null) {
			return true;
		}
		SmartMobsConfig config = ConfigManager.config();
		int retryTicks = config.get(ConfigOptions.DECISION_RETRY_TICKS);
		int maxEntries = config.get(ConfigOptions.MAX_DECISION_MEMORY);
		RollOutcome outcome = rollOutcome(server, mob.getUUID(), mechanic, chance, now, retryTicks, maxEntries,
				() -> mob.getRandom().nextDouble());
		if (!outcome.inRetryWindow()) {
			ModDebug.roll(mob, mechanic, outcome.rolled(), chance, outcome.passed(), outcome.retrySet(), retryTicks,
					now);
		}
		return outcome.passed();
	}

	/** The result of one decision roll, including what actually happened for debug output. */
	record RollOutcome(boolean passed, boolean inRetryWindow, double rolled, boolean retrySet) {
	}

	/** The testable core: the server is any identity token, and the random source is supplied by the caller. */
	static boolean roll(Object server, UUID mobId, String mechanic, double chance, long now, int retryTicks,
			int maxEntries, DoubleSupplier random) {
		return rollOutcome(server, mobId, mechanic, chance, now, retryTicks, maxEntries, random).passed();
	}

	/** The testable core that also reports the rolled value and whether a retry wait was set. */
	static RollOutcome rollOutcome(Object server, UUID mobId, String mechanic, double chance, long now,
			int retryTicks, int maxEntries, DoubleSupplier random) {
		Memory memory = SERVERS.get(server);
		if (memory == null) {
			memory = new Memory();
			SERVERS.put(server, memory);
		}
		return memory.roll(new RollKey(mobId, mechanic), chance, now, retryTicks, maxEntries, random);
	}

	/** Drops all retry entries of one mob, called when the entity unloads. */
	static void remove(Object server, UUID mobId) {
		Memory memory = SERVERS.get(server);
		if (memory == null) {
			return;
		}
		Iterator<RollKey> iterator = memory.retries.keySet().iterator();
		while (iterator.hasNext()) {
			if (iterator.next().mobId().equals(mobId)) {
				iterator.remove();
			}
		}
	}

	/** Drops every retry entry of one server, called on server stop and by the unit tests. */
	static void drop(Object server) {
		Memory memory = SERVERS.remove(server);
		if (memory != null) {
			memory.retries.clear();
		}
	}

	/** The number of stored retry entries for one server, for unit tests. */
	static int trackedCount(Object server) {
		Memory memory = SERVERS.get(server);
		return memory == null ? 0 : memory.retries.size();
	}

	private record RollKey(UUID mobId, String mechanic) {
	}

	private static final class Memory {
		private final LinkedHashMap<RollKey, Long> retries = new LinkedHashMap<>();

		private RollOutcome roll(RollKey key, double chance, long now, int retryTicks, int maxEntries,
				DoubleSupplier random) {
			Long retryUntil = retries.get(key);
			if (retryUntil != null) {
				if (now < retryUntil) {
					return new RollOutcome(false, true, 0.0, false);
				}
				retries.remove(key);
			}

			double rolled;
			boolean passed;
			if (chance >= 1.0) {
				rolled = 1.0;
				passed = true;
			} else if (chance <= 0.0) {
				rolled = 0.0;
				passed = false;
			} else {
				rolled = random.getAsDouble();
				passed = rolled < chance;
			}

			if (passed) {
				retries.remove(key);
				return new RollOutcome(true, false, rolled, false);
			}

			long retry = now + retryTicks;
			retries.remove(key);
			retries.put(key, retry);
			if (maxEntries < 0) {
				maxEntries = 0;
			}
			while (retries.size() > maxEntries) {
				Iterator<RollKey> oldest = retries.keySet().iterator();
				if (!oldest.hasNext()) {
					break;
				}
				oldest.next();
				oldest.remove();
			}
			return new RollOutcome(false, false, rolled, true);
		}
	}
}
