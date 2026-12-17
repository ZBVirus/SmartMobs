package io.github.zbvirus.smartmobs.search;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import io.github.zbvirus.smartmobs.flee.HideRay;

/**
 * The server-side checks for a candidate attack standing point: the standing blocks are
 * clear, a straight walk at body height to the last-seen position is not blocked, and the
 * eye-level line of sight to it is clear. Barrier blocks are treated as empty like the
 * hiding checks, and a position in an unloaded chunk stops the ray without loading it.
 */
public final class SearchSight {
	private SearchSight() {
	}

	/**
	 * Whether a mob can stand at the candidate block and walk straight to the last-seen
	 * block at body height without a block collider in the way.
	 */
	public static boolean clearPath(ServerLevel level, BlockPos candidate, SearchPoint lastSeen, Mob mob) {
		if (!standable(level, candidate)) {
			return false;
		}

		double feetY = candidate.getY() + 0.5;
		Vec3 from = new Vec3(candidate.getX() + 0.5, feetY, candidate.getZ() + 0.5);
		Vec3 to = new Vec3(lastSeen.x() + 0.5, feetY, lastSeen.z() + 0.5);
		return clear(level, mob, from, to);
	}

	/** Whether the candidate standing block has line of sight to the last-seen position. */
	public static boolean hasLineOfSight(ServerLevel level, BlockPos candidate, SearchPoint lastSeen, Mob mob) {
		double eyeHeight = mob.getEyeHeight();
		Vec3 from = new Vec3(candidate.getX() + 0.5, candidate.getY() + eyeHeight, candidate.getZ() + 0.5);
		Vec3 to = new Vec3(lastSeen.x() + 0.5, lastSeen.y() + eyeHeight, lastSeen.z() + 0.5);
		return clear(level, mob, from, to);
	}

	private static boolean standable(ServerLevel level, BlockPos candidate) {
		if (!level.isLoaded(candidate)) {
			return false;
		}
		VoxelShape feet = level.getBlockState(candidate).getCollisionShape(level, candidate);
		if (!feet.isEmpty()) {
			return false;
		}
		VoxelShape head = level.getBlockState(candidate.above()).getCollisionShape(level, candidate.above());
		if (!head.isEmpty()) {
			return false;
		}
		return !level.getBlockState(candidate.below()).getCollisionShape(level, candidate.below()).isEmpty();
	}

	private static boolean clear(ServerLevel level, Mob mob, Vec3 from, Vec3 to) {
		CollisionContext collision = CollisionContext.of(mob);
		HideRay.Step ending = BlockGetter.traverseBlocks(from, to, level, (getter, pos) -> {
			boolean loaded = level.isLoaded(pos);
			BlockState state = loaded ? getter.getBlockState(pos) : null;
			boolean barrier = state != null && state.is(Blocks.BARRIER);
			boolean collides = false;
			if (state != null && !barrier) {
				VoxelShape shape = ClipContext.Block.COLLIDER.get(state, getter, pos, collision);
				collides = !shape.isEmpty() && shape.clip(from, to, pos) != null;
			}
			HideRay.Step step = HideRay.classify(loaded, barrier, collides);
			return step == HideRay.Step.CLEAR ? null : step;
		}, getter -> HideRay.Step.CLEAR);
		// An unloaded chunk stops the ray and does not count as blocked, so no chunk is loaded.
		return ending != HideRay.Step.BLOCKED;
	}
}
