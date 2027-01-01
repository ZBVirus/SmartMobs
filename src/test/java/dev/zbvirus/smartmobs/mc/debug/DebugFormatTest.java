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
import dev.zbvirus.smartmobs.core.api.DestinationKind;
import dev.zbvirus.smartmobs.core.api.DirectiveAuthority;
import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.EntityKind;
import dev.zbvirus.smartmobs.core.api.EntityRef;
import dev.zbvirus.smartmobs.core.api.FlankWhy;
import dev.zbvirus.smartmobs.core.api.GroupDirective;
import dev.zbvirus.smartmobs.core.api.GroupWhy;
import dev.zbvirus.smartmobs.core.api.Intent;
import dev.zbvirus.smartmobs.core.api.IntentKind;
import dev.zbvirus.smartmobs.core.api.LeaderWhy;
import dev.zbvirus.smartmobs.core.api.MobCategory;
import dev.zbvirus.smartmobs.core.api.MobInspection;
import dev.zbvirus.smartmobs.core.api.MobProfile;
import dev.zbvirus.smartmobs.core.api.MobWhy;
import dev.zbvirus.smartmobs.core.api.PackTargetAuthority;
import dev.zbvirus.smartmobs.core.api.PackWhy;
import dev.zbvirus.smartmobs.core.api.ResolvedProfile;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DestinationCommitment;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;
import dev.zbvirus.smartmobs.core.explain.FlankReason;
import dev.zbvirus.smartmobs.core.explain.LeaderAssignmentReason;
import dev.zbvirus.smartmobs.core.explain.PackAlphaReason;
import dev.zbvirus.smartmobs.core.explain.PackStatusReason;
import dev.zbvirus.smartmobs.core.explain.PackTargetReason;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.core.target.TargetSelection;
import dev.zbvirus.smartmobs.core.target.TargetSource;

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
		assertEquals("[SmartMobs] #a1b2c3d4 intent: minecraft:zombie -> engaging",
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
		assertTrue(formatted.contains("Intent: ENGAGE [tactical] score=12.3 reason=close target"));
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
		assertEquals("[SmartMobs] Mira Hollow intent: minecraft:zombie -> engaging",
				DebugFormat.event(event, names));
		assertEquals("[SmartMobs] #a1b2c3d4 intent: minecraft:zombie -> engaging",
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

	@Test
	void eventFormatRendersDataAsSortedCompactPairs() {
		EntityRef ref = new EntityRef(MOB_ID, EntityKind.HOSTILE_MOB);
		Map<String, String> data = new java.util.LinkedHashMap<>();
		data.put("required", "24.00");
		data.put("cause", "TARGET_SWITCHED");
		data.put("domain", "TARGET");
		data.put("chosen", "25.00");
		DebugEvent event = new DebugEvent(10L, "change", ref, "target switched", data);
		assertEquals("[SmartMobs] #a1b2c3d4 change: target switched "
				+ "[cause=switched target, chosen=25.00, domain=target, required=24.00]",
				DebugFormat.event(event));
	}

	@Test
	void eventFormatSanitizesMessageAndDataUuidsEnumsAndTagFields() {
		EntityRef ref = new EntityRef(MOB_ID, EntityKind.HOSTILE_MOB);
		Map<String, String> data = new java.util.LinkedHashMap<>();
		data.put("target", TARGET_ID.toString());
		data.put("rivalTarget", LEADER_ID.toString());
		data.put("detail", "locked onto " + LEADER_ID);
		data.put("cause", "TARGET_SWITCHED");
		data.put("intent", "ENGAGE");
		DebugEvent event = new DebugEvent(10L, "target", ref,
				"minecraft:zombie -> ENGAGE targeting " + TARGET_ID, data);

		String uuidOutput = DebugFormat.event(event);
		assertFalse(uuidOutput.contains(TARGET_ID.toString()));
		assertFalse(uuidOutput.contains(LEADER_ID.toString()));
		assertFalse(uuidOutput.contains(MOB_ID.toString()));
		assertTrue(uuidOutput.contains("target=#deadbeef"));
		assertTrue(uuidOutput.contains("rivalTarget=#00112233"));
		assertTrue(uuidOutput.contains("#00112233"));
		assertTrue(uuidOutput.contains("-> engaging"));
		assertTrue(uuidOutput.contains("cause=switched target"));
		assertTrue(uuidOutput.contains("intent=engaging"));
		assertFalse(uuidOutput.contains("TARGET_SWITCHED"));
		assertFalse(uuidOutput.contains("ENGAGE"));

		String namedOutput = DebugFormat.event(event, namesProvider());
		assertFalse(namedOutput.contains(TARGET_ID.toString()));
		assertFalse(namedOutput.contains(LEADER_ID.toString()));
		assertTrue(namedOutput.contains("target=Rowan Ashford"));
		assertTrue(namedOutput.contains("rivalTarget=Silas Thorne"));
		assertTrue(namedOutput.contains("targeting Rowan Ashford"));
		assertTrue(namedOutput.contains("locked onto Silas Thorne"));
	}

	@Test
	void inspectionWithWhyShowsTargetEvidenceHistoryHoldingAndDestinationAnchor() {
		MobProfile base = new MobProfile("minecraft:zombie", MobCategory.MONSTER, Set.of(), 0.25, 20.0);
		ResolvedProfile profile = new ResolvedProfile(base, false, null, false, false, false, false, true);
		EntityRef self = new EntityRef(MOB_ID, EntityKind.HOSTILE_MOB);
		EntityRef target = new EntityRef(TARGET_ID, EntityKind.PLAYER);
		Intent intent = new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, target, null, null, 0.25,
				"close target");
		MobInspection inspection = new MobInspection(self, profile, intent, 12.34, 1000L,
				Optional.empty(), 0, "summary");
		TargetSelection selection = new TargetSelection(target, new Vec3(3, 64, 0), 20.0, -1L,
				false, false, false, "score margin not cleared", Optional.of(target), 23.0, 24.0,
				TargetSource.TARGET_SELECTOR);
		DestinationCommitment destination = new DestinationCommitment(new Vec3(8, 64, 2),
				IntentKind.FLEE, target, DestinationKind.ESCAPE, true, new Vec3(4, 0, 0), 990L, 3);
		ChangeExplanation last = new ChangeExplanation(995L, ChangeDomain.TARGET,
				ChangeCause.TARGET_SWITCHED, TriggerSource.TARGET_SELECTOR, "", "",
				"switched to higher-scoring target after grace source=TARGET_SELECTOR", Optional.empty());
		ChangeExplanation holding = new ChangeExplanation(1000L, ChangeDomain.INTENT,
				ChangeCause.COMMITMENT_HOLD, TriggerSource.DECISION_ENGINE, "", "ENGAGE",
				"commitment window active: 2/10 ticks", Optional.empty());
		MobWhy why = new MobWhy(self, 1000L, intent, 12.34, 1000L, Optional.of(selection),
				Optional.of(destination), Optional.of(last), java.util.List.of(last),
				java.util.List.of(holding));

		String formatted = DebugFormat.inspection("Zombie", inspection, 1000L, null, why);
		assertTrue(formatted.contains("Current target: #deadbeef (PLAYER) reason=score margin not cleared"));
		assertTrue(formatted.contains("rivalScore=23.00"));
		assertTrue(formatted.contains("required=24.00"));
		assertTrue(formatted.contains("Last change: 5t:"));
		assertTrue(formatted.contains("switched target"));
		assertTrue(formatted.contains("Holding reasons:"));
		assertTrue(formatted.contains("commitment window active"));
		assertTrue(formatted.contains("Recent history:"));
		assertTrue(formatted.contains("Destination: (8.0, 64.0, 2.0) kind=FLEE rev=3"));
		assertTrue(formatted.contains("anchor=#deadbeef (PLAYER)"));
		assertTrue(formatted.contains("offset=(4.0, 0.0, 0.0)"));

		String debugWhy = DebugFormat.why("Zombie", why, namesProvider());
		assertTrue(debugWhy.contains("SmartMobs debug why: Zombie (Mira Hollow)"));
		assertTrue(debugWhy.contains("Current target: Rowan Ashford (PLAYER)"));
		assertTrue(debugWhy.contains("anchor=Rowan Ashford (PLAYER)"));
	}

	@Test
	void inspectionWithGroupWhyAddsTaggedLeaderDirectiveFlankAndPackEvidence() {
		MobProfile base = new MobProfile("minecraft:wolf", MobCategory.ANIMAL, Set.of(), 0.3, 8.0);
		ResolvedProfile profile = new ResolvedProfile(base, false, null, false, false, false, false, true);
		EntityRef self = new EntityRef(MOB_ID, EntityKind.PASSIVE_MOB);
		MobInspection inspection = new MobInspection(self, profile, null, 0.0, 1000L,
				Optional.empty(), 2, "minecraft:wolf: no intent");
		EntityRef leader = new EntityRef(LEADER_ID, EntityKind.HOSTILE_MOB);
		EntityRef target = new EntityRef(TARGET_ID, EntityKind.PLAYER);
		GroupDirective directive = new GroupDirective(DirectiveKind.FOCUS_TARGET, leader, target, null,
				Urgency.TACTICAL, 990);
		DirectiveAuthority authority = new DirectiveAuthority(directive, 3, 1200, 990, 1000,
				DirectiveRationale.TARGET, true);
		LeaderWhy leaderWhy = new LeaderWhy(leader, false, 2, true,
				LeaderAssignmentReason.INITIAL, 950, 1010, 1005);
		FlankWhy flankWhy = new FlankWhy(1, 2, FlankReason.ASSIGNED, 950, 1005);
		PackTargetAuthority targetAuthority = new PackTargetAuthority(target, new Vec3(3, 64, 0),
				PackTargetReason.PREY_NEAREST, 980, 1100);
		PackWhy packWhy = new PackWhy(self, true, 2, 960, PackStatusReason.ACTIVE,
				PackAlphaReason.RETAINED_TENURE, 970, Optional.of(targetAuthority));
		GroupWhy groupWhy = new GroupWhy(self, 1000, Optional.of(leaderWhy),
				Optional.of(authority), Optional.of(flankWhy), Optional.of(packWhy));

		DebugTagProvider names = namesProvider();
		String formatted = DebugFormat.inspection("Wolf", inspection, 1000L, names, null, groupWhy);
		assertTrue(formatted.contains("Group details:"));
		assertTrue(formatted.contains("Leader: Silas Thorne (hostile mob) self=false tier=2 roster=true"));
		assertTrue(formatted.contains("reason=assigned to nearby leader"));
		assertTrue(formatted.contains("assignmentGraceUntil=1010"));
		assertTrue(formatted.contains("rosterGraceUntil=1005"));
		assertTrue(formatted.contains("Directive: focus target epoch=3 adopted=990 renewed=1000 lease=1200"));
		assertTrue(formatted.contains("rationale=focusing a target"));
		assertTrue(formatted.contains("appliesToSelf=true"));
		assertTrue(formatted.contains("target=Rowan Ashford (player)"));
		assertTrue(formatted.contains("Flank: slot=1/2 since=950 graceUntil=1005"));
		assertTrue(formatted.contains("reason=assigned flank slot"));
		assertTrue(formatted.contains("Pack: alpha=Mira Hollow (passive mob) selfAlpha=true members=2 formed=960"));
		assertTrue(formatted.contains("status=pack active"));
		assertTrue(formatted.contains("alphaReason=keeping alpha during tenure"));
		assertTrue(formatted.contains("target=Rowan Ashford (player)"));
		assertTrue(formatted.contains("targetPosition=(3.0, 64.0, 0.0)"));
		assertTrue(formatted.contains("targetReason=nearest prey chosen"));
		assertTrue(formatted.contains("targetLease=1100"));

		for (String raw : Set.of("RETAINED_TENURE", "PREY_NEAREST", "FOCUS_TARGET", "INITIAL",
				"ASSIGNED", "TARGET", "PASSIVE_MOB", "ACTIVE")) {
			assertFalse(formatted.contains(raw), raw);
		}
		assertFalse(formatted.contains(MOB_ID.toString()));
		assertFalse(formatted.contains(TARGET_ID.toString()));
		assertFalse(formatted.contains(LEADER_ID.toString()));

		String uuidFormatted = DebugFormat.inspection("Wolf", inspection, 1000L,
				DebugTagProvider.uuid(), null, groupWhy);
		assertTrue(uuidFormatted.contains("Leader: #00112233 (hostile mob)"));
		assertTrue(uuidFormatted.contains("Pack: alpha=#a1b2c3d4 (passive mob)"));
		assertFalse(uuidFormatted.contains(MOB_ID.toString()));
		assertFalse(uuidFormatted.contains(LEADER_ID.toString()));

		// Old overload without group data remains unchanged.
		String legacy = DebugFormat.inspection("Wolf", inspection, 1000L, names, null);
		assertFalse(legacy.contains("Group details:"));
	}
}
