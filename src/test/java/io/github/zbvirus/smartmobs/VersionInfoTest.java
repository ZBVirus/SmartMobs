package io.github.zbvirus.smartmobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class VersionInfoTest {
	@Test
	void parsesReleaseVersion() {
		assertEquals(new VersionInfo(0, 0, 0, ""), VersionInfo.parse("0.0.0"));
		assertEquals(new VersionInfo(1, 23, 456, ""), VersionInfo.parse("1.23.456"));
	}

	@Test
	void parsesPreReleaseVersion() {
		assertEquals(new VersionInfo(0, 1, 0, "beta.1"), VersionInfo.parse("0.1.0-beta.1"));
	}

	@Test
	void toStringRoundTrips() {
		for (String version : new String[] {"0.0.0", "1.2.3", "0.1.0-beta.1"}) {
			assertEquals(version, VersionInfo.parse(version).toString());
		}
	}

	@ParameterizedTest(name = "rejects \"{0}\"")
	@MethodSource("malformedVersions")
	void rejectsMalformedVersions(String version) {
		assertThrows(IllegalArgumentException.class, () -> VersionInfo.parse(version));
	}

	static Stream<String> malformedVersions() {
		return Stream.of(
				null,
				"",
				"1",
				"1.2",
				"1.2.3.4",
				"v1.2.3",
				"1.2.3-",
				"a.b.c",
				"-1.2.3",
				"1..3",
				"99999999999999999999.0.0"
		);
	}

	@Test
	void rejectsNegativePartsInConstructor() {
		assertThrows(IllegalArgumentException.class, () -> new VersionInfo(-1, 0, 0, ""));
		assertTrue(new VersionInfo(0, 0, 0, "").toString().equals("0.0.0"));
	}
}
