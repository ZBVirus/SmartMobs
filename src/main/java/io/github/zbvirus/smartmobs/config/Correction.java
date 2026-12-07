package io.github.zbvirus.smartmobs.config;

/**
 * One place where the config file was not used as written. Each one is logged as a
 * warning once per load.
 *
 * @param path      the option as {@code group.key}; for an unknown group, the group's name
 * @param badValue  what the file holds
 * @param usedValue what the mod uses instead
 * @param reason    why the value was not used
 * @param expects   what a valid value looks like, for the reasons that reject a value
 */
public record Correction(String path, String badValue, String usedValue, Reason reason, String expects) {
	public enum Reason {
		/** The value does not have the option's type; the default is used. */
		WRONG_TYPE,
		/** A group is not an object; the defaults of its options are used. */
		GROUP_NOT_OBJECT,
		/** The value is outside the option's range; the nearest limit is used. */
		OUT_OF_RANGE,
		/** A list breaks its rule; the default list is used. */
		INVALID,
		/** The file has a newer schema version; the whole file is replaced. */
		NEWER_SCHEMA,
		/** The key is not an option of this version; it is ignored. */
		UNKNOWN_KEY,
		/** The group is not known to this version; it is ignored. */
		UNKNOWN_GROUP
	}

	public static Correction groupNotObject(String group, String value) {
		return new Correction(group, value, "", Reason.GROUP_NOT_OBJECT, "an object");
	}

	public static Correction unknownGroup(String group, String value) {
		return new Correction(group, value, "", Reason.UNKNOWN_GROUP, "");
	}

	/** The warning logged for this correction. */
	public String message() {
		return switch (reason) {
			case WRONG_TYPE -> "Config option '" + path + "' has the value " + badValue + ", but must be " + expects
					+ ". Using " + usedValue + " (the default) instead.";
			case GROUP_NOT_OBJECT -> "Config group '" + path + "' has the value " + badValue + ", but must be " + expects
					+ ". The defaults of its options are used instead.";
			case OUT_OF_RANGE -> "Config option '" + path + "' has the value " + badValue + ", which is outside the allowed range ("
					+ expects + "). Using " + usedValue + " instead.";
			case INVALID -> "Config option '" + path + "' has the value " + badValue + ", which is not " + expects
					+ ". Using " + usedValue + " (the default) instead.";
			case NEWER_SCHEMA -> "Config option '" + path + "' has the value " + badValue + ", which was written by a newer version"
					+ " of Smart Mobs. The file is replaced with the defaults. Using " + usedValue + " instead.";
			case UNKNOWN_KEY -> "Config option '" + path + "' with the value " + badValue + " is not known to this version of"
					+ " Smart Mobs and is ignored.";
			case UNKNOWN_GROUP -> "Config group '" + path + "' with the value " + badValue + " is not known to this version of"
					+ " Smart Mobs and is ignored.";
		};
	}
}
