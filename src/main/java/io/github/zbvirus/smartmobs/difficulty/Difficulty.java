package io.github.zbvirus.smartmobs.difficulty;

import java.util.List;

/**
 * The pressure level of rule 5 in the design principles, computed from plain facts. Nothing
 * here needs a server: {@link MobDifficulty} reads the facts for a mob on the server.
 *
 * <p>Pressure level = world stage + (place tier - 1), capped at 4.
 */
public final class Difficulty {
	/** The lowest and the highest pressure level and place tier. */
	public static final int MIN_LEVEL = 1;
	public static final int MAX_LEVEL = 4;

	/** How many stages the world passes through, and so how many days {@code worldStageDays} holds. */
	public static final int STAGES = 4;

	private Difficulty() {
	}

	/**
	 * The place tier of a mob.
	 *
	 * <ul>
	 *   <li>Tier 1: the Overworld, in daylight, where sky light reaches the mob.</li>
	 *   <li>Tier 2: the Overworld at night or without sky light. Any other dimension, where
	 *   neither the day nor the sky is known, counts as tier 2 as well.</li>
	 *   <li>Tier 3: the Nether.</li>
	 *   <li>Tier 4: the End, and any late-game structure, in whatever dimension it lies.</li>
	 * </ul>
	 */
	public static int placeTier(PlaceFacts facts) {
		if (facts == null) {
			throw new IllegalArgumentException("The facts must not be null");
		}

		if (facts.dimension() == Dimension.END || facts.lateGameStructure()) {
			return 4;
		}

		return switch (facts.dimension()) {
			case OVERWORLD -> facts.day() && facts.skyLight() ? 1 : 2;
			case OTHER -> 2;
			case NETHER -> 3;
			case END -> 4;
		};
	}

	/**
	 * The world stage of a game day.
	 *
	 * @param gameDay   the game day, counted from 0
	 * @param stageDays the first game day of stages 2, 3 and 4, in that order
	 * @return the stage, from 1 to 4
	 * @throws IllegalArgumentException if {@code stageDays} does not hold exactly three days
	 */
	public static int worldStage(long gameDay, List<Integer> stageDays) {
		if (stageDays == null || stageDays.size() != STAGES - 1) {
			throw new IllegalArgumentException("worldStageDays must hold the first day of three stages, not " + stageDays);
		}

		int stage = 1;
		for (int firstDay : stageDays) {
			if (gameDay < firstDay) {
				break;
			}

			stage++;
		}

		return stage;
	}

	/**
	 * The pressure level of a mob in the given world stage and place tier.
	 *
	 * @throws IllegalArgumentException if the stage or the tier is not from 1 to 4
	 */
	public static int pressureLevel(int worldStage, int placeTier) {
		checkRange("world stage", worldStage);
		checkRange("place tier", placeTier);
		return Math.min(MAX_LEVEL, worldStage + placeTier - 1);
	}

	/** The pressure level of a mob with the given facts on the given game day. */
	public static int pressureLevel(PlaceFacts facts, long gameDay, List<Integer> stageDays) {
		return pressureLevel(worldStage(gameDay, stageDays), placeTier(facts));
	}

	private static void checkRange(String name, int value) {
		if (value < MIN_LEVEL || value > MAX_LEVEL) {
			throw new IllegalArgumentException("The " + name + " is from 1 to 4, not " + value);
		}
	}
}
