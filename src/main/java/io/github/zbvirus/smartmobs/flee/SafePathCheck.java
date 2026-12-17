package io.github.zbvirus.smartmobs.flee;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The server-side danger check for candidate destinations. Only cheap block reads are made
 * at the destination column: the block at and one above the standing spot for hazards, then
 * at most {@code safePathMaxDrop + 1} blocks downward for ground. A destination in an
 * unloaded chunk is treated as safe and stops the downward scan so no chunk is loaded.
 *
 * <p>The checked hazards are lava, fire (including soul fire), cactus, sweet berry bushes
 * and powder snow. A destination is also dangerous when the first ground block is deeper
 * than {@code safePathMaxDrop} blocks below the standing spot.
 */
public final class SafePathCheck {
	private SafePathCheck() {
	}

	/**
	 * The danger result for each of the seven candidate points, in {@link HidePoint} order.
	 * When danger-aware pathing is switched off no block is read and every entry is false.
	 * At most seven candidates are checked, one column each.
	 */
	public static boolean[] dangerousAngles(ServerLevel level, Mob mob, double threatX, double threatZ,
			double distance, SafePathingTuning tuning) {
		boolean[] dangerous = new boolean[HidePoint.CANDIDATE_COUNT];
		if (!tuning.enabled()) {
			return dangerous;
		}

		List<HidePoint.Point> candidates = HidePoint.candidates(mob.getX(), mob.getZ(), threatX, threatZ, distance);
		for (int i = 0; i < dangerous.length; i++) {
			dangerous[i] = isDangerous(level, candidates.get(i), mob.getY(), tuning.maxDrop());
		}
		return dangerous;
	}

	/** Whether the destination column is above a hazard or over a drop deeper than {@code maxDrop}. */
	public static boolean isDangerous(ServerLevel level, HidePoint.Point point, double mobY, int maxDrop) {
		int x = (int) Math.floor(point.x());
		int y = (int) Math.floor(mobY);
		int z = (int) Math.floor(point.z());
		BlockPos feet = new BlockPos(x, y, z);
		if (!level.isLoaded(feet)) {
			return false;
		}
		if (isHazard(level.getBlockState(feet))) {
			return true;
		}
		BlockPos head = feet.above();
		if (!level.isLoaded(head)) {
			return false;
		}
		if (isHazard(level.getBlockState(head))) {
			return true;
		}

		for (int drop = 0; drop <= maxDrop; drop++) {
			BlockPos below = feet.below(1 + drop);
			if (!level.isLoaded(below)) {
				return false;
			}
			if (isGround(level, below)) {
				return SafePath.dropTooDeep(drop, maxDrop);
			}
		}
		return true;
	}

	private static boolean isHazard(BlockState state) {
		return state.is(Blocks.LAVA) || state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)
				|| state.is(Blocks.CACTUS) || state.is(Blocks.SWEET_BERRY_BUSH)
				|| state.is(Blocks.POWDER_SNOW);
	}

	private static boolean isGround(ServerLevel level, BlockPos pos) {
		return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}
}
