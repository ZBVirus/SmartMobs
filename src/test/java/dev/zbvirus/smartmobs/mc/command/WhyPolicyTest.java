package dev.zbvirus.smartmobs.mc.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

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
import dev.zbvirus.smartmobs.core.api.MobWhy;
import dev.zbvirus.smartmobs.core.api.PackTargetAuthority;
import dev.zbvirus.smartmobs.core.api.PackWhy;
import dev.zbvirus.smartmobs.core.api.Urgency;
import dev.zbvirus.smartmobs.core.api.Vec3;
import dev.zbvirus.smartmobs.core.decision.DestinationCommitment;
import dev.zbvirus.smartmobs.core.explain.ChangeCause;
import dev.zbvirus.smartmobs.core.explain.ChangeDomain;
import dev.zbvirus.smartmobs.core.explain.ChangeExplanation;
import dev.zbvirus.smartmobs.core.explain.DecisionMethod;
import dev.zbvirus.smartmobs.core.explain.DirectiveRationale;
import dev.zbvirus.smartmobs.core.explain.FlankReason;
import dev.zbvirus.smartmobs.core.explain.LeaderAssignmentReason;
import dev.zbvirus.smartmobs.core.explain.PackAlphaReason;
import dev.zbvirus.smartmobs.core.explain.PackStatusReason;
import dev.zbvirus.smartmobs.core.explain.PackTargetReason;
import dev.zbvirus.smartmobs.core.explain.ScoreComparison;
import dev.zbvirus.smartmobs.core.explain.TriggerSource;
import dev.zbvirus.smartmobs.core.target.TargetSelection;
import dev.zbvirus.smartmobs.core.target.TargetSource;
import org.junit.jupiter.api.Test;

class WhyPolicyTest {
	private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
	private static final UUID TARGET_ID = UUID.fromString("00000000-0000-0000-0000-0000000000e1");
	private static final EntityRef SELF = new EntityRef(SELF_ID, EntityKind.HOSTILE_MOB);
	private static final EntityRef TARGET = new EntityRef(TARGET_ID, EntityKind.PLAYER);

	private static MobWhy why(Intent intent, Optional<TargetSelection> target,
			Optional<DestinationCommitment> destination, Optional<ChangeExplanation> lastChange,
			List<ChangeExplanation> recent, List<ChangeExplanation> holdings) {
		return new MobWhy(SELF, 200L, intent, 12.0, 190L, target, destination, lastChange, recent,
				holdings);
	}

	@Test
	void rangeAndThrottleHelpersAreDeterministic() {
		assertTrue(WhyPolicy.withinRange(64.0));
		assertTrue(WhyPolicy.withinRange(0.0));
		assertFalse(WhyPolicy.withinRange(64.01));
		assertFalse(WhyPolicy.withinRange(-1.0));

		assertTrue(WhyPolicy.throttleAllows(null, 100L));
		assertFalse(WhyPolicy.throttleAllows(100L, 119L));
		assertTrue(WhyPolicy.throttleAllows(100L, 120L));
		assertTrue(WhyPolicy.throttleAllows(100L, 119L, 19));
	}

	@Test
	void weightedInitialPickUsesWeightedWordingAndNoRawEnumsOrUuids() {
		Intent intent = new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, null, 1.1,
				"close target");
		ChangeExplanation last = new ChangeExplanation(195L, ChangeDomain.INTENT, ChangeCause.WEIGHTED_CHOICE,
				TriggerSource.DECISION_ENGINE, "", "ENGAGE", "close target",
				Optional.of(ScoreComparison.weighted(12.0, 10.0, 0.0, 3)));
		MobWhy snapshot = why(intent, Optional.of(new TargetSelection(TARGET, new Vec3(3, 64, 0), 20.0,
				-1L, false, false, false, "keeping current target", Optional.empty(), 0.0, 0.0,
				TargetSource.TARGET_SELECTOR)), Optional.empty(), Optional.of(last), List.of(last),
				List.of());
		String normal = WhyPolicy.formatWhy("Zombie", snapshot,
				target -> "Alex");
		String lower = normal.toLowerCase();

