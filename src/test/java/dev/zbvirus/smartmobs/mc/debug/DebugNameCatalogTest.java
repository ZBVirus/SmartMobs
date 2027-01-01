package dev.zbvirus.smartmobs.mc.debug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;

import org.junit.jupiter.api.Test;

class DebugNameCatalogTest {
	@Test
	void generatedCatalogHasSixteenThousandNames() {
		List<String> names = DebugNameCatalog.names();
		assertEquals(16_384, names.size());
		assertEquals(16_384, new HashSet<>(names).size());
		for (String name : names) {
			assertFalse(name.isBlank(), "blank name");
			assertEquals(name.trim(), name, "untrimmed name");
			assertTrue(name.chars().allMatch(c -> c >= 32 && c <= 126), "non-ASCII name: " + name);
		}
		assertEquals("Mira Hollow", names.get(0));
		assertTrue(names.contains("Mira Hollow"));
	}

	@Test
	void loadMatchesCachedCatalog() {
		List<String> loaded = DebugNameCatalog.load();
		assertEquals(DebugNameCatalog.names(), loaded);
		assertEquals(16_384, DebugNameCatalog.size());
	}

	@Test
	void missingResourceFallsBackToEmptyList() {
		ClassLoader empty = new ClassLoader() {
			@Override
			public java.io.InputStream getResourceAsStream(String name) {
				return null;
			}
		};
		assertTrue(DebugNameCatalog.loadFrom(empty).isEmpty());
		assertTrue(DebugNameCatalog.loadFrom(null).isEmpty());
	}
}
