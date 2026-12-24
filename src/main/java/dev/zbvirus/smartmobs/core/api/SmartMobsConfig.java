package dev.zbvirus.smartmobs.core.api;

import java.util.Objects;

/**
 * Immutable configuration snapshot with validated defaults.
 *
 * <p>Default values reflect the settled plan: balanced scheduler, 25% maximum natural
 * leader chance requiring 4 nearby monsters within 24 blocks, grudge memory of 2400 ticks
 * (120 s), last-known memory of 900 ticks (45 s), and death-site memory of 72000 ticks
 * (60 min) triggered by 3 wild-animal deaths within 16 blocks over 6000 ticks (5 min).
 */
public record SmartMobsConfig(
		int schemaVersion,
		boolean masterEnabled,
		boolean animalsEnabled,
		boolean monstersEnabled,
		boolean leadersEnabled,
		boolean debugDefault,
		PerformanceProfile performanceProfile,
		double leaderSpawnMaxNaturalChance,
		int leaderSpawnMinNearbyMonsters,
		double leaderSpawnNeedRadius,
		int memoryAttackerGrudgeTicks,
		int memoryLastKnownTicks,
		int memoryDeathSiteMemoryTicks,
		int memoryDeathSiteTriggerCount,
		int memoryDeathSiteWindowTicks,
		double memoryDeathSiteRadius,
		int debugPermissionLevel,
		int debugMobStateCooldownTicks,
		int debugChatCooldownTicks) {
	public static final int CURRENT_SCHEMA_VERSION = 1;
	public static final int MIN_DEBUG_PERMISSION_LEVEL = 0;
	public static final int MAX_DEBUG_PERMISSION_LEVEL = 4;

	private static final SmartMobsConfig DEFAULTS = new SmartMobsConfig(
			CURRENT_SCHEMA_VERSION,
			true,
			true,
			true,
			true,
			false,
			PerformanceProfile.BALANCED,
			0.25,
			4,
			24.0,
			2400,
			900,
			72000,
			3,
			6000,
			16.0,
			2,
			20,
			40);

	public SmartMobsConfig {
		if (schemaVersion < 1) {
			throw new IllegalArgumentException("schemaVersion must be at least 1");
		}
		Objects.requireNonNull(performanceProfile, "performanceProfile");
		if (!Double.isFinite(leaderSpawnMaxNaturalChance)
				|| leaderSpawnMaxNaturalChance < 0.0
				|| leaderSpawnMaxNaturalChance > 1.0) {
			throw new IllegalArgumentException("leaderSpawnMaxNaturalChance must be in [0, 1]");
		}
		if (leaderSpawnMinNearbyMonsters < 1) {
			throw new IllegalArgumentException("leaderSpawnMinNearbyMonsters must be at least 1");
		}
		if (!Double.isFinite(leaderSpawnNeedRadius) || leaderSpawnNeedRadius <= 0.0) {
			throw new IllegalArgumentException("leaderSpawnNeedRadius must be finite and positive");
		}
		if (memoryAttackerGrudgeTicks < 0 || memoryLastKnownTicks < 0) {
			throw new IllegalArgumentException("memory ticks must be non-negative");
		}
		if (memoryDeathSiteMemoryTicks <= 0) {
			throw new IllegalArgumentException("memoryDeathSiteMemoryTicks must be positive");
		}
		if (memoryDeathSiteTriggerCount < 1) {
			throw new IllegalArgumentException("memoryDeathSiteTriggerCount must be at least 1");
		}
		if (memoryDeathSiteWindowTicks <= 0) {
			throw new IllegalArgumentException("memoryDeathSiteWindowTicks must be positive");
		}
		if (!Double.isFinite(memoryDeathSiteRadius) || memoryDeathSiteRadius <= 0.0) {
			throw new IllegalArgumentException("memoryDeathSiteRadius must be finite and positive");
		}
		if (debugPermissionLevel < MIN_DEBUG_PERMISSION_LEVEL
				|| debugPermissionLevel > MAX_DEBUG_PERMISSION_LEVEL) {
			throw new IllegalArgumentException("debugPermissionLevel must be in ["
					+ MIN_DEBUG_PERMISSION_LEVEL + ", " + MAX_DEBUG_PERMISSION_LEVEL + "]");
		}
		if (debugMobStateCooldownTicks < 0 || debugChatCooldownTicks < 0) {
			throw new IllegalArgumentException("debug cooldowns must be non-negative");
		}
	}

	/** Returns the frozen default configuration. */
	public static SmartMobsConfig defaults() {
		return DEFAULTS;
	}

	/** Returns a copy with out-of-range values clamped into valid bounds. */
	public SmartMobsConfig clamped() {
		return clampValues(schemaVersion, masterEnabled, animalsEnabled, monstersEnabled, leadersEnabled,
				debugDefault, performanceProfile, leaderSpawnMaxNaturalChance, leaderSpawnMinNearbyMonsters,
				leaderSpawnNeedRadius, memoryAttackerGrudgeTicks, memoryLastKnownTicks, memoryDeathSiteMemoryTicks,
				memoryDeathSiteTriggerCount, memoryDeathSiteWindowTicks, memoryDeathSiteRadius,
				debugPermissionLevel, debugMobStateCooldownTicks, debugChatCooldownTicks);
	}

	/** Builds a valid configuration from potentially out-of-range raw values. */
	public static SmartMobsConfig sanitized(
			int schemaVersion,
			boolean masterEnabled,
			boolean animalsEnabled,
			boolean monstersEnabled,
			boolean leadersEnabled,
			boolean debugDefault,
			PerformanceProfile performanceProfile,
			double leaderSpawnMaxNaturalChance,
			int leaderSpawnMinNearbyMonsters,
			double leaderSpawnNeedRadius,
			int memoryAttackerGrudgeTicks,
			int memoryLastKnownTicks,
			int memoryDeathSiteMemoryTicks,
			int memoryDeathSiteTriggerCount,
			int memoryDeathSiteWindowTicks,
			double memoryDeathSiteRadius,
			int debugPermissionLevel,
			int debugMobStateCooldownTicks,
			int debugChatCooldownTicks) {
		return clampValues(schemaVersion, masterEnabled, animalsEnabled, monstersEnabled, leadersEnabled,
				debugDefault, performanceProfile, leaderSpawnMaxNaturalChance, leaderSpawnMinNearbyMonsters,
				leaderSpawnNeedRadius, memoryAttackerGrudgeTicks, memoryLastKnownTicks, memoryDeathSiteMemoryTicks,
				memoryDeathSiteTriggerCount, memoryDeathSiteWindowTicks, memoryDeathSiteRadius,
				debugPermissionLevel, debugMobStateCooldownTicks, debugChatCooldownTicks);
	}

	private static SmartMobsConfig clampValues(
			int schemaVersion,
			boolean masterEnabled,
			boolean animalsEnabled,
			boolean monstersEnabled,
			boolean leadersEnabled,
			boolean debugDefault,
			PerformanceProfile performanceProfile,
			double leaderSpawnMaxNaturalChance,
			int leaderSpawnMinNearbyMonsters,
			double leaderSpawnNeedRadius,
			int memoryAttackerGrudgeTicks,
			int memoryLastKnownTicks,
			int memoryDeathSiteMemoryTicks,
			int memoryDeathSiteTriggerCount,
			int memoryDeathSiteWindowTicks,
			double memoryDeathSiteRadius,
			int debugPermissionLevel,
			int debugMobStateCooldownTicks,
			int debugChatCooldownTicks) {
		return new SmartMobsConfig(
				Math.max(1, schemaVersion),
				masterEnabled,
				animalsEnabled,
				monstersEnabled,
				leadersEnabled,
				debugDefault,
				performanceProfile,
				clamp(leaderSpawnMaxNaturalChance, 0.0, 1.0),
				Math.max(1, leaderSpawnMinNearbyMonsters),
				Math.max(1.0, leaderSpawnNeedRadius),
				Math.max(0, memoryAttackerGrudgeTicks),
				Math.max(0, memoryLastKnownTicks),
				Math.max(1, memoryDeathSiteMemoryTicks),
				Math.max(1, memoryDeathSiteTriggerCount),
				Math.max(1, memoryDeathSiteWindowTicks),
				Math.max(1.0, memoryDeathSiteRadius),
				clamp(debugPermissionLevel, MIN_DEBUG_PERMISSION_LEVEL, MAX_DEBUG_PERMISSION_LEVEL),
				Math.max(0, debugMobStateCooldownTicks),
				Math.max(0, debugChatCooldownTicks));
	}

	private static double clamp(double value, double min, double max) {
		if (!Double.isFinite(value)) {
			return min;
		}
		return Math.max(min, Math.min(max, value));
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}
}
