package dev.zbvirus.smartmobs.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DestinationScoringTest {
	@Test
	void allScoresStayInUnitRange() {
		double[] values = {
				DestinationScoring.escapeQuality(0, 0),
				DestinationScoring.escapeQuality(1000, 5),
				DestinationScoring.safePointQuality(-3, 100),
				DestinationScoring.hideQuality(true, 12, 1),
				DestinationScoring.shadeQuality(true, 1),
				DestinationScoring.coverQuality(true, 0, 1),
				DestinationScoring.flankQuality(true, -2, 99),
				DestinationScoring.kiteQuality(true, 8, 8, 1),
				DestinationScoring.rallyQuality(0, 1),
				DestinationScoring.golemQuality(1000, 1)
		};
		for (double value : values) {
			assertTrue(Double.isFinite(value));
			assertTrue(value >= 0.0 && value <= 1.0, "value out of range: " + value);
		}
	}

	@Test
	void invalidConditionsReturnZero() {
		assertEquals(0.0, DestinationScoring.shadeQuality(false, 1.0), 0.0);
		assertEquals(0.0, DestinationScoring.coverQuality(false, 4.0, 1.0), 0.0);
		assertEquals(0.0, DestinationScoring.flankQuality(false, 4.0, 1.0), 0.0);
		assertEquals(0.0, DestinationScoring.kiteQuality(false, 8.0, 8.0, 1.0), 0.0);
	}

	@Test
	void higherScoresPreferSaferBetterPositions() {
		assertTrue(DestinationScoring.escapeQuality(10, 1) > DestinationScoring.escapeQuality(2, 1));
		assertTrue(DestinationScoring.hideQuality(true, 10, 1) > DestinationScoring.hideQuality(false, 10, 1));
		assertTrue(DestinationScoring.kiteQuality(true, 8, 8, 1) > DestinationScoring.kiteQuality(true, 16, 8, 1));
		assertTrue(DestinationScoring.coverQuality(true, 2, 1) > DestinationScoring.coverQuality(true, 20, 1));
	}

	@Test
	void knownThreatKiteQualityFallbackDoesNotRequireLineOfSight() {
		double nearPreferred = DestinationScoring.kiteKnownQuality(8.0, 8.0, 1.0);
		double far = DestinationScoring.kiteKnownQuality(24.0, 8.0, 1.0);
		assertTrue(nearPreferred > far);
		assertTrue(nearPreferred >= 0.0 && nearPreferred <= 1.0);
		assertTrue(far >= 0.0 && far <= 1.0);
		assertEquals(0.0, DestinationScoring.kiteQuality(false, 8.0, 8.0, 1.0), 0.0);
	}

	@Test
	void clampHandlesNonFiniteAndNormalizeZeroScale() {
		assertEquals(0.0, DestinationScoring.clamp01(Double.NaN), 0.0);
		assertEquals(1.0, DestinationScoring.clamp01(5.0), 0.0);
		assertEquals(0.0, DestinationScoring.normalize(5.0, 0.0), 0.0);
	}
}
