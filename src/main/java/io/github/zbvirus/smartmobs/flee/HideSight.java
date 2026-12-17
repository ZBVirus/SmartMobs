package io.github.zbvirus.smartmobs.flee;

import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The server-side visibility test for hiding points. A threat cannot see a candidate when
 * a vanilla block raycast from the threat's eye position to the point at the height a mob
 * of the fleeing mob's size would stand there hits a block. The mob's own ability to see
 * the threat is not part of this test.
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
	 * Whether a block raycast from the threat's eyes to the candidate point is blocked.
	 * The target sits at the eye height of a mob of the hiding mob's size standing at the
	 * candidate column.
	 */
	public static boolean cannotSee(ServerLevel level, Vec3 threatEye, Mob mob, HidePoint.Point point) {
		Vec3 target = new Vec3(point.x(), mob.getY() + mob.getEyeHeight(), point.z());
		HitResult hit = level.clip(new ClipContext(threatEye, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
				mob));
		return hit.getType() != HitResult.Type.MISS;
	}
}
