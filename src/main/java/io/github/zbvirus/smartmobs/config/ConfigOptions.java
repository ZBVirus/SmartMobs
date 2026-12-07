package io.github.zbvirus.smartmobs.config;

import java.util.List;

/**
 * Every option of the config file, and the schema that puts them in the file. A new
 * mechanic adds its options here, in its own group, and documents them in
 * {@code docs/CONFIG.md}. Nothing else needs to change for the option to be read, written
 * and validated.
 */
public final class ConfigOptions {
	/**
	 * The schema version this build reads. Raise it when the layout of the file changes in
	 * a way an older build must not read; a file with a higher version is replaced.
	 */
	public static final int SCHEMA_VERSION = 1;

	public static final ConfigOption.Int SCHEMA_VERSION_OPTION = new ConfigOption.Int("general", "schemaVersion", 1, 1,
			SCHEMA_VERSION);

	/** How many server ticks pass between two runs of the shared periodic pass of the mechanics. */
	public static final ConfigOption.Int TICK_INTERVAL_TICKS = new ConfigOption.Int("general", "tickIntervalTicks", 10, 1, 200);

	/** The first game day of world stages 2, 3 and 4. */
	public static final ConfigOption.IntList WORLD_STAGE_DAYS = new ConfigOption.IntList("general", "worldStageDays",
			List.of(8, 24, 48), 0, 100000, 3, true);

	/**
	 * How old a mob's cached pressure level may be, in server ticks, before a mechanic that
	 * asks for it has it computed again from the mob's surroundings.
	 */
	public static final ConfigOption.Int LEVEL_REFRESH_TICKS = new ConfigOption.Int("general", "levelRefreshTicks", 200, 20,
			1200);

	public static final ConfigOption.Bool REVENGE_ENABLED = new ConfigOption.Bool("revenge", "enabled", true);
	public static final ConfigOption.Bool REINFORCEMENTS_ENABLED = new ConfigOption.Bool("reinforcements", "enabled", true);
	public static final ConfigOption.Bool RETREAT_ENABLED = new ConfigOption.Bool("retreat", "enabled", true);
	public static final ConfigOption.Bool FLEE_ENABLED = new ConfigOption.Bool("flee", "enabled", true);

	public static final ConfigSchema SCHEMA = ConfigSchema.builder()
			.group("general")
			.add(SCHEMA_VERSION_OPTION, TICK_INTERVAL_TICKS, WORLD_STAGE_DAYS, LEVEL_REFRESH_TICKS)
			.schemaVersion(SCHEMA_VERSION_OPTION)
			.group("revenge")
			.add(REVENGE_ENABLED)
			.group("reinforcements")
			.add(REINFORCEMENTS_ENABLED)
			.group("retreat")
			.add(RETREAT_ENABLED)
			.group("flee")
			.add(FLEE_ENABLED)
			.build();

	private ConfigOptions() {
	}
}
