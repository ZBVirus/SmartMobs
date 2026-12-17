package io.github.zbvirus.smartmobs.cover;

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
 * The server-side cover raycast helper. The eye-height test is the shared
 * {@code HideSight.cannotSee} raycast; this helper adds the same block-collider raycast to
 * a chosen target height, used to tell a fully covered standing point (blocked at feet and
 * eye height) from one that is only hidden at eye height. Barrier blocks are ignored and an
 * unloaded chunk stops the ray as visible, exactly like the shared helper.
 */
public final class CoverSight {
	/** How high above the candidate block the feet ray ends, in blocks. */
	public static final double FEET_RAY_HEIGHT = 0.2;

	private CoverSight() {
	}

	/**
	 * Whether the target's eye cannot see the point at the given coordinates and height
	 * because a non-barrier block collider stops the ray.
	 */
	public static boolean cannotSeeAt(ServerLevel level, Vec3 threatEye, Mob mob, double x, double y, double z) {
		Vec3 target = new Vec3(x, y, z);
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
