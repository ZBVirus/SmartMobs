package io.github.zbvirus.smartmobs.config;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;

import io.github.zbvirus.smartmobs.config.Correction.Reason;

/**
 * Reads and writes the config file. This class has no dependency on Minecraft or on a
 * running server, so it is tested directly.
 *
 * <p>The file is read in three cases: it is missing and the defaults are written; it is
 * valid and its values are validated; or it is unreadable, then it is moved to a backup
 * and the defaults are written. A valid file is never rewritten: a corrected value is
 * used in memory and logged, and the file stays as the server owner wrote it.
 */
public final class ConfigLoader {
	public static final String FILE_NAME = "smartmobs.json";
	private static final String BACKUP_SUFFIX = ".bak";

	/** Compact, for single values; the layout of the file is written by {@link #format}. */
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

	/** What happened to the file during a load. */
	public enum Outcome {
		/** The file was missing; the defaults were written. */
		CREATED,
		/** The file was read and validated. */
		LOADED,
		/** The file was not usable; it was moved to a backup and the defaults were written. */
		REPLACED
	}

	/**
	 * @param config  the values to use, with the corrections that were made to the file
	 * @param outcome what happened to the file
	 * @param backup  where an unusable file was moved to, or null if it could not be moved
	 * @param errors  what went wrong, empty unless the file was unreadable or the file system failed
	 */
	public record LoadResult(SmartMobsConfig config, Outcome outcome, Path backup, List<String> errors) {
	}

	private ConfigLoader() {
	}

	public static Path configPath(Path configDirectory) {
		return configDirectory.resolve(FILE_NAME);
	}

	/**
	 * Loads the file, or creates it with the defaults. Never throws for a problem with the
	 * file's content; a problem with the file system is reported in {@link LoadResult#errors()}
	 * and the defaults are used.
	 */
	public static LoadResult load(Path file, ConfigSchema schema) {
		SmartMobsConfig defaults = SmartMobsConfig.defaults(schema);

		if (!Files.exists(file)) {
			List<String> errors = write(file, defaults);
			return new LoadResult(defaults, Outcome.CREATED, null, errors);
		}

		String text;
		try {
			text = Files.readString(file, StandardCharsets.UTF_8);
		} catch (IOException e) {
			return replace(file, defaults, "Could not read " + file + ": " + e.getMessage());
		}

		JsonElement root;
		try {
			root = parse(text);
		} catch (JsonParseException e) {
			return replace(file, defaults, file + " is not valid JSON: " + e.getMessage());
		}

		if (!root.isJsonObject()) {
			return replace(file, defaults, file + " must contain an object, not " + describe(root));
		}

		JsonObject object = root.getAsJsonObject();
		Correction newerSchema = newerSchemaCorrection(schema, object);
		if (newerSchema != null) {
			SmartMobsConfig config = new SmartMobsConfig(schema, defaults.values(), List.of(newerSchema));
			return replace(file, config, null);
		}

		return new LoadResult(validate(schema, object), Outcome.LOADED, null, List.of());
	}

	/** Validates every option of the file against the schema and returns the resulting values. */
	static SmartMobsConfig validate(ConfigSchema schema, JsonObject root) {
		Map<ConfigOption<?>, Object> values = new HashMap<>();
		List<Correction> corrections = new ArrayList<>();
		for (ConfigOption<?> option : schema.options()) {
			values.put(option, option.defaultValue());
		}

		Set<String> knownGroups = new HashSet<>(schema.groups());
		for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
			String group = entry.getKey();
			if (!knownGroups.contains(group)) {
				corrections.add(Correction.unknownGroup(group, entry.getValue().toString()));
				continue;
			}

			if (!entry.getValue().isJsonObject()) {
				corrections.add(Correction.groupNotObject(group, describe(entry.getValue())));
				continue;
			}

			validateGroup(schema, group, entry.getValue().getAsJsonObject(), values, corrections);
		}

