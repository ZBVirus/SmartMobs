package dev.zbvirus.smartmobs.mc.sensors;

import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.runtime.HeadroomPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Bounded, allocation-light world safety and occlusion checks for destination sampling. */
public final class WorldSafety {
	private WorldSafety() {
	}

	public static boolean isDangerousBlock(Block block) {
		return block == Blocks.LAVA
				|| block == Blocks.FIRE
				|| block == Blocks.SOUL_FIRE
				|| block == Blocks.MAGMA_BLOCK
				|| block == Blocks.CACTUS
				|| block == Blocks.SWEET_BERRY_BUSH
				|| block == Blocks.POWDER_SNOW
				|| block == Blocks.CAMPFIRE;
	}

	public static final double DEFAULT_HEIGHT = 2.0;
	public static final double DEFAULT_WIDTH = 1.0;

	public static boolean isSafeStandable(ServerLevel level, int x, int y, int z) {
		return isSafeStandable(level, x, y, z, DEFAULT_HEIGHT, DEFAULT_WIDTH);
	}

	/**
	 * Dimension-aware safe standing check: requires a sturdy floor under the footprint,
	 * collision-free headroom through {@code ceil(height)} blocks, and no hazards or fluids
	 * for every block column covered by the mob's width.
	 */
	public static boolean isSafeStandable(ServerLevel level, int x, int y, int z, double height, double width) {
		if (level == null) {
			return false;
		}
		if (y <= level.getMinY() + 1) {
			return false;
		}
		int headBlocks = HeadroomPolicy.requiredBlocks(height);
		int minX = footprintMin(x, width);
		int maxX = footprintMax(x, width);
		int minZ = footprintMin(z, width);
		int maxZ = footprintMax(z, width);
		for (int bx = minX; bx <= maxX; bx++) {
			for (int bz = minZ; bz <= maxZ; bz++) {
				BlockPos floorPos = new BlockPos(bx, y - 1, bz);
				if (level.isOutsideBuildHeight(floorPos) || !level.isLoaded(floorPos)) {
					return false;
				}
				BlockState floorState = level.getBlockState(floorPos);
				if (floorState.isAir() || !floorState.isFaceSturdy(level, floorPos, Direction.UP)) {
					return false;
				}
				if (!floorState.getFluidState().isEmpty() || isDangerousBlock(floorState.getBlock())) {
					return false;
				}
			}
		}
		for (int dy = 0; dy < headBlocks; dy++) {
			int by = y + dy;
			for (int bx = minX; bx <= maxX; bx++) {
				for (int bz = minZ; bz <= maxZ; bz++) {
					BlockPos bodyPos = new BlockPos(bx, by, bz);
					if (level.isOutsideBuildHeight(bodyPos) || !level.isLoaded(bodyPos)) {
						return false;
					}
					BlockState bodyState = level.getBlockState(bodyPos);
					if (!bodyState.getFluidState().isEmpty() || isDangerousBlock(bodyState.getBlock())) {
						return false;
					}
					if (!bodyState.getCollisionShape(level, bodyPos).isEmpty()) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/**
	 * True when a gap-leap intermediate cell has collision-free body clearance for the mob's
	 * dimensions and its floor is missing (a true open gap with no hazards).
	 */
	public static boolean isOpenGapCell(ServerLevel level, int cellX, int y, int cellZ, double height,
			double width) {
		if (level == null || y <= level.getMinY() + 1) {
			return false;
		}
		int headBlocks = HeadroomPolicy.requiredBlocks(height);
		int minX = footprintMin(cellX, width);
		int maxX = footprintMax(cellX, width);
		int minZ = footprintMin(cellZ, width);
		int maxZ = footprintMax(cellZ, width);
		for (int bx = minX; bx <= maxX; bx++) {
			for (int bz = minZ; bz <= maxZ; bz++) {
				BlockPos floorPos = new BlockPos(bx, y - 1, bz);
				if (level.isOutsideBuildHeight(floorPos) || !level.isLoaded(floorPos)) {
					return false;
				}
				BlockState floor = level.getBlockState(floorPos);
				if (!floor.getFluidState().isEmpty() || isDangerousBlock(floor.getBlock())) {
					return false;
				}
				if (!floor.isAir() && !floor.getCollisionShape(level, floorPos).isEmpty()) {
					return false;
				}
			}
		}
		for (int dy = 0; dy < headBlocks; dy++) {
			int by = y + dy;
			for (int bx = minX; bx <= maxX; bx++) {
				for (int bz = minZ; bz <= maxZ; bz++) {
					BlockPos bodyPos = new BlockPos(bx, by, bz);
					if (level.isOutsideBuildHeight(bodyPos) || !level.isLoaded(bodyPos)) {
						return false;
					}
					BlockState state = level.getBlockState(bodyPos);
					if (!state.getFluidState().isEmpty() || isDangerousBlock(state.getBlock())
							|| !state.getCollisionShape(level, bodyPos).isEmpty()) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/** True when the mob-sized body cells at a position are collision-free (floor ignored). */
	public static boolean isBodyClear(ServerLevel level, int cellX, int y, int cellZ, double height,
			double width) {
		if (level == null) {
			return false;
		}
		int headBlocks = HeadroomPolicy.requiredBlocks(height);
		int minX = footprintMin(cellX, width);
		int maxX = footprintMax(cellX, width);
		int minZ = footprintMin(cellZ, width);
		int maxZ = footprintMax(cellZ, width);
		for (int dy = 0; dy < headBlocks; dy++) {
			int by = y + dy;
			for (int bx = minX; bx <= maxX; bx++) {
				for (int bz = minZ; bz <= maxZ; bz++) {
					BlockPos bodyPos = new BlockPos(bx, by, bz);
					if (level.isOutsideBuildHeight(bodyPos) || !level.isLoaded(bodyPos)) {
						return false;
					}
					BlockState state = level.getBlockState(bodyPos);
					if (!state.getFluidState().isEmpty() || isDangerousBlock(state.getBlock())
							|| !state.getCollisionShape(level, bodyPos).isEmpty()) {
						return false;
					}
				}
			}
		}
		return true;
	}

	private static int footprintMin(int centerBlock, double width) {
		double half = Math.max(0.0, width / 2.0 - 1.0e-4);
		return (int) Math.floor(centerBlock + 0.5 - half);
	}

	private static int footprintMax(int centerBlock, double width) {
		double half = Math.max(0.0, width / 2.0 - 1.0e-4);
		return (int) Math.floor(centerBlock + 0.5 + half);
	}

	/** Finds a safe standing Y near a reference block Y, returning null when none is safe. */
	public static Integer findStandableY(ServerLevel level, int x, int refBlockY, int z, int verticalRange) {
		return findStandableY(level, x, refBlockY, z, verticalRange, DEFAULT_HEIGHT, DEFAULT_WIDTH);
	}

	public static Integer findStandableY(ServerLevel level, int x, int refBlockY, int z, int verticalRange,
			double height, double width) {
		if (isSafeStandable(level, x, refBlockY, z, height, width)) {
			return refBlockY;
		}
		for (int dy = 1; dy <= verticalRange; dy++) {
			if (isSafeStandable(level, x, refBlockY + dy, z, height, width)) {
				return refBlockY + dy;
			}
			if (isSafeStandable(level, x, refBlockY - dy, z, height, width)) {
				return refBlockY - dy;
			}
		}
		return null;
	}

	/** Finds a safe candidate around a column, or null. */
	public static Vec3 findSafeCandidate(ServerLevel level, double x, double z, double referenceY,
			int verticalRange) {
		return findSafeCandidate(level, x, z, referenceY, verticalRange, DEFAULT_HEIGHT, DEFAULT_WIDTH);
	}

	public static Vec3 findSafeCandidate(ServerLevel level, double x, double z, double referenceY,
			int verticalRange, double height, double width) {
		int bx = (int) Math.floor(x);
		int bz = (int) Math.floor(z);
		int refBlockY = (int) Math.floor(referenceY);
		Integer y = findStandableY(level, bx, refBlockY, bz, verticalRange, height, width);
		if (y == null) {
			return null;
		}
		return new Vec3(bx + 0.5, y, bz + 0.5);
	}

	/** True when solid terrain blocks the sampled segment between two eye positions. */
	public static boolean isOccluded(ServerLevel level, Vec3 fromEye, Vec3 toEye) {
		double dx = toEye.x() - fromEye.x();
		double dy = toEye.y() - fromEye.y();
		double dz = toEye.z() - fromEye.z();
		double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (distance < 0.5) {
			return false;
		}
		int samples = Math.max(4, Math.min(16, (int) (distance * 1.5)));
		for (int i = 1; i < samples; i++) {
			double t = i / (double) samples;
			int bx = (int) Math.floor(fromEye.x() + dx * t);
			int by = (int) Math.floor(fromEye.y() + dy * t);
			int bz = (int) Math.floor(fromEye.z() + dz * t);
			BlockPos pos = new BlockPos(bx, by, bz);
			if (!level.isLoaded(pos)) {
				return true;
			}
			BlockState state = level.getBlockState(pos);
			if (!state.isAir() && !state.getCollisionShape(level, pos).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	public static boolean hasLineOfSight(ServerLevel level, Vec3 fromEye, Vec3 toEye) {
		return !isOccluded(level, fromEye, toEye);
	}

	public static boolean hasSkyExposure(ServerLevel level, Vec3 feetPosition) {
		BlockPos body = BlockPos.containing(feetPosition.x(), feetPosition.y() + 0.5, feetPosition.z());
		return level.canSeeSky(body);
	}

	public static Vec3 eyeAbove(Vec3 feet, double height) {
		return new Vec3(feet.x(), feet.y() + height, feet.z());
	}
}
