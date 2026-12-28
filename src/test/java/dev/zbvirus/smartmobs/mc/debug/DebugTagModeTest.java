package dev.zbvirus.smartmobs.mc.debug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class DebugTagModeTest {
	private static final UUID A = UUID.fromString("a1b2c3d4-0000-0000-0000-000000000001");

	@Test
	void defaultModeIsNamesAndToggles() {
		assertEquals(DebugTagMode.NAMES, DebugTagMode.DEFAULT);
		assertEquals("names", DebugTagMode.NAMES.commandName());
		assertEquals("uuid", DebugTagMode.UUID.commandName());
		assertEquals(DebugTagMode.UUID, DebugTagMode.NAMES.toggled());
		assertEquals(DebugTagMode.NAMES, DebugTagMode.UUID.toggled());
	}

	@Test
	void parseAcceptsLowercaseAndMixedCaseNames() {
		assertEquals(Optional.of(DebugTagMode.NAMES), DebugTagMode.parse("names"));
		assertEquals(Optional.of(DebugTagMode.NAMES), DebugTagMode.parse(" Names "));
		assertEquals(Optional.of(DebugTagMode.UUID), DebugTagMode.parse("UUID"));
		assertTrue(DebugTagMode.parse("other").isEmpty());
		assertTrue(DebugTagMode.parse(null).isEmpty());
	}

	@Test
	void uuidProviderReturnsCanonicalTags() {
		DebugTagProvider provider = DebugTagProvider.uuid();
		assertFalse(provider.usesNameStyle());
		assertEquals("#a1b2c3d4", provider.tag(A));
		assertEquals("#unknown", provider.tag(null));
	}

	@Test
	void namesProviderUsesSharedAssignerAndNameStyle() {
		DebugNameAssigner assigner = new DebugNameAssigner(List.of("Mira Hollow", "Rowan Ashford"));
		DebugTagProvider provider = DebugTagProvider.names(assigner);
		assertTrue(provider.usesNameStyle());
		assertEquals(assigner.tagFor(A), provider.tag(A));
		assertEquals("unknown", provider.tag(null));
	}
}
