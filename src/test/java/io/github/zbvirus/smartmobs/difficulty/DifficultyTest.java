package io.github.zbvirus.smartmobs.difficulty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The pressure level from plain facts, as rule 5 of the design principles defines it.
 * The Nether and the End are covered here with facts; no server is involved.
 */
class DifficultyTest {
	private static final List<Integer> DEFAULT_DAYS = List.of(8, 24, 48);

	private static PlaceFacts overworld(boolean day, boolean skyLight) {
		return new PlaceFacts(Dimension.OVERWORLD, day, skyLight, false);
	}

	/** The full table of the design principles: world stage by place tier. */
	@ParameterizedTest(name = "stage {0} in tier {1} is level {2}")
	@CsvSource({
			"1, 1, 1",
			"1, 2, 2",
			"1, 3, 3",
			"1, 4, 4",
			"2, 1, 2",
			"2, 2, 3",
			"2, 3, 4",
			"2, 4, 4",
			"3, 1, 3",
			"3, 2, 4",
			"3, 3, 4",
			"3, 4, 4",
			"4, 1, 4",
			"4, 2, 4",
			"4, 3, 4",
			"4, 4, 4"
	})
	void thePressureLevelFollowsTheTable(int worldStage, int placeTier, int expected) {
		assertEquals(expected, Difficulty.pressureLevel(worldStage, placeTier));
	}

	@Test
	void theLevelIsCappedAtFour() {
		assertEquals(4, Difficulty.pressureLevel(2, 4));
		assertEquals(4, Difficulty.pressureLevel(3, 3));
		assertEquals(4, Difficulty.pressureLevel(4, 4));
	}

	@ParameterizedTest(name = "a stage or tier of {0} is outside the range")
	@org.junit.jupiter.params.provider.ValueSource(ints = {0, -1, 5, Integer.MAX_VALUE, Integer.MIN_VALUE})
	void aStageOrTierOutsideTheRangeIsRejected(int bad) {
		assertThrows(IllegalArgumentException.class, () -> Difficulty.pressureLevel(bad, 1));
		assertThrows(IllegalArgumentException.class, () -> Difficulty.pressureLevel(1, bad));
	}

	@Test
	void theDaylightSurfaceIsTier1() {
		assertEquals(1, Difficulty.placeTier(overworld(true, true)));
	}

	@Test
	void theOverworldAtNightIsTier2() {
		assertEquals(2, Difficulty.placeTier(overworld(false, true)));
	}

	@Test
	void theOverworldWithoutSkyLightIsTier2EvenInDaylight() {
		assertEquals(2, Difficulty.placeTier(overworld(true, false)));
	}

	@Test
	void theOverworldAtNightWithoutSkyLightIsTier2() {
		assertEquals(2, Difficulty.placeTier(overworld(false, false)));
	}

	@Test
	void theNetherIsTier3() {
		for (boolean day : new boolean[] {true, false}) {
			for (boolean skyLight : new boolean[] {true, false}) {
				assertEquals(3, Difficulty.placeTier(new PlaceFacts(Dimension.NETHER, day, skyLight, false)));
			}
		}
	}

	@Test
	void theEndIsTier4() {
		for (boolean day : new boolean[] {true, false}) {
			for (boolean skyLight : new boolean[] {true, false}) {
				assertEquals(4, Difficulty.placeTier(new PlaceFacts(Dimension.END, day, skyLight, false)));
			}
		}
	}

	@Test
	void aLateGameStructureIsTier4InWhateverDimensionItLies() {
		for (Dimension dimension : Dimension.values()) {
			for (boolean day : new boolean[] {true, false}) {
				for (boolean skyLight : new boolean[] {true, false}) {
					assertEquals(4, Difficulty.placeTier(new PlaceFacts(dimension, day, skyLight, true)),
							dimension + ", day " + day + ", sky light " + skyLight);
				}
			}
		}
	}

	@Test
	void aBastionIsTier4ThoughTheNetherIsTier3() {
		assertEquals(4, Difficulty.placeTier(new PlaceFacts(Dimension.NETHER, false, false, true)));
	}

	@Test
	void anotherDimensionCountsAsCavesAndNight() {
		assertEquals(2, Difficulty.placeTier(new PlaceFacts(Dimension.OTHER, true, true, false)));
		assertEquals(2, Difficulty.placeTier(new PlaceFacts(Dimension.OTHER, false, false, false)));
	}

	@Test
	void factsNeedADimension() {
		assertThrows(IllegalArgumentException.class, () -> new PlaceFacts(null, true, true, false));
		assertThrows(IllegalArgumentException.class, () -> Difficulty.placeTier(null));
	}

