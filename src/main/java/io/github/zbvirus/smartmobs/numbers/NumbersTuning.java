package io.github.zbvirus.smartmobs.numbers;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The "strength in numbers" options in use for one pass or one backoff, with no Minecraft
 * class. The record is built from the loaded config and passed to the pure rules, so unit
 * tests can use any values.
 *
 * @param enabled          whether the mechanic is on
 * @param radius           radius in blocks for counting nearby players and allies
 * @param advantage        the advantage at the base step, in extra players
 * @param advantageHigh    the advantage at the second step and up, in extra players
 * @param levels           the lowest pressure level of each active step
 * @param backoffTicks     how long a backoff lasts, in ticks
 * @param backoffDistance  how far from the nearest counted player the backoff point lies
 * @param backoffSpeed     navigation speed multiplier while backing off
 * @param cooldownTicks    cooldown after a backoff ends by its duration, in ticks
 * @param checkTicks       ticks between two passes of the tracker
 * @param maxAffectedMobs  cap on monsters evaluated around one player in one pass
 * @param skippedTypes     entity ids that never back off and never count as allies
 */
public record NumbersTuning(boolean enabled, int radius, int advantage, int advantageHigh, List<Integer> levels,
		int backoffTicks, int backoffDistance, double backoffSpeed, int cooldownTicks, int checkTicks,
		int maxAffectedMobs, List<String> skippedTypes) {
	public NumbersTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two numbers levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The numbers levels must be from 1 to 4: " + levels);
		}
		if (radius < 1 || radius > 64) {
			throw new IllegalArgumentException("The numbers radius must be from 1 to 64 blocks: " + radius);
		}
		if (advantage < 0 || advantage > 16 || advantageHigh < 0 || advantageHigh > 16) {
			throw new IllegalArgumentException("A numbers advantage must be from 0 to 16: " + advantage + ", "
					+ advantageHigh);
		}
		if (backoffTicks < 1 || backoffTicks > 1200) {
			throw new IllegalArgumentException("The backoff duration must be from 1 to 1200 ticks: " + backoffTicks);
		}
		if (backoffDistance < 1 || backoffDistance > 64) {
			throw new IllegalArgumentException("The backoff distance must be from 1 to 64 blocks: " + backoffDistance);
		}
		if (backoffSpeed < 0.5 || backoffSpeed > 3.0) {
			throw new IllegalArgumentException("The backoff speed must be from 0.5 to 3.0: " + backoffSpeed);
		}
		if (cooldownTicks < 0 || cooldownTicks > 1200) {
			throw new IllegalArgumentException("The backoff cooldown must be from 0 to 1200 ticks: " + cooldownTicks);
		}
		if (checkTicks < 2 || checkTicks > 200) {
			throw new IllegalArgumentException("The numbers check interval must be from 2 to 200 ticks: " + checkTicks);
		}
		if (maxAffectedMobs < 1 || maxAffectedMobs > 128) {
			throw new IllegalArgumentException("The affected-mob cap must be from 1 to 128: " + maxAffectedMobs);
		}
	}

	/** Reads the numbers options from the loaded config, with revenge's skipped types. */
	public static NumbersTuning from(SmartMobsConfig config) {
		return new NumbersTuning(config.get(ConfigOptions.NUMBERS_ENABLED),
				config.get(ConfigOptions.NUMBERS_RADIUS),
				config.get(ConfigOptions.NUMBERS_ADVANTAGE),
				config.get(ConfigOptions.NUMBERS_ADVANTAGE_HIGH),
				config.get(ConfigOptions.NUMBERS_LEVELS),
				config.get(ConfigOptions.NUMBERS_BACKOFF_TICKS),
				config.get(ConfigOptions.NUMBERS_BACKOFF_DISTANCE),
				config.get(ConfigOptions.NUMBERS_BACKOFF_SPEED),
				config.get(ConfigOptions.NUMBERS_COOLDOWN_TICKS),
				config.get(ConfigOptions.NUMBERS_CHECK_TICKS),
				config.get(ConfigOptions.MAX_AFFECTED_MOBS),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the base behaviour runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the higher advantage and any-monster allies run. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the numbers behaviour runs at the given pressure level. */
	public boolean activeAt(int level) {
		return enabled && level >= baseLevel();
	}

	/** The advantage in extra players at a pressure level. */
	public int advantageFor(int level) {
		return level >= highLevel() ? advantageHigh : advantage;
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