		return new SmartMobsConfig(schema, values, corrections);
	}

	private static void validateGroup(ConfigSchema schema, String group, JsonObject object, Map<ConfigOption<?>, Object> values,
			List<Correction> corrections) {
		Set<String> knownKeys = new HashSet<>();
		for (ConfigOption<?> option : schema.options(group)) {
			knownKeys.add(option.key());
			JsonElement element = object.get(option.key());
			if (element != null) {
				values.put(option, read(option, element, corrections));
			}
		}

		for (String key : object.keySet()) {
			if (!knownKeys.contains(key)) {
				corrections.add(new Correction(group + "." + key, object.get(key).toString(), "", Reason.UNKNOWN_KEY, ""));
			}
		}
	}

	private static Object read(ConfigOption<?> option, JsonElement element, List<Correction> corrections) {
		return switch (option) {
			case ConfigOption.Bool o -> readBool(o, element, corrections);
			case ConfigOption.Int o -> readInt(o, element, corrections);
			case ConfigOption.Decimal o -> readDecimal(o, element, corrections);
			case ConfigOption.IntList o -> readIntList(o, element, corrections);
			case ConfigOption.StringList o -> readStringList(o, element, corrections);
		};
	}

	private static boolean readBool(ConfigOption.Bool option, JsonElement element, List<Correction> corrections) {
		if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean()) {
			return element.getAsBoolean();
		}

		corrections.add(wrongType(option, element));
		return option.defaultValue();
	}

	private static int readInt(ConfigOption.Int option, JsonElement element, List<Correction> corrections) {
		BigDecimal number = wholeNumber(element);
		if (number == null) {
			corrections.add(wrongType(option, element));
			return option.defaultValue();
		}

		// The range check comes before the conversion, so a number too large for an int is clamped and not an overflow.
		if (number.compareTo(BigDecimal.valueOf(option.min())) < 0) {
			return clamped(option, element, option.min(), corrections);
		}

		if (number.compareTo(BigDecimal.valueOf(option.max())) > 0) {
			return clamped(option, element, option.max(), corrections);
		}

		return number.intValueExact();
	}

	private static double readDecimal(ConfigOption.Decimal option, JsonElement element, List<Correction> corrections) {
		Double number = finiteNumber(element);
		if (number == null) {
			corrections.add(wrongType(option, element));
			return option.defaultValue();
		}

		if (number < option.min()) {
			return clamped(option, element, option.min(), corrections);
		}

		if (number > option.max()) {
			return clamped(option, element, option.max(), corrections);
		}

		return number;
	}

	private static List<Integer> readIntList(ConfigOption.IntList option, JsonElement element, List<Correction> corrections) {
		List<Integer> list = new ArrayList<>();
		boolean valid = element.isJsonArray() && element.getAsJsonArray().size() == option.size();
		if (valid) {
			JsonArray array = element.getAsJsonArray();
			for (int i = 0; i < array.size() && valid; i++) {
				Integer value = wholeNumberIn(array.get(i), option.min(), option.max());
				valid = value != null && (!option.strictlyIncreasing() || i == 0 || value > list.getLast());
				if (valid) {
					list.add(value);
				}
			}
		}

		if (!valid) {
			corrections.add(new Correction(option.path(), element.toString(), option.defaultValue().toString(), Reason.INVALID,
					option.expects()));
			return option.defaultValue();
		}

		return List.copyOf(list);
	}

	private static List<String> readStringList(ConfigOption.StringList option, JsonElement element,
			List<Correction> corrections) {
		List<String> list = new ArrayList<>();
		boolean valid = element.isJsonArray();
		if (valid) {
			JsonArray array = element.getAsJsonArray();
			for (int i = 0; i < array.size() && valid; i++) {
				JsonElement entry = array.get(i);
				valid = entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString()
						&& (!option.identifiers() || ConfigOption.StringList.isIdentifier(entry.getAsString()));
				if (valid) {
					list.add(entry.getAsString());
				}
			}
		}

		if (!valid) {
			corrections.add(new Correction(option.path(), element.toString(), option.defaultValue().toString(), Reason.INVALID,
					option.expects()));
			return option.defaultValue();
		}

		return List.copyOf(list);
	}

	/** The number if the element is a finite whole number, otherwise null. */
	private static BigDecimal wholeNumber(JsonElement element) {
		if (element == null || !isFiniteNumber(element)) {
			return null;
		}

		BigDecimal number = element.getAsJsonPrimitive().getAsBigDecimal();
		return number.stripTrailingZeros().scale() <= 0 ? number : null;
	}

	/** The number if the element is a whole number from {@code min} to {@code max}, otherwise null. */
	private static Integer wholeNumberIn(JsonElement element, int min, int max) {
		BigDecimal number = wholeNumber(element);
		if (number == null || number.compareTo(BigDecimal.valueOf(min)) < 0 || number.compareTo(BigDecimal.valueOf(max)) > 0) {
			return null;
		}

		return number.intValueExact();
	}

	private static boolean isFiniteNumber(JsonElement element) {
		if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
			return false;
		}

		return Double.isFinite(element.getAsJsonPrimitive().getAsDouble());
	}

	private static Double finiteNumber(JsonElement element) {
		return isFiniteNumber(element) ? element.getAsJsonPrimitive().getAsDouble() : null;
	}

	/** The correction for a file whose schema version is newer than this version reads, or null. */
	private static Correction newerSchemaCorrection(ConfigSchema schema, JsonObject root) {
		return schema.schemaVersion().map(option -> {
			JsonElement group = root.get(option.group());
			JsonElement version = group != null && group.isJsonObject() ? group.getAsJsonObject().get(option.key()) : null;
			Integer value = wholeNumberIn(version, Integer.MIN_VALUE, Integer.MAX_VALUE);
			return value != null && value > option.max()
					? new Correction(option.path(), describe(version), option.defaultValue().toString(), Reason.NEWER_SCHEMA, option.expects())
					: null;
		}).orElse(null);
	}

	/** Moves the unusable file to a backup and writes {@code config} as the new file. */
	private static LoadResult replace(Path file, SmartMobsConfig config, String reason) {
		List<String> errors = new ArrayList<>();
		if (reason != null) {
			errors.add(reason);
		}

		Path backup;
		try {
			backup = backupPath(file);
			try {
				Files.move(file, backup, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(file, backup);
			}
		} catch (IOException e) {
			errors.add("Could not move " + file + " to a backup (" + e.getMessage() + "). The defaults are used and the file is left as it is.");
			return new LoadResult(config, Outcome.REPLACED, null, errors);
		}

		errors.addAll(write(file, config));
		return new LoadResult(config, Outcome.REPLACED, backup, errors);
	}

	/** The first free name of {@code file.bak}, {@code file.bak.1}, {@code file.bak.2} and so on. */
	private static Path backupPath(Path file) {
		Path backup = Path.of(file + BACKUP_SUFFIX);
		for (int i = 1; Files.exists(backup); i++) {
			backup = Path.of(file + BACKUP_SUFFIX + "." + i);
		}

		return backup;
	}

	private static List<String> write(Path file, SmartMobsConfig config) {
		try {
			Files.createDirectories(file.toAbsolutePath().getParent());
			Files.writeString(file, format(config.toJson()), StandardCharsets.UTF_8, StandardOpenOption.CREATE,
					StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
			return List.of();
		} catch (IOException e) {
			return List.of("Could not write " + file + ": " + e.getMessage());
		}
	}

	/**
	 * Writes the file for a server owner to read: one option per line, two spaces of
	 * indent per level, and a short list on the same line as its key.
	 */
	static String format(JsonObject root) {
		StringBuilder out = new StringBuilder("{\n");
		int groupIndex = 0;
		for (Map.Entry<String, JsonElement> group : root.entrySet()) {
			out.append("  ").append(GSON.toJson(new JsonPrimitive(group.getKey()))).append(": {\n");
			JsonObject options = group.getValue().getAsJsonObject();
			int optionIndex = 0;
			for (Map.Entry<String, JsonElement> option : options.entrySet()) {
				out.append("    ").append(GSON.toJson(new JsonPrimitive(option.getKey()))).append(": ")
						.append(compact(option.getValue()));
				out.append(++optionIndex < options.size() ? ",\n" : "\n");
			}

			out.append("  }").append(++groupIndex < root.size() ? ",\n" : "\n");
		}

		return out.append("}\n").toString();
	}

	private static String compact(JsonElement element) {
		return element.isJsonArray() ? array((JsonArray) element) : GSON.toJson(element);
	}

	private static String array(JsonArray array) {
		StringJoiner joiner = new StringJoiner(", ", "[", "]");
		for (JsonElement entry : array) {
			joiner.add(GSON.toJson(entry));
		}

		return joiner.toString();
	}

	/** Parses strict JSON: no comments, no unquoted names and no NaN. */
	private static JsonElement parse(String text) throws JsonParseException {
		JsonReader reader = new JsonReader(new StringReader(text));
		reader.setStrictness(Strictness.STRICT);
		return JsonParser.parseReader(reader);
	}

	private static Correction wrongType(ConfigOption<?> option, JsonElement element) {
		return new Correction(option.path(), describe(element), option.defaultValue().toString(), Reason.WRONG_TYPE, option.expects());
	}

	private static <N extends Number> N clamped(ConfigOption<?> option, JsonElement element, N limit, List<Correction> corrections) {
		corrections.add(new Correction(option.path(), describe(element), limit.toString(), Reason.OUT_OF_RANGE, option.expects()));
		return limit;
	}

	private static String describe(JsonElement element) {
		if (element.isJsonPrimitive()) {
			JsonPrimitive primitive = element.getAsJsonPrimitive();
			return primitive.isString() ? "\"" + primitive.getAsString() + "\"" : primitive.toString();
		}

		return element.isJsonArray() ? "a list" : element.isJsonObject() ? "an object" : "null";
	}
}