	@ParameterizedTest(name = "day {0} is stage {1}")
	@CsvSource({
			"0, 1",
			"7, 1",     // the day before stage 2
			"8, 2",     // the first day of stage 2
			"9, 2",
			"23, 2",
			"24, 3",    // the first day of stage 3
			"47, 3",
			"48, 4",    // the first day of stage 4
			"49, 4",
			"100000, 4",
			"9223372036854775807, 4"
	})
	void theWorldStageFollowsTheGameDay(long gameDay, int expected) {
		assertEquals(expected, Difficulty.worldStage(gameDay, DEFAULT_DAYS));
	}

	@Test
	void theWorldStageFollowsTheConfiguredDays() {
		assertEquals(2, Difficulty.worldStage(0, List.of(0, 1, 2)), "stage 2 from day 0");
		assertEquals(4, Difficulty.worldStage(3, List.of(0, 1, 2)));
		assertEquals(1, Difficulty.worldStage(50, List.of(100, 101, 102)), "a world that has not reached stage 2");
		assertEquals(2, Difficulty.worldStage(15, List.of(10, 20, 30)));
		assertEquals(3, Difficulty.worldStage(20, List.of(10, 20, 30)));
	}

	@Test
	void theFirstDayOfEachStageCountsAsTheNewStage() {
		List<Integer> days = List.of(1, 2, 3);

		assertEquals(1, Difficulty.worldStage(0, days));
		assertEquals(2, Difficulty.worldStage(1, days));
		assertEquals(3, Difficulty.worldStage(2, days));
		assertEquals(4, Difficulty.worldStage(3, days));
	}

	@Test
	void aNegativeGameDayIsStageOne() {
		assertEquals(1, Difficulty.worldStage(-1, DEFAULT_DAYS));
		assertEquals(1, Difficulty.worldStage(Long.MIN_VALUE, DEFAULT_DAYS));
	}

	@Test
	void aLateFirstDayKeepsTheWorldInStageOne() {
		assertEquals(1, Difficulty.worldStage(999, List.of(1000, 2000, 3000)));
		assertEquals(2, Difficulty.worldStage(1000, List.of(1000, 2000, 3000)));
	}

	@ParameterizedTest(name = "rejects the days {0}")
	@MethodSource("badStageDays")
	void aListOfTheWrongShapeIsRejected(List<Integer> days) {
		assertThrows(IllegalArgumentException.class, () -> Difficulty.worldStage(0, days));
	}

	static Stream<List<Integer>> badStageDays() {
		return Stream.of(null, List.of(), List.of(8), List.of(8, 24), List.of(8, 24, 48, 96));
	}

