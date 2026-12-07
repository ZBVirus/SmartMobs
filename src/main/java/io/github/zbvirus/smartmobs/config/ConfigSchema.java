package io.github.zbvirus.smartmobs.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The options of one config file, in the order they are written: every option belongs
 * to a group, and the groups keep the order in which they were added.
 *
 * <p>Build one with {@link #builder()}, for example in {@link SmartMobsOptions}.
 */
public final class ConfigSchema {
	private final Map<String, List<ConfigOption<?>>> groups;
	private final ConfigOption.Int schemaVersion;

	private ConfigSchema(Builder builder) {
		this.groups = Collections.unmodifiableMap(new LinkedHashMap<>(builder.groups));
		this.schemaVersion = builder.schemaVersion;
	}

	public static Builder builder() {
		return new Builder();
	}

	/** The group names, in file order. */
	public List<String> groups() {
		return List.copyOf(groups.keySet());
	}

	/** The options of one group, in file order. */
	public List<ConfigOption<?>> options(String group) {
		return groups.getOrDefault(group, List.of());
	}

	/** Every option, group by group in file order. */
	public List<ConfigOption<?>> options() {
		List<ConfigOption<?>> all = new ArrayList<>();
		for (List<ConfigOption<?>> options : groups.values()) {
			all.addAll(options);
		}

		return all;
	}

	/**
	 * The option that holds the file's schema version, if the schema has one. The loader
	 * replaces a file whose version is newer than this option's maximum.
	 */
	public Optional<ConfigOption.Int> schemaVersion() {
		return Optional.ofNullable(schemaVersion);
	}

	/** Adds groups of options in file order. */
	public static final class Builder {
		private final Map<String, List<ConfigOption<?>>> groups = new LinkedHashMap<>();
		private ConfigOption.Int schemaVersion;
		private String currentGroup;

		private Builder() {
		}

		/** Starts a group; the calls to {@link #add} that follow belong to it. */
		public Builder group(String name) {
			if (groups.putIfAbsent(name, new ArrayList<>()) != null) {
				throw new IllegalArgumentException("Group '" + name + "' is defined twice");
			}

			currentGroup = name;
			return this;
		}

		public Builder add(ConfigOption<?>... options) {
			if (currentGroup == null) {
				throw new IllegalStateException("Call group(String) before add(...)");
			}

			for (ConfigOption<?> option : options) {
				if (!option.group().equals(currentGroup)) {
					throw new IllegalArgumentException(
							"Option " + option.path() + " does not belong to group '" + currentGroup + "'");
				}

				List<ConfigOption<?>> existing = groups.get(currentGroup);
				if (existing.stream().anyMatch(other -> other.key().equals(option.key()))) {
					throw new IllegalArgumentException("Option " + option.path() + " is defined twice");
				}

				existing.add(option);
			}

			return this;
		}

		/** Sets the option that holds the file's schema version. It must be in a group. */
		public Builder schemaVersion(ConfigOption.Int option) {
			this.schemaVersion = option;
			return this;
		}

		public ConfigSchema build() {
			if (groups.isEmpty()) {
				throw new IllegalStateException("A schema needs at least one group");
			}

			return new ConfigSchema(this);
		}
	}
}
