package dev.zbvirus.smartmobs.mc.debug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import dev.zbvirus.smartmobs.core.api.DebugEvent;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobInspection;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;

class DebugFormatTest {
	private static final UUID MOB_ID = UUID.fromString("a1b2c3d4-0000-0000-0000-000000000001");
	private static final UUID TARGET_ID = UUID.fromString("deadbeef-0000-0000-0000-000000000002");
	private static final UUID LEADER_ID = UUID.fromString("00112233-0000-0000-0000-000000000003");

	@Test
	void shortEntityIdUsesFirstEightCharacters() {
		assertEquals("a1b2c3d4", DebugFormat.shortEntityId(MOB_ID));
		assertEquals("unknown", DebugFormat.shortEntityId(null));
	}

	@Test
	void entityTagUsesSingleCanonicalShortHashFormat() {
		assertEquals("#a1b2c3d4", DebugFormat.entityTag(MOB_ID));
		assertEquals("#deadbeef", DebugFormat.entityTag(TARGET_ID));
		assertEquals("#unknown", DebugFormat.entityTag(null));
		assertEquals("#" + DebugFormat.shortEntityId(MOB_ID), DebugFormat.entityTag(MOB_ID));
	}

	@Test
	void labelTextIncludesCanonicalTagAndMobName() {
		assertEquals("#a1b2c3d4 Zombie", DebugFormat.labelText(MOB_ID, "Zombie"));
		assertEquals("#a1b2c3d4", DebugFormat.labelText(MOB_ID, null));
		assertEquals("#a1b2c3d4", DebugFormat.labelText(MOB_ID, "  "));
		assertEquals("#deadbeef Creeper", DebugFormat.labelText(TARGET_ID, " Creeper "));
		assertTrue(DebugFormat.labelText(MOB_ID, "Zombie")
				.startsWith(DebugFormat.entityTag(MOB_ID)));
	}

	@Test
	void coordinatesAndTargetEntryUseSharedTagAndCoordinates() {
		assertEquals("(1.3, 64.0, -3.5)", DebugFormat.coordinates(1.25, 64.0, -3.5));
		assertEquals("#a1b2c3d4 Zombie at (1.3, 64.0, -3.5)",
				DebugFormat.targetEntry(MOB_ID, "Zombie", 1.25, 64.0, -3.5));
		assertEquals("#a1b2c3d4 Mob at (0.0, 0.0, 0.0)",
				DebugFormat.targetEntry(MOB_ID, " ", 0.0, 0.0, 0.0));
	}

	@Test
	void eventFormatIncludesShortEntityIdCategoryAndMessage() {
		EntityRef ref = new EntityRef(MOB_ID, EntityKind.HOSTILE_MOB);
		DebugEvent withEntity = new DebugEvent(10L, "intent", ref, "minecraft:zombie -> ENGAGE", Map.of());
		assertEquals("[SmartMobs] #a1b2c3d4 intent: minecraft:zombie -> ENGAGE",
				DebugFormat.event(withEntity));

		DebugEvent withoutEntity = new DebugEvent(10L, "tick", null, "hello", Map.of());
		assertEquals("[SmartMobs] tick: hello", DebugFormat.event(withoutEntity));
	}

	@Test
	void inspectionFormatIncludesDecisionDetails() {
		MobProfile base = new MobProfile("minecraft:zombie", MobCategory.MONSTER, Set.of(), 0.25, 20.0);
		ResolvedProfile profile = new ResolvedProfile(base, false, null, false, false, false, false, true);
		EntityRef self = new EntityRef(MOB_ID, EntityKind.HOSTILE_MOB);
		Intent intent = new Intent(IntentKind.ENGAGE, Urgency.TACTICAL,
				new EntityRef(TARGET_ID, EntityKind.PLAYER), new Vec3(1.25, 64.0, -3.5),
				null, 0.25, "close target");
		MobInspection inspection = new MobInspection(self, profile, intent, 12.34, 1000L,
				Optional.of(new EntityRef(LEADER_ID, EntityKind.HOSTILE_MOB)), 2,
				"minecraft:zombie: ENGAGE (12) target=PLAYER");

		String formatted = DebugFormat.inspection("Zombie", inspection, 1045L);
		assertTrue(formatted.contains("SmartMobs inspect: Zombie (#a1b2c3d4)"));
		assertTrue(formatted.contains("Profile: minecraft:zombie"));
		assertTrue(formatted.contains("Intent: ENGAGE [TACTICAL] score=12.3 reason=close target"));
		assertTrue(formatted.contains("Target: #deadbeef (PLAYER)"));
		assertTrue(formatted.contains("Destination: (1.3, 64.0, -3.5)"));
		assertTrue(formatted.contains("Leader: #00112233 (HOSTILE_MOB), organization tier 2"));
		assertTrue(formatted.contains("Last decision: tick 1000 (age 45 ticks)"));
		assertTrue(formatted.contains("Summary: minecraft:zombie: ENGAGE (12) target=PLAYER"));
	}