	@Test
	void theLevelCombinesFactsAndGameDay() {
		PlaceFacts daylightSurface = overworld(true, true);
		PlaceFacts cave = overworld(true, false);
		PlaceFacts nether = new PlaceFacts(Dimension.NETHER, false, false, false);
		PlaceFacts end = new PlaceFacts(Dimension.END, false, false, false);

		assertEquals(1, Difficulty.pressureLevel(daylightSurface, 0, DEFAULT_DAYS));
		assertEquals(2, Difficulty.pressureLevel(daylightSurface, 8, DEFAULT_DAYS));
		assertEquals(4, Difficulty.pressureLevel(daylightSurface, 48, DEFAULT_DAYS));
		assertEquals(2, Difficulty.pressureLevel(cave, 0, DEFAULT_DAYS));
		assertEquals(4, Difficulty.pressureLevel(cave, 24, DEFAULT_DAYS));
		assertEquals(3, Difficulty.pressureLevel(nether, 0, DEFAULT_DAYS));
		assertEquals(4, Difficulty.pressureLevel(nether, 8, DEFAULT_DAYS));
		assertEquals(4, Difficulty.pressureLevel(end, 0, DEFAULT_DAYS), "the End is level 4 from the first day");
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("everythingCombinations")
	void everyCombinationMatchesTheTable(PlaceFacts facts, long gameDay, int expected) {
		assertEquals(expected, Difficulty.pressureLevel(facts, gameDay, DEFAULT_DAYS));
	}

	static Stream<Arguments> everythingCombinations() {
		long[] days = {0, 8, 24, 48, 100};
		var combinations = new java.util.ArrayList<Arguments>();
		for (Dimension dimension : Dimension.values()) {
			for (boolean day : new boolean[] {true, false}) {
				for (boolean skyLight : new boolean[] {true, false}) {
					for (boolean structure : new boolean[] {true, false}) {
						PlaceFacts facts = new PlaceFacts(dimension, day, skyLight, structure);
						for (long gameDay : days) {
							int tier = Difficulty.placeTier(facts);
							int stage = Difficulty.worldStage(gameDay, DEFAULT_DAYS);
							combinations.add(Arguments.of(facts, gameDay, Math.min(4, stage + tier - 1)));
						}
					}
				}
			}
		}

		return combinations.stream();
	}

	@ParameterizedTest(name = "day {0} is age step {1}")
	@CsvSource({
			"0, 0",
			"7, 0",
			"8, 1",
			"23, 1",
			"24, 2",
			"47, 2",
			"48, 3",
			"71, 3",
			"72, 4",
			"96, 5",
			"240, 11",
			"241, 11",
			"264, 12",
			"100000, 4167"
	})
	void theAgeStepFollowsTheStageAndTheDaysPastTheLastStageDay(long gameDay, long expected) {
		assertEquals(expected, Difficulty.ageStep(gameDay, DEFAULT_DAYS, 24));
	}

	@Test
	void theAgeStepHandlesTheBoundariesAndConfiguredDays() {
		assertEquals(0, Difficulty.ageStep(-1, DEFAULT_DAYS, 24), "a negative day is age step 0");
		assertEquals(0, Difficulty.ageStep(Long.MIN_VALUE, DEFAULT_DAYS, 24));
		assertEquals(3, Difficulty.ageStep(48, DEFAULT_DAYS, 24), "the last stage day starts at age step 3");
		assertEquals(3, Difficulty.ageStep(48 + 23, DEFAULT_DAYS, 24), "the day before the first multiple");
		assertEquals(4, Difficulty.ageStep(48 + 24, DEFAULT_DAYS, 24), "the first multiple of the step days");
		assertEquals(3, Difficulty.ageStep(30, List.of(10, 20, 30), 5));
		assertEquals(3, Difficulty.ageStep(34, List.of(10, 20, 30), 5));
		assertEquals(4, Difficulty.ageStep(35, List.of(10, 20, 30), 5));
		assertEquals(2, Difficulty.ageStep(29, List.of(10, 20, 30), 5),
				"before the last stage day the day part does not count");
		assertEquals(20, Difficulty.ageStep(48 + 17 * 12, DEFAULT_DAYS, 12), "a different step length");
		assertThrows(IllegalArgumentException.class, () -> Difficulty.ageStep(0, DEFAULT_DAYS, 0));
		assertThrows(IllegalArgumentException.class, () -> Difficulty.ageStep(0, DEFAULT_DAYS, -1));
		assertThrows(IllegalArgumentException.class, () -> Difficulty.ageStep(0, List.of(8), 24));
	}

	@Test
	void theScaledValuesStayAtTheHighValueUntilAgeStepThree() {
		for (long ageStep = 0; ageStep <= 3; ageStep++) {
			assertEquals(90.0, Difficulty.scaled(90, 180, ageStep), 1.0e-9, "memory at age step " + ageStep);
			assertEquals(48.0, Difficulty.scaled(48, 64, ageStep), 1.0e-9, "radius at age step " + ageStep);
			assertEquals(0.9, Difficulty.scaled(0.9, 1.0, ageStep), 1.0e-9, "chance at age step " + ageStep);
			assertEquals(8.0, Difficulty.scaled(8, 12, ageStep), 1.0e-9, "cap at age step " + ageStep);
		}
	}

	@Test
	void theScaledValuesReachTheirMaximumAtAgeStepElevenAndHold() {
		assertEquals(135.0, Difficulty.scaled(90, 180, 7), 1.0e-9);
		assertEquals(180.0, Difficulty.scaled(90, 180, 11), 1.0e-9);
		assertEquals(180.0, Difficulty.scaled(90, 180, 50), 1.0e-9);

		assertEquals(56.0, Difficulty.scaled(48, 64, 7), 1.0e-9);
		assertEquals(64.0, Difficulty.scaled(48, 64, 11), 1.0e-9);
		assertEquals(64.0, Difficulty.scaled(48, 64, 50), 1.0e-9);

		assertEquals(0.95, Difficulty.scaled(0.9, 1.0, 7), 1.0e-9);
		assertEquals(1.0, Difficulty.scaled(0.9, 1.0, 11), 1.0e-9);
		assertEquals(1.0, Difficulty.scaled(0.9, 1.0, 50), 1.0e-9);

		assertEquals(10, Difficulty.scaledInt(8, 12, 7));
		assertEquals(12, Difficulty.scaledInt(8, 12, 11));
		assertEquals(12, Difficulty.scaledInt(8, 12, 50));
	}

	@Test
	void theExtraLeaderChanceRisesLinearlyUpToItsCap() {
		assertEquals(0.0, Difficulty.extraLeaderChance(0, 0.05, 0.30), 1.0e-9);
		assertEquals(0.05, Difficulty.extraLeaderChance(1, 0.05, 0.30), 1.0e-9);
		assertEquals(0.15, Difficulty.extraLeaderChance(3, 0.05, 0.30), 1.0e-9);
		assertEquals(0.30, Difficulty.extraLeaderChance(6, 0.05, 0.30), 1.0e-9);
		assertEquals(0.30, Difficulty.extraLeaderChance(11, 0.05, 0.30), 1.0e-9);
	}
}
