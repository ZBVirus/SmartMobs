package io.github.zbvirus.smartmobs.threat;

import java.util.List;

import io.github.zbvirus.smartmobs.config.ConfigOptions;
import io.github.zbvirus.smartmobs.config.SmartMobsConfig;

/**
 * The threat-assessment options in use for one pass or one active hesitation or backoff,
 * with no Minecraft class. The record is built from the loaded config and passed to the
 * pure rules, so unit tests can use any values.
 *
 * @param enabled              whether the mechanic is on
 * @param armourWeight         weight of the opponent's armour points in the score
 * @param allyWeight           weight of each nearby ally in the monster's own score
 * @param backOffMargin        margin above which the monster backs off instead of waiting
 * @param hesitationTicks      how long a hesitation lasts at most, in ticks
 * @param backOffTicks         how long a backoff lasts at most, in ticks
 * @param backOffDistance      how far from the opponent the backoff point lies
 * @param cooldownTicks        cooldown after a timed-out backoff, in ticks
 * @param allyRadius           radius in blocks for counting nearby living allies
 * @param assessRadius         radius in blocks within which a target is assessed and kept
 * @param assessRadiusHigh     radius in blocks around each player for finding monsters to assess
 * @param levels               the lowest pressure level of each active step
 * @param checkTicks           ticks between two passes of the assessment
 * @param maxAssessedMonsters  cap on monsters evaluated around one player in one pass
 * @param skippedTypes         entity ids that never assess and never count as allies
 */
public record ThreatTuning(boolean enabled, double armourWeight, double allyWeight, double backOffMargin,
		int hesitationTicks, int backOffTicks, int backOffDistance, int cooldownTicks, int allyRadius,
		int assessRadius, int assessRadiusHigh, List<Integer> levels, int checkTicks, int maxAssessedMonsters,
		List<String> skippedTypes) {
	public ThreatTuning {
		levels = List.copyOf(levels);
		skippedTypes = List.copyOf(skippedTypes);
		if (levels.size() != 2 || levels.get(0) >= levels.get(1)) {
			throw new IllegalArgumentException("The two threat levels must be strictly increasing: " + levels);
		}
		if (levels.get(0) < 1 || levels.get(1) > 4) {
			throw new IllegalArgumentException("The threat levels must be from 1 to 4: " + levels);
		}
		if (armourWeight < 0.0 || armourWeight > 2.0) {
			throw new IllegalArgumentException("The threat armour weight must be from 0.0 to 2.0: " + armourWeight);
		}
		if (allyWeight < 0.0 || allyWeight > 2.0) {
			throw new IllegalArgumentException("The threat ally weight must be from 0.0 to 2.0: " + allyWeight);
		}
		if (backOffMargin < 0.0 || backOffMargin > 10.0) {
			throw new IllegalArgumentException("The threat back-off margin must be from 0.0 to 10.0: " + backOffMargin);
		}
		if (hesitationTicks < 1 || hesitationTicks > 1200) {
			throw new IllegalArgumentException("The threat hesitation duration must be from 1 to 1200 ticks: " + hesitationTicks);
		}
		if (backOffTicks < 1 || backOffTicks > 1200) {
			throw new IllegalArgumentException("The threat back-off duration must be from 1 to 1200 ticks: " + backOffTicks);
		}
		if (backOffDistance < 1 || backOffDistance > 64) {
			throw new IllegalArgumentException("The threat back-off distance must be from 1 to 64 blocks: " + backOffDistance);
		}
		if (cooldownTicks < 0 || cooldownTicks > 1200) {
			throw new IllegalArgumentException("The threat cooldown must be from 0 to 1200 ticks: " + cooldownTicks);
		}
		if (allyRadius < 1 || allyRadius > 64) {
			throw new IllegalArgumentException("The threat ally radius must be from 1 to 64 blocks: " + allyRadius);
		}
		if (assessRadius < 1 || assessRadius > 64) {
			throw new IllegalArgumentException("The threat assess radius must be from 1 to 64 blocks: " + assessRadius);
		}
		if (assessRadiusHigh < 1 || assessRadiusHigh > 64) {
			throw new IllegalArgumentException("The threat high assess radius must be from 1 to 64 blocks: " + assessRadiusHigh);
		}
		if (checkTicks < 2 || checkTicks > 200) {
			throw new IllegalArgumentException("The threat check interval must be from 2 to 200 ticks: " + checkTicks);
		}
		if (maxAssessedMonsters < 1 || maxAssessedMonsters > 128) {
			throw new IllegalArgumentException("The assessed-monster cap must be from 1 to 128: " + maxAssessedMonsters);
		}
	}

	/** Reads the threat options from the loaded config, with revenge's skipped types. */
	public static ThreatTuning from(SmartMobsConfig config) {
		return new ThreatTuning(config.get(ConfigOptions.THREAT_ENABLED),
				config.get(ConfigOptions.THREAT_ARMOUR_WEIGHT),
				config.get(ConfigOptions.THREAT_ALLY_WEIGHT),
				config.get(ConfigOptions.THREAT_BACK_OFF_MARGIN),
				config.get(ConfigOptions.THREAT_HESITATION_TICKS),
				config.get(ConfigOptions.THREAT_BACK_OFF_TICKS),
				config.get(ConfigOptions.THREAT_BACK_OFF_DISTANCE),
				config.get(ConfigOptions.THREAT_COOLDOWN_TICKS),
				config.get(ConfigOptions.THREAT_ALLY_RADIUS),
				config.get(ConfigOptions.THREAT_ASSESS_RADIUS),
				config.get(ConfigOptions.THREAT_ASSESS_RADIUS_HIGH),
				config.get(ConfigOptions.THREAT_LEVELS),
				config.get(ConfigOptions.THREAT_CHECK_TICKS),
				config.get(ConfigOptions.MAX_ASSESSED_MONSTERS),
				config.get(ConfigOptions.REVENGE_SKIPPED_TYPES));
	}

	/** The lowest pressure level at which the base behaviour runs. */
	public int baseLevel() {
		return levels.get(0);
	}

	/** The lowest pressure level at which the level bonus and any-monster allies apply. */
	public int highLevel() {
		return levels.get(1);
	}

	/** Whether the assessment runs at the given pressure level. */
	public boolean activeAt(int level) {
		return enabled && level >= baseLevel();
	}

	/** Whether the entity id is listed in {@code skippedTypes}. */
	public boolean isSkipped(String entityId) {
		return skippedTypes.contains(entityId);
	}
}