		assertTrue(normal.contains("SmartMobs why: Zombie — engaging"));
		assertTrue(normal.contains("Why:"));
		assertTrue(normal.contains("picked after a weighted choice"));
		assertTrue(normal.contains("Now:"));
		assertTrue(normal.contains("Target: Alex"));
		assertTrue(normal.contains("Recently:"));
		assertTrue(normal.contains("5 ticks ago"));
		assertFalse(lower.contains("best"));
		assertFalse(lower.contains("strongest"));
		assertFalse(normal.contains("ENGAGE"));
		assertFalse(normal.contains("WEIGHTED_CHOICE"));
		assertFalse(normal.contains(TARGET_ID.toString()));
	}

	@Test
	void weightedInitialChoiceWithWeightedComparisonUsesWeightedWordingAndSuppressesComparisonNote() {
		Intent intent = new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, null, 1.1,
				"close target");
		ChangeExplanation last = new ChangeExplanation(195L, ChangeDomain.INTENT, ChangeCause.INITIAL_CHOICE,
				TriggerSource.DECISION_ENGINE, "", "ENGAGE", "close target",
				Optional.of(ScoreComparison.weighted(12.0, 10.0, 0.0, 3)));
		TargetSelection held = new TargetSelection(TARGET, new Vec3(3, 64, 0), 20.0, -1L, false, false,
				false, "score margin not cleared", Optional.of(TARGET), 23.0, 24.0,
				TargetSource.TARGET_SELECTOR);
		MobWhy snapshot = why(intent, Optional.of(held), Optional.empty(), Optional.of(last),
				List.of(last), List.of());
		String output = WhyPolicy.formatWhy("Zombie", snapshot, target -> "Alex");
		String lower = output.toLowerCase();

		assertTrue(output.contains("Why: Started engaging (picked after a weighted choice)"));
		assertFalse(lower.contains("best"));
		assertFalse(lower.contains("strongest"));
		assertFalse(output.contains("Switching would need a stronger option"));
		assertFalse(output.contains("INITIAL_CHOICE"));
		assertFalse(output.contains("WEIGHTED"));
		assertFalse(output.contains("ENGAGE"));
		assertFalse(output.contains(TARGET_ID.toString()));
	}

	@Test
	void ordinaryOutputRevealsStartedFleeingReasonAndRememberedTarget() {
		Intent intent = new Intent(IntentKind.FLEE, Urgency.EMERGENCY, TARGET, null, null, 1.3,
				"it was hurt and a threat was close");
		ChangeExplanation last = new ChangeExplanation(195L, ChangeDomain.INTENT, ChangeCause.INITIAL_CHOICE,
				TriggerSource.DECISION_ENGINE, "", "FLEE", "it was hurt and a threat was close",
				Optional.empty());
		TargetSelection selection = new TargetSelection(TARGET, new Vec3(1, 64, 1), 10.0, -1L, false,
				false, false, "keeping current target while temporarily unloaded", Optional.empty(), 0.0,
				0.0, TargetSource.TARGET_SELECTOR);
		MobWhy snapshot = why(intent, Optional.of(selection), Optional.empty(), Optional.of(last),
				List.of(last), List.of(new ChangeExplanation(200L, ChangeDomain.TARGET,
						ChangeCause.TARGET_TEMPORARILY_UNAVAILABLE, TriggerSource.TARGET_SELECTOR, "",
						"", "keeping current target while temporarily unloaded", Optional.empty())));

		String output = WhyPolicy.formatWhy("Sheep", snapshot, target -> null);
		assertTrue(output.contains("Why: Started fleeing because it was hurt and a threat was close"));
		assertTrue(output.contains("Target: remembered target"));
		assertTrue(output.contains("Keeping this target because it is temporarily unavailable"));
		assertFalse(output.contains(TARGET_ID.toString()));
	}

	@Test
	void holdingReasonsUsePlayerFriendlyCommitmentAndAttackWording() {
		ChangeExplanation commitmentHold = new ChangeExplanation(200L, ChangeDomain.INTENT,
				ChangeCause.COMMITMENT_HOLD, TriggerSource.DECISION_ENGINE, "", "FLEE",
				"commitment window active: 2/10 ticks",
				Optional.of(new ScoreComparison(20.0, 0.0, 0.0, DecisionMethod.THRESHOLD)));
		ChangeExplanation targetHold = new ChangeExplanation(200L, ChangeDomain.TARGET, ChangeCause.TARGET_HELD,
				TriggerSource.TARGET_SELECTOR, "", "", "current target attacked recently",
				Optional.empty());
		MobWhy snapshot = why(new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, null, 1.1,
				"close target"), Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
				List.of(commitmentHold, targetHold));
		String output = WhyPolicy.formatWhy("Zombie", snapshot);
		assertTrue(output.contains("Keeping this because it committed for another 8 ticks"));
		assertTrue(output.contains("Keeping this target because it attacked recently"));
	}

	@Test
	void comparisonLineIsOnlyShownWhenMarginEvidenceIsBelowThreshold() {
		TargetSelection held = new TargetSelection(TARGET, new Vec3(3, 64, 0), 20.0, -1L, false, false,
				false, "score margin not cleared", Optional.of(TARGET), 23.0, 24.0,
				TargetSource.TARGET_SELECTOR);
		MobWhy snapshot = why(new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, null, 1.1,
				"close target"), Optional.of(held), Optional.empty(), Optional.empty(), List.of(), List.of());
		String output = WhyPolicy.formatWhy("Zombie", snapshot, target -> "Alex");
		assertTrue(output.contains(
				"Switching would need a stronger option (needed 24.0; strongest other was 23.0)."));

		TargetSelection cleared = new TargetSelection(TARGET, new Vec3(3, 64, 0), 20.0, -1L, false, false,
				false, "keeping current target", Optional.of(TARGET), 24.0, 24.0,
				TargetSource.TARGET_SELECTOR);
		MobWhy noComparison = why(new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, null, 1.1,
				"close target"), Optional.of(cleared), Optional.empty(), Optional.empty(), List.of(),
				List.of());
		String noLine = WhyPolicy.formatWhy("Zombie", noComparison, target -> "Alex");
		assertFalse(noLine.contains("Switching would need a stronger option"));

		// A completed switch also carries rival/required evidence, but must not be described as held.
		TargetSelection switched = new TargetSelection(TARGET, new Vec3(3, 64, 0), 30.0, -1L, false, false,
				true, "switched to higher-scoring target after grace", Optional.of(TARGET), 20.0, 24.0,
				TargetSource.TARGET_SELECTOR);
		MobWhy switchedSnapshot = why(new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, null,
				1.1, "close target"), Optional.of(switched), Optional.empty(), Optional.empty(), List.of(),
				List.of());
		String switchedOutput = WhyPolicy.formatWhy("Zombie", switchedSnapshot, target -> "Alex");
		assertFalse(switchedOutput.contains("Switching would need a stronger option"));
	}

	@Test
	void recentChangesAreLimitedToFiveNewestFirstWithAgesAndSanitizedDetails() {
		List<ChangeExplanation> changes = new ArrayList<>();
		for (int i = 1; i <= 8; i++) {
			changes.add(new ChangeExplanation(100L + i, ChangeDomain.DESTINATION,
					ChangeCause.DESTINATION_COMMITTED, TriggerSource.RUNTIME, "", "FLEE rev " + i,
					"committed destination for FLEE source=TARGET_SELECTOR rival=PLAYER:" + TARGET_ID,
					Optional.empty()));
		}
		java.util.Collections.reverse(changes);
		MobWhy snapshot = why(null, Optional.empty(),
				Optional.of(new DestinationCommitment(new Vec3(8, 64, 2), IntentKind.FLEE, TARGET,
						DestinationKind.ESCAPE, true, new Vec3(4, 0, 0), 150L, 3)),
				Optional.empty(), changes, List.of());
		String output = WhyPolicy.formatWhy("Zombie", snapshot);
		assertEquals(5, WhyPolicy.recentEntries(snapshot).size());
		assertEquals(108L, WhyPolicy.recentEntries(snapshot).get(0).tick());
		assertEquals(104L, WhyPolicy.recentEntries(snapshot).get(4).tick());
		assertTrue(output.contains("92 ticks ago"));
		assertTrue(output.contains("committed destination for fleeing"));
		assertNotNullAndNoRaw(output);
	}

	private static void assertNotNullAndNoRaw(String output) {
		assertFalse(output.contains("TARGET_SELECTOR"));
		assertFalse(output.contains("PLAYER:"));
		assertFalse(output.contains(TARGET_ID.toString()));
		assertFalse(output.contains("DESTINATION_COMMITTED"));
	}

	@Test
	void flankReleaseDetailsHumanizeLowercaseSnakeCaseReasonTokens() {
		Intent intent = new Intent(IntentKind.FLANK, Urgency.TACTICAL, TARGET, null, null, 1.05,
				"flank target");
		List<String> cases = List.of("flank released_roster", "flank released_cap",
				"flank cap_full", "flank not_eligible");
		List<String> expectedPhrases = List.of("released flank slot after leaving the roster",
				"released flank slot when the tier shrank", "no flank slot: flank cap reached",
				"not eligible for a flank slot");
		for (int i = 0; i < cases.size(); i++) {
			ChangeExplanation change = new ChangeExplanation(195L, ChangeDomain.GROUP,
					ChangeCause.FLANK_SLOT_RELEASED, TriggerSource.RUNTIME, "", "",
					cases.get(i), Optional.empty());
			MobWhy snapshot = why(intent, Optional.empty(), Optional.empty(),
					Optional.of(change), List.of(change), List.of());
			String output = WhyPolicy.formatWhy("Zombie", snapshot);
			assertFalse(output.contains("_"), output);
			assertTrue(output.contains(expectedPhrases.get(i)), output);
			assertFalse(output.contains("released_roster"));
			assertFalse(output.contains("released_cap"));
			assertFalse(output.contains("cap_full"));
			assertFalse(output.contains("not_eligible"));
			assertFalse(output.contains("FLANK_SLOT_RELEASED"));
		}
	}

	@Test
	void groupAndPackSectionsUseHumanLabelsResolvedNamesAndNoRawEnumsOrUuids() {
		EntityRef leader = new EntityRef(new UUID(0L, 11L), EntityKind.HOSTILE_MOB);
		EntityRef alpha = new EntityRef(new UUID(0L, 12L), EntityKind.PASSIVE_MOB);
		GroupDirective directive = new GroupDirective(DirectiveKind.FOCUS_TARGET, leader, TARGET, null,
				Urgency.TACTICAL, 100);
		DirectiveAuthority directiveAuthority = new DirectiveAuthority(directive, 1, 120, 100, 100,
				DirectiveRationale.TARGET, true);
		LeaderWhy leaderWhy = new LeaderWhy(leader, false, 2, true,
				LeaderAssignmentReason.INITIAL, 100, 0, 105);
		FlankWhy flankWhy = new FlankWhy(1, 2, FlankReason.ASSIGNED, 100);
		PackTargetAuthority targetAuthority = new PackTargetAuthority(TARGET, new Vec3(3, 64, 0),
				PackTargetReason.PREY_NEAREST, 100, 125);
		PackWhy packWhy = new PackWhy(alpha, false, 2, 90, PackStatusReason.ACTIVE,
				PackAlphaReason.RETAINED_TENURE, 95, Optional.of(targetAuthority));
		GroupWhy groupWhy = new GroupWhy(SELF, 100, Optional.of(leaderWhy),
				Optional.of(directiveAuthority), Optional.of(flankWhy), Optional.of(packWhy));

		MobWhy snapshot = why(new Intent(IntentKind.ENGAGE, Urgency.TACTICAL, TARGET, null, null, 1.1,
				"close target"), Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
				List.of());
		String output = WhyPolicy.formatWhy("Zombie", snapshot, groupWhy,
				ref -> ref.equals(alpha) ? "Rex" : ref.equals(leader) ? "Silas" : "Alex");

		assertTrue(output.contains("Group:"));
		assertTrue(output.contains("Leader: Silas"));
		assertTrue(output.contains("Assignment: assigned to nearby leader"));
		assertTrue(output.contains("Tier: 2"));
		assertTrue(output.contains("Roster: on command roster"));
		assertTrue(output.contains("Roster grace: 5 ticks remaining"));
		assertTrue(output.contains("Directive: focus target"));
		assertTrue(output.contains("Target: Alex"));
		assertTrue(output.contains("Rationale: focusing a target"));
		assertTrue(output.contains("Lease: 20 ticks remaining"));
		assertTrue(output.contains("Flank: slot 1/2 — assigned flank slot"));
		assertTrue(output.contains("Pack:"));
		assertTrue(output.contains("Alpha: Rex"));
		assertTrue(output.contains("Members: 2"));
		assertTrue(output.contains("Status: pack active"));
		assertTrue(output.contains("Alpha reason: keeping alpha during tenure"));
		assertTrue(output.contains("Target reason: nearest prey chosen"));
		assertTrue(output.contains("Lease: 25 ticks remaining"));
		for (String raw : List.of("RETAINED_TENURE", "PREY_NEAREST", "INITIAL", "ASSIGNED",
				"FOCUS_TARGET", "TARGET", "ACTIVE", "PASSIVE_MOB")) {
			assertFalse(output.contains(raw), raw);
		}
		assertFalse(output.contains(TARGET_ID.toString()));
		assertFalse(output.contains(alpha.id().toString()));
		assertFalse(output.contains(leader.id().toString()));
	}

	@Test
	void packSectionHandlesSelfAlphaUnresolvedNamesAndEmptyGroupData() {
		EntityRef alpha = new EntityRef(new UUID(0L, 12L), EntityKind.PASSIVE_MOB);
		PackWhy selfPack = new PackWhy(alpha, true, 2, 90, PackStatusReason.FORMED,
				PackAlphaReason.INITIAL, 90,
				Optional.of(new PackTargetAuthority(TARGET, new Vec3(3, 64, 0),
						PackTargetReason.NEWER_ATTACKER, 100, 100)));
		GroupWhy packOnly = new GroupWhy(SELF, 100, Optional.empty(), Optional.empty(),
				Optional.empty(), Optional.of(selfPack));
		MobWhy snapshot = why(new Intent(IntentKind.PACK_HUNT, Urgency.TACTICAL, TARGET, null, null, 1.15,
				"wild-pack-hunt"), Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
				List.of());
		String output = WhyPolicy.formatWhy("Wolf", snapshot, packOnly, ref -> null);
		assertTrue(output.contains("Pack:"));
		assertTrue(output.contains("Alpha: this mob"));
		assertTrue(output.contains("Status: pack formed"));
		assertTrue(output.contains("Alpha reason: initial pack alpha"));
		assertTrue(output.contains("Target: remembered target"));
		assertTrue(output.contains("Target reason: responding to a newer attack"));
		assertFalse(output.contains("Group:"));
		assertFalse(output.contains(TARGET_ID.toString()));

		PackWhy otherAlpha = new PackWhy(alpha, false, 2, 90, PackStatusReason.ACTIVE,
				PackAlphaReason.CHANGED_ALPHA_LOST, 95, Optional.empty());
		GroupWhy packNoTarget = new GroupWhy(SELF, 100, Optional.empty(), Optional.empty(),
				Optional.empty(), Optional.of(otherAlpha));
		String otherOutput = WhyPolicy.formatWhy("Wolf", snapshot, packNoTarget, ref -> null);
		assertTrue(otherOutput.contains("Alpha: pack alpha"));
		assertTrue(otherOutput.contains("Target: none"));
		assertFalse(otherOutput.contains("Alpha reason: CHANGED_ALPHA_LOST"));

		String plain = WhyPolicy.formatWhy("Wolf", snapshot, GroupWhy.empty(SELF, 100), ref -> null);
		assertFalse(plain.contains("Group:"));
		assertFalse(plain.contains("Pack:"));
	}
}
