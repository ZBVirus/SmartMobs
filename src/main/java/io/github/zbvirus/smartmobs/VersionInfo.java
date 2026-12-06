package io.github.zbvirus.smartmobs;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The mod's version in {@code major.minor.patch} form, with an optional
 * pre-release label such as {@code -beta.1}.
 *
 * @param major      the major version
 * @param minor      the minor version
 * @param patch      the patch version
 * @param prerelease the pre-release label without the leading dash, or an empty string
 */
public record VersionInfo(int major, int minor, int patch, String prerelease) {
	private static final Pattern FORMAT = Pattern.compile("(\\d+)\\.(\\d+)\\.(\\d+)(?:-([0-9A-Za-z.-]+))?");

	public VersionInfo {
		if (major < 0 || minor < 0 || patch < 0) {
			throw new IllegalArgumentException("Version parts must not be negative: " + major + "." + minor + "." + patch);
		}

		if (prerelease == null) {
			throw new IllegalArgumentException("Pre-release label must not be null; use an empty string for a release");
		}
	}

	/**
	 * Parses a version string such as {@code 0.0.0} or {@code 0.1.0-beta.1}.
	 *
	 * @param version the version string
	 * @return the parsed version
	 * @throws IllegalArgumentException if the string is not a {@code major.minor.patch} version
	 */
	public static VersionInfo parse(String version) {
		if (version == null) {
			throw new IllegalArgumentException("Version must not be null");
		}

		Matcher matcher = FORMAT.matcher(version);
		if (!matcher.matches()) {
			throw new IllegalArgumentException("Version '" + version + "' must be major.minor.patch with an optional -prerelease label");
		}

		try {
			String prerelease = matcher.group(4);
			return new VersionInfo(
					Integer.parseInt(matcher.group(1)),
					Integer.parseInt(matcher.group(2)),
					Integer.parseInt(matcher.group(3)),
					prerelease == null ? "" : prerelease
			);
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("Version '" + version + "' contains a number that is too large", e);
		}
	}

	@Override
	public String toString() {
		return major + "." + minor + "." + patch + (prerelease.isEmpty() ? "" : "-" + prerelease);
	}
}
