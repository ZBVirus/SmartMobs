package io.github.zbvirus.smartmobs.flee;

import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The server-side visibility test for hiding points. A threat cannot see a candidate when
 * a block-collider raycast from the threat's eye position to the point at the height a mob
 * of the fleeing mob's size would stand there hits a block. Barrier blocks are ignored
 * because they are invisible test and map walls, not real cover. A position in an unloaded
 * chunk is treated as visible and stops the ray there, so a long ray never loads or
 * generates chunks. The mob's own ability to see the threat is not part of this test.
 */
public final class HideSight {
	private HideSight() {
	}

	/**
	 * The hidden result for each of the seven candidate points, in {@link HidePoint}
	 * order. At most seven raycasts are made, and the loop stops at the first hidden
	 * candidate because the selection only needs candidates before it ruled out.
	 */
	public static boolean[] hiddenAngles(ServerLevel level, Vec3 threatEye, Mob mob, double threatX, double threatZ,
			double distance) {
		List<HidePoint.Point> candidates = HidePoint.candidates(mob.getX(), mob.getZ(), threatX, threatZ, distance);
		boolean[] hidden = new boolean[HidePoint.CANDIDATE_COUNT];
		for (int i = 0; i < hidden.length; i++) {
			if (cannotSee(level, threatEye, mob, candidates.get(i))) {
				hidden[i] = true;
				break;
			}
		}
		return hidden;
	}

	/**
	 * Whether a block-collider raycast from the threat's eyes to the candidate point is
	 * blocked. The target sits at the eye height of a mob of the hiding mob's size standing
	 * at the candidate column. Barrier blocks are treated as empty so they never count as
	 * cover. The first position in an unloaded chunk stops the ray and counts as visible.
	 */
	public static boolean cannotSee(ServerLevel level, Vec3 threatEye, Mob mob, HidePoint.Point point) {
		Vec3 target = new Vec3(point.x(), mob.getY() + mob.getEyeHeight(), point.z());
		CollisionContext collision = CollisionContext.of(mob);
		HideRay.Step ending = BlockGetter.traverseBlocks(threatEye, target, level, (getter, pos) -> {
			boolean loaded = level.isLoaded(pos);
			BlockState state = loaded ? getter.getBlockState(pos) : null;
			boolean barrier = state != null && state.is(Blocks.BARRIER);
			boolean collides = false;
			if (state != null && !barrier) {
				VoxelShape shape = ClipContext.Block.COLLIDER.get(state, getter, pos, collision);
				collides = !shape.isEmpty() && shape.clip(threatEye, target, pos) != null;
			}
			HideRay.Step step = HideRay.classify(loaded, barrier, collides);
			return step == HideRay.Step.CLEAR ? null : step;
		}, getter -> HideRay.Step.CLEAR);
		return HideRay.hidden(ending);
	}
}