	@Test
	void inspectionFormatHandlesNoIntentOrLeader() {
		MobProfile base = new MobProfile("minecraft:cow", MobCategory.ANIMAL, Set.of(), 0.2, 10.0);
		ResolvedProfile profile = new ResolvedProfile(base, false, null, false, false, false, false, true);
		EntityRef self = new EntityRef(MOB_ID, EntityKind.PASSIVE_MOB);
		MobInspection inspection = new MobInspection(self, profile, null, 0.0, 0L,
				Optional.empty(), 0, "minecraft:cow: no intent");

		String formatted = DebugFormat.inspection("Cow", inspection, 500L);
		assertTrue(formatted.contains("Intent: none"));
		assertTrue(formatted.contains("Last decision: none"));
		assertFalse(formatted.contains("Target:"));
		assertFalse(formatted.contains("Destination:"));
		assertFalse(formatted.contains("Leader:"));
	}

	@Test
	void noInspectionMessageIsClear() {
		assertEquals("[SmartMobs] No inspection data for Zombie (unknown, tamed, protected, or not tracked).",
				DebugFormat.noInspection("Zombie"));
	}

	private static DebugTagProvider namesProvider() {
		Map<UUID, String> tags = Map.of(
				MOB_ID, "Mira Hollow",
				TARGET_ID, "Rowan Ashford",
				LEADER_ID, "Silas Thorne");
		return new DebugTagProvider() {
			@Override
			public String tag(UUID id) {
				return tags.getOrDefault(id, "unknown");
			}

			@Override
			public boolean usesNameStyle() {
				return true;
			}
		};
	}

	@Test
	void namesProviderFormatsLabelsAndTargetEntriesConsistently() {
		DebugTagProvider names = namesProvider();
		assertEquals("Mira Hollow — Zombie", DebugFormat.labelText(MOB_ID, "Zombie", names));
		assertEquals("Mira Hollow", DebugFormat.labelText(MOB_ID, null, names));
		assertEquals("Mira Hollow", DebugFormat.labelText(MOB_ID, "  ", names));
		assertEquals("Rowan Ashford — Creeper", DebugFormat.labelText(TARGET_ID, " Creeper ", names));
		assertEquals("Mira Hollow — Zombie at (1.3, 64.0, -3.5)",
				DebugFormat.targetEntry(MOB_ID, "Zombie", 1.25, 64.0, -3.5, names));
		assertEquals("Mira Hollow — Mob at (0.0, 0.0, 0.0)",
				DebugFormat.targetEntry(MOB_ID, " ", 0.0, 0.0, 0.0, names));
		// Explicit UUID provider matches the legacy overload exactly.
		DebugTagProvider uuid = DebugTagProvider.uuid();
		assertEquals(DebugFormat.labelText(MOB_ID, "Zombie"),
				DebugFormat.labelText(MOB_ID, "Zombie", uuid));
		assertEquals(DebugFormat.targetEntry(MOB_ID, "Zombie", 1.25, 64.0, -3.5),
				DebugFormat.targetEntry(MOB_ID, "Zombie", 1.25, 64.0, -3.5, uuid));
	}

	@Test
	void namesProviderFormatsEventsAndInspectionWithSharedTag() {
		DebugTagProvider names = namesProvider();
		EntityRef ref = new EntityRef(MOB_ID, EntityKind.HOSTILE_MOB);
		DebugEvent event = new DebugEvent(10L, "intent", ref, "minecraft:zombie -> ENGAGE", Map.of());
		assertEquals("[SmartMobs] Mira Hollow intent: minecraft:zombie -> ENGAGE",
				DebugFormat.event(event, names));
		assertEquals("[SmartMobs] #a1b2c3d4 intent: minecraft:zombie -> ENGAGE",
				DebugFormat.event(event, DebugTagProvider.uuid()));

		MobProfile base = new MobProfile("minecraft:zombie", MobCategory.MONSTER, Set.of(), 0.25, 20.0);
		ResolvedProfile profile = new ResolvedProfile(base, false, null, false, false, false, false, true);
		Intent intent = new Intent(IntentKind.ENGAGE, Urgency.TACTICAL,
				new EntityRef(TARGET_ID, EntityKind.PLAYER), new Vec3(1.25, 64.0, -3.5),
				null, 0.25, "close target");
		MobInspection inspection = new MobInspection(ref, profile, intent, 12.34, 1000L,
				Optional.of(new EntityRef(LEADER_ID, EntityKind.HOSTILE_MOB)), 2,
				"minecraft:zombie: ENGAGE (12) target=PLAYER");

		String formatted = DebugFormat.inspection("Zombie", inspection, 1045L, names);
		assertTrue(formatted.contains("SmartMobs inspect: Zombie (Mira Hollow)"));
		assertTrue(formatted.contains("Target: Rowan Ashford (PLAYER)"));
		assertTrue(formatted.contains("Leader: Silas Thorne (HOSTILE_MOB), organization tier 2"));

		// Same tag string appears on label, event, and inspection header for the same mob.
		String labelTag = names.tag(MOB_ID);
		assertEquals("Mira Hollow", labelTag);
		assertTrue(DebugFormat.labelText(MOB_ID, "Zombie", names).startsWith(labelTag));
		assertTrue(DebugFormat.event(event, names).contains(labelTag));
		assertTrue(formatted.contains("(" + labelTag + ")"));
	}

	@Test
	void nullProviderFallsBackToUuidTags() {
		DebugTagProvider blank = id -> "  ";
		assertEquals("#a1b2c3d4", DebugFormat.tag(MOB_ID, null));
		assertEquals("#a1b2c3d4", DebugFormat.tag(MOB_ID, blank));
		assertEquals("#a1b2c3d4 Zombie", DebugFormat.labelText(MOB_ID, "Zombie", null));
	}
}
