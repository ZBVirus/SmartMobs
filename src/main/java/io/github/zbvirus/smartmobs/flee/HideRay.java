package io.github.zbvirus.smartmobs.flee;

import java.util.List;

/**
 * The pure rule for stepping along a hiding sight ray. Every sampled block position is
 * either clear (the ray continues), blocked by a collider (the target counts as hidden),
 * or in an unloaded chunk (the ray stops there and the target counts as visible, so a
 * long ray never forces chunks to load or generate). No Minecraft class is involved.
 */
public final class HideRay {
	/** What one sampled block position does to the ray. */
	public enum Step {
		/** The ray passes through this position. */
		CLEAR,
		/** A block collider stops the ray: the target is hidden. */
		BLOCKED,
		/** The chunk is not loaded: the ray stops here and the target is visible. */
		UNLOADED
	}

	private HideRay() {
	}

	/**
	 * Classifies one sampled position. An unloaded position stops the ray as visible before
	 * its block state is read. A barrier block is ignored because it is not real cover. A
	 * loaded non-barrier block blocks the ray when its collider is hit.
	 */
	public static Step classify(boolean loaded, boolean barrier, boolean collides) {
		if (!loaded) {
			return Step.UNLOADED;
		}
		if (barrier) {
			return Step.CLEAR;
		}
		return collides ? Step.BLOCKED : Step.CLEAR;
	}

	/**
	 * The first stopping step along a ray, or {@link Step#CLEAR} when the whole ray is
	 * clear. The first unloaded position stops the ray before anything after it is read.
	 */
	public static Step firstStop(List<Step> steps) {
		for (Step step : steps) {
			if (step != Step.CLEAR) {
				return step;
			}
		}
		return Step.CLEAR;
	}

	/** Whether a ray that stopped at this step means the target is hidden. */
	public static boolean hidden(Step endingStep) {
		return endingStep == Step.BLOCKED;
	}
}
