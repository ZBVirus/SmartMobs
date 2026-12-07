package io.github.zbvirus.smartmobs.config;

import java.util.List;

/**
 * One option of the config file: where it lives in the file, its type and its default.
 * A mechanic defines its options as constants and adds them to the schema in
 * {@link SmartMobsOptions}; the loader and the file format follow from the type.
 *
 * <p>The file groups options per mechanic. {@code group} is the name of the mechanic's
 * object in the file, and {@code key} is the option's name inside it.
 *
 * @param <T> the Java type of the option's value
 */
public sealed interface ConfigOption<T> permits ConfigOption.Bool, ConfigOption.Int, ConfigOption.Decimal, ConfigOption.IntList {
	/** The object in the file that holds the option, usually the mechanic's name. */
	String group();

	/** The option's name inside its group. */
	String key();

	T defaultValue();

	/** The option's position in the file, as {@code group.key}. */
	default String path() {
		return group() + "." + key();
	}

	/** What a valid value looks like, for warnings and for the documentation. */
	default String expects() {
		return switch (this) {
			case Bool option -> "true or false";
			case Int option -> "a whole number from " + option.min() + " to " + option.max();
			case Decimal option -> "a number from " + option.min() + " to " + option.max();
			case IntList option -> "a list of " + option.size() + " whole numbers from " + option.min() + " to " + option.max()
					+ (option.strictlyIncreasing() ? ", each greater than the one before" : "");
		};
	}

	/** An on/off option. */
	record Bool(String group, String key, Boolean defaultValue) implements ConfigOption<Boolean> {
	}

	/** A whole number from {@code min} to {@code max}, both included. */
	record Int(String group, String key, Integer defaultValue, int min, int max) implements ConfigOption<Integer> {
		public Int {
			if (defaultValue < min || defaultValue > max) {
				throw new IllegalArgumentException(path() + ": the default " + defaultValue + " is outside " + min + " to " + max);
			}
		}
	}

	/** A decimal number from {@code min} to {@code max}, both included. */
	record Decimal(String group, String key, Double defaultValue, double min, double max) implements ConfigOption<Double> {
		public Decimal {
			if (!(defaultValue >= min && defaultValue <= max)) {
				throw new IllegalArgumentException(path() + ": the default " + defaultValue + " is outside " + min + " to " + max);
			}
		}
	}

	/**
	 * A list of whole numbers. The list is used only if it has exactly {@code size} entries,
	 * each from {@code min} to {@code max}, and each entry is greater than the one before it
	 * when {@code strictlyIncreasing} is set. Otherwise the default list is used.
	 */
	record IntList(String group, String key, List<Integer> defaultValue, int min, int max, int size,
			boolean strictlyIncreasing) implements ConfigOption<List<Integer>> {
		public IntList {
			defaultValue = List.copyOf(defaultValue);
			boolean valid = defaultValue.size() == size;

			for (int i = 0; valid && i < size; i++) {
				int value = defaultValue.get(i);
				valid = value >= min && value <= max && (!strictlyIncreasing || i == 0 || value > defaultValue.get(i - 1));
			}

			if (!valid) {
				throw new IllegalArgumentException(path() + ": the default " + defaultValue + " does not obey its own rule");
			}
		}
	}
}
