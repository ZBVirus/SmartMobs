package io.github.zbvirus.smartmobs.difficulty;

import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import io.github.zbvirus.smartmobs.config.ConfigManager;
import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;
import io.github.zbvirus.smartmobs.memory.MemoryStore;
import io.github.zbvirus.smartmobs.memory.MobMemory;

/**
 * Reads the facts of a mob's place on the server and keeps the mob's pressure level up to
 * date.
 *
 * <p>The level is computed lazily: only when a mechanic asks for it through
 * {@link #level(LivingEntity)} and the mob's cached level is older than
 * {@code general.levelRefreshTicks}. Nothing scans the loaded mobs and nothing runs per
 * tick. The result is stored in the mob's {@link MobMemory}, and a behaviour that starts
 * keeps a copy of the level it started with until it ends.
 */
public final class MobDifficulty {
	/** One game day of the Overworld clock, as in vanilla's day timeline. */
	public static final int TICKS_PER_DAY = 24000;

	/**
	 * The structures of tier 4 that lie in the Overworld and the Nether. The End is tier 4 as
	 * a whole, so its end cities need no test.
	 */
	private static final Set<ResourceKey<Structure>> LATE_GAME_STRUCTURES = Set.of(
			BuiltinStructures.ANCIENT_CITY,
			BuiltinStructures.BASTION_REMNANT,
			BuiltinStructures.OCEAN_MONUMENT,
			BuiltinStructures.TRIAL_CHAMBERS,
			BuiltinStructures.WOODLAND_MANSION);

	private MobDifficulty() {
	}

	/**
	 * The pressure level of the mob: the level stored in its memory, computed again only if
	 * it has never been computed or is older than {@code general.levelRefreshTicks}.
	 */
	public static int level(LivingEntity mob) {
		MobMemory memory = MemoryStore.memory(mob);
		long now = mob.level().getGameTime();
		int refreshTicks = ConfigManager.config().get(ConfigOptions.LEVEL_REFRESH_TICKS);
		if (!memory.levelExpired(now, refreshTicks)) {
			return memory.pressureLevel();
		}

		int placeTier = Difficulty.placeTier(facts(mob));
		int worldStage = Difficulty.worldStage(gameDay(mob.level()),
				ConfigManager.config().get(ConfigOptions.WORLD_STAGE_DAYS));
		memory.storeLevel(Difficulty.pressureLevel(worldStage, placeTier), placeTier, now);
		return memory.pressureLevel();
	}

	/**
	 * Reads the facts of the mob's place.
	 *
	 * <p>It is day when vanilla considers it bright outside ({@link Level#isBrightOutside()}):
	 * the sky light level is then at least 12 of 15. Rain at noon lowers it to 12 and the day
	 * stays day; a thunderstorm lowers it to 10 and counts as night, as it does for beds.
	 *
	 * <p>Sky light reaches the mob when the sky light at the block of the mob's eyes is full,
	 * which is vanilla's {@link Level#canSeeSky(BlockPos)}. Glass and a single block overhead
	 * let the light in from the side; a roof of a few blocks, water or leaves above the eyes
	 * do not.
	 */
	public static PlaceFacts facts(LivingEntity mob) {
		Level level = mob.level();
		if (!(level instanceof ServerLevel serverLevel)) {
			throw new IllegalStateException("The place of a mob is read on a server level, not " + level);
		}

		return new PlaceFacts(dimension(level.dimension()), level.isBrightOutside(),
				level.canSeeSky(BlockPos.containing(mob.getEyePosition())), inLateGameStructure(serverLevel, mob.blockPosition()));
	}

	/** The game day of the world: the Overworld clock divided by the length of a day, counted from 0. */
	public static long gameDay(Level level) {
		return Math.floorDiv(level.getOverworldClockTime(), TICKS_PER_DAY);
	}

	/** The world stage of the level on its current game day. */
	public static int worldStage(Level level) {
		return Difficulty.worldStage(gameDay(level), ConfigManager.config().get(ConfigOptions.WORLD_STAGE_DAYS));
	}

	/** The age step of the level on its current game day. */
	public static long ageStep(Level level) {
		SmartMobsConfig config = ConfigManager.config();
		return Difficulty.ageStep(gameDay(level), config.get(ConfigOptions.WORLD_STAGE_DAYS),
				config.get(ConfigOptions.WORLD_AGE_STEP_DAYS));
	}

	private static Dimension dimension(ResourceKey<Level> dimension) {
		if (dimension == Level.OVERWORLD) {
			return Dimension.OVERWORLD;
		}

		if (dimension == Level.NETHER) {
			return Dimension.NETHER;
		}

		return dimension == Level.END ? Dimension.END : Dimension.OTHER;
	}

	/**
	 * Whether the block is inside a piece of one of the late-game structures, as vanilla
	 * checks it for its own structure tests: the structure references of the mob's chunk are
	 * filtered to the listed structures and the piece bounding boxes are tested. The chunk
	 * of a loaded mob is loaded, so no chunk is loaded or generated for this.
	 */
	private static boolean inLateGameStructure(ServerLevel level, BlockPos pos) {
		StructureStart start = level.structureManager().getStructureWithPieceAt(pos,
				(Holder<Structure> structure) -> structure.is(LATE_GAME_STRUCTURES::contains));
		return start.isValid();
	}
}
