package dev.zbvirus.smartmobs.core.explain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;

import dev.zbvirus.smartmobs.core.api.DirectiveKind;
import dev.zbvirus.smartmobs.core.api.Urgency;
import org.junit.jupiter.api.Test;

class ExplanationTextTest {
	@Test
	void weightedWordingNeverCallsPickBestOrStrongest() {
		String weighted = ExplanationText.weightedChoice(12.5, 3);
		assertTrue(weighted.contains("picked by weighted choice"));
		assertTrue(weighted.contains("score"));
		assertTrue(weighted.contains("among 3 options"));
		assertFalse(weighted.toLowerCase().contains("best"));
		assertFalse(weighted.toLowerCase().contains("strongest"));

		String described = ExplanationText.describeComparison(
				new ScoreComparison(12.5, 10.0, 0.0, DecisionMethod.WEIGHTED));
		assertTrue(described.contains("picked by weighted choice"));
		assertFalse(described.toLowerCase().contains("best"));
		assertFalse(described.toLowerCase().contains("strongest"));
	}

	@Test
	void deterministicAndThresholdWordingMaySayStrongestOrSufficient() {
		String deterministic = ExplanationText.deterministicChoice(20.0, 12.0, 14.4);
		assertTrue(deterministic.contains("strongest"));
		String threshold = ExplanationText.thresholdChoice(20.0, 12.0);
		assertTrue(threshold.contains("required threshold"));
	}

	@Test
	void weightedComparisonAndDescriptionIncludeOptionCount() {
		ScoreComparison comparison = ScoreComparison.weighted(12.0, 10.0, 0.0, 4);
		String describedComparison = ExplanationText.describeComparison(comparison);
		assertTrue(describedComparison.contains("picked by weighted choice"));
		assertTrue(describedComparison.contains("among 4 options"));
		assertFalse(describedComparison.toLowerCase().contains("best"));

		ChangeExplanation change = new ChangeExplanation(7, ChangeDomain.INTENT, ChangeCause.WEIGHTED_CHOICE,
				TriggerSource.DECISION_ENGINE, "", "ENGAGE", "initial draw",
				Optional.of(comparison));
		String described = ExplanationText.describe(change);
		assertTrue(described.contains("picked by weighted choice"));
		assertTrue(described.contains("among 4 options"));
		assertFalse(described.toLowerCase().contains("best"));

		// The preserved four-argument constructor omits the option count rather than inventing one.
		String legacy = ExplanationText.describeComparison(
				new ScoreComparison(12.0, 10.0, 0.0, DecisionMethod.WEIGHTED));
		assertTrue(legacy.contains("picked by weighted choice"));
		assertTrue(legacy.contains("score"));
		assertFalse(legacy.contains("among"));
		assertFalse(legacy.toLowerCase().contains("best"));
		assertFalse(legacy.toLowerCase().contains("strongest"));
	}

	@Test
	void allCausesDomainsSourcesAndMethodsHaveLabels() {
		for (ChangeCause cause : ChangeCause.values()) {
			assertNotNull(ExplanationText.label(cause));
			assertFalse(ExplanationText.label(cause).isBlank());
		}
		for (ChangeDomain domain : ChangeDomain.values()) {
			assertFalse(ExplanationText.label(domain).isBlank());
		}
		for (Urgency urgency : Urgency.values()) {
			assertHumanLabel(ExplanationText.label(urgency), urgency.name());
		}
		for (TriggerSource source : TriggerSource.values()) {
			assertFalse(ExplanationText.label(source).isBlank());
		}
		for (DecisionMethod method : DecisionMethod.values()) {
			assertFalse(ExplanationText.label(method).isBlank());
		}
	}

	@Test
	void describeIncludesCauseDomainDetailAndComparison() {
		ChangeExplanation change = new ChangeExplanation(42, ChangeDomain.INTENT, ChangeCause.WEIGHTED_CHOICE,
				TriggerSource.DECISION_ENGINE, "ENGAGE", "INVESTIGATE", "initial draw",
				Optional.of(new ScoreComparison(12.0, 0.0, 0.0, DecisionMethod.WEIGHTED)));
		String text = ExplanationText.describe(change);
		assertTrue(text.contains("picked by weighted choice"));
		assertTrue(text.contains("intent"));
		assertTrue(text.contains("initial draw"));
		assertFalse(text.toLowerCase().contains("best"));
	}

	@Test
	void newGroupEnumsAndDirectiveKindsHaveHumanReadableLabels() {
		for (DirectiveKind kind : DirectiveKind.values()) {
			assertHumanLabel(ExplanationText.label(kind), kind.name());
		}
		for (LeaderAssignmentReason reason : LeaderAssignmentReason.values()) {
			assertHumanLabel(ExplanationText.label(reason), reason.name());
		}
		for (FlankReason reason : FlankReason.values()) {
			assertHumanLabel(ExplanationText.label(reason), reason.name());
		}
		for (DirectiveRationale rationale : DirectiveRationale.values()) {
			assertHumanLabel(ExplanationText.label(rationale), rationale.name());
		}
		for (DirectiveChangeKind kind : DirectiveChangeKind.values()) {
			assertHumanLabel(ExplanationText.label(kind), kind.name());
		}
		for (PackAlphaReason reason : PackAlphaReason.values()) {
			assertHumanLabel(ExplanationText.label(reason), reason.name());
		}
		for (PackTargetReason reason : PackTargetReason.values()) {
			assertHumanLabel(ExplanationText.label(reason), reason.name());
		}
		for (PackStatusReason status : PackStatusReason.values()) {
			assertHumanLabel(ExplanationText.label(status), status.name());
		}
		for (ChangeCause cause : ChangeCause.values()) {
			assertHumanLabel(ExplanationText.label(cause), cause.name());
		}
		for (ChangeDomain domain : ChangeDomain.values()) {
			assertHumanLabel(ExplanationText.label(domain), domain.name());
		}
		assertEquals("group", ExplanationText.label(ChangeDomain.GROUP));
		assertEquals("pack", ExplanationText.label(ChangeDomain.PACK));
	}

	@Test
	void newFlankReasonAndDirectiveRationalesHaveSpecificHumanLabels() {
		assertEquals("no flank slot: flank cap reached", ExplanationText.label(FlankReason.CAP_FULL));
		assertEquals("follower left the roster", ExplanationText.label(DirectiveRationale.LEFT_ROSTER));
		assertEquals("leader changed", ExplanationText.label(DirectiveRationale.LEADER_CHANGED));
		assertEquals("switched to another leader", ExplanationText.label(LeaderAssignmentReason.SWITCHED));
		assertEquals("emergency", ExplanationText.label(Urgency.EMERGENCY));

		String missing = ExplanationText.rationaleLabel(null);
		assertNotNull(missing);
		assertFalse(missing.isBlank());
		assertFalse(missing.contains("_"));
		assertEquals(ExplanationText.label(DirectiveRationale.LEFT_ROSTER),
				ExplanationText.rationaleLabel(DirectiveRationale.LEFT_ROSTER));
	}

	private static void assertHumanLabel(String label, String rawName) {
		assertNotNull(label);
		assertFalse(label.isBlank());
		assertFalse(label.contains("_"), label);
		assertFalse(label.equals(rawName), label);
	}
}
