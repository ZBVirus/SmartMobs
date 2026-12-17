package io.github.zbvirus.smartmobs.config;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * The values of one config file after validation. Mechanic code reads them through the
 * typed getters and never looks at JSON.
 *
 * <p>An instance is immutable. {@link ConfigManager} holds the one that is in use and
 * swaps it on reload, so a mechanic that reads the config on each use sees a reload.
 */
public final class SmartMobsConfig {
	private final ConfigSchema schema;
	private final Map<ConfigOption<?>, Object> values;
	private final List<Correction> corrections;

	SmartMobsConfig(ConfigSchema schema, Map<ConfigOption<?>, Object> values, List<Correction> corrections) {
		this.schema = schema;
		this.values = Map.copyOf(values);
		this.corrections = List.copyOf(corrections);
	}

	/** A config in which every option has its default. */
	public static SmartMobsConfig defaults(ConfigSchema schema) {
		Map<ConfigOption<?>, Object> values = new HashMap<>();
		for (ConfigOption<?> option : schema.options()) {
			values.put(option, option.defaultValue());
		}

		return new SmartMobsConfig(schema, values, List.of());
	}

	public boolean get(ConfigOption.Bool option) {
		return value(option);
	}

	public int get(ConfigOption.Int option) {
		return value(option);
	}

	public double get(ConfigOption.Decimal option) {
		return value(option);
	}

	/** The list is immutable. */
	public List<Integer> get(ConfigOption.IntList option) {
		return value(option);
	}

	/** The list is immutable. */
	public List<String> get(ConfigOption.StringList option) {
		return value(option);
	}

	/** How many values in the file were corrected, ignored or replaced by validation. */
	public int correctionCount() {
		return corrections.size();
	}

	public List<Correction> corrections() {
		return corrections;
	}

	public ConfigSchema schema() {
		return schema;
	}

	Map<ConfigOption<?>, Object> values() {
		return values;
	}

	/** The file as this config would be written: every group with its values, in schema order. */
	public JsonObject toJson() {
		JsonObject root = new JsonObject();
		for (String group : schema.groups()) {
			JsonObject object = new JsonObject();
			for (ConfigOption<?> option : schema.options(group)) {
				object.add(option.key(), toJson(option));
			}

			root.add(group, object);
		}

		return root;
	}

	private JsonElement toJson(ConfigOption<?> option) {
		return switch (option) {
			case ConfigOption.Bool o -> new JsonPrimitive(get(o));
			case ConfigOption.Int o -> new JsonPrimitive(get(o));
			case ConfigOption.Decimal o -> new JsonPrimitive(get(o));
			case ConfigOption.IntList o -> {
				JsonArray array = new JsonArray();
				for (int value : get(o)) {
					array.add(new JsonPrimitive(value));
				}

				yield array;
			}
			case ConfigOption.StringList o -> {
				JsonArray array = new JsonArray();
				for (String value : get(o)) {
					array.add(new JsonPrimitive(value));
				}

				yield array;
			}
		};
	}

	@SuppressWarnings("unchecked")
	private <T> T value(ConfigOption<T> option) {
		Object value = values.get(option);
		if (value == null) {
			throw new IllegalArgumentException("Option " + option.path() + " is not part of this config's schema");
		}

		return (T) value;
	}
}
