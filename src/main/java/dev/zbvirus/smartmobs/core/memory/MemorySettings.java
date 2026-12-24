package dev.zbvirus.smartmobs.core.memory;

import java.util.Objects;

import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;

/** Immutable memory settings derived from {@link SmartMobsConfig}. */
public record MemorySettings(
		int attackerGrudgeTicks,
		int lastKnownTicks,
		int deathSiteMemoryTicks,
		int deathSiteTriggerCount,
		int deathSiteWindowTicks,
		double deathSiteRadius) {
	public MemorySettings {
		if (attackerGrudgeTicks < 0 || lastKnownTicks < 0) {
			throw new IllegalArgumentException("memory ticks must be non-negative");
		}
		if (deathSiteMemoryTicks <= 0 || deathSiteTriggerCount < 1 || deathSiteWindowTicks <= 0) {
			throw new IllegalArgumentException("invalid death-site trigger settings");
		}
		if (!Double.isFinite(deathSiteRadius) || deathSiteRadius <= 0.0) {
			throw new IllegalArgumentException("deathSiteRadius must be finite and positive");
		}
	}

	public static MemorySettings fromConfig(SmartMobsConfig config) {
		Objects.requireNonNull(config, "config");
		return new MemorySettings(
				config.memoryAttackerGrudgeTicks(),
				config.memoryLastKnownTicks(),
				config.memoryDeathSiteMemoryTicks(),
				config.memoryDeathSiteTriggerCount(),
				config.memoryDeathSiteWindowTicks(),
				config.memoryDeathSiteRadius());
	}

	public static MemorySettings defaults() {
		return fromConfig(SmartMobsConfig.defaults());
	}
}
